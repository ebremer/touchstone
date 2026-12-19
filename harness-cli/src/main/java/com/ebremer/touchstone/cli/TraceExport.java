package com.ebremer.touchstone.cli;

import java.net.ConnectException;
import java.net.URI;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.ebremer.touchstone.core.Touchstone;
import com.ebremer.touchstone.core.engine.RunTracing;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.context.Context;
import io.opentelemetry.exporter.internal.FailedExportException;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.autoconfigure.AutoConfiguredOpenTelemetrySdk;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.ReadWriteSpan;
import io.opentelemetry.sdk.trace.ReadableSpan;
import io.opentelemetry.sdk.trace.SpanProcessor;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SpanExporter;

/**
 * Sends a run's trace over OTLP, to Grafana Tempo, an OpenTelemetry Collector or anything else that
 * takes it (D-0136). It is off unless an endpoint is given, by {@code --otlp-endpoint} or by the
 * environment variables every OpenTelemetry program reads; the rest of those variables
 * ({@code OTEL_EXPORTER_OTLP_HEADERS}, {@code OTEL_SERVICE_NAME}, {@code OTEL_RESOURCE_ATTRIBUTES} and
 * so on) mean what they always do.
 *
 * <p>A run is judged by its tests, so nothing here can change its verdict or its exit code: spans that
 * cannot be sent are counted and reported on one line when it ends. An endpoint that is not answering
 * is given up on rather than waited for at every batch.
 */
final class TraceExport implements AutoCloseable {

    private static final String BASE = "otel.exporter.otlp.endpoint";
    private static final String TRACES = "otel.exporter.otlp.traces.endpoint";
    private static final String PROTOCOL = "otel.exporter.otlp.protocol";
    private static final String TRACES_PROTOCOL = "otel.exporter.otlp.traces.protocol";
    /** The one way this exporter sends: OTLP's messages as protobuf over HTTP. */
    private static final String HTTP_PROTOBUF = "http/protobuf";
    /** How long the end of a run waits for the spans still to be sent. */
    private static final long FLUSH_SECONDS = 30;
    /** Batches refused in a row, each already retried by the exporter, before the rest are not tried. */
    private static final int GIVE_UP_AFTER = 2;
    /**
     * The exporter logs each failure, with a stack trace, through java.util.logging; the summary says it
     * once. Held here because a logger nobody refers to may be collected, its level with it.
     */
    private static final Logger SDK_LOG = Logger.getLogger("io.opentelemetry");

    private final OpenTelemetrySdk sdk;
    private final Counting counting;
    private final String endpoint;
    /** The protocol the environment asks every OpenTelemetry program for, when it is not ours; otherwise null. */
    private final String otherProtocol;
    private final RunTracing tracing;

    private TraceExport(OpenTelemetrySdk sdk, Counting counting, String endpoint, String otherProtocol,
                        boolean propagate) {
        this.sdk = sdk;
        this.counting = counting;
        this.endpoint = endpoint;
        this.otherProtocol = otherProtocol;
        this.tracing = RunTracing.of(sdk.getSdkTracerProvider().get("touchstone", Touchstone.version()), propagate);
    }

    /** Whether the environment asks for traces, as it does of any OpenTelemetry program. */
    static boolean inEnvironment(Map<String, String> env) {
        return !"true".equalsIgnoreCase(env.getOrDefault("OTEL_SDK_DISABLED", "").trim())
                && !"none".equalsIgnoreCase(env.getOrDefault("OTEL_TRACES_EXPORTER", "").trim())
                && !(env.getOrDefault("OTEL_EXPORTER_OTLP_ENDPOINT", "").isBlank()
                        && env.getOrDefault("OTEL_EXPORTER_OTLP_TRACES_ENDPOINT", "").isBlank());
    }

    /**
     * @param base      the OTLP endpoint, as {@code OTEL_EXPORTER_OTLP_ENDPOINT} gives it ({@code
     *                  /v1/traces} is added), or null to take it from the environment
     * @param propagate whether the target is sent a {@code traceparent} header
     * @throws IllegalArgumentException when the endpoint is no http or https URL
     */
    static TraceExport to(String base, boolean propagate) {
        Map<String, String> fixed = new HashMap<>(Map.of(
                "otel.traces.exporter", "otlp",
                "otel.metrics.exporter", "none",
                "otel.logs.exporter", "none",
                // A machine set up for other programs may ask for grpc, which would stop the run.
                TRACES_PROTOCOL, HTTP_PROTOBUF,
                "otel.sdk.disabled", "false"));
        if (base != null) {
            URI uri = URI.create(base.strip());
            if (uri.getHost() == null || !List.of("http", "https").contains(String.valueOf(uri.getScheme()).toLowerCase())) {
                throw new IllegalArgumentException("the OTLP endpoint must be an http or https URL, not " + base);
            }
            fixed.put(TRACES, base.strip().replaceAll("/+$", "") + "/v1/traces");
        }
        Counting counting = new Counting();
        String[] endpoint = new String[1];
        String[] asked = new String[1];
        SDK_LOG.setLevel(Level.OFF);
        OpenTelemetrySdk sdk = AutoConfiguredOpenTelemetrySdk.builder()
                .disableShutdownHook()
                .addPropertiesSupplier(() -> Map.of(
                        "otel.service.name", "touchstone",
                        // A run against a fast server ends spans faster than they are sent.
                        "otel.bsp.max.queue.size", "20000"))
                .addPropertiesCustomizer(config -> {
                    asked[0] = config.getString(TRACES_PROTOCOL, config.getString(PROTOCOL, HTTP_PROTOBUF));
                    return fixed;
                })
                .addResourceCustomizer((resource, config) -> Resource.create(Attributes.of(
                        AttributeKey.stringKey("service.version"), Touchstone.version())).merge(resource))
                .addSpanExporterCustomizer((exporter, config) -> {
                    String traces = config.getString(TRACES);
                    endpoint[0] = traces != null ? traces
                            : config.getString(BASE, "").replaceAll("/+$", "") + "/v1/traces";
                    return counting.around(exporter);
                })
                .addTracerProviderCustomizer((provider, config) -> provider.addSpanProcessor(counting))
                .build().getOpenTelemetrySdk();
        return new TraceExport(sdk, counting, withoutCredentials(endpoint[0]),
                asked[0] == null || asked[0].strip().equalsIgnoreCase(HTTP_PROTOBUF) ? null : asked[0].strip(), propagate);
    }

    RunTracing tracing() {
        return tracing;
    }

    /** Sends what is left, and says in one line what was sent where, or what was not and why. */
    Summary finish() {
        sdk.getSdkTracerProvider().forceFlush().join(FLUSH_SECONDS, TimeUnit.SECONDS);
        long ended = counting.ended.get();
        long sent = counting.sent.get();
        String trace = tracing.traceId() == null ? "" : " (trace " + tracing.traceId() + ")";
        if (sent == ended) {
            return new Summary(true, "traces: " + sent + " spans sent to " + endpoint + trace);
        }
        String why = counting.failure == null ? "they were not all sent within " + FLUSH_SECONDS + " s" : counting.failure;
        // The endpoint may well be one for the protocol the environment names, on a port that takes nothing else.
        String hint = otherProtocol == null ? "" : ". The environment asks for OTLP as " + otherProtocol
                + ", and Touchstone sends it as " + HTTP_PROTOBUF + ", by convention to port 4318";
        return new Summary(false, "traces: " + (ended - sent) + " of " + ended + " spans not sent to " + endpoint + trace
                + ": " + why + hint + ". The run and its reports are not affected.");
    }

    record Summary(boolean complete, String text) {
    }

    @Override
    public void close() {
        sdk.shutdown().join(5, TimeUnit.SECONDS);
    }

    /** The endpoint as it may be printed: a URL can carry a user and password, or a key in its query. */
    private static String withoutCredentials(String url) {
        URI uri = URI.create(url);
        return uri.getScheme() + "://" + uri.getHost() + (uri.getPort() == -1 ? "" : ":" + uri.getPort()) + uri.getPath();
    }

    /** Counts the spans that ended and those the endpoint took, and stops trying once it is clearly not answering. */
    private static final class Counting implements SpanProcessor {

        private final AtomicLong ended = new AtomicLong();
        private final AtomicLong sent = new AtomicLong();
        private volatile int refused;
        private volatile String failure;

        SpanExporter around(SpanExporter exporter) {
            return new SpanExporter() {
                @Override
                public CompletableResultCode export(Collection<SpanData> spans) {
                    if (refused >= GIVE_UP_AFTER) {
                        return CompletableResultCode.ofFailure();
                    }
                    int size = spans.size();
                    CompletableResultCode result = exporter.export(spans);
                    result.whenComplete(() -> {
                        if (result.isSuccess()) {
                            sent.addAndGet(size);
                            refused = 0;
                        } else {
                            refused++;
                            failure = reason(result.getFailureThrowable());
                        }
                    });
                    return result;
                }

                @Override
                public CompletableResultCode flush() {
                    return exporter.flush();
                }

                @Override
                public CompletableResultCode shutdown() {
                    return exporter.shutdown();
                }
            };
        }

        private static String reason(Throwable e) {
            if (e == null) {
                return "the endpoint did not accept them";
            }
            // The exporter says what it was answered only through this class of its own.
            if (e instanceof FailedExportException.HttpExportException http && http.getResponse() != null) {
                return "it answered HTTP " + http.getResponse().getStatusCode();
            }
            Throwable root = e;
            while (root.getCause() != null && root.getCause() != root) {
                if (root instanceof ConnectException) {
                    // What is beneath one says how the client's channel ended, not what is wrong.
                    return "it could not be reached: the connection failed";
                }
                root = root.getCause();
            }
            String message = root.getMessage() == null ? "" : ": " + root.getMessage().lines().findFirst().orElse("");
            return "it could not be reached (" + root.getClass().getSimpleName() + message + ")";
        }

        @Override
        public void onStart(Context parent, ReadWriteSpan span) {
        }

        @Override
        public boolean isStartRequired() {
            return false;
        }

        @Override
        public void onEnd(ReadableSpan span) {
            if (span.getSpanContext().isSampled()) {
                ended.incrementAndGet();
            }
        }

        @Override
        public boolean isEndRequired() {
            return true;
        }
    }
}

package com.ebremer.touchstone.traces;

import java.net.ConnectException;
import java.net.URI;
import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.ebremer.touchstone.core.Touchstone;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.Tracer;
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
import org.slf4j.LoggerFactory;

/**
 * Sends the traces of a program over OTLP, to Grafana Tempo, an OpenTelemetry Collector or anything else
 * that takes them (D-0136). It is off unless an endpoint is given, by {@code --otlp-endpoint} or by the
 * environment variables every OpenTelemetry program reads; the rest of those variables
 * ({@code OTEL_EXPORTER_OTLP_HEADERS}, {@code OTEL_SERVICE_NAME}, {@code OTEL_RESOURCE_ATTRIBUTES} and
 * so on) mean what they always do.
 *
 * <p>Nothing here can change a verdict or an exit code. There are two ways to use it:
 * <ul>
 *   <li>{@link #to}, for a command that does one thing and ends. Spans that cannot be sent are counted, and
 *       {@link #finish} says so on one line. An endpoint that is not answering is given up on rather than
 *       waited for at every batch.</li>
 *   <li>{@link #ofService}, for a program that keeps running (D-0167). There is no end to report at, so the log
 *       says once that spans are not being sent, and once that they are again; meanwhile one batch a
 *       minute is tried.</li>
 * </ul>
 */
public final class TraceExport implements AutoCloseable {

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
    /** How long a service leaves an endpoint alone that refused as many, before it tries one more. */
    private static final Duration TRY_AGAIN = Duration.ofMinutes(1);
    /**
     * The exporter logs each failure, with a stack trace, through java.util.logging; the summary says it
     * once. Held here because a logger nobody refers to may be collected, its level with it.
     */
    private static final Logger SDK_LOG = Logger.getLogger("io.opentelemetry");
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(TraceExport.class);

    private final OpenTelemetrySdk sdk;
    private final Counting counting;
    private final String endpoint;
    /** The protocol the environment asks every OpenTelemetry program for, when it is not ours; otherwise null. */
    private final String otherProtocol;
    private final Tracer tracer;
    /** The shutdown, once it has begun; guarded by this. */
    private CompletableResultCode closing;

    private TraceExport(OpenTelemetrySdk sdk, Counting counting, String endpoint, String otherProtocol) {
        this.sdk = sdk;
        this.counting = counting;
        this.endpoint = endpoint;
        this.otherProtocol = otherProtocol;
        this.tracer = sdk.getSdkTracerProvider().get("touchstone", Touchstone.version());
    }

    /** Whether the environment asks for traces, as it does of any OpenTelemetry program. */
    public static boolean inEnvironment(Map<String, String> env) {
        return !"true".equalsIgnoreCase(env.getOrDefault("OTEL_SDK_DISABLED", "").trim())
                && !"none".equalsIgnoreCase(env.getOrDefault("OTEL_TRACES_EXPORTER", "").trim())
                && !(env.getOrDefault("OTEL_EXPORTER_OTLP_ENDPOINT", "").isBlank()
                        && env.getOrDefault("OTEL_EXPORTER_OTLP_TRACES_ENDPOINT", "").isBlank());
    }

    /**
     * For a command that does one thing and ends.
     *
     * @param base the OTLP endpoint, as {@code OTEL_EXPORTER_OTLP_ENDPOINT} gives it ({@code /v1/traces} is
     *             added), or null to take it from the environment
     * @throws IllegalArgumentException when the endpoint is no http or https URL
     */
    public static TraceExport to(String base) {
        return build(base, "touchstone", new Counting(null));
    }

    /**
     * For a program that keeps running. Settings that cannot work are its operator's to correct, and no
     * reason for it not to do its work: they are logged, and nothing is sent.
     *
     * @param base        as for {@link #to}
     * @param serviceName what its spans are under when the environment does not say
     */
    public static Optional<TraceExport> ofService(String base, String serviceName) {
        return ofService(base, serviceName, TRY_AGAIN);
    }

    static Optional<TraceExport> ofService(String base, String serviceName, Duration tryAgain) {
        try {
            TraceExport export = build(base, serviceName, new Counting(tryAgain));
            LOG.info("traces are sent to {}", export.endpoint);
            if (export.otherProtocol != null) {
                LOG.warn("the environment asks for OTLP as {}, and Touchstone sends it as {}, by convention to port 4318",
                        export.otherProtocol, HTTP_PROTOBUF);
            }
            return Optional.of(export);
        } catch (RuntimeException e) {
            LOG.error("no traces are sent: {}", e.getMessage() == null ? e.toString() : e.getMessage());
            return Optional.empty();
        }
    }

    private static TraceExport build(String base, String serviceName, Counting counting) {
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
        String[] endpoint = new String[1];
        String[] asked = new String[1];
        SDK_LOG.setLevel(Level.OFF);
        OpenTelemetrySdk sdk = AutoConfiguredOpenTelemetrySdk.builder()
                .disableShutdownHook()
                .addPropertiesSupplier(() -> Map.of(
                        "otel.service.name", serviceName,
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
        counting.endpoint = withoutCredentials(endpoint[0]);
        return new TraceExport(sdk, counting, counting.endpoint,
                asked[0] == null || asked[0].strip().equalsIgnoreCase(HTTP_PROTOBUF) ? null : asked[0].strip());
    }

    /** Records the spans to send. */
    public Tracer tracer() {
        return tracer;
    }

    /**
     * Sends what is left, and says in one line what was sent where, or what was not and why.
     *
     * @param traceId    the trace the command made, or null
     * @param unaffected what spans that were not sent have no bearing on, such as "The run and its reports"
     */
    public Summary finish(String traceId, String unaffected) {
        sdk.getSdkTracerProvider().forceFlush().join(FLUSH_SECONDS, TimeUnit.SECONDS);
        long ended = counting.ended.get();
        long sent = counting.sent.get();
        String trace = traceId == null ? "" : " (trace " + traceId + ")";
        if (sent == ended) {
            return new Summary(true, "traces: " + sent + " spans sent to " + endpoint + trace);
        }
        String why = counting.failure == null ? "they were not all sent within " + FLUSH_SECONDS + " s" : counting.failure;
        // The endpoint may well be one for the protocol the environment names, on a port that takes nothing else.
        String hint = otherProtocol == null ? "" : ". The environment asks for OTLP as " + otherProtocol
                + ", and Touchstone sends it as " + HTTP_PROTOBUF + ", by convention to port 4318";
        return new Summary(false, "traces: " + (ended - sent) + " of " + ended + " spans not sent to " + endpoint + trace
                + ": " + why + hint + ". " + unaffected + " are not affected.");
    }

    public record Summary(boolean complete, String text) {
    }

    /**
     * Sends what is left, as far as that takes no more than a few seconds. A program stopped by a signal may close
     * this twice, on two threads, and exits when either is done, so neither returns before the spans are sent; the
     * SDK itself answers a second shutdown at once.
     */
    @Override
    public void close() {
        CompletableResultCode sending;
        synchronized (this) {
            if (closing == null) {
                closing = sdk.shutdown();
            }
            sending = closing;
        }
        sending.join(5, TimeUnit.SECONDS);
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
        /** Spans not sent since the log last said that they are; for a service. */
        private final AtomicLong lost = new AtomicLong();
        /** Of a service, how long it leaves an endpoint alone that refused too much; null of a command. */
        private final Duration tryAgain;
        private volatile String endpoint;
        private volatile int refused;
        private volatile long refusedAt;
        private volatile String failure;

        Counting(Duration tryAgain) {
            this.tryAgain = tryAgain;
        }

        /** Whether the endpoint is left alone for now: for good by a command, for a minute at a time by a service. */
        private boolean givenUp() {
            return refused >= GIVE_UP_AFTER && (tryAgain == null || System.nanoTime() - refusedAt < tryAgain.toNanos());
        }

        private void taken(int spans) {
            sent.addAndGet(spans);
            if (tryAgain != null && refused >= GIVE_UP_AFTER) {
                LOG.info("traces are sent to {} again; {} spans were not", endpoint, lost.getAndSet(0));
            }
            refused = 0;
        }

        private void refused(int spans, Throwable why) {
            lost.addAndGet(spans);
            failure = reason(why);
            refusedAt = System.nanoTime();
            if (++refused == GIVE_UP_AFTER && tryAgain != null) {
                LOG.warn("traces are not being sent to {}: {}. Nothing else is affected; it is tried again every minute",
                        endpoint, failure);
            }
        }

        SpanExporter around(SpanExporter exporter) {
            return new SpanExporter() {
                @Override
                public CompletableResultCode export(Collection<SpanData> spans) {
                    if (givenUp()) {
                        lost.addAndGet(spans.size());
                        return CompletableResultCode.ofFailure();
                    }
                    int size = spans.size();
                    CompletableResultCode result = exporter.export(spans);
                    result.whenComplete(() -> {
                        if (result.isSuccess()) {
                            taken(size);
                        } else {
                            refused(size, result.getFailureThrowable());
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

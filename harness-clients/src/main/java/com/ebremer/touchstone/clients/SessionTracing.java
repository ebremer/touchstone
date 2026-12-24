package com.ebremer.touchstone.clients;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanBuilder;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.api.trace.TracerProvider;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.propagation.TextMapGetter;

/**
 * Client sessions as OpenTelemetry traces (D-0167): each session, and under it every request its client sent and
 * every notification it was sent, with the rules each passed or failed. The spans are described here through
 * the OpenTelemetry API; the program that starts the service decides whether a {@link Tracer} records them.
 *
 * <p>A trace may be kept after the session has ended, which the service otherwise promises of nothing. So
 * it is for the operator to ask for, by name, and the pages and the session API say when they have
 * ({@link #on}). What a span says of an exchange is what the traffic log shows of it, redacted there
 * ({@link Secrets}): the method, the URL, the status, the sizes, who sent it and the verdicts. No header and no
 * body is in it, and of an inbox only its host.
 */
public final class SessionTracing {

    /** Records nothing. */
    public static final SessionTracing NONE = new SessionTracing(TracerProvider.noop().get("touchstone"), false);

    static final AttributeKey<String> SESSION_ID = AttributeKey.stringKey("touchstone.session.id");
    static final AttributeKey<Boolean> SESSION_DRIVEN = AttributeKey.booleanKey("touchstone.session.driven");
    static final AttributeKey<List<String>> SESSION_AREAS = AttributeKey.stringArrayKey("touchstone.session.areas");
    static final AttributeKey<String> PROXY_TARGET = AttributeKey.stringKey("touchstone.session.proxy");
    static final AttributeKey<String> CLIENT_NAME = AttributeKey.stringKey("touchstone.client.name");
    static final AttributeKey<String> CLIENT_VERSION = AttributeKey.stringKey("touchstone.client.version");
    static final AttributeKey<Long> SEQ = AttributeKey.longKey("touchstone.exchange.seq");
    static final AttributeKey<String> SERVER = AttributeKey.stringKey("touchstone.exchange.server");
    static final AttributeKey<String> ROLE = AttributeKey.stringKey("touchstone.exchange.role");
    static final AttributeKey<String> IDENTITY = AttributeKey.stringKey("touchstone.exchange.identity");
    static final AttributeKey<String> FAULT = AttributeKey.stringKey("touchstone.exchange.fault");
    static final AttributeKey<String> LIMIT = AttributeKey.stringKey("touchstone.exchange.limit");
    static final AttributeKey<List<String>> RULES_PASSED = AttributeKey.stringArrayKey("touchstone.rules.passed");
    static final AttributeKey<List<String>> RULES_FAILED = AttributeKey.stringArrayKey("touchstone.rules.failed");
    static final AttributeKey<List<String>> RULES_CANT_TELL = AttributeKey.stringArrayKey("touchstone.rules.cantTell");

    /** The methods a span is named by; OpenTelemetry has any other called HTTP, since a client can send what it likes. */
    private static final Set<String> METHODS = Set.of("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "QUERY",
            "TRACE", "CONNECT");
    /** Longer than any URL or name of use, and short enough that a client cannot fill a trace with one. */
    private static final int MAX_TEXT = 2048;
    private static final TextMapGetter<String> TRACEPARENT = new TextMapGetter<>() {
        @Override
        public Iterable<String> keys(String carrier) {
            return List.of("traceparent");
        }

        @Override
        public String get(String carrier, String key) {
            return key.equalsIgnoreCase("traceparent") ? carrier : null;
        }
    };

    private final Tracer tracer;
    private final boolean on;

    private SessionTracing(Tracer tracer, boolean on) {
        this.tracer = tracer;
        this.on = on;
    }

    public static SessionTracing of(Tracer tracer) {
        return new SessionTracing(tracer, true);
    }

    /** Whether sessions are traced, which their developers are told. */
    boolean on() {
        return on;
    }

    /**
     * A session has started.
     *
     * @param traceparent the header of the request that started it, or null: the session is part of the trace
     *     it names, as one that Touchstone's client driver starts is of the drive's. One that is not recorded
     *     there gets a trace of its own, so that nobody can keep a session out of the operator's.
     */
    Live start(Session session, String traceparent) {
        if (!on) {
            return Live.NONE;
        }
        SpanBuilder builder = tracer.spanBuilder("client session " + session.id)
                .setSpanKind(SpanKind.SERVER)
                .setNoParent()
                .setStartTimestamp(session.created)
                .setAttribute(SESSION_ID, session.id)
                .setAttribute(SESSION_DRIVEN, session.driven);
        if (traceparent != null) {
            Context remote = W3CTraceContextPropagator.getInstance().extract(Context.root(), traceparent, TRACEPARENT);
            SpanContext parent = Span.fromContext(remote).getSpanContext();
            if (parent.isValid() && parent.isSampled()) {
                builder.setParent(remote);
            }
        }
        if (session.proxy != null) {
            builder.setAttribute(PROXY_TARGET, session.proxy.target.id());
        }
        Span span = builder.startSpan();
        return new Live(tracer, span);
    }

    /** One session's trace. */
    static final class Live {

        static final Live NONE = new Live(null, null);

        private final Tracer tracer;
        private final Span session;

        private Live(Tracer tracer, Span session) {
            this.tracer = tracer;
            this.session = session;
        }

        /** An exchange the log has taken: its span is made whole, from when it began to when it was answered. */
        void exchange(Exchange e) {
            if (session == null) {
                return;
            }
            Exchange.Annotations a = e.annotations();
            boolean delivery = "delivery".equals(a.role());
            boolean known = METHODS.contains(e.method());
            Instant began = Instant.parse(e.at());
            Span span = tracer.spanBuilder(known ? e.method() : "HTTP")
                    .setParent(Context.root().with(session))
                    .setSpanKind(delivery ? SpanKind.CLIENT : SpanKind.SERVER)
                    .setStartTimestamp(began)
                    .setAttribute("http.request.method", known ? e.method() : "_OTHER")
                    .setAttribute("http.request.body.size", e.requestBody().length())
                    .setAttribute(SEQ, e.seq())
                    .startSpan();
            address(span, e.url(), delivery);
            put(span, SERVER, a.server());
            put(span, ROLE, a.role());
            put(span, IDENTITY, a.identity());
            put(span, FAULT, a.fault());
            put(span, LIMIT, a.limit());
            if (e.status() > 0) {
                span.setAttribute("http.response.status_code", e.status());
                span.setAttribute("http.response.body.size", e.responseBody().length());
            } else {
                span.setStatus(StatusCode.ERROR, "the inbox did not answer");
            }
            rules(span, RULES_PASSED, e, "passed");
            rules(span, RULES_CANT_TELL, e, "cantTell");
            rules(span, RULES_FAILED, e, "failed");
            List<Judge.Verdict> failed = e.rules().stream().filter(v -> v.outcome().equals("failed")).toList();
            if (!failed.isEmpty()) {
                // A 4xx is no error by itself: the session refuses much on purpose.
                span.setStatus(StatusCode.ERROR, text(failed.stream()
                        .map(v -> v.rule() + (v.term() == null ? "" : ": " + v.term())).collect(Collectors.joining("; "))));
            }
            span.end(began.plusMillis(e.millis()));
        }

        /** The session is over; what its rules came to is said of it. More than one call is one, and none returns before it is done. */
        synchronized void end(Session s) {
            if (session == null || !session.isRecording()) {
                return;
            }
            put(session, CLIENT_NAME, s.clientUnderTest.name());
            put(session, CLIENT_VERSION, s.clientUnderTest.version());
            session.setAttribute(SESSION_AREAS, s.areas());
            ObjectNode results = s.judge.results();
            results.path("counts").properties()
                    .forEach(c -> session.setAttribute("touchstone.session." + c.getKey(), c.getValue().asLong()));
            session.setAttribute("touchstone.session.exchanges", s.recorder.recorded());
            JsonNode verdict = results.path("verdict");
            if (verdict.path("mustFailed").asInt() > 0 || verdict.path("mustCantTell").asInt() > 0) {
                session.setStatus(StatusCode.ERROR, verdict.path("text").asText());
            }
            session.end();
        }

        private static void rules(Span span, AttributeKey<List<String>> key, Exchange e, String outcome) {
            List<String> names = e.rules().stream().filter(v -> v.outcome().equals(outcome)).map(Judge.Verdict::rule).toList();
            if (!names.isEmpty()) {
                span.setAttribute(key, names);
            }
        }

        /** Of an inbox only its host: the rest of its address can be all it takes to write to it. */
        private static void address(Span span, String url, boolean delivery) {
            URI uri = Recorder.parse(url);
            if (uri != null && uri.getHost() != null) {
                span.setAttribute("url.scheme", uri.getScheme());
                span.setAttribute("server.address", uri.getHost());
                if (uri.getPort() != -1) {
                    span.setAttribute("server.port", uri.getPort());
                }
                if (!delivery) {
                    span.setAttribute("url.path", text(uri.getRawPath()));
                }
            }
            if (!delivery) {
                span.setAttribute("url.full", text(url));
            }
        }

        private static void put(Span span, AttributeKey<String> key, String value) {
            if (value != null) {
                span.setAttribute(key, text(value));
            }
        }

        private static String text(String s) {
            return s == null ? "" : s.length() <= MAX_TEXT ? s : s.substring(0, MAX_TEXT) + "...";
        }
    }
}

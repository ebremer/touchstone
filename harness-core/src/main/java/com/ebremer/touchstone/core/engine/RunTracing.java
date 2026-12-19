package com.ebremer.touchstone.core.engine;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

import com.ebremer.touchstone.core.definitions.TestDefinition;
import com.ebremer.touchstone.core.exec.Target;
import com.ebremer.touchstone.core.results.AssertionResult;
import com.ebremer.touchstone.core.results.Outcome;
import com.ebremer.touchstone.core.results.Redaction;
import com.ebremer.touchstone.core.results.RunResult;
import com.ebremer.touchstone.core.results.StepResult;
import com.ebremer.touchstone.core.results.TestResult;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.api.trace.TracerProvider;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;

/**
 * A server run as one OpenTelemetry trace (D-0136): the run, its tests, each test's set-up, steps and
 * clean-up, and under those every HTTP request the engine sent. The engine only describes its spans
 * here, through the OpenTelemetry API; whoever starts the run decides whether a {@link Tracer} records
 * them and where they go, and {@link #NONE}, the default, records nothing.
 *
 * <p>A trace leaves the harness, so DESIGN.md section 7.2 holds for it: what a span says of a request
 * is its method, its redacted URL, its status and its sizes, never a header or a body, and every text
 * taken from a result goes through {@link Redaction} once more, which also truncates it.
 *
 * <p>A span's status is an error where the harness found one: a test that failed or could not tell, the
 * step that decided it, a request that got no answer. A 4xx or 5xx is not one by itself, as it would
 * be for an ordinary client: half the tests ask for a refusal, and the step above says what was expected.
 */
public final class RunTracing {

    /** Records nothing. */
    public static final RunTracing NONE = new RunTracing(TracerProvider.noop().get("touchstone"), false);

    static final AttributeKey<String> RUN_ID = AttributeKey.stringKey("touchstone.run.id");
    static final AttributeKey<Boolean> RUN_CONFORMANT = AttributeKey.booleanKey("touchstone.run.conformant");
    static final AttributeKey<String> TARGET_ID = AttributeKey.stringKey("touchstone.target.id");
    static final AttributeKey<String> TARGET_URL = AttributeKey.stringKey("touchstone.target.url");
    static final AttributeKey<String> TEST_ID = AttributeKey.stringKey("touchstone.test.id");
    static final AttributeKey<String> TEST_LABEL = AttributeKey.stringKey("touchstone.test.label");
    static final AttributeKey<String> TEST_LEVEL = AttributeKey.stringKey("touchstone.test.level");
    static final AttributeKey<String> TEST_OUTCOME = AttributeKey.stringKey("touchstone.test.outcome");
    static final AttributeKey<String> TEST_REASON = AttributeKey.stringKey("touchstone.test.reason");
    static final AttributeKey<List<String>> TEST_REQUIREMENTS =
            AttributeKey.stringArrayKey("touchstone.test.requirements");
    static final AttributeKey<String> STEP_OUTCOME = AttributeKey.stringKey("touchstone.step.outcome");
    static final AttributeKey<String> STEP_ERROR = AttributeKey.stringKey("touchstone.step.error");
    static final AttributeKey<String> CHECK = AttributeKey.stringKey("touchstone.check");
    static final AttributeKey<String> EXPECTED = AttributeKey.stringKey("touchstone.expected");
    static final AttributeKey<String> ACTUAL = AttributeKey.stringKey("touchstone.actual");

    private final Tracer tracer;
    private final boolean propagate;
    private volatile String traceId;
    private volatile Context run = Context.root();

    private RunTracing(Tracer tracer, boolean propagate) {
        this.tracer = tracer;
        this.propagate = propagate;
    }

    /**
     * Describes one run; another run takes another.
     *
     * @param propagate whether each request also carries a W3C {@code traceparent} header naming its
     *                  span, so that a server which traces itself continues the trace. It is one header
     *                  more than EXECUTION.md section 6 has the engine send, so it is for the person
     *                  who starts the run to ask for.
     */
    public static RunTracing of(Tracer tracer, boolean propagate) {
        return new RunTracing(tracer, propagate);
    }

    /** The trace id of the run these spans describe, or null before a run and when nothing is recorded. */
    public String traceId() {
        return traceId;
    }

    /** The task, run with the current span as the parent of what it starts, on whichever thread that is. */
    static <T> Callable<T> within(Callable<T> task) {
        return Context.current().wrap(task);
    }

    Traced run(Target target, String runId, int tests) {
        Span span = tracer.spanBuilder("touchstone run " + target.id())
                .setNoParent()
                .setAttribute(RUN_ID, runId)
                .setAttribute(TARGET_ID, target.id())
                .setAttribute("touchstone.run.tests", tests)
                .startSpan();
        SpanContext context = span.getSpanContext();
        traceId = context.isValid() ? context.getTraceId() : null;
        run = Context.root().with(span);
        return new Traced(span);
    }

    /**
     * What a span started here belongs to: the current one, or the run itself on a thread that is in
     * none, such as the fixture host's, which asks the target for its key when a delivery arrives.
     */
    private Context parent() {
        return Span.current().getSpanContext().isValid() ? Context.current() : run;
    }

    Traced test(TestDefinition test) {
        return new Traced(tracer.spanBuilder(test.id())
                .setParent(parent())
                .setAttribute(TEST_ID, test.id())
                .setAttribute(TEST_LABEL, test.label())
                .setAttribute(TEST_LEVEL, test.level())
                .setAttribute(TEST_REQUIREMENTS, test.requirements())
                .startSpan());
    }

    /** Part of a test: one of its steps, or what the engine does before and after them. */
    Traced step(String name) {
        return new Traced(tracer.spanBuilder(name).setParent(parent()).startSpan());
    }

    /** A request, as OpenTelemetry's HTTP conventions describe a client's. */
    Traced request(Http.Req req) {
        URI uri = Redaction.redactUri(req.uri());
        var builder = tracer.spanBuilder(req.method())
                .setParent(parent())
                .setSpanKind(SpanKind.CLIENT)
                .setAttribute("http.request.method", req.method())
                .setAttribute("url.full", String.valueOf(uri));
        if (uri.getHost() != null) {
            int port = uri.getPort() != -1 ? uri.getPort() : "http".equalsIgnoreCase(uri.getScheme()) ? 80 : 443;
            builder.setAttribute("server.address", uri.getHost()).setAttribute("server.port", port);
        }
        if (req.body() != null) {
            builder.setAttribute("http.request.body.size", req.body().length);
        }
        return new Traced(builder.startSpan());
    }

    /** The header that names the current span to the target, when the run is to send it; otherwise none. */
    Map<String, String> propagation() {
        if (!propagate || !Span.current().getSpanContext().isValid()) {
            return Map.of();
        }
        Map<String, String> headers = new java.util.LinkedHashMap<>();
        W3CTraceContextPropagator.getInstance().inject(Context.current(), headers, Map::put);
        return headers;
    }

    /** A span that is the current one, and so the parent of any started on this thread, until it is closed. */
    static final class Traced implements AutoCloseable {

        private final Span span;
        private final Scope scope;

        private Traced(Span span) {
            this.span = span;
            this.scope = span.makeCurrent();
        }

        void result(RunResult run) {
            span.setAttribute(TARGET_URL, String.valueOf(Redaction.redactUri(URI.create(run.targetBaseUrl()))));
            for (Outcome o : List.of(Outcome.PASSED, Outcome.FAILED, Outcome.CANT_TELL, Outcome.INAPPLICABLE)) {
                span.setAttribute("touchstone.run." + o.earl(), run.count(o));
            }
            span.setAttribute(RUN_CONFORMANT, run.conformant());
            if (!run.conformant()) {
                span.setStatus(StatusCode.ERROR, run.mustFailures().size() + " MUST test(s) failed or ended cantTell");
            }
        }

        void result(TestResult test) {
            span.setAttribute(TEST_OUTCOME, test.outcome().earl());
            if (test.reason() != null) {
                span.setAttribute(TEST_REASON, Redaction.redactBody(test.reason()));
            }
            if (test.outcome() == Outcome.FAILED) {
                span.setStatus(StatusCode.ERROR, test.steps().stream().flatMap(s -> s.assertions().stream())
                        .filter(a -> !a.passed()).findFirst().map(Traced::describe).orElse("failed"));
            } else if (test.outcome() == Outcome.CANT_TELL) {
                span.setStatus(StatusCode.ERROR, text(test.reason()));
            }
        }

        /**
         * What came of part of a test.
         *
         * @param outcome null when the test went on after it, otherwise the outcome it ended the test with
         * @param reason  why, where the outcome has one
         * @param results the exchanges it added to the test's record
         */
        void result(Outcome outcome, String reason, List<StepResult> results) {
            span.setAttribute(STEP_OUTCOME, (outcome == null ? Outcome.PASSED : outcome).earl());
            if (outcome == null) {
                return;
            }
            String why = text(reason);
            for (StepResult r : results) {
                for (AssertionResult a : r.assertions()) {
                    if (!a.passed()) {
                        span.setAttribute(CHECK, text(a.description()));
                        span.setAttribute(EXPECTED, text(a.expected()));
                        span.setAttribute(ACTUAL, text(a.actual()));
                        why = describe(a);
                    }
                }
                if (r.error() != null) {
                    span.setAttribute(STEP_ERROR, text(r.error()));
                }
            }
            // An optional feature that is absent is not an error, though a check is what showed it.
            if (outcome == Outcome.FAILED || outcome == Outcome.CANT_TELL) {
                span.setStatus(StatusCode.ERROR, why);
            }
        }

        void result(Http.Resp resp) {
            span.setAttribute("http.response.status_code", resp.status());
            span.setAttribute("http.response.body.size", resp.body().length);
        }

        /** The exception's type, and its message as the reports would show it: no stack trace leaves. */
        void failed(Throwable e) {
            span.setAttribute("error.type", e.getClass().getName());
            span.setStatus(StatusCode.ERROR, text(String.valueOf(e.getMessage())));
        }

        private static String describe(AssertionResult a) {
            return text(a.description() + ": expected " + a.expected() + ", got " + a.actual());
        }

        private static String text(String s) {
            return s == null ? "" : Redaction.redactBody(s);
        }

        @Override
        public void close() {
            scope.close();
            span.end();
        }
    }
}

package com.ebremer.touchstone.driver;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import com.ebremer.touchstone.core.definitions.RuleDefinition;
import com.ebremer.touchstone.core.results.Redaction;
import com.ebremer.touchstone.driver.protocol.AdapterConnection;
import com.ebremer.touchstone.driver.protocol.BrokenAdapterException;
import com.ebremer.touchstone.driver.protocol.Hello;
import com.ebremer.touchstone.driver.protocol.Reply;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.api.trace.TracerProvider;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;

/**
 * The driving of one client as an OpenTelemetry trace (D-0167): the drive, setting the client up, each
 * rule's drive, and every operation the client was asked for. As for a run ({@code RunTracing}, D-0136),
 * the spans are only described here; whoever starts the drive decides whether a {@link Tracer} records them.
 *
 * <p>A span names an operation and says how it ended. It never holds the operation's arguments or its result,
 * since credentials are among them, and every text goes through {@link Redaction}.
 *
 * <p>The request that creates the session carries the trace's {@code traceparent}, so that a client-session
 * service which sends traces itself puts the requests the client made in the same trace. The client is
 * told nothing of it, and its requests are what they would have been.
 *
 * <p>One of these describes one drive. Whoever opened the drive closes it, which ends the trace.
 */
public final class DriveTracing implements AutoCloseable {

    /** Records nothing. */
    public static final DriveTracing NONE = new DriveTracing(TracerProvider.noop().get("touchstone"));

    static final AttributeKey<String> CLIENT_NAME = AttributeKey.stringKey("touchstone.client.name");
    static final AttributeKey<String> CLIENT_VERSION = AttributeKey.stringKey("touchstone.client.version");
    static final AttributeKey<String> SESSION_ID = AttributeKey.stringKey("touchstone.session.id");
    static final AttributeKey<String> RULE_NAME = AttributeKey.stringKey("touchstone.rule.name");
    static final AttributeKey<String> RULE_LABEL = AttributeKey.stringKey("touchstone.rule.label");
    static final AttributeKey<String> RULE_LEVEL = AttributeKey.stringKey("touchstone.rule.level");
    static final AttributeKey<List<String>> RULE_REQUIREMENTS = AttributeKey.stringArrayKey("touchstone.rule.requirements");
    static final AttributeKey<String> DRIVE_STATUS = AttributeKey.stringKey("touchstone.drive.status");
    static final AttributeKey<Long> DRIVE_STEP = AttributeKey.longKey("touchstone.drive.step");
    static final AttributeKey<String> DRIVE_REASON = AttributeKey.stringKey("touchstone.drive.reason");
    static final AttributeKey<List<String>> FAILED_RULES = AttributeKey.stringArrayKey("touchstone.rules.failed");
    static final AttributeKey<String> OPERATION = AttributeKey.stringKey("touchstone.operation");
    static final AttributeKey<String> ERROR_KIND = AttributeKey.stringKey("touchstone.operation.error");
    static final AttributeKey<Long> ERROR_STATUS = AttributeKey.longKey("touchstone.operation.error.status");

    private final Tracer tracer;
    private volatile Span drive = Span.getInvalid();
    private volatile Context context = Context.root();
    /** The rule being driven: what the inbox's own threads do is part of it. */
    private volatile Context rule;

    private DriveTracing(Tracer tracer) {
        this.tracer = tracer;
    }

    /** Describes one drive; another takes another. */
    public static DriveTracing of(Tracer tracer) {
        return new DriveTracing(tracer);
    }

    /** The trace id, or null before the drive and when nothing is recorded. */
    public String traceId() {
        return drive.getSpanContext().isValid() ? drive.getSpanContext().getTraceId() : null;
    }

    /** The drive begins; its client is not known before its adapter has said hello. */
    void open() {
        Span span = tracer.spanBuilder("touchstone drive").setNoParent().startSpan();
        drive = span;
        context = Context.root().with(span);
    }

    void client(Hello.ClientUnderTest client) {
        drive.updateName("touchstone drive " + text(client.name()));
        drive.setAttribute(CLIENT_NAME, text(client.name()));
        if (client.version() != null) {
            drive.setAttribute(CLIENT_VERSION, text(client.version()));
        }
    }

    void session(String id) {
        drive.setAttribute(SESSION_ID, id);
    }

    /** What came of the drive, once the session has judged it. */
    void result(Driver.Report report) {
        for (String outcome : List.of("passed", "failed", "cantTell", "untested", "inapplicable")) {
            drive.setAttribute("touchstone.drive." + outcome, report.results().path("counts").path(outcome).asLong());
        }
        List<String> failed = new ArrayList<>();
        for (JsonNode r : report.results().path("rules")) {
            if (r.path("outcome").asText().equals("failed")) {
                failed.add(r.path("rule").asText());
            }
        }
        drive.setAttribute(FAILED_RULES, failed);
        String nothing = report.nothingTested();
        if (report.mustFailed() || nothing != null) {
            drive.setStatus(StatusCode.ERROR, text(nothing != null ? nothing
                    : report.results().path("verdict").path("text").asText()));
        }
    }

    /** What ended the drive before it could come to anything. */
    void failed(Throwable e) {
        fail(drive, e);
    }

    /** Ends the drive, and with it the trace. */
    @Override
    public void close() {
        drive.end();
    }

    private Context parent() {
        if (Span.current().getSpanContext().isValid()) {
            return Context.current();
        }
        Context driving = rule;
        return driving != null ? driving : context;
    }

    /** Part of a drive that is no operation: setting up, starting a task, a pause. */
    Traced part(String name) {
        return new Traced(tracer.spanBuilder(name).setParent(parent()).startSpan());
    }

    /** The drive of one rule, until it is closed. */
    Traced rule(RuleDefinition r) {
        Span span = tracer.spanBuilder(r.name())
                .setParent(context)
                .setAttribute(RULE_NAME, r.name())
                .setAttribute(RULE_LABEL, r.label())
                .setAttribute(RULE_LEVEL, r.level())
                .setAttribute(RULE_REQUIREMENTS, r.requirements())
                .startSpan();
        rule = context.with(span);
        return new Traced(span) {
            @Override
            public void close() {
                rule = null;
                super.close();
            }
        };
    }

    /**
     * Asks the client for an operation.
     *
     * @param expected the errors that are what the operation is there for, and nothing the client got wrong
     */
    Reply call(AdapterConnection client, String op, ObjectNode args, Duration timeout, Predicate<Reply.Error> expected) {
        try (Traced t = part(op)) {
            t.span.setAttribute(OPERATION, op);
            try {
                Reply reply = client.call(op, args, timeout);
                if (!reply.ok()) {
                    Reply.Error e = reply.error();
                    t.span.setAttribute(ERROR_KIND, text(e.kind()));
                    if (e.status() != null) {
                        t.span.setAttribute(ERROR_STATUS, (long) e.status());
                    }
                    if (!expected.test(e)) {
                        t.span.setStatus(StatusCode.ERROR, text(e.describe()));
                    }
                }
                return reply;
            } catch (BrokenAdapterException e) {
                fail(t.span, e);
                throw e;
            }
        }
    }

    Reply call(AdapterConnection client, String op, ObjectNode args, Duration timeout) {
        return call(client, op, args, timeout, error -> false);
    }

    /** The header that names the drive to the client-session service, or none when nothing is recorded. */
    Map<String, String> propagation() {
        Map<String, String> headers = new LinkedHashMap<>();
        W3CTraceContextPropagator.getInstance().inject(parent(), headers, Map::put);
        return headers;
    }

    private static void fail(Span span, Throwable e) {
        span.setAttribute("error.type", e.getClass().getName());
        span.setStatus(StatusCode.ERROR, text(String.valueOf(e.getMessage())));
    }

    private static String text(String s) {
        return s == null ? "" : Redaction.redactBody(s);
    }

    /** A span that is the current one on this thread until it is closed. */
    static class Traced implements AutoCloseable {

        private final Span span;
        private final Scope scope;

        private Traced(Span span) {
            this.span = span;
            this.scope = span.makeCurrent();
        }

        /** How a rule's drive went. One that never started is no error: the client or the session lacks what it needs. */
        void result(DriveNote note) {
            span.setAttribute(DRIVE_STATUS, note.status().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '));
            if (note.step() > 0) {
                span.setAttribute(DRIVE_STEP, (long) note.step());
            }
            if (note.reason() != null) {
                span.setAttribute(DRIVE_REASON, text(note.reason()));
            }
            if (note.status() == DriveNote.Status.STOPPED) {
                span.setStatus(StatusCode.ERROR, text(note.reason()));
            }
        }

        @Override
        public void close() {
            scope.close();
            span.end();
        }
    }
}

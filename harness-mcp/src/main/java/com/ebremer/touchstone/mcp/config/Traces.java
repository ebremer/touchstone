package com.ebremer.touchstone.mcp.config;

import java.util.Map;
import java.util.Optional;

import com.ebremer.touchstone.core.engine.RunTracing;
import com.ebremer.touchstone.driver.DriveTracing;
import com.ebremer.touchstone.traces.TraceExport;
import io.opentelemetry.api.trace.Tracer;

/**
 * The OpenTelemetry traces of this server's runs and of the clients it drives (D-0167). They are sent when
 * the environment the operator starts the server in names an OTLP endpoint, as every OpenTelemetry program
 * has it. No tool can turn them on or say where they go, as none can name a target by its address
 * (DESIGN.md paragraph 7.1). Settings that cannot work are logged, and the server runs without.
 */
public final class Traces implements AutoCloseable {

    /** Sends nothing. */
    public static final Traces NONE = new Traces(null, null);

    private final Tracer tracer;
    private final TraceExport export;

    private Traces(Tracer tracer, TraceExport export) {
        this.tracer = tracer;
        this.export = export;
    }

    static Traces of(Map<String, String> environment) {
        Optional<TraceExport> export = TraceExport.inEnvironment(environment)
                ? TraceExport.ofService(null, "touchstone") : Optional.empty();
        return export.map(e -> new Traces(e.tracer(), e)).orElse(NONE);
    }

    /** Recorded by {@code tracer}, whoever that belongs to. */
    public static Traces of(Tracer tracer) {
        return new Traces(tracer, null);
    }

    /** What the next run is described to. Its target is sent no header for it: that is for the command line to ask. */
    public RunTracing run() {
        return tracer == null ? RunTracing.NONE : RunTracing.of(tracer, false);
    }

    /** What the next drive is described to; whoever opens the drive closes it. */
    public DriveTracing drive() {
        return tracer == null ? DriveTracing.NONE : DriveTracing.of(tracer);
    }

    /** Sends what is left. After the runs and the drives have ended. */
    @Override
    public void close() {
        if (export != null) {
            export.close();
        }
    }
}

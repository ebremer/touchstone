package com.ebremer.touchstone.cli;

import java.io.PrintWriter;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import com.ebremer.touchstone.core.engine.RunStop;

/**
 * Ends a run early when the process is told to exit, by Ctrl-C or SIGTERM, and holds the exit until the run
 * has deleted what it created on its target and written its reports (D-0150). The process then exits with the
 * signal's own code, 130 or 143, whatever the run returned.
 */
final class ExitGuard implements AutoCloseable {

    /** As long as the MCP server gives its runs. Whoever sent the signal may wait less: Docker kills after 10 s. */
    private static final Duration WAIT = Duration.ofSeconds(20);

    private final RunStop stop = new RunStop();
    private final CountDownLatch ended = new CountDownLatch(1);
    private final String runId;
    private final String targetId;
    private final PrintWriter err;
    private final Thread hook = new Thread(this::exiting, "touchstone-exit");

    ExitGuard(String runId, String targetId, PrintWriter err) {
        this.runId = runId;
        this.targetId = targetId;
        this.err = err;
        Runtime.getRuntime().addShutdownHook(hook);
    }

    /** What ends the run, for the engine. */
    RunStop stop() {
        return stop;
    }

    private void exiting() {
        err.println("stopping: run " + runId + " is ending early, to clean up its target and write its reports (up to "
                + WAIT.toSeconds() + " s)");
        stop.request("touchstone was told to exit");
        try {
            if (!ended.await(WAIT.toNanos(), TimeUnit.NANOSECONDS)) {
                err.println("run " + runId + " had not ended after " + WAIT.toSeconds() + " s: it may have left touchstone-run-"
                        + runId + " on target '" + targetId + "'");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** The run is over, and everything it had to write is written. */
    @Override
    public void close() {
        ended.countDown();
        try {
            Runtime.getRuntime().removeShutdownHook(hook);
        } catch (IllegalStateException e) {
            // The process is exiting: the hook is what called for the end of the run, and it returns now.
        }
    }
}

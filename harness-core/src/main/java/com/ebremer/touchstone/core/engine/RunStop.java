package com.ebremer.touchstone.core.engine;

/**
 * Ends a run before all its tests have, as when the process it runs in is told to exit (EXECUTION.md
 * section 4.1, D-0149). The run still returns: each test that had not ended is cantTell, and what the run
 * created is deleted from the target as always.
 */
public final class RunStop {

    private String reason;
    private Runnable action;

    /** Asks the run to end. Returns at once; only the first request counts. */
    public void request(String why) {
        Runnable now;
        synchronized (this) {
            if (reason != null) {
                return;
            }
            reason = why;
            now = action;
        }
        if (now != null) {
            now.run();
        }
    }

    /** Why the run was asked to end, or null when it was not. */
    public synchronized String reason() {
        return reason;
    }

    /** What a request does; done at once when there has been one. */
    void onRequest(Runnable stopTests) {
        synchronized (this) {
            action = stopTests;
            if (reason == null) {
                return;
            }
        }
        stopTests.run();
    }
}

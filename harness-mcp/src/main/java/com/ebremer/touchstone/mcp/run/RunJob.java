package com.ebremer.touchstone.mcp.run;

import com.ebremer.touchstone.core.results.RunResult;

/**
 * A run tracked by the {@link RunStore}: its live status and progress while executing,
 * and the {@link RunResult} once complete. Mutable fields are volatile — the job runs on
 * a virtual thread while tools read its state.
 */
public final class RunJob {

    private final String runId;
    private final String targetId;
    private final String selector;
    private final String startedAt;
    private final int total;

    private volatile RunStatus status = RunStatus.RUNNING;
    private volatile int completed;
    private volatile RunResult result;
    private volatile String problem;

    public RunJob(String runId, String targetId, String selector, String startedAt, int total) {
        this.runId = runId;
        this.targetId = targetId;
        this.selector = selector;
        this.startedAt = startedAt;
        this.total = total;
    }

    /** Wraps an already-finished run loaded from disk. */
    public static RunJob completed(RunResult result, String selector) {
        RunJob job = new RunJob(result.runId(), result.targetId(), selector, result.startedAt(), result.results().size());
        job.completed = result.results().size();
        job.result = result;
        job.status = RunStatus.COMPLETE;
        return job;
    }

    public String runId() {
        return runId;
    }

    public String targetId() {
        return targetId;
    }

    /** What the run selected: all, a module, a manifest or a test. */
    public String selector() {
        return selector;
    }

    public String startedAt() {
        return startedAt;
    }

    public int total() {
        return total;
    }

    public int completed() {
        return completed;
    }

    public RunStatus status() {
        return status;
    }

    public RunResult result() {
        return result;
    }

    /** Why a failed run has no result; of a complete one, that it was cancelled, or which reports are missing; else null. */
    public String problem() {
        return problem;
    }

    void progress(int completed) {
        this.completed = completed;
    }

    /** @param problem that it was cancelled, or what went wrong with its reports, or null */
    void complete(RunResult result, String problem) {
        this.result = result;
        this.completed = result.results().size();
        this.problem = problem;
        this.status = RunStatus.COMPLETE;
    }

    void fail(String problem) {
        this.problem = problem;
        this.status = RunStatus.FAILED;
    }
}

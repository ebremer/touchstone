package com.ebremer.touchstone.mcp.run;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import com.ebremer.touchstone.core.catalog.Requirement;
import com.ebremer.touchstone.core.definitions.TestDefinition;
import com.ebremer.touchstone.core.engine.Engine;
import com.ebremer.touchstone.core.engine.RunStop;
import com.ebremer.touchstone.core.engine.RunTracing;
import com.ebremer.touchstone.core.exec.Target;
import com.ebremer.touchstone.core.report.Reports;
import com.ebremer.touchstone.core.report.RunDirs;
import com.ebremer.touchstone.core.report.RunRecords;
import com.ebremer.touchstone.core.results.Outcome;
import com.ebremer.touchstone.core.results.Redaction;
import com.ebremer.touchstone.core.results.RunResult;
import com.ebremer.touchstone.core.results.TestResult;
import com.ebremer.touchstone.mcp.config.TouchstoneProperties;
import com.ebremer.touchstone.mcp.config.Traces;
import com.ebremer.touchstone.mcp.definitions.TestDefinitions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Tracks async runs (DESIGN.md paragraph 6: start_run returns a run_id immediately, the
 * job runs on a virtual-thread executor, progress streams out). Results are persisted under
 * {@code runs/<id>/} so they survive and can be diffed later, and the latest are held in memory.
 * Single instance, node-local — the design's stated deployment (paragraph 6).
 *
 * <p>An agent starts runs, so how many go at once is limited, and one can be cancelled (D-0151).
 *
 * <p>When the server stops, the runs that are going end early and delete what they created on
 * their targets (D-0149): {@link #stop} tells them, and {@link #close} waits for them.
 */
public final class RunStore implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(RunStore.class);

    /** Receives per-test progress so the tool layer can emit MCP progress notifications. */
    @FunctionalInterface
    public interface ProgressSink {
        void onProgress(int completed, int total);

        ProgressSink NONE = (completed, total) -> {
        };
    }

    /**
     * How long the runs get to clean up once the server is told to stop. Whoever stopped it may wait
     * less and kill it: 10 s for Docker, 90 s for systemd.
     */
    private static final Duration STOP_WAIT = Duration.ofSeconds(20);

    /** The runs that go at once, start_run's and run_one's together: each sends its target as much as it may. */
    private static final int MAX_RUNNING = 4;

    /**
     * The finished runs held in memory, with every exchange of theirs. An older one is read from its
     * directory when it is asked for; one that has none, having failed or been unable to write it, is forgotten.
     */
    private static final int MAX_HELD = 20;

    private static final String CANCELLED = "the run was cancelled";

    /** A run under way, of start_run or run_one: how to end it, and when it has ended. */
    private record Running(String runId, String targetId, RunStop stop, CountDownLatch ended) {
    }

    private final TouchstoneProperties props;
    private final List<Requirement> catalog;
    private final TestDefinitions definitions;
    private final ExecutorService executor;
    private final Traces traces;
    private final ConcurrentMap<String, RunJob> jobs = new ConcurrentHashMap<>();
    /** These four are guarded by this. */
    private final Set<Running> running = new HashSet<>();
    /** The finished runs in {@link #jobs}, the oldest first. */
    private final Deque<RunJob> held = new ArrayDeque<>();
    private long stoppedAt;
    private boolean stopping;

    public RunStore(TouchstoneProperties props, List<Requirement> catalog, TestDefinitions definitions,
                    ExecutorService executor) {
        this(props, catalog, definitions, executor, Traces.NONE);
    }

    /** Each run described as a trace to {@code traces} (D-0167). */
    public RunStore(TouchstoneProperties props, List<Requirement> catalog, TestDefinitions definitions,
                    ExecutorService executor, Traces traces) {
        this.traces = traces;
        this.props = props;
        this.catalog = catalog;
        this.definitions = definitions;
        this.executor = executor;
    }

    /** Submits an async run and returns its id immediately. */
    public String startAsync(Target target, String selector, List<TestDefinition> tests, ProgressSink sink) {
        String runId = UUID.randomUUID().toString().substring(0, 8);
        String startedAt = Instant.now().toString();
        RunJob job = new RunJob(runId, target.id(), selector, startedAt, tests.size());
        Running run = begin(runId, target);
        jobs.put(runId, job);

        executor.submit(() -> {
            RunTracing tracing = traces.run();
            try {
                RunResult result = Engine.run(target, definitions.definitions(), tests, runId, startedAt,
                        (id, outcome, completed, total) -> {
                    job.progress(completed);
                    try {
                        sink.onProgress(completed, total);
                    } catch (RuntimeException e) {
                        log.debug("progress notification failed (client may have detached): {}", e.toString());
                    }
                }, tracing, run.stop());
                String reports = writeReports(result);
                String cancelled = cancelled(result);
                job.complete(result, cancelled == null ? reports : reports == null ? cancelled : cancelled + "; " + reports);
            } catch (RuntimeException | Error e) {
                // An Error too: a job nobody marks as failed is running for ever.
                log.warn("run {} failed", runId, e);
                job.fail(why(e));
            } finally {
                traced(run, tracing);
                hold(job);
                end(run);
            }
        });
        return runId;
    }

    /** One test in a run of its own, on the caller's time, and stopped with the server like any run. */
    public TestResult runOne(Target target, TestDefinition test) {
        Running run = begin("run_one " + test.id(), target);
        RunTracing tracing = traces.run();
        try {
            return Engine.runOne(target, definitions.definitions(), test, tracing, run.stop());
        } finally {
            traced(run, tracing);
            end(run);
        }
    }

    private static void traced(Running run, RunTracing tracing) {
        if (tracing.traceId() != null) {
            log.info("run {} against {} is trace {}", run.runId(), run.targetId(), tracing.traceId());
        }
    }

    /**
     * Tells a run to end early, clean up its target and write its reports, and returns at once. A run that is
     * over stays as it is.
     */
    public void cancel(String runId) {
        Optional<Running> going;
        synchronized (this) {
            going = running.stream().filter(run -> run.runId().equals(runId)).findFirst();
        }
        going.ifPresent(run -> {
            log.info("ending run {} against {}: it was cancelled", runId, run.targetId());
            run.stop().request(CANCELLED);
        });
    }

    /** What to say of a run that was cancelled before all its tests had ended, or null when it was not. */
    private static String cancelled(RunResult result) {
        long unended = result.results().stream().filter(test -> test.outcome() == Outcome.CANT_TELL
                && test.reason() != null && test.reason().contains(CANCELLED)).count();
        return unended == 0 ? null : CANCELLED + ": " + unended + " of its " + result.results().size()
                + " tests had not ended, and are cantTell";
    }

    private synchronized void hold(RunJob finished) {
        held.addLast(finished);
        while (held.size() > MAX_HELD) {
            jobs.remove(held.removeFirst().runId());
        }
    }

    /** The run is over and has its results, so what became of its reports is only said beside them. */
    private String writeReports(RunResult result) {
        try {
            return Reports.writeAll(result, catalog, props.runs()).problem();
        } catch (RuntimeException | Error e) {
            log.warn("run {}: no reports", result.runId(), e);
            return "no report could be written: " + why(e);
        }
    }

    /** What went wrong, with its causes. A server's own words can be in it, so credentials are taken out as in a trace. */
    private static String why(Throwable e) {
        StringBuilder out = new StringBuilder(e.getMessage() == null ? e.toString() : e.getMessage());
        for (Throwable cause = e.getCause(); cause != null; cause = cause.getCause()) {
            if (out.indexOf(cause.toString()) < 0) {
                out.append(": ").append(cause);
            }
        }
        return Redaction.redactText(out.toString());
    }

    // ---- stopping ----

    private synchronized Running begin(String runId, Target target) {
        if (stopping) {
            throw new IllegalStateException("the server is stopping, so no run can start");
        }
        if (running.size() >= MAX_RUNNING) {
            throw new IllegalStateException(running.size() + " runs are going, and no more can start until one ends: "
                    + running.stream().map(run -> run.runId() + " against " + run.targetId()).sorted()
                            .collect(Collectors.joining(", ")) + ". Wait for one, or end one of start_run's with cancel_run");
        }
        // A run of a target that reaches the harness listens where the target's registration says, so two cannot.
        if (target.capabilities().contains("ReachableFixtures")) {
            running.stream().filter(run -> run.targetId().equals(target.id())).findFirst().ifPresent(run -> {
                throw new IllegalStateException("run " + run.runId() + " against " + target.id() + " is going, and this target takes"
                        + " one at a time: both would listen at its fixtures.baseUrl. Wait for it, or end one of start_run's with cancel_run");
            });
        }
        Running run = new Running(runId, target.id(), new RunStop(), new CountDownLatch(1));
        running.add(run);
        return run;
    }

    private synchronized void end(Running run) {
        running.remove(run);
        run.ended().countDown();
    }

    /** Tells every run to end and clean up, and lets no other start. Returns at once. */
    public void stop() {
        List<Running> going;
        synchronized (this) {
            if (stopping) {
                return;
            }
            stopping = true;
            stoppedAt = System.nanoTime();
            going = List.copyOf(running);
        }
        for (Running run : going) {
            log.info("the server is stopping: ending run {} against {}", run.runId(), run.targetId());
            run.stop().request("the server was stopped");
        }
    }

    /** Waits until the runs have cleaned up and written their reports, up to {@link #STOP_WAIT} after {@link #stop}. */
    @Override
    public void close() {
        stop();
        List<Running> going;
        long deadline;
        synchronized (this) {
            going = List.copyOf(running);
            deadline = stoppedAt + STOP_WAIT.toNanos();
        }
        try {
            for (Running run : going) {
                if (!run.ended().await(deadline - System.nanoTime(), TimeUnit.NANOSECONDS)) {
                    log.warn("run {} had not ended {} s after it was told to: it may have left touchstone-run-* on target {}",
                            run.runId(), STOP_WAIT.toSeconds(), run.targetId());
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** A tracked job, or one reconstructed from a persisted run record. */
    public Optional<RunJob> get(String runId) {
        RunJob job = jobs.get(runId);
        if (job != null) {
            return Optional.of(job);
        }
        return loadPersisted(runId).map(result -> RunJob.completed(result, selectorOf(result)));
    }

    /**
     * The directory holding a run's report bundle, whatever it is named — bundles are
     * {@code <stamp>-<runId>} now, so the id alone no longer resolves to a path. RunStore owns
     * the runs directory, so resolution lives here rather than being handed out to the tools.
     */
    public Optional<Path> reportDir(String runId) {
        return RunDirs.locate(props.runs(), runId);
    }

    private Optional<RunResult> loadPersisted(String runId) {
        // Bundles are named <stamp>-<runId> now, so the id alone no longer resolves to a path.
        var located = RunDirs.locate(props.runs(), runId);
        if (located.isEmpty()) {
            return Optional.empty();
        }
        var runDir = located.get();
        if (!Files.isRegularFile(runDir.resolve("run.json"))) {
            return Optional.empty();
        }
        try {
            return Optional.of(RunRecords.load(runDir));
        } catch (RuntimeException e) {
            log.warn("cannot load persisted run {}", runId, e);
            return Optional.empty();
        }
    }

    /** For a run loaded from disk: the manifest its tests share, else the module, else all. */
    private static String selectorOf(RunResult result) {
        List<String> manifests = result.results().stream()
                .map(r -> r.testId().contains("#") ? r.testId().substring(0, r.testId().indexOf('#')) : r.testId())
                .distinct().toList();
        if (manifests.size() == 1) {
            return manifests.getFirst();
        }
        List<String> modules = manifests.stream().map(m -> m.split("/", 2)[0]).distinct().toList();
        return modules.size() == 1 ? modules.getFirst() : "all";
    }
}

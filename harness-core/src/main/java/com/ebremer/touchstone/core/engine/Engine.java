package com.ebremer.touchstone.core.engine;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;

import com.ebremer.touchstone.core.definitions.Definitions;
import com.ebremer.touchstone.core.definitions.TestDefinition;
import com.ebremer.touchstone.core.exec.ProvisioningException;
import com.ebremer.touchstone.core.exec.Target;
import com.ebremer.touchstone.core.results.Outcome;
import com.ebremer.touchstone.core.results.RunResult;
import com.ebremer.touchstone.core.results.TestResult;

/**
 * The engine for the YAML-LD definitions (definitions/EXECUTION.md, format 0.29.0): every front
 * end (CLI, MCP, CI, the self-test loop) runs tests through here, so adding a front end never
 * touches execution (DESIGN.md section 3).
 *
 * <p>A run provisions its root on the target, runs the selected tests in parallel on virtual
 * threads, each in its own container, and deletes what it created. Results come back in the
 * order the tests were given, which for a selection is traversal order.
 */
public final class Engine {

    /** Notified as each test finishes, so a front end can stream progress. */
    @FunctionalInterface
    public interface ProgressListener {
        void onTestComplete(String testId, Outcome outcome, int completed, int total);

        ProgressListener NONE = (id, outcome, completed, total) -> {
        };
    }

    static final int DEFAULT_PARALLELISM = 16;

    private Engine() {
    }

    public static RunResult run(Target target, Definitions definitions, List<TestDefinition> tests,
                                ProgressListener listener) {
        return run(target, definitions, tests, listener, RunTracing.NONE);
    }

    /** The same run, described as a trace to {@code tracing} as it goes (D-0136). */
    public static RunResult run(Target target, Definitions definitions, List<TestDefinition> tests,
                                ProgressListener listener, RunTracing tracing) {
        return run(target, definitions, tests, UUID.randomUUID().toString().substring(0, 8),
                Instant.now().toString(), listener, tracing);
    }

    /**
     * @param runId the run's identifier, which {@code ${run.id}} puts into the URLs of the
     *              documents the fixture host mints for the run: RFC 3986 unreserved characters only
     * @throws ProvisioningException when the run cannot start, typically because the run root
     *                               cannot be created: there is then no verdict at all
     */
    public static RunResult run(Target target, Definitions definitions, List<TestDefinition> tests, String runId,
                                String startedAt, ProgressListener listener) {
        return run(target, definitions, tests, runId, startedAt, listener, RunTracing.NONE);
    }

    /** As the run above, described as a trace to {@code tracing} as it goes (D-0136). */
    public static RunResult run(Target target, Definitions definitions, List<TestDefinition> tests, String runId,
                                String startedAt, ProgressListener listener, RunTracing tracing) {
        return run(target, definitions, tests, runId, startedAt, listener, tracing, new RunStop());
    }

    /** As the run above, ended early when {@code stop} asks for it (D-0149). */
    public static RunResult run(Target target, Definitions definitions, List<TestDefinition> tests, String runId,
                                String startedAt, ProgressListener listener, RunTracing tracing, RunStop stop) {
        try (RunTracing.Traced span = tracing.run(target, runId, tests.size())) {
            try {
                RunResult result = execute(target, definitions, tests, runId, startedAt, listener, tracing, stop);
                span.result(result);
                return result;
            } catch (RuntimeException e) {
                span.failed(e);
                throw e;
            }
        }
    }

    private static RunResult execute(Target target, Definitions definitions, List<TestDefinition> tests, String runId,
                                     String startedAt, ProgressListener listener, RunTracing tracing,
                                     RunStop stop) {
        ProgressListener progress = listener == null ? ProgressListener.NONE : listener;
        AtomicInteger completed = new AtomicInteger();
        int total = tests.size();
        List<TestResult> results = new ArrayList<>();
        URI baseUrl;
        // Tests are independent and MAY run in parallel (EXECUTION.md section 4.2), but a hundred
        // simultaneous connections is a load test, not a conformance run: a server's accept
        // queue overflows and the run reports refused connections as cantTell.
        Semaphore slots = new Semaphore(parallelism(target));
        Set<TestExecution> running = ConcurrentHashMap.newKeySet();
        try (RunSession session = RunSession.open(target, definitions, runId, tracing);
             ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            // a target registered by its storage has a base URL only once the run is open
            baseUrl = session.target().baseUrl();
            stop.onRequest(() -> running.forEach(t -> t.stop(stop.reason())));
            List<Future<TestResult>> futures = new ArrayList<>();
            for (TestDefinition test : tests) {
                futures.add(pool.submit(RunTracing.within(() -> {
                    slots.acquire();
                    TestResult result;
                    TestExecution execution = new TestExecution(session, test);
                    running.add(execution);
                    try {
                        if (stop.reason() != null) {
                            // The request may have come before this one could be told.
                            execution.stop(stop.reason());
                        }
                        result = execution.execute();
                    } finally {
                        running.remove(execution);
                        slots.release();
                    }
                    if (stop.reason() == null) {
                        progress.onTestComplete(test.id(), result.outcome(), completed.incrementAndGet(), total);
                    }
                    return result;
                })));
            }
            try {
                for (Future<TestResult> f : futures) {
                    results.add(f.get());
                }
            } catch (InterruptedException e) {
                // Without this, closing the pool waits for every test that is left.
                stop.request("interrupted");
                throw e;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ProvisioningException("run interrupted", e);
        } catch (ExecutionException e) {
            throw new ProvisioningException("test execution failed", e.getCause());
        }
        return new RunResult(target.id(), baseUrl.toString(), runId, startedAt, List.copyOf(results));
    }

    /** How many tests run at once: the target's {@code parallelism} property, 16 by default. */
    static int parallelism(Target target) {
        String value = target.properties().get("parallelism");
        try {
            return value == null ? DEFAULT_PARALLELISM : Math.max(1, Integer.parseInt(value.trim()));
        } catch (NumberFormatException e) {
            return DEFAULT_PARALLELISM;
        }
    }

    /** One test, synchronously, in a run of its own (the fix-verify loop; MCP {@code run_one}). */
    public static TestResult runOne(Target target, Definitions definitions, TestDefinition test) {
        return runOne(target, definitions, test, new RunStop());
    }

    /** The same, ended early when {@code stop} asks for it (D-0149). */
    public static TestResult runOne(Target target, Definitions definitions, TestDefinition test, RunStop stop) {
        return runOne(target, definitions, test, RunTracing.NONE, stop);
    }

    /** The same, described as a trace to {@code tracing} (D-0167). */
    public static TestResult runOne(Target target, Definitions definitions, TestDefinition test, RunTracing tracing,
                                    RunStop stop) {
        return run(target, definitions, List.of(test), UUID.randomUUID().toString().substring(0, 8),
                Instant.now().toString(), ProgressListener.NONE, tracing, stop).results().getFirst();
    }
}

package com.ebremer.touchstone.mcp.run;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.ebremer.touchstone.core.definitions.TestDefinition;
import com.ebremer.touchstone.core.exec.Target;
import com.ebremer.touchstone.core.results.Outcome;
import com.ebremer.touchstone.core.results.TestResult;
import com.ebremer.touchstone.fixtures.lws.RefLwsServer;
import com.ebremer.touchstone.mcp.config.Catalog;
import com.ebremer.touchstone.mcp.config.Targets;
import com.ebremer.touchstone.mcp.config.TouchstoneProperties;
import com.ebremer.touchstone.mcp.config.Traces;
import com.ebremer.touchstone.mcp.definitions.TestDefinitions;
import com.ebremer.touchstone.mcp.dto.Dtos.RunStatusDto;
import com.ebremer.touchstone.mcp.dto.Dtos.TraceDto;
import com.ebremer.touchstone.mcp.tool.RunTools;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** What becomes of a run that cannot finish as it should: the agent is told why, and the target is left clean. */
@Timeout(90)
class RunStoreTest {

    @TempDir
    Path work;

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private RefLwsServer server;
    private TestDefinitions definitions;
    private Targets targets;

    @BeforeEach
    void start() throws IOException {
        server = RefLwsServer.start(0);
        int nobody;
        try (ServerSocket socket = new ServerSocket(0)) {
            nobody = socket.getLocalPort();
        }
        Files.writeString(work.resolve("targets.yaml"), """
                targets:
                  ref:
                    baseUrl: %s
                    adapter: env
                  gone:
                    baseUrl: http://localhost:%d/
                    adapter: env
                """.formatted(server.baseUri(), nobody));
        TouchstoneProperties props = props(work.resolve("runs"));
        definitions = new TestDefinitions(props, new Catalog(props));
        targets = new Targets(props);
    }

    @AfterEach
    void stop() {
        server.close();
        executor.shutdownNow();
    }

    @Test
    void aRunThatFailedSaysWhyAndIsNotSaidToBeRunning() throws Exception {
        RunStore store = store(work.resolve("runs"));
        RunTools tools = new RunTools(targets, definitions, store);
        String runId = tools.startRun(null, null, "gone", "getContainer").runId();

        RunStatusDto run = ended(tools, runId);

        assertThat(run.status()).isEqualTo("FAILED");
        assertThat(run.problem()).contains("cannot create the run root").contains("ConnectException");
        assertThat(run.conformant()).isFalse();
        for (var read : List.<org.assertj.core.api.ThrowableAssert.ThrowingCallable>of(
                () -> tools.getFailures(runId, null, null), () -> tools.getTrace(runId, "getContainer"),
                () -> tools.diffRuns(runId, runId), () -> tools.getReport(runId, null))) {
            assertThatThrownBy(read).hasMessageContaining("cannot create the run root").hasMessageNotContaining("still running");
        }
    }

    /** An Error, not an exception, and one with a token in it: the job still ends, and the token is not told. */
    @Test
    void anErrorEndsTheRunToo() throws Exception {
        RunStore store = store(work.resolve("runs"));
        String runId = store.startAsync(target("ref"), "getContainer", definitions.select("getContainer"), (done, total) -> {
            throw new AssertionError("https://x.example/?access_token=s3cret");
        });
        RunJob job = store.get(runId).orElseThrow();
        while (job.status() == RunStatus.RUNNING) {
            Thread.sleep(20);
        }
        assertThat(job.status()).isEqualTo(RunStatus.FAILED);
        assertThat(job.problem()).contains("test execution failed").contains("AssertionError").doesNotContain("s3cret");
        assertThat(server.residue()).isEmpty();
    }

    /** Each run of start_run and run_one is a trace of its own, as one of the command line is (D-0167). */
    @Test
    void aRunIsATraceWhenTheOperatorHasThemSent() throws Exception {
        InMemorySpanExporter exporter = InMemorySpanExporter.create();
        try (SdkTracerProvider provider = SdkTracerProvider.builder()
                .addSpanProcessor(SimpleSpanProcessor.create(exporter)).build()) {
            RunStore store = new RunStore(props(work.resolve("runs")), List.of(), definitions, executor,
                    Traces.of(provider.get("test")));
            RunTools tools = new RunTools(targets, definitions, store);
            String runId = tools.startRun(null, null, "ref", "getContainer").runId();
            assertThat(ended(tools, runId).status()).isEqualTo("COMPLETE");
            store.runOne(target("ref"), definitions.select("getContainer").getFirst());

            List<SpanData> runs = exporter.getFinishedSpanItems().stream()
                    .filter(s -> s.getName().equals("touchstone run ref")).toList();
            assertThat(runs).hasSize(2);
            assertThat(runs.getFirst().getAttributes().get(AttributeKey.stringKey("touchstone.run.id"))).isEqualTo(runId);
            assertThat(runs).extracting(SpanData::getTraceId).doesNotHaveDuplicates();
            assertThat(exporter.getFinishedSpanItems()).hasSizeGreaterThan(6);
        }
    }

    @Test
    void aRunWhoseReportsCannotBeWrittenKeepsItsResults() throws Exception {
        Path notADirectory = Files.writeString(work.resolve("taken"), "");
        RunTools tools = new RunTools(targets, definitions, store(notADirectory));
        String runId = tools.startRun(null, null, "ref", "getContainer").runId();

        RunStatusDto run = ended(tools, runId);

        assertThat(run.status()).isEqualTo("COMPLETE");
        assertThat(run.passed()).isEqualTo(1);
        assertThat(run.conformant()).isTrue();
        assertThat(run.problem()).contains("no report could be written");
        assertThat(tools.getFailures(runId, null, null).totalFailures()).isZero();
        assertThatThrownBy(() -> tools.getReport(runId, null)).hasMessageContaining("no report could be written");
    }

    @Test
    void aStoppedStoreEndsItsRunsCleansUpAndStartsNoOther() throws Exception {
        RunStore store = store(work.resolve("runs"));
        CountDownLatch some = new CountDownLatch(1);
        List<TestDefinition> all = definitions.select("core");
        String runId = store.startAsync(slow(), "core", all, (done, total) -> some.countDown());
        assertThat(some.await(60, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<TestResult> one = CompletableFuture.supplyAsync(
                () -> store.runOne(target("ref"), definitions.find("getContainer").orElseThrow()), executor);

        store.close();

        // Nothing is waited for from here on: close() did.
        RunJob job = store.get(runId).orElseThrow();
        assertThat(job.status()).isEqualTo(RunStatus.COMPLETE);
        assertThat(job.problem()).isNull();
        assertThat(job.result().results()).hasSize(all.size());
        assertThat(job.result().count(Outcome.PASSED)).isPositive();
        assertThat(job.result().results()).filteredOn(t -> t.outcome() == Outcome.CANT_TELL).isNotEmpty()
                .allSatisfy(t -> assertThat(t.reason()).contains("the server was stopped"));
        assertThat(store.reportDir(runId).orElseThrow().resolve("report.md")).exists();
        one.handle((result, refused) -> null).get(30, TimeUnit.SECONDS);
        assertThat(server.residue()).isEmpty();
        assertThatThrownBy(() -> store.startAsync(target("ref"), "core", all, RunStore.ProgressSink.NONE))
                .hasMessageContaining("the server is stopping");
        assertThatThrownBy(() -> store.runOne(target("ref"), all.getFirst())).hasMessageContaining("the server is stopping");
    }

    @Test
    void aCancelledRunCleansUpAndHasReportsThatSaySo() throws Exception {
        RunStore store = store(work.resolve("runs"));
        RunTools tools = new RunTools(targets, definitions, store);
        CountDownLatch some = new CountDownLatch(1);
        List<TestDefinition> all = definitions.select("core");
        String runId = store.startAsync(slow(), "core", all, (done, total) -> some.countDown());
        assertThat(some.await(60, TimeUnit.SECONDS)).isTrue();

        assertThat(tools.cancelRun(runId).runId()).isEqualTo(runId);
        RunStatusDto run = ended(tools, runId);

        assertThat(run.status()).isEqualTo("COMPLETE");
        assertThat(run.passed()).isPositive();
        assertThat(run.cantTell()).isPositive();
        assertThat(run.conformant()).isFalse();
        assertThat(run.problem()).isEqualTo("the run was cancelled: " + run.cantTell() + " of its " + all.size()
                + " tests had not ended, and are cantTell");
        assertThat(server.residue()).isEmpty();
        assertThat(tools.getReport(runId, null).content()).contains("the run was cancelled");
        // A run that is over stays as it is, and one nobody started cannot be cancelled.
        assertThat(tools.cancelRun(runId)).isEqualTo(run);
        assertThatThrownBy(() -> tools.cancelRun("no-such-run")).hasMessageContaining("unknown run id");
    }

    @Test
    void aFifthRunIsRefusedUntilOneOfTheFourHasEnded() throws Exception {
        RunStore store = store(work.resolve("runs"));
        RunTools tools = new RunTools(targets, definitions, store);
        List<TestDefinition> one = definitions.select("getContainer");
        List<CountDownLatch> holds = new ArrayList<>();
        List<String> going = new ArrayList<>();
        try {
            for (int i = 0; i < 4; i++) {
                CountDownLatch hold = new CountDownLatch(1);
                holds.add(hold);
                going.add(store.startAsync(target("ref"), "getContainer", one, (done, total) -> await(hold)));
            }

            for (var start : List.<org.assertj.core.api.ThrowableAssert.ThrowingCallable>of(
                    () -> tools.startRun(null, null, "ref", "getContainer"), () -> tools.runOne("ref", "getContainer"))) {
                assertThatThrownBy(start).hasMessageContaining("4 runs are going").hasMessageContaining("cancel_run")
                        .hasMessageContaining(going.getFirst() + " against ref");
            }

            holds.getFirst().countDown();
            assertThat(ended(tools, going.getFirst()).status()).isEqualTo("COMPLETE");
            assertThat(eventually(() -> tools.runOne("ref", "getContainer")).outcome()).isEqualTo("passed");
        } finally {
            holds.forEach(CountDownLatch::countDown);
        }
        for (String runId : going) {
            assertThat(ended(tools, runId).conformant()).isTrue();
        }
    }

    /** Both would listen where the target's registration says the target finds them. */
    @Test
    void aTargetThatReachesTheHarnessHasOneRunAtATime() throws Exception {
        RunStore store = store(work.resolve("runs"));
        List<TestDefinition> one = definitions.select("getContainer");
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        Target reaching = new Target("reaching", URI.create(server.baseUri().toString()), "env",
                java.util.Map.of("fixtures.baseUrl", "http://localhost:" + port + "/"), java.util.Set.of("ReachableFixtures"));
        CountDownLatch hold = new CountDownLatch(1);
        try {
            String going = store.startAsync(reaching, "getContainer", one, (done, total) -> await(hold));
            assertThatThrownBy(() -> store.startAsync(reaching, "getContainer", one, (done, total) -> { }))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("run " + going + " against reaching is going")
                    .hasMessageContaining("cancel_run");
            // Another target is no matter.
            assertThat(store.startAsync(target("ref"), "getContainer", one, (done, total) -> { })).isNotBlank();
        } finally {
            hold.countDown();
        }
        assertThat(eventually(() -> store.startAsync(reaching, "getContainer", one, (done, total) -> { }))).isNotBlank();
    }

    /** The twenty latest stay in memory. An older one is read from its directory, or forgotten when it has none. */
    @Test
    void onlyTheLatestFinishedRunsAreHeldInMemory() throws Exception {
        RunStore store = store(work.resolve("runs"));
        RunTools tools = new RunTools(targets, definitions, store);
        String failed = failedRun(tools);
        String complete = tools.startRun(null, null, "ref", "getContainer").runId();
        RunStatusDto before = ended(tools, complete);
        RunJob held = store.get(complete).orElseThrow();
        List<String> later = new ArrayList<>();
        for (int i = 0; i < 18; i++) {
            later.add(failedRun(tools));
        }
        assertThat(tools.getRun(failed).status()).isEqualTo("FAILED");
        assertThat(store.get(complete)).containsSame(held);

        failedRun(tools);
        eventually(() -> {
            assertThatThrownBy(() -> tools.getRun(failed)).hasMessageContaining("unknown run id");
            return true;
        });
        failedRun(tools);
        RunJob read = eventually(() -> {
            RunJob job = store.get(complete).orElseThrow();
            assertThat(job).isNotSameAs(held);
            return job;
        });

        assertThat(read.status()).isEqualTo(RunStatus.COMPLETE);
        assertThat(tools.getRun(complete).passed()).isEqualTo(before.passed()).isEqualTo(1);
        assertThat(tools.getTrace(complete, "getContainer").steps()).isNotEmpty();
        assertThat(later).allSatisfy(runId -> assertThat(tools.getRun(runId).status()).isEqualTo("FAILED"));
    }

    @Test
    void anInapplicableTestSaysWhy() throws Exception {
        RunTools tools = new RunTools(targets, definitions, store(work.resolve("runs")));
        TraceDto one = tools.runOne("ref", "authz-server-metadata-well-known");
        assertThat(one.outcome()).isEqualTo("inapplicable");
        assertThat(one.reason()).contains("Authentication");
        assertThat(one.steps()).isEmpty();

        String runId = tools.startRun(null, null, "ref", "authz-server-metadata-well-known").runId();
        ended(tools, runId);
        assertThat(tools.getTrace(runId, "authz-server-metadata-well-known").reason()).isEqualTo(one.reason());
        assertThat(tools.runOne("ref", "getContainer").reason()).isNull();
    }

    /** What quotes the server says that it does, and a page past the last is empty, however large its number. */
    @Test
    void failuresAndReportsSayThatTheyQuoteTheServer() throws Exception {
        RunTools tools = new RunTools(targets, definitions, store(work.resolve("runs")));
        String runId = tools.startRun(null, null, "ref", "getContainer").runId();
        ended(tools, runId);

        assertThat(tools.getFailures(runId, null, null).untrustedNote()).contains("untrusted input");
        assertThat(tools.getReport(runId, "json").untrustedNote()).contains("untrusted input");
        assertThat(tools.getFailures(runId, Integer.MAX_VALUE, Integer.MAX_VALUE).failures()).isEmpty();
        assertThat(tools.getFailures(runId, 3, Integer.MAX_VALUE).failures()).isEmpty();
    }

    private static String failedRun(RunTools tools) throws Exception {
        String runId = eventually(() -> tools.startRun(null, null, "gone", "getContainer").runId());
        assertThat(ended(tools, runId).status()).isEqualTo("FAILED");
        return runId;
    }

    private static void await(CountDownLatch hold) {
        try {
            hold.await(60, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** What {@code attempt} gives once it stops failing: a run says that it is over just before its place is free. */
    private static <T> T eventually(Callable<T> attempt) throws Exception {
        for (int i = 0; ; i++) {
            try {
                return attempt.call();
            } catch (IllegalStateException | AssertionError e) {
                if (i == 250) {
                    throw e;
                }
                Thread.sleep(20);
            }
        }
    }

    /** One test at a time, so that a run of the core module is far from over when its first test is. */
    private Target slow() {
        return new Target("ref", URI.create(server.baseUri().toString()), "env", java.util.Map.of("parallelism", "1"),
                java.util.Set.of());
    }

    private Target target(String id) {
        return targets.find(id).orElseThrow();
    }

    private TouchstoneProperties props(Path runs) {
        return new TouchstoneProperties(Path.of("..", "catalog"), Path.of("..", "definitions"), work.resolve("targets.yaml"), runs);
    }

    private RunStore store(Path runs) {
        return new RunStore(props(runs), List.of(), definitions, executor);
    }

    private static RunStatusDto ended(RunTools tools, String runId) throws InterruptedException {
        RunStatusDto run = tools.getRun(runId);
        while (run.status().equals("RUNNING")) {
            Thread.sleep(20);
            run = tools.getRun(runId);
        }
        return run;
    }
}

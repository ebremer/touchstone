package com.ebremer.touchstone.mcp.run;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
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
import com.ebremer.touchstone.mcp.definitions.TestDefinitions;
import com.ebremer.touchstone.mcp.dto.Dtos.RunStatusDto;
import com.ebremer.touchstone.mcp.tool.RunTools;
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

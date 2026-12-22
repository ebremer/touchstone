package com.ebremer.touchstone.core.engine;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import com.ebremer.touchstone.core.catalog.CatalogRepository;
import com.ebremer.touchstone.core.catalog.Requirement;
import com.ebremer.touchstone.core.definitions.DefinitionLoader;
import com.ebremer.touchstone.core.definitions.Definitions;
import com.ebremer.touchstone.core.definitions.StepDefinition;
import com.ebremer.touchstone.core.definitions.TestDefinition;
import com.ebremer.touchstone.core.exec.ProvisioningException;
import com.ebremer.touchstone.core.exec.Target;
import com.ebremer.touchstone.core.results.Outcome;
import com.ebremer.touchstone.core.results.RunResult;
import com.ebremer.touchstone.core.results.TestResult;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A run that is asked to end does so soon, and leaves nothing on the target (EXECUTION.md section 4.1,
 * D-0149). The stub gives the run root {@code /c1/} and each test's container the next number.
 */
@Timeout(60)
class RunStopTest {

    private static final String QUICK = """
            {"request": {"method": "GET", "url": "/quick"}, "response": {"statusCode": 404}}""";
    /** Asks again for up to ten minutes. */
    private static final String PATIENT = """
            {"poll": 600, "request": {"method": "GET", "url": "/patient"}, "response": {"statusCode": 404}}""";
    private static final String GRANT = """
            {"request": {"method": "POST", "url": "/grants"},
             "response": {"statusCode": 201, "location": {"capture": "grant", "cleanup": true}}}""";

    private static Definitions definitions;

    private final RunStop stop = new RunStop();
    private final List<String> asked = new CopyOnWriteArrayList<>();

    @BeforeAll
    static void load() {
        Set<String> catalog = CatalogRepository.load(Path.of("..", "catalog")).stream()
                .map(Requirement::iri).collect(Collectors.toSet());
        definitions = DefinitionLoader.load(Path.of("..", "definitions"), catalog);
    }

    @Test
    void whatHasNotEndedCannotTellAndEverythingIsDeleted() throws Exception {
        long start = System.nanoTime();
        AtomicInteger patient = new AtomicInteger();
        // The first test to run gets its answer; the second is polling when the stop comes; the third has not begun.
        RunResult run = run(e -> {
            if (!e.getRequestURI().getPath().equals("/patient") || patient.incrementAndGet() == 1) {
                return false;
            }
            stop.request("a test says so");
            StubTarget.answer(e, 200, Map.of(), null);
            return true;
        }, PATIENT, PATIENT, PATIENT);

        assertThat(run.results()).extracting(TestResult::outcome)
                .containsExactlyInAnyOrder(Outcome.PASSED, Outcome.CANT_TELL, Outcome.CANT_TELL);
        assertThat(run.results()).filteredOn(t -> t.outcome() == Outcome.CANT_TELL).extracting(TestResult::reason)
                .containsOnly("the run was stopped before this test had ended: a test says so");
        assertThat(run.conformant()).as("a run that was stopped is no proof of conformance").isFalse();
        assertThat(asked).filteredOn("GET /patient"::equals).hasSize(2);
        assertThat(deleted()).containsExactly("DELETE /c2/", "DELETE /c3/", "DELETE /c1/");
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(20));
    }

    /** A grant is not in the run's container, so if its URL is lost it stays on the target for good. */
    @Test
    void aCreateUnderWayIsLeftToEndAndWhatItCreatedIsDeleted() throws Exception {
        RunResult run = run(e -> {
            if (!e.getRequestURI().getPath().equals("/grants")) {
                return false;
            }
            stop.request("a test says so");
            sleep(700);
            StubTarget.answer(e, 201, Map.of("Location", "/grants/7"), null);
            return true;
        }, GRANT);

        assertThat(run.results().getFirst().outcome()).isEqualTo(Outcome.CANT_TELL);
        assertThat(deleted()).containsExactly("DELETE /grants/7", "DELETE /c2/", "DELETE /c1/");
    }

    @Test
    void aTestThatIsCleaningUpKeepsItsVerdictAndFinishes() throws Exception {
        RunResult run = run(e -> {
            if (e.getRequestMethod().equals("DELETE") && e.getRequestURI().getPath().equals("/grants/7")) {
                stop.request("a test says so");
                sleep(300);
            }
            if (!e.getRequestURI().getPath().equals("/grants")) {
                return false;
            }
            StubTarget.answer(e, 201, Map.of("Location", "/grants/7"), null);
            return true;
        }, GRANT);

        assertThat(run.results().getFirst().outcome()).isEqualTo(Outcome.PASSED);
        assertThat(deleted()).containsExactly("DELETE /grants/7", "DELETE /c2/", "DELETE /c1/");
    }

    @Test
    void aRunStoppedBeforeItsTestsRunsNone() throws Exception {
        stop.request("a test says so");
        RunResult run = run(e -> false, QUICK, QUICK);

        assertThat(run.results()).extracting(TestResult::outcome).containsExactly(Outcome.CANT_TELL, Outcome.CANT_TELL);
        assertThat(asked).filteredOn(r -> !r.startsWith("HEAD")).containsExactly("POST /", "DELETE /c1/");
    }

    /** A request that is not answered is given up long before its timeout, 30 s. */
    @Test
    void aRequestThatIsNotAnsweredDoesNotHoldTheRun() throws Exception {
        CountDownLatch never = new CountDownLatch(1);
        long start = System.nanoTime();
        try {
            RunResult run = run(e -> {
                if (!e.getRequestURI().getPath().equals("/quick")) {
                    return false;
                }
                stop.request("a test says so");
                await(never);
                return false;
            }, QUICK);
            assertThat(run.results().getFirst().outcome()).isEqualTo(Outcome.CANT_TELL);
        } finally {
            never.countDown();
        }
        assertThat(deleted()).containsExactly("DELETE /c2/", "DELETE /c1/");
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(20));
    }

    /** Interrupting the thread that runs it ends a run too; that caller gets no result. */
    @Test
    void anInterruptedRunCleansUpWithoutRunningTheRest() throws Exception {
        CountDownLatch polling = new CountDownLatch(1);
        CompletableFuture<Throwable> ended = new CompletableFuture<>();
        Thread runner = Thread.ofVirtual().start(() -> {
            try {
                run(e -> {
                    if (!e.getRequestURI().getPath().equals("/patient")) {
                        return false;
                    }
                    polling.countDown();
                    StubTarget.answer(e, 200, Map.of(), null);
                    return true;
                }, PATIENT, PATIENT);
                ended.complete(null);
            } catch (Throwable e) {
                ended.complete(e);
            }
        });
        assertThat(polling.await(30, TimeUnit.SECONDS)).isTrue();
        runner.interrupt();

        assertThat(ended.get(20, TimeUnit.SECONDS)).isInstanceOf(ProvisioningException.class).hasMessageContaining("interrupted");
        assertThat(asked).as("the other test never began").containsOnlyOnce("POST /c1/");
        assertThat(deleted()).containsExactly("DELETE /c2/", "DELETE /c1/");
    }

    @Test
    void onlyTheFirstRequestCounts() {
        List<String> done = new ArrayList<>();
        stop.request("first");
        stop.onRequest(() -> done.add(stop.reason()));
        stop.request("second");
        assertThat(done).containsExactly("first");
        assertThatThrownBy(() -> new Http(Duration.ofSeconds(1), 1, RunTracing.NONE).send(interrupted()))
                .isInstanceOf(InterruptedException.class);
    }

    private static Http.Req interrupted() {
        Thread.currentThread().interrupt();
        return new Http.Req("GET", java.net.URI.create("http://127.0.0.1:9/"), List.of(), null, null);
    }

    private List<String> deleted() {
        return asked.stream().filter(r -> r.startsWith("DELETE")).toList();
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(60, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** One test at a time, so which has ended when the stop comes is known. */
    private RunResult run(StubTarget.Handler handler, String... steps) throws IOException {
        try (StubTarget server = StubTarget.start(e -> {
            asked.add(e.getRequestMethod() + " " + e.getRequestURI().getPath());
            if (handler.handle(e)) {
                return true;
            }
            if (e.getRequestMethod().equals("HEAD")) {
                StubTarget.answer(e, 200, Map.of(), null);
                return true;
            }
            return false;
        })) {
            Target target = new Target("stub", server.base(), "env", Map.of("parallelism", "1"), Set.of());
            List<TestDefinition> tests = new ArrayList<>();
            for (String step : steps) {
                JsonNode s = Templates.JSON.readTree(step);
                String id = "engine/stop#t" + tests.size();
                int poll = s.path("poll").asInt(0);
                tests.add(new TestDefinition(id, "engine/stop", "t" + tests.size(), Definitions.BASE + id,
                        "ValidationTest", "a test", "MUST", "Proposed", List.of(), List.of(), List.of(), null, List.of(),
                        null, List.of(new StepDefinition("step", null, false, s.get("request"), s.get("response"), poll,
                                poll == 0 ? 0 : 1, 0)), Path.of("..", "definitions", "lws10")));
            }
            return Engine.run(target, definitions, tests, "stop", "2026-12-22T00:00:00Z", null, RunTracing.NONE, stop);
        }
    }
}

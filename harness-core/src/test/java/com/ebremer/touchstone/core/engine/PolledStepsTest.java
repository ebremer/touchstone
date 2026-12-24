package com.ebremer.touchstone.core.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import com.ebremer.touchstone.core.catalog.CatalogRepository;
import com.ebremer.touchstone.core.catalog.Requirement;
import com.ebremer.touchstone.core.definitions.DefinitionLoader;
import com.ebremer.touchstone.core.definitions.Definitions;
import com.ebremer.touchstone.core.definitions.StepDefinition;
import com.ebremer.touchstone.core.definitions.TestDefinition;
import com.ebremer.touchstone.core.exec.Target;
import com.ebremer.touchstone.core.results.Outcome;
import com.ebremer.touchstone.core.results.TestResult;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What a polled step comes to when its time runs out, and how long that is (EXECUTION.md section 4.4, D-0178). */
class PolledStepsTest {

    private static Definitions definitions;

    @BeforeAll
    static void load() {
        Set<String> catalog = CatalogRepository.load(Path.of("..", "catalog")).stream()
                .map(Requirement::iri).collect(Collectors.toSet());
        definitions = DefinitionLoader.load(Path.of("..", "definitions"), catalog);
    }

    @Test
    void aStepWhoseTimeRunsOutFailsTheTest() throws Exception {
        assertThat(run(answeringAfter(100), step(false), Map.of()).outcome()).isEqualTo(Outcome.FAILED);
    }

    @Test
    void whereNoSpecificationHasATimeTheTestIsCantTell() throws Exception {
        TestResult result = run(answeringAfter(100), step(true), Map.of());

        assertThat(result.outcome()).isEqualTo(Outcome.CANT_TELL);
        assertThat(result.reason()).contains("not within 1 s: ").contains("expected 200, got 404").contains("poll.within");
        // The answer it was left with is in the report, as for a failure.
        assertThat(result.steps().getLast().assertions()).anyMatch(a -> !a.passed());
    }

    @Test
    void aTargetCanHaveTheHarnessWaitLonger() throws Exception {
        TestResult result = run(answeringAfter(3), step(true), Map.of("poll.within", "20"));

        assertThat(result.outcome()).as(result.reason()).isEqualTo(Outcome.PASSED);
    }

    @Test
    void aTargetCannotHaveItWaitLess() throws Exception {
        TestResult result = run(answeringAfter(2), new StepDefinition("read /late", null, false, request(), response(), 20, 1, true, 0),
                Map.of("poll.within", "1"));

        assertThat(result.outcome()).as(result.reason()).isEqualTo(Outcome.PASSED);
    }

    /** A stub whose {@code /late} is a 404 the first {@code times} times, then 200. */
    private static StubTarget.Handler answeringAfter(int times) {
        AtomicInteger seen = new AtomicInteger();
        return exchange -> {
            if (!exchange.getRequestURI().getPath().equals("/late")) {
                return false;
            }
            StubTarget.answer(exchange, seen.incrementAndGet() <= times ? 404 : 200, Map.of("Content-Type", "text/plain"), "ok");
            return true;
        };
    }

    private static StepDefinition step(boolean lateIsCantTell) throws IOException {
        return new StepDefinition("read /late", null, false, request(), response(), 1, 1, lateIsCantTell, 0);
    }

    private static com.fasterxml.jackson.databind.JsonNode request() throws IOException {
        return Templates.JSON.readTree("{\"method\": \"GET\", \"url\": \"${target.baseUrl}late\"}");
    }

    private static com.fasterxml.jackson.databind.JsonNode response() throws IOException {
        return Templates.JSON.readTree("{\"statusCode\": 200}");
    }

    private static TestResult run(StubTarget.Handler handler, StepDefinition step, Map<String, String> properties) throws IOException {
        try (StubTarget storage = StubTarget.start(handler)) {
            return Engine.runOne(new Target("stub", storage.base(), "env", properties, Set.of()), definitions, new TestDefinition("engine/polls#late", "engine/polls", "late",
                Definitions.BASE + "engine/polls#late", "ValidationTest", "a late read", "MUST",
                "Proposed", List.of(), List.of("Get"), List.of(), null, List.of(), null, List.of(step),
                Path.of("..", "definitions", "lws10")));
        }
    }
}

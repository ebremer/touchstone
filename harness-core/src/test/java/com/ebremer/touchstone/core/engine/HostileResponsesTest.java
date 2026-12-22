package com.ebremer.touchstone.core.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.ebremer.touchstone.core.catalog.CatalogRepository;
import com.ebremer.touchstone.core.catalog.Requirement;
import com.ebremer.touchstone.core.definitions.DefinitionLoader;
import com.ebremer.touchstone.core.definitions.Definitions;
import com.ebremer.touchstone.core.definitions.StepDefinition;
import com.ebremer.touchstone.core.definitions.TestDefinition;
import com.ebremer.touchstone.core.exec.Target;
import com.ebremer.touchstone.core.results.Outcome;
import com.ebremer.touchstone.core.results.RunResult;
import com.ebremer.touchstone.core.results.TestResult;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * What one answer can do to a run (DESIGN.md section 7.3: a server's responses are untrusted input).
 * It may decide the test that asked for it, and nothing else: the run ends, and every other test keeps
 * its verdict.
 */
class HostileResponsesTest {

    private static final String GET = """
            {"request": {"method": "GET", "url": "${test.container}"}, "response": {"statusCode": 200}}""";

    private static Definitions definitions;

    @BeforeAll
    static void load() {
        Set<String> catalog = CatalogRepository.load(Path.of("..", "catalog")).stream()
                .map(Requirement::iri).collect(Collectors.toSet());
        definitions = DefinitionLoader.load(Path.of("..", "definitions"), catalog);
    }

    @Test
    void aLongQuotedParameterIsReadLikeAShortOne() {
        String text = "a \\\"b\\\", c=d ".repeat(20_000);
        List<Challenges.Challenge> parsed = Challenges.parse(List.of("Bearer realm=\"" + text + "\", error=\"x\""));

        assertThat(parsed).singleElement().satisfies(c -> {
            assertThat(c.param("realm")).isEqualTo("a \"b\", c=d ".repeat(20_000));
            assertThat(c.param("error")).isEqualTo("x");
        });
        // One that never ends is no parameter, and is found not to be one as readily.
        assertThat(Challenges.parse(List.of("Bearer realm=\"" + text))).singleElement()
                .satisfies(c -> assertThat(c.param("realm")).isNull());
    }

    /** A definition's own pattern still can exhaust the stack: the test that uses it cannot tell. */
    @Test
    void anErrorInTheEngineCostsOneTestAndKeepsTheAnswer() throws Exception {
        String overflows = """
                {"request": {"method": "GET", "url": "${test.container}"},
                 "response": {"statusCode": 200, "bodyMatches": "^(a|b)*$"}}""";
        RunResult run = run(e -> {
            if (!e.getRequestMethod().equals("GET")) {
                return false;
            }
            StubTarget.answer(e, 200, Map.of("Content-Type", "text/plain"), "ab".repeat(500_000));
            return true;
        }, Map.of(), GET, overflows, GET);

        assertThat(run.results()).extracting(TestResult::outcome)
                .containsExactly(Outcome.PASSED, Outcome.CANT_TELL, Outcome.PASSED);
        TestResult failed = run.results().get(1);
        assertThat(failed.reason()).contains("the engine failed").contains("StackOverflowError");
        assertThat(failed.steps().getLast().trace().status()).isEqualTo(200);
        assertThat(failed.steps().getLast().trace().responseBody()).startsWith("abab");
    }

    private static RunResult run(StubTarget.Handler handler, Map<String, String> properties, String... steps)
            throws IOException {
        try (StubTarget server = StubTarget.start(handler)) {
            Target target = new Target("stub", server.base(), "env", properties, Set.of());
            List<TestDefinition> tests = new java.util.ArrayList<>();
            for (String step : steps) {
                JsonNode s = Templates.JSON.readTree(step);
                String id = "engine/hostile#t" + tests.size();
                tests.add(new TestDefinition(id, "engine/hostile", "t" + tests.size(), Definitions.BASE + id,
                        "ValidationTest", "a test", "MUST", "Proposed", List.of(), List.of(), List.of(), null, List.of(),
                        null, List.of(new StepDefinition("step", null, false, s.get("request"), s.get("response"), 0, 0,
                                s.path("pages").asInt(0))), Path.of("..", "definitions", "lws10")));
            }
            return Engine.run(target, definitions, tests, null);
        }
    }
}

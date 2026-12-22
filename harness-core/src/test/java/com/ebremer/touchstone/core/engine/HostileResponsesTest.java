package com.ebremer.touchstone.core.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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

    /** The timeout covers the answer to its last byte, not only its headers (EXECUTION.md section 4.2). */
    @Test
    void aBodyThatStallsOrTricklesEndsAtTheTimeout() throws Exception {
        CountDownLatch over = new CountDownLatch(1);
        long start = System.nanoTime();
        RunResult run;
        try {
            run = run(e -> {
                if (!e.getRequestMethod().equals("GET")) {
                    return false;
                }
                e.sendResponseHeaders(200, 1000);
                boolean trickles = e.getRequestURI().getQuery() != null;
                try {
                    do {
                        e.getResponseBody().write('x');
                        e.getResponseBody().flush();
                    } while (!over.await(trickles ? 100 : 20_000, TimeUnit.MILLISECONDS));
                } catch (InterruptedException | IOException gone) {
                    // The engine has closed the connection.
                }
                return true;
            }, Map.of("timeout", "1"), GET, GET.replace("test.container}", "test.container}?slowly"));
        } finally {
            over.countDown();
        }
        assertThat(run.results()).allSatisfy(r -> {
            assertThat(r.outcome()).isEqualTo(Outcome.CANT_TELL);
            assertThat(r.reason()).contains("no complete response within 1 s");
        });
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
    }

    @Test
    void aBodyOverTheLimitIsNotReadToItsEnd() throws Exception {
        StubTarget.Handler threeMib = e -> {
            if (!e.getRequestMethod().equals("GET")) {
                return false;
            }
            // Without a length, as a server that never stops would send it.
            e.sendResponseHeaders(200, 0);
            try (OutputStream out = e.getResponseBody()) {
                for (int i = 0; i < 3 * 16; i++) {
                    out.write(new byte[1 << 16]);
                }
            } catch (IOException gone) {
                // The engine has closed the connection.
            }
            return true;
        };
        TestResult over = run(threeMib, Map.of("maxBody", "2"), GET).results().getFirst();
        assertThat(over.outcome()).isEqualTo(Outcome.CANT_TELL);
        assertThat(over.reason()).contains("larger than the 2 MiB").contains("maxBody");

        assertThat(run(threeMib, Map.of("maxBody", "3"), GET).results().getFirst().outcome()).isEqualTo(Outcome.PASSED);
    }

    /** Tests run in parallel, and each document's relative IRIs are its own (EXECUTION.md section 7.11). */
    @Test
    void parsesAtTheSameTimeKeepTheirOwnBase() throws Exception {
        byte[] body = "{\"@id\": \"\", \"http://e.org/p\": {\"@id\": \"x\"}}".getBytes(StandardCharsets.UTF_8);
        List<Future<Boolean>> parses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
            for (int i = 0; i < 4_000; i++) {
                String base = "http://h" + i + ".example/";
                parses.add(pool.submit(() -> JsonLdGraphs.dataset(body, "application/ld+json", URI.create(base)).stream()
                        .allMatch(q -> q.getSubject().getURI().equals(base) && q.getObject().getURI().equals(base + "x"))));
            }
            for (Future<Boolean> p : parses) {
                assertThat(p.get()).isTrue();
            }
        }
    }

    private static RunResult run(StubTarget.Handler handler, Map<String, String> properties, String... steps)
            throws IOException {
        try (StubTarget server = StubTarget.start(handler)) {
            Target target = new Target("stub", server.base(), "env", properties, Set.of());
            List<TestDefinition> tests = new ArrayList<>();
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

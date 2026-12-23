package com.ebremer.touchstone.core.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import com.ebremer.touchstone.core.exec.ProvisioningException;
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

    /** A Location that is no URL is the server's mistake, found in the step that asked for it. */
    @Test
    void aLocationThatIsNoUrlFailsTheStepThatReceivedIt() throws Exception {
        String post = """
                {"request": {"method": "POST", "url": "${target.baseUrl}grants"},
                 "response": {"statusCode": 201, "location": {"capture": "grant"}}}""";
        TestResult result = run(e -> {
            if (!e.getRequestURI().getPath().equals("/grants")) {
                return false;
            }
            StubTarget.answer(e, 201, Map.of("Location", "/grants/{1}"), null);
            return true;
        }, Map.of(), post).results().getFirst();

        assertThat(result.outcome()).isEqualTo(Outcome.FAILED);
        assertThat(result.steps().getLast().trace().responseHeaders().values()).contains(List.of("/grants/{1}"));
        assertThat(result.steps().getLast().assertions().getLast()).satisfies(a -> {
            assertThat(a.description()).isEqualTo("Location");
            assertThat(a.actual()).isEqualTo("/grants/{1}");
        });
    }

    @Test
    void whatIsNotOneJsonValueIsNotJson() throws Exception {
        String json = """
                {"request": {"method": "GET", "url": "${test.container}?%s"},
                 "response": {"statusCode": 200, "json": [{"pointer": "/a", "equals": 1}]}}""";
        Map<String, String> bodies = Map.of("good", "{\"a\": 1}\n", "text-after", "{\"a\": 1} <html>",
                "two", "{\"a\": 1}{\"a\": 1}", "twice", "{\"a\": 2, \"a\": 1}");
        List<String> names = List.of("good", "text-after", "two", "twice");
        RunResult run = run(e -> {
            if (!e.getRequestMethod().equals("GET")) {
                return false;
            }
            StubTarget.answer(e, 200, Map.of(), bodies.get(e.getRequestURI().getQuery()));
            return true;
        }, Map.of(), names.stream().map(json::formatted).toArray(String[]::new));

        assertThat(run.results()).extracting(TestResult::outcome)
                .containsExactly(Outcome.PASSED, Outcome.FAILED, Outcome.FAILED, Outcome.FAILED);
    }

    /** Without the ETag, the step would send a request its definition did not mean. */
    @Test
    void ifMatchCurrentCannotTellWhenItsHeadIsRefused() throws Exception {
        List<String> puts = new java.util.concurrent.CopyOnWriteArrayList<>();
        String put = """
                {"request": {"method": "PUT", "url": "${target.baseUrl}doc", "ifMatch": "current", "body": "x",
                             "contentType": "text/plain"}, "response": {"statusCode": 204}}""";
        for (int status : new int[] {503, 200}) {
            puts.clear();
            TestResult result = run(e -> {
                if (!e.getRequestURI().getPath().equals("/doc")) {
                    return false;
                }
                if (e.getRequestMethod().equals("PUT")) {
                    puts.add(String.valueOf(e.getRequestHeaders().getFirst("If-Match")));
                }
                boolean head = e.getRequestMethod().equals("HEAD");
                StubTarget.answer(e, head ? status : 204, head && status == 200 ? Map.of("ETag", "\"1\"") : Map.of(), null);
                return true;
            }, Map.of(), put).results().getFirst();
            assertThat(result.outcome()).isEqualTo(status == 503 ? Outcome.CANT_TELL : Outcome.PASSED);
            assertThat(puts).isEqualTo(status == 503 ? List.of() : List.of("\"1\""));
        }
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

    /** The operator's own mistakes, said as such: the target, the property and what it may be, before a request is sent. */
    @Test
    void aTargetPropertyThatIsNoNumberIsNamed() {
        for (String wrong : List.of("30s", "", "0", "-1", "1.5", "99999999999999999999")) {
            for (String property : List.of("timeout", "maxBody")) {
                assertThatThrownBy(() -> run(e -> {
                    throw new AssertionError("a request was sent");
                }, Map.of(property, wrong), GET)).as("%s %s", property, wrong).isInstanceOf(ProvisioningException.class)
                        .hasMessageContaining("target 'stub': its " + property + " is a whole number of ")
                        .hasMessageContaining("not \"" + wrong + "\"");
            }
        }
    }

    @Test
    void aFixtureHostThatCannotListenSaysWhy() throws Exception {
        try (StubTarget taken = StubTarget.start(e -> false)) {
            Target target = new Target("reaching", taken.base(), "env", Map.of("fixtures.baseUrl",
                    "http://localhost:" + taken.base().getPort() + "/"), Set.of("ReachableFixtures"));
            assertThatThrownBy(() -> Engine.run(target, definitions, List.of(), null)).isInstanceOf(ProvisioningException.class)
                    .hasMessageContaining("cannot start the fixture host").hasMessageContaining("another run of this target may have it");
            for (String wrong : List.of("9999", ":9999", "localhost:", "localhost:http", "localhost:99999")) {
                Target misbound = new Target("reaching", taken.base(), "env", Map.of("fixtures.baseUrl", "http://localhost:1/",
                        "fixtures.bind", wrong), Set.of("ReachableFixtures"));
                assertThatThrownBy(() -> Engine.run(misbound, definitions, List.of(), null)).as(wrong)
                        .isInstanceOf(ProvisioningException.class).hasMessageContaining("fixtures.bind is host:port");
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

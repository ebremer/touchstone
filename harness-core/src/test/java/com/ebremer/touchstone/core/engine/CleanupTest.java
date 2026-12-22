package com.ebremer.touchstone.core.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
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
import com.ebremer.touchstone.core.results.TestResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpExchange;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * A run deletes what it created and nothing else, and sends its credentials to the target alone,
 * whatever URLs the server answers with (EXECUTION.md sections 5.2 and 10, D-0139). The storage is
 * a stub that lies about one URL at a time; a second stub stands for another server.
 */
class CleanupTest {

    private static final String TOKEN = "a-real-looking-token";

    private static Definitions definitions;

    /** What each stub was sent: {@code METHOD path}, with {@code +token} when it carried alice's. */
    private final List<String> storage = new CopyOnWriteArrayList<>();
    private final List<String> other = new CopyOnWriteArrayList<>();

    @BeforeAll
    static void load() {
        Set<String> catalog = CatalogRepository.load(Path.of("..", "catalog")).stream()
                .map(Requirement::iri).collect(Collectors.toSet());
        definitions = DefinitionLoader.load(Path.of("..", "definitions"), catalog);
    }

    @Test
    void aRunRootThatIsTheRegisteredContainerOrAboveItStopsTheRun() throws Exception {
        for (String location : List.of("/", "/data/", "/data", "/data/x/..", "")) {
            storage.clear();
            assertThatThrownBy(() -> run(e -> post(e, "/data/", location), GET))
                    .as(location).isInstanceOf(ProvisioningException.class)
                    .hasMessageContaining("cannot be the new container");
            assertThat(storage).as(location).noneMatch(r -> r.startsWith("DELETE"));
        }
    }

    @Test
    void aRunRootOnAnotherServerStopsTheRun() throws Exception {
        try (StubTarget elsewhere = StubTarget.start(record(other, e -> false))) {
            assertThatThrownBy(() -> run(e -> post(e, "/data/", elsewhere.base() + "data/run/"), GET))
                    .isInstanceOf(ProvisioningException.class).hasMessageContaining("not on an origin of the target");
        }
        assertThat(other).isEmpty();
        assertThat(storage).noneMatch(r -> r.startsWith("DELETE"));
    }

    @Test
    void aTestContainerThatIsTheRunRootIsNotUsed() throws Exception {
        TestResult result = run(e -> post(e, "/data/", "/data/run/") || post(e, "/data/run/", "/data/run/"), GET);

        assertThat(result.outcome()).isEqualTo(Outcome.CANT_TELL);
        assertThat(result.reason()).contains("cannot be the new container");
        assertThat(storage).filteredOn(r -> r.startsWith("DELETE")).containsExactly("DELETE /data/run/ +token");
    }

    /**
     * The server refuses recursive delete, so the engine deletes what the container lists. Of these
     * members only two are in it: one by its URL, one by its own link to its parent.
     */
    @Test
    void onlyWhatIsInTheContainerIsDeletedWithIt() throws Exception {
        try (StubTarget elsewhere = StubTarget.start(record(other, e -> false))) {
            String listing = """
                    {"items": [
                      {"id": "/data/run/test/inside"},
                      {"id": "/opaque/77"},
                      {"id": "/data/photos"},
                      {"id": "/data/", "type": ["Container"]},
                      {"id": "/", "type": ["Container"]},
                      {"id": "../", "type": ["Container"]},
                      {"id": "%sdata/run/test/away"},
                      {"id": "https://[broken"}]}""".formatted(elsewhere.base());
            run(e -> {
                String path = e.getRequestURI().getPath();
                String method = e.getRequestMethod();
                if (post(e, "/data/", "/data/run/") || post(e, "/data/run/", "/data/run/test/")) {
                    return true;
                }
                if (method.equals("DELETE") && e.getRequestHeaders().containsKey("Depth")) {
                    StubTarget.answer(e, 409, Map.of(), null);
                    return true;
                }
                if (method.equals("GET") && path.equals("/data/run/test/")) {
                    StubTarget.answer(e, 200, Map.of("Content-Type", "application/ld+json"), listing);
                    return true;
                }
                if (method.equals("HEAD")) {
                    String up = path.equals("/opaque/77") ? "/data/run/test/" : path.equals("/data/photos") ? "/data/" : null;
                    StubTarget.answer(e, 200, up == null ? Map.of() : Map.of("Link", "<" + up + ">; rel=\"up\""), null);
                    return true;
                }
                return false;
            }, GET);
        }
        assertThat(other).isEmpty();
        assertThat(storage).filteredOn(r -> r.startsWith("DELETE")).containsExactlyInAnyOrder(
                // The test container: refused with Depth, then its members, then alone; and the run root.
                "DELETE /data/run/test/ +token", "DELETE /data/run/test/inside +token", "DELETE /opaque/77 +token",
                "DELETE /data/run/test/ +token", "DELETE /data/run/ +token", "DELETE /data/run/ +token");
    }

    /** {@code cleanup: true}: a grant's Location is deleted, one that names the storage is not. */
    @Test
    void aStepsLocationIsDeletedOnlyWhenItCanBeNew() throws Exception {
        String step = """
                {"request": {"method": "POST", "url": "/grants/"},
                 "response": {"statusCode": 201, "location": {"capture": "grant", "cleanup": true}}}""";
        try (StubTarget elsewhere = StubTarget.start(record(other, e -> false))) {
            for (String location : List.of("/grants/1", "/data/", "/", "/data/run/", elsewhere.base() + "grants/1")) {
                storage.clear();
                TestResult result = run(e -> post(e, "/data/", "/data/run/")
                        || post(e, "/data/run/", "/data/run/test/") || post(e, "/grants/", location), step);
                assertThat(result.outcome()).as(location).isEqualTo(Outcome.PASSED);
                List<String> deleted = storage.stream().filter(r -> r.startsWith("DELETE")).toList();
                List<String> containers = List.of("DELETE /data/run/test/ +token", "DELETE /data/run/ +token");
                assertThat(deleted).as(location).containsExactlyElementsOf(location.equals("/grants/1")
                        ? List.of("DELETE /grants/1 +token", containers.get(0), containers.get(1)) : containers);
            }
        }
        assertThat(other).isEmpty();
    }

    /** A step that would act as alice on another server is not sent, and the test cannot tell. */
    @Test
    void aliceActsOnTheTargetAlone() throws Exception {
        try (StubTarget elsewhere = StubTarget.start(record(other, e -> false))) {
            TestResult result = run(CleanupTest::containers, GET.replace("${test.container}", elsewhere.base() + "x"));
            assertThat(result.outcome()).isEqualTo(Outcome.CANT_TELL);
            assertThat(result.reason()).contains("not on an origin of the target").contains("origins");
            assertThat(other).isEmpty();

            // What the target's registration names is the target.
            TestResult named = run(CleanupTest::containers, GET.replace("${test.container}", elsewhere.base() + "x"),
                    Map.of("origins", elsewhere.base().toString()));
            assertThat(named.outcome()).isEqualTo(Outcome.PASSED);
            assertThat(other).containsExactly("GET /x +token");
        }
    }

    /** A next page on another server is not asked for: the step cannot judge the whole result. */
    @Test
    void aNextPageOnAnotherServerIsNotRead() throws Exception {
        try (StubTarget elsewhere = StubTarget.start(record(other, e -> false))) {
            TestResult result = run(e -> {
                if (e.getRequestMethod().equals("GET") && e.getRequestURI().getPath().equals("/data/run/test/")) {
                    StubTarget.answer(e, 200, Map.of("Link", "<" + elsewhere.base() + "p2>; rel=\"next\""),
                            "{\"items\": []}");
                    return true;
                }
                return containers(e);
            }, """
                    {"pages": 5, "request": {"method": "GET", "url": "${test.container}"},
                     "response": {"statusCode": 200, "json": [{"pointer": "/items", "present": true}]}}""");
            assertThat(result.outcome()).as(result.toString()).isEqualTo(Outcome.CANT_TELL);
            assertThat(result.reason()).contains("page 2 was not read");
            assertThat(other).isEmpty();
        }
    }

    private static final String GET = """
            {"request": {"method": "GET", "url": "${test.container}"}, "response": {"statusCode": 404}}""";

    /** The run root and the test container, as an ordinary server answers. */
    private static boolean containers(HttpExchange e) throws IOException {
        return post(e, "/data/", "/data/run/") || post(e, "/data/run/", "/data/run/test/");
    }

    /** Answers a POST to {@code path} with a 201 and {@code location}. */
    private static boolean post(HttpExchange e, String path, String location) throws IOException {
        if (!e.getRequestMethod().equals("POST") || !e.getRequestURI().getPath().equals(path)) {
            return false;
        }
        StubTarget.answer(e, 201, Map.of("Location", location), null);
        return true;
    }

    private static StubTarget.Handler record(List<String> log, StubTarget.Handler then) {
        return e -> {
            boolean token = ("Bearer " + TOKEN).equals(e.getRequestHeaders().getFirst("Authorization"));
            log.add(e.getRequestMethod() + " " + e.getRequestURI().getPath() + (token ? " +token" : ""));
            if (then.handle(e)) {
                return true;
            }
            if (e.getRequestMethod().equals("HEAD")) {
                // Everything exists until it is deleted, so clean-up has something to delete.
                StubTarget.answer(e, 200, Map.of(), null);
                return true;
            }
            return false;
        };
    }

    private TestResult run(StubTarget.Handler handler, String step) throws IOException {
        return run(handler, step, Map.of());
    }

    private TestResult run(StubTarget.Handler handler, String step, Map<String, String> properties) throws IOException {
        try (StubTarget server = StubTarget.start(record(storage, handler))) {
            Map<String, String> all = new java.util.HashMap<>(properties);
            all.put("token.alice", TOKEN);
            Target target = new Target("stub", URI.create(server.base() + "data/"), "env", Map.copyOf(all), Set.of());
            JsonNode s = Templates.JSON.readTree(step);
            StepDefinition definition = new StepDefinition("step", null, false, s.get("request"), s.get("response"), 0, 0,
                    s.path("pages").asInt(0));
            TestDefinition test = new TestDefinition("engine/cleanup#test", "engine/cleanup", "test",
                    Definitions.BASE + "engine/cleanup#test", "ValidationTest", "a test", "MUST", "Proposed", List.of(),
                    List.of(), List.of(), null, List.of(), null, List.of(definition),
                    Path.of("..", "definitions", "lws10"));
            return Engine.runOne(target, definitions, test);
        }
    }
}

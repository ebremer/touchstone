package com.ebremer.touchstone.core.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import com.ebremer.touchstone.core.catalog.CatalogRepository;
import com.ebremer.touchstone.core.catalog.Requirement;
import com.ebremer.touchstone.core.definitions.DefinitionLoader;
import com.ebremer.touchstone.core.definitions.Definitions;
import com.ebremer.touchstone.core.definitions.MediaTypes;
import com.ebremer.touchstone.core.definitions.StepDefinition;
import com.ebremer.touchstone.core.definitions.TestDefinition;
import com.ebremer.touchstone.core.exec.Target;
import com.ebremer.touchstone.core.results.AssertionResult;
import com.ebremer.touchstone.core.results.Outcome;
import com.ebremer.touchstone.core.results.TestResult;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Format 0.18.0's media variables, run by the engine against a stub storage: a request's
 * {@code accept} and {@code contentType}, a prerequisite's {@code contentType}, and a response's
 * {@code contentType} and {@code rdfIsomorphicWith} expand {@code ${media.<name>}}
 * (EXECUTION.md sections 3, 4.3, 6 and 7).
 */
class MediaVariablesTest {

    private static Definitions definitions;

    @BeforeAll
    static void load() {
        Set<String> catalog = CatalogRepository.load(Path.of("..", "catalog")).stream()
                .map(Requirement::iri).collect(Collectors.toSet());
        definitions = DefinitionLoader.load(Path.of("..", "definitions"), catalog);
    }

    @Test
    void acceptAndContentTypeSendTheMediaTypes() throws Exception {
        Doc doc = new Doc(MediaTypes.LWS);
        TestResult result = run(doc, null, step("""
                {"method": "QUERY", "url": "${target.baseUrl}doc", "contentType": "${media.typeQuery}",
                 "accept": "image/png, ${media.lws};q=0.1", "body": "{}"}""", """
                {"statusCode": 200, "contentType": "${media.lws}"}"""));

        assertThat(result.outcome()).as(result.toString()).isEqualTo(Outcome.PASSED);
        assertThat(doc.seen).containsEntry("QUERY /doc Accept", "image/png, " + MediaTypes.LWS + ";q=0.1");
        assertThat(doc.seen).containsEntry("QUERY /doc Content-Type", "application/lws-query+json");
    }

    /** On a response, contentType compares essences: the profile parameter neither helps nor hurts. */
    @Test
    void aResponseContentTypeExpectsTheEssence() throws Exception {
        String expect = """
                {"statusCode": 200, "contentType": "${media.lws}"}""";
        String get = """
                {"method": "GET", "url": "${target.baseUrl}doc", "accept": "${media.lws}"}""";

        assertThat(run(new Doc("application/ld+json"), null, step(get, expect)).outcome()).isEqualTo(Outcome.PASSED);

        TestResult renamed = run(new Doc("application/lws+json"), null, step(get, expect));
        assertThat(renamed.outcome()).isEqualTo(Outcome.FAILED);
        AssertionResult failed = renamed.steps().getLast().assertions().stream()
                .filter(a -> !a.passed()).findFirst().orElseThrow();
        assertThat(failed.expected()).isEqualTo("application/ld+json");
        assertThat(failed.actual()).isEqualTo("application/lws+json");
    }

    @Test
    void aPrerequisiteSendsItsMediaType() throws Exception {
        Doc doc = new Doc(MediaTypes.LWS);
        JsonNode prereqs = Templates.JSON.readTree("""
                {"hierarchy": [{"dataResource": "made", "contentType": "${media.lws}", "body": "{}"}]}""");
        TestResult result = run(doc, prereqs, step("""
                {"method": "GET", "url": "${target.baseUrl}doc"}""", """
                {"statusCode": 200}"""));

        assertThat(result.outcome()).as(result.toString()).isEqualTo(Outcome.PASSED);
        assertThat(doc.seen).containsEntry("POST Content-Type", MediaTypes.LWS);
    }

    @Test
    void rdfIsomorphicWithFetchesAsTheMediaType() throws Exception {
        Doc doc = new Doc(MediaTypes.LWS);
        TestResult result = run(doc, null, step("""
                {"method": "GET", "url": "${target.baseUrl}doc", "accept": "application/ld+json"}""", """
                {"statusCode": 200, "rdfIsomorphicWith": "${media.lws}"}"""));

        assertThat(result.outcome()).as(result.toString()).isEqualTo(Outcome.PASSED);
        assertThat(doc.accepts).containsExactly("application/ld+json", MediaTypes.LWS);
    }

    /**
     * Serves /doc as JSON-LD in the given Content-Type, and records the Accept and Content-Type
     * of what it receives: the requests to /doc by method and path, a prerequisite's POST by method.
     */
    private static final class Doc implements StubTarget.Handler {
        final String contentType;
        final Map<String, String> seen = new ConcurrentHashMap<>();
        final List<String> accepts = new java.util.concurrent.CopyOnWriteArrayList<>();

        Doc(String contentType) {
            this.contentType = contentType;
        }

        @Override
        public boolean handle(com.sun.net.httpserver.HttpExchange exchange) throws IOException {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            String type = exchange.getRequestHeaders().getFirst("Content-Type");
            if (!path.equals("/doc")) {
                if (method.equals("POST") && type != null) {
                    seen.put("POST Content-Type", type);
                }
                return false;
            }
            String accept = exchange.getRequestHeaders().getFirst("Accept");
            if (accept != null) {
                seen.put(method + " /doc Accept", accept);
                accepts.add(accept);
            }
            if (type != null) {
                seen.put(method + " /doc Content-Type", type);
            }
            StubTarget.answer(exchange, 200, Map.of("Content-Type", contentType),
                    "{\"@id\": \"urn:x:doc\", \"urn:x:p\": \"v\"}");
            return true;
        }
    }

    private static StepDefinition step(String request, String response) throws IOException {
        return new StepDefinition("media", null, false, Templates.JSON.readTree(request), Templates.JSON.readTree(response));
    }

    private static TestResult run(StubTarget.Handler handler, JsonNode prereqs, StepDefinition step) throws IOException {
        try (StubTarget storage = StubTarget.start(handler)) {
            Target target = new Target("stub", storage.base(), "env", Map.of(), Set.of());
            TestDefinition test = new TestDefinition("engine/media#media", "engine/media", "media",
                    Definitions.BASE + "engine/media#media", "ValidationTest", "media variables", "MUST",
                    "Proposed", List.of(), List.of("Get"), List.of(), null, List.of(), prereqs, List.of(step),
                    Path.of("..", "definitions", "lws10"));
            return Engine.runOne(target, definitions, test);
        }
    }
}

package com.ebremer.touchstone.core.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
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
import com.ebremer.touchstone.core.definitions.MediaTypes;
import com.ebremer.touchstone.core.definitions.StepDefinition;
import com.ebremer.touchstone.core.definitions.TestDefinition;
import com.ebremer.touchstone.core.exec.Target;
import com.ebremer.touchstone.core.results.Outcome;
import com.ebremer.touchstone.core.results.TestResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpExchange;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Format 0.20.0's {@code prereqs.advertises}, run by the engine against a stub storage
 * (EXECUTION.md section 4.3): the storage description is read as the precondition steps it
 * replaced read it, with {@code application/cid} alone, and a test whose declaration it does not
 * meet is inapplicable before any prerequisite is created.
 */
class AdvertisesTest {

    private static Definitions definitions;

    @BeforeAll
    static void load() {
        Set<String> catalog = CatalogRepository.load(Path.of("..", "catalog")).stream()
                .map(Requirement::iri).collect(Collectors.toSet());
        definitions = DefinitionLoader.load(Path.of("..", "definitions"), catalog);
    }

    private static final String SEARCH = """
            {"service": [{"type": "TypeSearchService", "serviceEndpoint": "/search"}]}""";

    @Test
    void anAdvertisedServiceLetsTheTestRun() throws Exception {
        Storage storage = new Storage(200, SEARCH);
        TestResult result = run(storage, """
                {"advertises": {"service": ["TypeSearchService"]},
                 "hierarchy": [{"dataResource": "made", "contentType": "text/plain", "body": "x"}]}""");

        assertThat(result.outcome()).as(result.toString()).isEqualTo(Outcome.PASSED);
        assertThat(storage.dataResourcePosts).hasSize(1);
        assertThat(storage.descriptionAccepts).containsExactly(MediaTypes.STORAGE_DESCRIPTION);
    }

    @Test
    void anUnadvertisedServiceMakesTheTestInapplicableBeforeItsSetup() throws Exception {
        Storage storage = new Storage(200, SEARCH);
        TestResult result = run(storage, """
                {"advertises": {"service": ["TypeIndexService"]},
                 "hierarchy": [{"dataResource": "made", "contentType": "text/plain", "body": "x"}]}""");

        assertThat(result.outcome()).isEqualTo(Outcome.INAPPLICABLE);
        assertThat(result.reason()).contains("advertises no service of type TypeIndexService");
        assertThat(storage.dataResourcePosts).isEmpty();
        assertThat(storage.docReads).isZero();
    }

    @Test
    void aNamedMemberMustHaveItsValueToo() throws Exception {
        String notifications = """
                {"service": [{"type": "NotificationService", "subscriptionType": ["StreamingSubscription"]}],
                 "capability": [{"type": "MoveResource", "preservesIdentifier": false}]}""";
        assertThat(run(new Storage(200, notifications), """
                {"advertises": {"service": [{"type": "NotificationService", "subscriptionType": "StreamingSubscription"}]}}""")
                .outcome()).isEqualTo(Outcome.PASSED);

        TestResult webhook = run(new Storage(200, notifications), """
                {"advertises": {"service": [{"type": "NotificationService", "subscriptionType": "WebhookSubscription"}]}}""");
        assertThat(webhook.outcome()).isEqualTo(Outcome.INAPPLICABLE);
        assertThat(webhook.reason()).contains("service of type NotificationService with subscriptionType WebhookSubscription");

        assertThat(run(new Storage(200, notifications), """
                {"advertises": {"capability": [{"type": "MoveResource", "preservesIdentifier": true}]}}""")
                .outcome()).isEqualTo(Outcome.INAPPLICABLE);
        assertThat(run(new Storage(200, notifications), """
                {"advertises": {"capability": [{"type": "MoveResource", "preservesIdentifier": false}]}}""")
                .outcome()).isEqualTo(Outcome.PASSED);
    }

    /** As the precondition steps did, a storage whose description cannot be read as application/cid advertises nothing. */
    @Test
    void aStorageWithoutADescriptionAdvertisesNothing() throws Exception {
        TestResult refused = run(new Storage(406, ""), """
                {"advertises": {"service": ["TypeSearchService"]}}""");
        assertThat(refused.outcome()).isEqualTo(Outcome.INAPPLICABLE);
        assertThat(refused.reason()).contains("answered 406 to Accept: application/cid");

        // A root container served in place of the description (D-0125): no service array.
        TestResult container = run(new Storage(200, """
                {"id": "/", "type": "Container", "items": []}"""), """
                {"advertises": {"service": ["TypeSearchService"]}}""");
        assertThat(container.outcome()).isEqualTo(Outcome.INAPPLICABLE);
        assertThat(container.reason()).contains("advertises no service of type TypeSearchService");
    }

    /** A storage that would not answer for now has not said what it advertises (D-0144). */
    @Test
    void aRefusedDescriptionIsUnknownNotEmpty() throws Exception {
        for (int status : new int[] {429, 503}) {
            TestResult result = run(new Storage(status, ""), """
                    {"advertises": {"service": ["TypeSearchService"]}}""");
            assertThat(result.outcome()).as("%s", status).isEqualTo(Outcome.CANT_TELL);
            assertThat(result.reason()).contains("answered " + status).contains("what the storage advertises is unknown");
        }
    }

    @Test
    void theDeclarationIsCheckedAgainstAnArrayOnly() {
        RunSession.AdvertisedDescription single = description("""
                {"service": {"type": "TypeSearchService"}}""");
        assertThat(RunSession.unadvertised(json("""
                {"service": ["TypeSearchService"]}"""), single)).contains("advertises no service of type TypeSearchService");

        RunSession.AdvertisedDescription both = description("""
                {"service": [{"type": ["TypeSearchService", "https://example.test/Extra"]}],
                 "capability": [{"type": "MoveResource", "appliesTo": ["DataResource", "Container"]}]}""");
        assertThat(RunSession.unadvertised(json("""
                {"service": ["TypeSearchService"], "capability": [{"type": "MoveResource", "appliesTo": "Container"}]}"""),
                both)).isNull();
    }

    // ------------------------------------------------------------------ helpers

    /**
     * A storage: every container links to /storage, which answers with the given status and
     * description; /doc answers 200. Records the data resources a prerequisite creates, the
     * Accept of every description read, and the reads of /doc.
     */
    private static final class Storage implements StubTarget.Handler {
        final int status;
        final String description;
        final List<String> dataResourcePosts = new CopyOnWriteArrayList<>();
        final List<String> descriptionAccepts = new CopyOnWriteArrayList<>();
        volatile int docReads;

        Storage(int status, String description) {
            this.status = status;
            this.description = description;
        }

        @Override
        public boolean handle(HttpExchange exchange) throws IOException {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            if (method.equals("POST") && exchange.getRequestHeaders().getFirst("Content-Type") != null) {
                dataResourcePosts.add(path);
                return false;
            }
            if (method.equals("GET") && path.equals("/storage")) {
                descriptionAccepts.add(exchange.getRequestHeaders().getFirst("Accept"));
                StubTarget.answer(exchange, status, Map.of("Content-Type", "application/cid"), description);
                return true;
            }
            if (method.equals("GET") && path.equals("/doc")) {
                docReads++;
                StubTarget.answer(exchange, 200, Map.of("Content-Type", "text/plain"), "doc");
                return true;
            }
            if (method.equals("GET") && path.endsWith("/")) {
                StubTarget.answer(exchange, 200, Map.of("Content-Type", MediaTypes.LWS,
                        "Link", "</storage>; rel=\"https://www.w3.org/ns/lws#storage\""), "{}");
                return true;
            }
            return false;
        }
    }

    private static TestResult run(StubTarget.Handler handler, String prereqs) throws IOException {
        StepDefinition step = new StepDefinition("read", null, false,
                Templates.JSON.readTree("{\"method\": \"GET\", \"url\": \"${target.baseUrl}doc\"}"),
                Templates.JSON.readTree("{\"statusCode\": 200}"));
        try (StubTarget storage = StubTarget.start(handler)) {
            Target target = new Target("stub", storage.base(), "env", Map.of(), Set.of());
            TestDefinition test = new TestDefinition("engine/advertises#advertises", "engine/advertises", "advertises",
                    Definitions.BASE + "engine/advertises#advertises", "ValidationTest", "prereqs.advertises", "MUST",
                    "Proposed", List.of(), List.of("Get"), List.of(), null, List.of(), json(prereqs), List.of(step),
                    Path.of("..", "definitions", "lws10"));
            return Engine.runOne(target, definitions, test);
        }
    }

    private static RunSession.AdvertisedDescription description(String body) {
        return new RunSession.AdvertisedDescription("https://storage.test/", json(body), null);
    }

    private static JsonNode json(String text) {
        try {
            return Templates.JSON.readTree(text);
        } catch (IOException e) {
            throw new IllegalArgumentException(e);
        }
    }
}

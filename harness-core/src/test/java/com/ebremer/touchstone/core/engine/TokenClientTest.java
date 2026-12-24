package com.ebremer.touchstone.core.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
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
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The run as a client of the token endpoint (EXECUTION.md section 5.5, D-0178). */
class TokenClientTest {

    private static final String ID = "https://client.example/a";
    private static final String SECRET = "a secret: 100% & more";
    private static final String GOOD = "good";
    private static final String BAD = "bad";

    private static Definitions definitions;

    @BeforeAll
    static void load() {
        Set<String> catalog = CatalogRepository.load(Path.of("..", "catalog")).stream()
                .map(Requirement::iri).collect(Collectors.toSet());
        definitions = DefinitionLoader.load(Path.of("..", "definitions"), catalog);
    }

    @Test
    void aClientAuthenticatesWithHttpBasicUnlessTheTargetSaysOtherwise() throws Exception {
        Server as = new Server(true);
        TestResult result = run(as, GOOD, 200, Map.of("client.id", ID, "client.secret", SECRET));

        assertThat(result.outcome()).as(result.reason()).isEqualTo(Outcome.PASSED);
        // RFC 6749 section 2.3.1: each form-encoded, then joined.
        String pair = "https%3A%2F%2Fclient.example%2Fa:a+secret%3A+100%25+%26+more";
        assertThat(as.tokenRequests).containsExactly("Basic "
                + java.util.Base64.getEncoder().encodeToString(pair.getBytes(StandardCharsets.UTF_8)) + " subject_token=good");
        assertThat(String.valueOf(result)).doesNotContain(java.util.Base64.getEncoder().encodeToString(pair.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void orInTheForm() throws Exception {
        Server as = new Server(true);
        TestResult result = run(as, GOOD, 200, Map.of("client.id", ID, "client.secret", SECRET, "client.auth", "client_secret_post"));

        assertThat(result.outcome()).as(result.reason()).isEqualTo(Outcome.PASSED);
        assertThat(as.tokenRequests).containsExactly("null subject_token=good&client_id=https%3A%2F%2Fclient.example%2Fa"
                + "&client_secret=a+secret%3A+100%25+%26+more");
        assertThat(String.valueOf(result)).contains("client_id").doesNotContain("a+secret");
    }

    @Test
    void orOnlyNamesItself() throws Exception {
        Server as = new Server(false);
        TestResult result = run(as, GOOD, 200, Map.of("client.id", ID, "client.auth", "none"));

        assertThat(result.outcome()).as(result.reason()).isEqualTo(Outcome.PASSED);
        assertThat(as.tokenRequests).containsExactly("null subject_token=good&client_id=https%3A%2F%2Fclient.example%2Fa");
    }

    @Test
    void aServerThatWantsItsClientsToAuthenticateLeavesATestInapplicable() throws Exception {
        // A refusal the step expects is no finding either: it is the client's, not the subject token's.
        for (int expected : new int[] {200, 400, 401}) {
            Server as = new Server(true);
            TestResult result = run(as, GOOD, expected, Map.of());

            assertThat(result.outcome()).isEqualTo(Outcome.INAPPLICABLE);
            assertThat(result.reason()).contains("invalid_client").contains("client.id").contains("TOUCHSTONE_CLIENT_SECRET");
            assertThat(as.tokenRequests).hasSize(2); // the step's, and the one that asks whose fault it is
        }
    }

    @Test
    void aClientTheServerDoesNotTakeIsTheTargetsToMend() throws Exception {
        TestResult result = run(new Server(true), GOOD, 200, Map.of("client.id", ID, "client.secret", "another"));

        assertThat(result.outcome()).isEqualTo(Outcome.INAPPLICABLE);
        assertThat(result.reason()).contains("for " + ID).contains("client.auth (client_secret_basic)").doesNotContain("another");
    }

    @Test
    void aServerThatBlamesTheClientForABadSubjectTokenIsNotExcused() throws Exception {
        assertThat(run(new Server(false), BAD, 200, Map.of()).outcome()).isEqualTo(Outcome.FAILED);
    }

    @Test
    void theSecretGoesToNoOriginButTheTargets() throws Exception {
        Server as = new Server(true);
        try (StubTarget elsewhere = StubTarget.start(as)) {
            as.issuer = elsewhere.base().toString();
            Map<String, String> client = Map.of("client.id", ID, "client.secret", SECRET);
            TestResult kept = run(as, GOOD, 200, client);

            assertThat(kept.outcome()).isEqualTo(Outcome.INAPPLICABLE);
            assertThat(kept.reason()).contains("was not sent").contains("origins");
            assertThat(as.tokenRequests).containsOnly("null subject_token=good", "null grant_type=" + java.net.URLEncoder.encode(
                    Credentials.TOKEN_EXCHANGE, StandardCharsets.UTF_8));

            Map<String, String> named = new java.util.HashMap<>(client);
            named.put("origins", as.issuer);
            assertThat(run(as, GOOD, 200, named).outcome()).isEqualTo(Outcome.PASSED);
        }
    }

    @Test
    void aClientThatCannotAuthenticateMakesNoRun() {
        assertThatThrownBy(() -> run(new Server(true), GOOD, 200, Map.of("client.id", ID)))
                .isInstanceOf(ProvisioningException.class).hasMessageContaining("TOUCHSTONE_CLIENT_SECRET");
        assertThatThrownBy(() -> run(new Server(true), GOOD, 200, Map.of("client.id", ID, "client.auth", "private_key_jwt")))
                .isInstanceOf(ProvisioningException.class).hasMessageContaining("client_secret_basic, client_secret_post, none");
    }

    private static TestResult run(Server as, String subject, int expected, Map<String, String> properties) throws IOException {
        try (StubTarget storage = StubTarget.start(as)) {
            StepDefinition step = new StepDefinition("ask for a token", "anonymous", false,
                    Templates.JSON.readTree("{\"method\": \"POST\", \"url\": \"${as.tokenEndpoint}\", \"bodyForm\": {\"subject_token\": \""
                            + subject + "\"}}"),
                    Templates.JSON.readTree("{\"statusCode\": " + expected + "}"));
            return Engine.runOne(new Target("stub", storage.base(), "env", properties, Set.of()), definitions, new TestDefinition("engine/client#token", "engine/client", "token",
                Definitions.BASE + "engine/client#token", "ValidationTest", "a token request", "MUST",
                "Proposed", List.of(), List.of("Get"), List.of(), null, List.of(), null, List.of(step),
                Path.of("..", "definitions", "lws10")));
        }
    }

    /**
     * A storage and its authorization server on one origin. It wants a client to authenticate, or it does not and
     * answers invalid_client to a bad subject token, which RFC 8693 section 2.2.2 has as invalid_request.
     */
    private static final class Server implements StubTarget.Handler {

        private final boolean authenticates;
        final List<String> tokenRequests = new CopyOnWriteArrayList<>();
        /** Where the authorization server is; null when it is the storage's own origin. */
        volatile String issuer;

        Server(boolean authenticates) {
            this.authenticates = authenticates;
        }

        @Override
        public boolean handle(com.sun.net.httpserver.HttpExchange exchange) throws IOException {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            String host = "http://" + exchange.getRequestHeaders().getFirst("Host") + "/";
            String as = issuer == null ? host : issuer;
            if (method.equals("POST") && path.equals("/token")) {
                String authorization = exchange.getRequestHeaders().getFirst("Authorization");
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                tokenRequests.add(authorization + " " + body);
                boolean known = !authenticates || (authorization + " " + body).matches("(?s)(Basic aHR0cHMlM0ElMkYlMkZjbGllbnQuZXhhbXBsZSUyRmE6YStzZWNyZXQ.*|.*&client_secret=a\\+secret.*)");
                if (!known || body.contains("subject_token=bad")) {
                    json(exchange, known ? 400 : 401, "{\"error\": \"invalid_client\"}");
                } else if (body.contains("subject_token=good")) {
                    json(exchange, 200, "{\"access_token\": \"opaque\"}");
                } else {
                    json(exchange, 400, "{\"error\": \"invalid_request\"}");
                }
                return true;
            }
            if (method.equals("GET") && path.equals("/prm")) {
                json(exchange, 200, "{\"resource\": \"" + host + "\", \"authorization_servers\": [\"" + as + "\"]}");
                return true;
            }
            if (method.equals("GET") && path.equals("/.well-known/lws-configuration")) {
                json(exchange, 200, "{\"issuer\": \"" + as + "\", \"token_endpoint\": \"" + as + "token\"}");
                return true;
            }
            if (method.equals("GET") && path.endsWith("/")) {
                StubTarget.answer(exchange, 401, Map.of("WWW-Authenticate", "Bearer realm=\"" + host + "\", resource_metadata=\"" + host + "prm\"",
                        "Link", "<" + host + ">; rel=\"https://www.w3.org/ns/lws#storage\""), null);
                return true;
            }
            return false;
        }

        private static void json(com.sun.net.httpserver.HttpExchange exchange, int status, String body) throws IOException {
            StubTarget.answer(exchange, status, Map.of("Content-Type", "application/json"), body);
        }
    }
}

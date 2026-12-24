package com.ebremer.touchstone.core.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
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
import com.nimbusds.jose.jwk.ECKey;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * A resource in a realm of its own gets a token for that realm (EXECUTION.md section 5.2, D-0173), and a storage is
 * given its clock skew before an expired token has to be refused. The stub's storage is one realm and its
 * {@code /service} another.
 */
class RealmsTest {

    private static final ECKey KEY = Jwts.freshEc("as");
    private static Definitions definitions;

    @BeforeAll
    static void load() {
        Set<String> catalog = CatalogRepository.load(Path.of("..", "catalog")).stream()
                .map(Requirement::iri).collect(Collectors.toSet());
        definitions = DefinitionLoader.load(Path.of("..", "definitions"), catalog);
    }

    // ------------------------------------------------------------------ another realm

    @Test
    void aTokenForTheRealmTheChallengeNamesIsPresentedOnce() throws Exception {
        Server server = new Server();
        TestResult result = run(server, true, step("service", null, 200), step("service", null, 200));

        assertThat(result.outcome()).as(result.reason()).isEqualTo(Outcome.PASSED);
        // What the challenge said is remembered: the second step presents that realm's token at once.
        assertThat(server.audiences).containsExactly("storage", "service", "service");
        assertThat(result.steps()).as("the refusal stays in the record").hasSize(3);
        assertThat(result.steps().getFirst().name()).contains("another realm");
    }

    /** Refused for the wrong reason, a faulty token would pass a test it was never put to. */
    @Test
    void aFaultyTokenIsRefusedForItsFaultInThatRealmToo() throws Exception {
        Server server = new Server();
        TestResult result = run(server, true, step("service", "alice-expired", 401));

        assertThat(result.outcome()).as(result.reason()).isEqualTo(Outcome.PASSED);
        assertThat(server.audiences).containsExactly("storage", "service");
    }

    @Test
    void a401ThatNamesTheTokensOwnRealmOrNoneIsJudgedAsItCame() throws Exception {
        for (String realm : List.of("storage", "none")) {
            Server server = new Server();
            server.serviceRealm = realm;
            server.refuseAlways = true;
            TestResult result = run(server, true, step("service", null, 200));

            assertThat(result.outcome()).as(realm).isEqualTo(Outcome.FAILED);
            assertThat(server.audiences).as(realm).containsExactly("storage");
        }
    }

    @Test
    void aRealmThatRefusesItsOwnTokenIsNotAskedAThirdTime() throws Exception {
        Server server = new Server();
        server.refuseAlways = true;
        TestResult result = run(server, true, step("service", null, 200));

        assertThat(result.outcome()).isEqualTo(Outcome.FAILED);
        assertThat(server.audiences).containsExactly("storage", "service");
    }

    @Test
    void aRealmTheRunHasNoTokenForMakesTheTestInapplicable() throws Exception {
        Server anotherServer = new Server();
        anotherServer.serviceAs = "https://as.elsewhere.invalid";
        TestResult elsewhere = run(anotherServer, true, step("service", null, 200));
        assertThat(elsewhere.outcome()).as(elsewhere.reason()).isEqualTo(Outcome.INAPPLICABLE);
        assertThat(elsewhere.reason()).contains("as.elsewhere.invalid").contains("/service-realm");
        assertThat(anotherServer.audiences).containsExactly("storage");

        TestResult fixed = run(new Server(), false, step("service", null, 200));
        assertThat(fixed.outcome()).as(fixed.reason()).isEqualTo(Outcome.INAPPLICABLE);
        assertThat(fixed.reason()).contains("static token").contains("/service-realm");
    }

    @Test
    void unreadableMetadataOfThatRealmDecidesNothing() throws Exception {
        Server server = new Server();
        server.serviceAs = null;
        TestResult result = run(server, true, step("service", null, 200));

        assertThat(result.outcome()).as(result.reason()).isEqualTo(Outcome.CANT_TELL);
        assertThat(result.reason()).contains("protected resource metadata");
    }

    // ------------------------------------------------------------------ a real token, held until it expires

    @Test
    void aStorageMayTakeAnExpiredTokenForAWhile() throws Exception {
        Server server = new Server();
        server.expiry = Instant.now().getEpochSecond() - 100;
        long[] taken = {0};
        server.takesExpired = token -> ++taken[0] == 1; // Its clock skew ends between the first request and the second.
        TestResult result = run(server, false, step("${test.container}", "alice-expired", 401));

        assertThat(result.outcome()).as(result.reason()).isEqualTo(Outcome.PASSED);
        assertThat(taken[0]).as("two requests to see it refused, and the step's").isEqualTo(3);
    }

    @Test
    void aStorageThatTakesItForGoodIsJudgedOnThat() throws Exception {
        Server server = new Server();
        server.expiry = Instant.now().getEpochSecond() - 325;
        server.takesExpired = token -> true;
        TestResult result = run(server, false, step("${test.container}", "alice-expired", 401));

        assertThat(result.outcome()).as(result.reason()).isEqualTo(Outcome.FAILED);
    }

    @Test
    void aTokenThatExpiresTooLateIsNotAwaited() throws Exception {
        Server server = new Server();
        server.expiry = Instant.now().getEpochSecond() + 3600;
        TestResult result = run(server, false, step("${test.container}", "alice-expired", 401));

        assertThat(result.outcome()).isEqualTo(Outcome.INAPPLICABLE);
        assertThat(result.reason()).contains("within 600 s");
    }

    // ------------------------------------------------------------------ how old a token is

    /** The storage's clock may be behind the harness's, so the token is a minute old; it still lives 300 s (5.2). */
    @Test
    void theTokensTheEngineSignsAreAMinuteOld() throws Exception {
        Server server = new Server();
        long before = Instant.now().getEpochSecond();
        run(server, true, step("service", null, 200));
        long after = Instant.now().getEpochSecond();

        assertThat(server.claims).isNotEmpty().allSatisfy(c -> {
            assertThat(c.path("iat").asLong()).isBetween(before - 60, after - 60);
            assertThat(c.path("exp").asLong() - c.path("iat").asLong()).isEqualTo(300);
        });
    }

    @Test
    void aTokenIsReplacedBeforeItRunsOutUnlessItIsAFaultOrStatic() throws Exception {
        try (StubTarget stub = StubTarget.start(new Server())) {
            Target target = new Target("stub", stub.base(), "env", Map.of("as.signingKey", KEY.toJSONString(),
                    "cidUrl.alice", "https://alice.example/"), Set.of("Authentication", "HarnessIssuedTokens"));
            Target fixed = new Target("stub", stub.base(), "env", Map.of("token.alice", expiring(10)), Set.of("Authentication"));
            try (RunSession run = RunSession.open(target, definitions, "minting");
                    RunSession other = RunSession.open(fixed, definitions, "static")) {
                assertThat(run.credentials().runsOut("alice", expiring(29))).isTrue();
                assertThat(run.credentials().runsOut("alice", expiring(-5))).isTrue();
                assertThat(run.credentials().runsOut("alice", expiring(40))).isFalse();
                assertThat(run.credentials().runsOut("alice", "opaque")).isFalse();
                assertThat(run.credentials().runsOut("alice-expired", expiring(-5))).isFalse();
                assertThat(run.credentials().runsOut("anonymous", expiring(-5))).isFalse();
                assertThat(other.credentials().runsOut("alice", expiring(10))).isFalse();
            }
        }
    }

    private static String expiring(int seconds) throws IOException {
        return Jwts.sign(Templates.JSON.readTree("{\"alg\":\"ES256\",\"kid\":\"as\"}"),
                Templates.JSON.readTree("{\"exp\": " + (Instant.now().getEpochSecond() + seconds) + "}"), KEY);
    }

    // ------------------------------------------------------------------

    private static StepDefinition step(String url, String identity, int status) throws IOException {
        return new StepDefinition("read " + url, identity, false,
                Templates.JSON.readTree("{\"method\": \"GET\", \"url\": \"" + url + "\"}"),
                Templates.JSON.readTree("{\"statusCode\": " + status + "}"));
    }

    /** The steps against {@code server}, with the authorization server's key or with a static token for the storage. */
    private static TestResult run(Server server, boolean harnessIssued, StepDefinition... steps) throws IOException {
        try (StubTarget stub = StubTarget.start(server)) {
            String token = Jwts.sign(Templates.JSON.readTree("{\"alg\":\"ES256\",\"typ\":\"at+jwt\",\"kid\":\"as\"}"),
                    Templates.JSON.readTree("{\"aud\": \"" + stub.base() + "storage/\", \"exp\": " + server.expiry + "}"), KEY);
            Target target = harnessIssued
                    ? new Target("stub", stub.base(), "env", Map.of("as.signingKey", KEY.toJSONString(),
                            "cidUrl.alice", "https://alice.example/"), Set.of("Authentication", "HarnessIssuedTokens"))
                    : new Target("stub", stub.base(), "env", Map.of("token.alice", token), Set.of("Authentication"));
            TestDefinition test = new TestDefinition("engine/realms#realm", "engine/realms", "realm",
                    Definitions.BASE + "engine/realms#realm", "ValidationTest", "a realm", "MUST", "Proposed",
                    List.of(), List.of("Authn"), List.of(), null, List.of(), null, List.of(steps),
                    Path.of("..", "definitions", "lws10"));
            return Engine.run(target, definitions, List.of(test), null).results().getFirst();
        }
    }

    /** A storage, a service in a realm of its own, and their authorization server, at one origin. */
    private static final class Server implements StubTarget.Handler {

        /** The realms of the tokens {@code /service} was sent, in order. */
        final List<String> audiences = new CopyOnWriteArrayList<>();
        final List<com.fasterxml.jackson.databind.JsonNode> claims = new CopyOnWriteArrayList<>();
        String serviceRealm = "service-realm";
        /** The authorization server of that realm: this origin when empty, no JSON at all when null. */
        String serviceAs = "";
        boolean refuseAlways;
        long expiry = Instant.now().getEpochSecond() + 300;
        Predicate<String> takesExpired = token -> false;

        @Override
        public boolean handle(com.sun.net.httpserver.HttpExchange exchange) throws IOException {
            String path = exchange.getRequestURI().getPath();
            String host = "http://" + exchange.getRequestHeaders().getFirst("Host");
            String authorization = exchange.getRequestHeaders().getFirst("Authorization");
            if (!exchange.getRequestMethod().equals("GET")) {
                return false;
            }
            Map<String, String> json = Map.of("Content-Type", "application/json");
            if (path.equals("/service")) {
                var claims = Jwts.decode(authorization.substring("Bearer ".length())).claims();
                this.claims.add(claims);
                String audience = (claims.path("aud").isArray() ? claims.path("aud").get(0) : claims.path("aud")).asText();
                audiences.add(audience.endsWith("/storage/") ? "storage" : "service");
                boolean good = !refuseAlways && audience.equals(host + "/" + serviceRealm)
                        && claims.path("exp").asLong() > Instant.now().getEpochSecond();
                if (good) {
                    StubTarget.answer(exchange, 200, Map.of("Content-Type", "text/plain"), "ok");
                } else {
                    challenge(exchange, "none".equals(serviceRealm) ? null
                            : host + "/" + (serviceRealm.equals("storage") ? "storage/" : serviceRealm), host + "/service-metadata");
                }
            } else if (path.equals("/service-metadata")) {
                StubTarget.answer(exchange, 200, json, serviceAs == null ? "not JSON" : metadata(host + "/service-realm",
                        serviceAs.isEmpty() ? host : serviceAs));
            } else if (path.equals("/storage-metadata")) {
                StubTarget.answer(exchange, 200, json, metadata(host + "/storage/", host));
            } else if (path.startsWith("/.well-known/")) {
                StubTarget.answer(exchange, 200, json, "{\"issuer\": \"" + host + "\", \"token_endpoint\": \"" + host + "/token\"}");
            } else if (path.endsWith("/")) {
                if (authorization != null && (expiry > Instant.now().getEpochSecond() || takesExpired.test(authorization))) {
                    StubTarget.answer(exchange, 200, Map.of("Content-Type", "text/plain"), "ok");
                } else {
                    challenge(exchange, host + "/storage/", host + "/storage-metadata");
                }
            } else {
                return false;
            }
            return true;
        }

        private static String metadata(String resource, String server) {
            return "{\"resource\": \"" + resource + "\", \"authorization_servers\": [\"" + server + "\"]}";
        }

        private static void challenge(com.sun.net.httpserver.HttpExchange exchange, String realm, String metadata)
                throws IOException {
            StubTarget.answer(exchange, 401, Map.of("WWW-Authenticate", "Bearer "
                    + (realm == null ? "" : "realm=\"" + realm + "\", ") + "resource_metadata=\"" + metadata + "\""), null);
        }
    }
}

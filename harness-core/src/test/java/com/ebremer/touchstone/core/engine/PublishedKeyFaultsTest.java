package com.ebremer.touchstone.core.engine;

import static org.assertj.core.api.Assertions.assertThat;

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
import com.ebremer.touchstone.core.exec.Target;
import com.ebremer.touchstone.core.results.Outcome;
import com.ebremer.touchstone.core.results.TestResult;
import com.nimbusds.jose.jwk.ECKey;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The HmacWithPublicKey faults on an access token (EXECUTION.md section 5.2, D-0169): the key is the one that the
 * authorization server publishes for the token, so a target that only gives alice a token has them too, and where
 * no public key is published for it the test does not apply.
 */
class PublishedKeyFaultsTest {

    private static final ECKey KEY = Jwts.freshEc("k1");
    private static final ECKey OTHER = Jwts.freshEc("k2");
    private static Definitions definitions;

    @BeforeAll
    static void load() {
        Set<String> catalog = CatalogRepository.load(Path.of("..", "catalog")).stream()
                .map(Requirement::iri).collect(Collectors.toSet());
        definitions = DefinitionLoader.load(Path.of("..", "definitions"), catalog);
    }

    @Test
    void theKeyIsTheOneTheTokensKidNames() throws Exception {
        Server server = new Server("{\"keys\": [" + OTHER.toPublicJWK() + ", " + KEY.toPublicJWK() + "]}");
        String token = token("{\"alg\":\"ES256\",\"kid\":\"k1\"}");

        TestResult result = run(server, token, "alice-hmac-public-key-der");

        assertThat(result.outcome()).as(result.reason()).isEqualTo(Outcome.PASSED);
        assertThat(server.presented).containsExactly("Bearer "
                + Jwts.hmacWithPublicKey(token, KEY.toECPublicKey().getEncoded()));
        assertThat(server.jwksRequests).containsExactly("no Authorization");
    }

    @Test
    void withoutAKidItIsTheOnlyKeyOrTheOneThatVerifies() throws Exception {
        Server server = new Server("{\"keys\": [" + KEY.toPublicJWK() + "]}");
        String token = token("{\"alg\":\"ES256\"}");

        assertThat(run(server, token, "alice-hmac-public-key-der").outcome()).isEqualTo(Outcome.PASSED);
        assertThat(server.presented).containsExactly("Bearer "
                + Jwts.hmacWithPublicKey(token, KEY.toECPublicKey().getEncoded()));

        TestResult two = run(new Server("{\"keys\": [" + OTHER.toPublicJWK() + ", " + KEY.toPublicJWK() + "]}"), token,
                "alice-hmac-public-key-der");
        assertThat(two.outcome()).as(two.reason()).isEqualTo(Outcome.PASSED);

        TestResult neither = run(new Server("{\"keys\": [" + OTHER.toPublicJWK() + ", " + Jwts.freshEc("k3").toPublicJWK() + "]}"),
                token, "alice-hmac-public-key-der");
        assertThat(neither.outcome()).isEqualTo(Outcome.INAPPLICABLE);
    }

    /** Every member as published, in its order, and none of the whitespace. */
    @Test
    void theJwksOwnTextIsTheKeyOfTheJwkForm() throws Exception {
        String x = KEY.getX().toString();
        String y = KEY.getY().toString();
        Server server = new Server("{\n  \"keys\": [\n    {\n      \"use\": \"sig\",\n      \"y\": \"" + y
                + "\",\n      \"kid\": \"k1\",\n      \"crv\": \"P-256\",\n      \"x\": \"" + x + "\",\n      \"kty\": \"EC\",\n"
                + "      \"x-note\": \"a b\"\n    }\n  ]\n}\n");
        String token = token("{\"alg\":\"ES256\",\"kid\":\"k1\"}");

        assertThat(run(server, token, "alice-hmac-public-key-jwk").outcome()).isEqualTo(Outcome.PASSED);
        assertThat(server.presented).containsExactly("Bearer " + Jwts.hmacWithPublicKey(token,
                ("{\"use\":\"sig\",\"y\":\"" + y + "\",\"kid\":\"k1\",\"crv\":\"P-256\",\"x\":\"" + x
                        + "\",\"kty\":\"EC\",\"x-note\":\"a b\"}").getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void withNoPublicKeyForTheTokenTheTestDoesNotApply() throws Exception {
        String token = token("{\"alg\":\"ES256\",\"kid\":\"k1\"}");
        String keys = "{\"keys\": [" + KEY.toPublicJWK() + "]}";

        assertInapplicable(run(new Server("{\"keys\": [" + OTHER.toPublicJWK() + "]}"), token, "alice-hmac-public-key"),
                "has none for kid k1");
        assertInapplicable(run(new Server("{\"keys\": [{\"kty\":\"oct\",\"kid\":\"k1\",\"k\":\"c2VjcmV0\"}]}"), token,
                "alice-hmac-public-key-jwk"), "is not public");
        assertInapplicable(run(new Server(null), token, "alice-hmac-public-key"), "has no jwks_uri");
        assertInapplicable(run(new Server(keys), "opaque-token", "alice-hmac-public-key"), "is not a JWS");
    }

    @Test
    void anUnreadableJwksDecidesNothing() throws Exception {
        TestResult result = run(new Server("not JSON"), token("{\"alg\":\"ES256\",\"kid\":\"k1\"}"), "alice-hmac-public-key");

        assertThat(result.outcome()).isEqualTo(Outcome.CANT_TELL);
        assertThat(result.reason()).contains("cannot read the JWKS");
    }

    private static void assertInapplicable(TestResult result, String reason) {
        assertThat(result.outcome()).as(result.reason()).isEqualTo(Outcome.INAPPLICABLE);
        assertThat(result.reason()).contains(reason);
    }

    private static String token(String header) throws IOException {
        return Jwts.sign(Templates.JSON.readTree(header), Templates.JSON.readTree("{\"sub\":\"https://a.example/\"}"), KEY);
    }

    /** One step as {@code identity} at a target that only has a token for alice. */
    private static TestResult run(Server server, String token, String identity) throws IOException {
        try (StubTarget stub = StubTarget.start(server)) {
            StepDefinition step = new StepDefinition("probe", identity, false,
                    Templates.JSON.readTree("{\"method\": \"GET\", \"url\": \"probe\"}"),
                    Templates.JSON.readTree("{\"statusCode\": 200}"));
            TestDefinition probe = new TestDefinition("engine/keys#probe", "engine/keys", "probe",
                    Definitions.BASE + "engine/keys#probe", "ValidationTest", "a token is presented", "MUST", "Proposed",
                    List.of(), List.of("Authn"), List.of(), null, List.of(), null, List.of(step),
                    Path.of("..", "definitions", "lws10"));
            Target target = new Target("stub", stub.base(), "env", Map.of("token.alice", token), Set.of("Authentication"));
            return Engine.run(target, definitions, List.of(probe), null).results().getFirst();
        }
    }

    /** A storage and its authorization server at one origin, which publishes {@code jwks}, or no jwks_uri. */
    private static final class Server implements StubTarget.Handler {

        private final String jwks;
        final List<String> presented = new CopyOnWriteArrayList<>();
        final List<String> jwksRequests = new CopyOnWriteArrayList<>();

        Server(String jwks) {
            this.jwks = jwks;
        }

        @Override
        public boolean handle(com.sun.net.httpserver.HttpExchange exchange) throws IOException {
            String path = exchange.getRequestURI().getPath();
            String host = "http://" + exchange.getRequestHeaders().getFirst("Host");
            String authorization = exchange.getRequestHeaders().getFirst("Authorization");
            Map<String, String> json = Map.of("Content-Type", "application/json");
            if (!exchange.getRequestMethod().equals("GET")) {
                return false;
            }
            if (path.equals("/probe")) {
                presented.add(authorization);
                StubTarget.answer(exchange, 200, Map.of("Content-Type", "text/plain"), "ok");
            } else if (path.equals("/jwks")) {
                jwksRequests.add(authorization == null ? "no Authorization" : authorization);
                StubTarget.answer(exchange, 200, json, jwks);
            } else if (path.startsWith("/.well-known/oauth-protected-resource")) {
                StubTarget.answer(exchange, 200, json, "{\"resource\": \"" + host
                        + path.substring("/.well-known/oauth-protected-resource".length()) + "\", \"authorization_servers\": [\""
                        + host + "\"]}");
            } else if (path.startsWith("/.well-known/")) {
                StubTarget.answer(exchange, 200, json, "{\"issuer\": \"" + host + "\", \"token_endpoint\": \"" + host + "/token\""
                        + (jwks == null ? "" : ", \"jwks_uri\": \"" + host + "/jwks\"") + "}");
            } else if (path.endsWith("/")) {
                StubTarget.answer(exchange, 401, Map.of("WWW-Authenticate", "Bearer resource_metadata=\"" + host
                        + "/.well-known/oauth-protected-resource" + path + "\"", "Link", "<" + host
                        + "/storage/>; rel=\"https://www.w3.org/ns/lws#storage\""), null);
            } else {
                return false;
            }
            return true;
        }
    }
}

package com.ebremer.touchstone.core.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.ebremer.touchstone.core.catalog.CatalogRepository;
import com.ebremer.touchstone.core.catalog.Requirement;
import com.ebremer.touchstone.core.definitions.DefinitionLoader;
import com.ebremer.touchstone.core.definitions.Definitions;
import com.ebremer.touchstone.core.exec.ProvisioningException;
import com.ebremer.touchstone.core.exec.Target;
import com.fasterxml.jackson.databind.JsonNode;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Where the fixture host serves what it mints (EXECUTION.md section 5.3, D-0091): a document
 * whose keys are new each run is served at a URL that names the run, so a verifier's cached copy
 * of an earlier run's document never stands for the current one; what targets configure stays
 * where it was.
 */
class FixtureDocumentsTest {

    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static Definitions definitions;

    @BeforeAll
    static void load() {
        Set<String> catalog = CatalogRepository.load(Path.of("..", "catalog")).stream()
                .map(Requirement::iri).collect(Collectors.toSet());
        definitions = DefinitionLoader.load(Path.of("..", "definitions"), catalog);
    }

    @Test
    void documentsWithPerRunKeysAreServedAtUrlsUniqueToTheRun() throws Exception {
        try (StubTarget storage = StubTarget.start(exchange -> false)) {
            String fixtures = "http://127.0.0.1:" + freePort() + "/";
            Target target = new Target("stub", storage.base(), "env",
                    Map.of("fixtures.baseUrl", fixtures, "cidUrl.alice", fixtures + "agents/alice"),
                    Set.of("ReachableFixtures"));

            Map<String, JsonNode> first;
            String firstKey;
            try (RunSession run = RunSession.open(target, definitions, "run-one")) {
                first = run.credentials().fixtureDocuments(new Scope(run, null));
                firstKey = first.get("agents/run-one/cid").path("authentication").path(0).path("publicKeyJwk").toString();
                assertThat(status(fixtures + "agents/run-one/cid")).isEqualTo(200);
                assertThat(status(fixtures + "agents/cid")).isEqualTo(404);
            }
            Map<String, JsonNode> second;
            try (RunSession run = RunSession.open(target, definitions, "run-two")) {
                second = run.credentials().fixtureDocuments(new Scope(run, null));
                assertThat(status(fixtures + "agents/run-two/cid")).isEqualTo(200);
                assertThat(status(fixtures + "agents/run-one/cid")).isEqualTo(404);
            }

            // The six controlled identifier documents carry the run's key, so each names its run.
            Set<String> cid = first.keySet().stream().filter(p -> p.contains("cid")).collect(Collectors.toSet());
            assertThat(cid).hasSize(6).allMatch(p -> p.startsWith("agents/run-one/cid"));
            assertThat(second.keySet().stream().filter(p -> p.contains("cid")))
                    .hasSize(6).allMatch(p -> p.startsWith("agents/run-two/cid"));
            JsonNode doc = second.get("agents/run-two/cid");
            assertThat(doc.path("id").asText()).isEqualTo(fixtures + "agents/run-two/cid");
            assertThat(doc.path("authentication").path(0).path("id").asText()).startsWith(fixtures + "agents/run-two/cid#");
            assertThat(doc.path("authentication").path(0).path("publicKeyJwk").toString()).isNotEqualTo(firstKey);

            // What a target configures stays put: the OpenID Provider's issuer, discovery and JWKS,
            // and the OpenID subject's document, which carries no key. alice is configured, not hosted.
            for (Map<String, JsonNode> docs : java.util.List.of(first, second)) {
                assertThat(docs).containsKeys("agents/oidc", "op/.well-known/openid-configuration", "op/jwks",
                        "rogue-op/.well-known/openid-configuration", "rogue-op/jwks");
                assertThat(docs.get("op/.well-known/openid-configuration").path("issuer").asText()).isEqualTo(fixtures + "op");
                assertThat(docs.get("agents/oidc").path("service").path(0).path("serviceEndpoint").asText())
                        .isEqualTo(fixtures + "op");
                assertThat(docs).doesNotContainKey("agents/alice");
            }
        }
    }

    /** The provider's JWKS is the same in every run when the target pins its key, and new in each otherwise (D-0166). */
    @Test
    void aTargetMayPinTheOpenIdProvidersKey() throws Exception {
        ECKey key = new ECKeyGenerator(Curve.P_256).generate();
        ECKey named = new ECKey.Builder(key).keyID("mine").keyUse(KeyUse.ENCRYPTION).build();
        assertThat(jwks("op", null, "run-one")).isNotEqualTo(jwks("op", null, "run-two"));

        JsonNode pinned = jwks("op", key.toJSONString(), "run-one");
        assertThat(jwks("op", key.toJSONString(), "run-two")).isEqualTo(pinned);
        // The public half only, in the form a fresh key has: nothing else of the JWK given is published.
        JsonNode published = pinned.path("keys").path(0);
        assertThat(pinned.path("keys")).hasSize(1);
        assertThat(published.properties()).extracting(Map.Entry::getKey)
                .containsExactlyInAnyOrder("kty", "crv", "x", "y", "kid", "alg");
        assertThat(published.path("x").asText()).isEqualTo(key.getX().toString());
        assertThat(published.path("y").asText()).isEqualTo(key.getY().toString());
        assertThat(published.path("kid").asText()).isEqualTo(key.computeThumbprint().toString());

        JsonNode withKid = jwks("op", named.toJSONString(), "run-one").path("keys").path(0);
        assertThat(withKid.path("kid").asText()).isEqualTo("mine");
        assertThat(withKid.has("use")).isFalse();
        // The provider nobody names never signs with it.
        assertThat(jwks("rogue-op", key.toJSONString(), "run-one").toString()).doesNotContain(key.getX().toString());
    }

    /** Without this the fixture host would serve nothing, and the CID suite's tests would fail with the rest. */
    @Test
    void anUnusablePinnedKeyStopsTheRunAndIsNotRepeated() throws Exception {
        ECKey key = new ECKeyGenerator(Curve.P_256).generate();
        for (String wrong : java.util.List.of("", "secret", "{\"kty\": \"EC\", \"d\": \"secret\"}",
                key.toPublicJWK().toJSONString(), new ECKeyGenerator(Curve.P_384).generate().toJSONString(),
                new RSAKeyGenerator(2048).generate().toJSONString())) {
            assertThatThrownBy(() -> jwks("op", wrong, "run-one")).as(wrong).isInstanceOf(ProvisioningException.class)
                    .hasMessage("target 'stub': its oidc.opKey is a private P-256 JWK, and the value given is not one")
                    .hasNoCause();
        }
    }

    /** What the fixture host of a run serves as the JWKS of the provider at {@code path}. */
    private static JsonNode jwks(String path, String opKey, String runId) throws IOException {
        try (StubTarget storage = StubTarget.start(exchange -> false)) {
            Map<String, String> properties = new java.util.HashMap<>(
                    Map.of("fixtures.baseUrl", "http://127.0.0.1:" + freePort() + "/"));
            if (opKey != null) {
                properties.put("oidc.opKey", opKey);
            }
            Target target = new Target("stub", storage.base(), "env", properties, Set.of("ReachableFixtures"));
            try (RunSession run = RunSession.open(target, definitions, runId)) {
                return run.credentials().fixtureDocuments(new Scope(run, null)).get(path + "/jwks");
            }
        }
    }

    @Test
    void aRunIdMustBeSafeInAUrl() throws Exception {
        try (StubTarget storage = StubTarget.start(exchange -> false)) {
            Target target = new Target("stub", storage.base(), "env", Map.of(), Set.of());
            assertThatThrownBy(() -> RunSession.open(target, definitions, "a/b"))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    private static int status(String url) throws IOException, InterruptedException {
        return HTTP.send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.discarding())
                .statusCode();
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}

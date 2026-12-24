package com.ebremer.touchstone.fixtures.definitions;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.ebremer.touchstone.core.catalog.CatalogRepository;
import com.ebremer.touchstone.core.catalog.Requirement;
import com.ebremer.touchstone.core.definitions.DefinitionLoader;
import com.ebremer.touchstone.core.definitions.Definitions;
import com.ebremer.touchstone.core.engine.Engine;
import com.ebremer.touchstone.core.exec.Target;
import com.ebremer.touchstone.core.results.Outcome;
import com.ebremer.touchstone.core.results.Results;
import com.ebremer.touchstone.core.results.TestResult;
import com.ebremer.touchstone.fixtures.as.RefAuthorizationServer;
import com.ebremer.touchstone.fixtures.lws.Choice;
import com.ebremer.touchstone.fixtures.lws.RefLwsServer;
import com.ebremer.touchstone.fixtures.ssi.Base58;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Definitions against a deployment whose authorization server's key the harness does not have, as a real target's
 * is not: its agents exchange a did:key credential for their tokens, or have a static one (EXECUTION.md section 5.2).
 * Every other self-test runs with tokens the harness mints.
 */
class CredentialsSelfTest {

    private static final Set<String> IN_THE_SERVICES_REALM = Set.of("notification-service-challenge", "subscription-create",
            "subscription-unreadable-topic-refused", "notification-delivered-create", "move-notification",
            "webhook-subscription-listed", "webhook-subscription-get-delete");

    private static Definitions definitions;

    @BeforeAll
    static void load() {
        Set<String> catalog = CatalogRepository.load(Path.of("..", "catalog")).stream()
                .map(Requirement::iri).collect(Collectors.toSet());
        definitions = DefinitionLoader.load(Path.of("..", "definitions"), catalog);
    }

    /** The token request names the URL that answered 401, and the token it gets is for that URL's realm. */
    @Test
    void anExchangedCredentialServesARealmOfTheServicesOwn() throws Exception {
        ECKey alice = new ECKeyGenerator(Curve.P_256).generate();
        ECKey bob = new ECKeyGenerator(Curve.P_256).generate();
        try (RefAuthorizationServer as = RefAuthorizationServer.start(0);
                RefLwsServer storage = RefLwsServer.startSecured(0, as, did(alice))) {
            storage.choose(Choice.NOTIFICATIONS_IN_A_REALM_OF_THEIR_OWN);
            Collection<TestResult> results = run(storage.baseUri(),
                    Map.of("didkey.jwk.alice", alice.toJSONString(), "didkey.jwk.bob", bob.toJSONString()), IN_THE_SERVICES_REALM);

            assertThat(results).as(details(results)).allMatch(r -> r.outcome() == Outcome.PASSED);
        }
    }

    @Test
    void aStaticTokenDoesNotAndTheReportSaysWhy() throws Exception {
        String agent = "https://alice.example/";
        try (RefAuthorizationServer as = RefAuthorizationServer.start(0);
                RefLwsServer storage = RefLwsServer.startSecured(0, as, agent)) {
            storage.choose(Choice.NOTIFICATIONS_IN_A_REALM_OF_THEIR_OWN);
            String other = "https://bob.example/";
            Collection<TestResult> results = run(storage.baseUri(), Map.of("cidUrl.alice", agent, "cidUrl.bob", other,
                    "token.alice", as.issue(agent, "touchstone", storage.audience(), Duration.ofMinutes(5)),
                    "token.bob", as.issue(other, "touchstone", storage.audience(), Duration.ofMinutes(5))),
                    Set.of("subscription-create", "notification-service-challenge", "webhook-subscription-listed"));

            assertThat(results).as(details(results)).allMatch(r -> r.outcome() == Outcome.INAPPLICABLE)
                    .allMatch(r -> r.reason().contains(storage.notificationRealm()));
        }
    }

    /**
     * With static tokens the engine learns the authorization server from the first test that needs it. The token
     * requests of the tests after it name something that is there all the same, not that test's container (D-0180).
     * One test runs at a time, so that each finds the container of the one before gone.
     */
    @Test
    void aTokenRequestNamesWhatIsThereForTheWholeRun() throws Exception {
        String agent = "https://alice.example/";
        try (RefAuthorizationServer as = RefAuthorizationServer.start(0);
                RefLwsServer storage = RefLwsServer.startSecured(0, as, agent)) {
            as.choose(RefAuthorizationServer.Choice.RESOURCES_LOOKED_UP);
            Collection<TestResult> results = run(storage.baseUri(), Map.of("cidUrl.alice", agent, "parallelism", "1",
                    "token.alice", as.issue(agent, "touchstone", storage.audience(), Duration.ofMinutes(5))),
                    Set.of("authz-server-metadata-well-known", "authz-token-exchange-valid", "authn-cid-valid-credential",
                            "authn-cid-didkey-valid-credential", "authn-oidc-valid-id-token"));

            assertThat(results).as(details(results)).allMatch(r -> r.outcome() == Outcome.PASSED);
        }
    }

    /** The token is past its exp, and the storage takes it for some seconds more: that is a clock skew, and no finding. */
    @Test
    void anExpiredTokenIsGivenTheStoragesClockSkew() throws Exception {
        String agent = "https://alice.example/";
        try (RefAuthorizationServer as = RefAuthorizationServer.start(0);
                RefLwsServer storage = RefLwsServer.startSecured(0, as, agent)) {
            storage.choose(Choice.CLOCK_SKEW_OF_FIVE_MINUTES);
            Collection<TestResult> results = run(storage.baseUri(), Map.of("cidUrl.alice", agent,
                    "token.alice", as.issue(agent, "touchstone", storage.audience(), Duration.ofSeconds(-275))),
                    Set.of("authz-expired-token-rejected"));

            assertThat(results).as(details(results)).allMatch(r -> r.outcome() == Outcome.PASSED);
        }
    }

    private static Collection<TestResult> run(URI storage, Map<String, String> credentials, Set<String> names) throws IOException {
        Map<String, String> properties = new HashMap<>(credentials);
        try (ServerSocket free = new ServerSocket(0)) {
            properties.put("fixtures.baseUrl", "http://localhost:" + free.getLocalPort() + "/");
        }
        Target target = new Target("credentials", storage, "env", properties, Set.of("Authentication", "ReachableFixtures"));
        Collection<TestResult> results = Engine.run(target, definitions,
                definitions.tests().stream().filter(t -> names.contains(t.name())).toList(), Engine.ProgressListener.NONE).results();
        assertThat(results).hasSize(names.size());
        return results;
    }

    /** The did:key of a P-256 key: the multicodec p256-pub, 0x1200 as a varint, then the compressed point. */
    private static String did(ECKey key) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bytes.writeBytes(new byte[] {(byte) 0x80, 0x24, (byte) (key.getY().decodeToBigInteger().testBit(0) ? 3 : 2)});
        bytes.writeBytes(key.getX().decode());
        return "did:key:z" + Base58.encode(bytes.toByteArray());
    }

    private static String details(Collection<TestResult> results) {
        return results.stream().map(r -> r.outcome() + ": " + Results.describe(r)).collect(Collectors.joining("\n\n"));
    }
}

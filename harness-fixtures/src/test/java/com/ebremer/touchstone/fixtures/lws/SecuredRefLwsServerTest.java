package com.ebremer.touchstone.fixtures.lws;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;

import com.ebremer.touchstone.fixtures.as.AccessTokens;
import com.ebremer.touchstone.fixtures.as.RefAuthorizationServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Direct HTTP checks of secured mode, including the temporal cases (key rotation
 * mid-session) that don't fit a declarative manifest.
 */
class SecuredRefLwsServerTest {

    private static RefAuthorizationServer issuer;
    private static RefLwsServer storage;
    private static AccessTokens tokens;
    private static HttpClient http;
    private static URI aliceContainer;

    @BeforeAll
    static void start() throws Exception {
        issuer = RefAuthorizationServer.start(0);
        storage = RefLwsServer.startSecured(0, issuer, "alice");
        tokens = new AccessTokens(issuer, storage.baseUri().toString());
        http = HttpClient.newHttpClient();
        // alice creates a container she owns
        HttpResponse<Void> created = http.send(HttpRequest.newBuilder(storage.baseUri())
                .POST(HttpRequest.BodyPublishers.noBody())
                .header("Link", "<https://www.w3.org/ns/lws#Container>; rel=\"type\"")
                .header("Slug", "alice-space")
                .header("Authorization", "Bearer " + tokens.valid("alice"))
                .build(), HttpResponse.BodyHandlers.discarding());
        aliceContainer = storage.baseUri().resolve(created.headers().firstValue("Location").orElseThrow());
    }

    @AfterAll
    static void stop() {
        storage.close();
        issuer.close();
    }

    @Test
    void anonymousRequestGets401WithConformingChallenge() throws Exception {
        HttpResponse<Void> r = get(aliceContainer, null);
        assertThat(r.statusCode()).isEqualTo(401);
        String challenge = r.headers().firstValue("WWW-Authenticate").orElseThrow();
        // RFC 9728 section 3.1: the well-known string between the authority and the path.
        String metadata = storage.baseUri().resolve(RefLwsServer.PROTECTED_RESOURCE_METADATA
                + aliceContainer.getRawPath()).toString();
        assertThat(challenge).startsWith("Bearer ").contains("resource_metadata=\"" + metadata + "\"")
                .contains("realm=\"" + storage.audience() + "\"").doesNotContain("as_uri=");
        assertThat(r.headers().allValues("Link")).anyMatch(l -> l.contains("rel=\"https://www.w3.org/ns/lws#storage\""));

        HttpResponse<String> prm = http.send(HttpRequest.newBuilder(URI.create(metadata)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(prm.statusCode()).isEqualTo(200);
        assertThat(prm.body()).contains("\"resource\":\"" + aliceContainer + "\"")
                .contains("\"authorization_servers\":[\"" + issuer.issuer() + "\"]");
    }

    /** RFC 9068 section 4: "reject tokens carrying any other value", so an ID Token is no access token. */
    @Test
    void aTokenThatDoesNotSayItIsAnAccessTokenIsRefused() throws Exception {
        com.nimbusds.jwt.JWTClaimsSet claims = com.nimbusds.jwt.SignedJWT.parse(tokens.valid("alice")).getJWTClaimsSet();
        for (String type : new String[] {"at+jwt", "application/at+jwt", "AT+JWT", "JWT", "id_token+jwt", "", null}) {
            var header = new com.nimbusds.jose.JWSHeader.Builder(com.nimbusds.jose.JWSAlgorithm.RS256)
                    .keyID(issuer.currentKey().getKeyID());
            if (type != null) {
                header.type(new com.nimbusds.jose.JOSEObjectType(type));
            }
            var token = new com.nimbusds.jwt.SignedJWT(header.build(), claims);
            token.sign(new com.nimbusds.jose.crypto.RSASSASigner(issuer.currentKey()));
            HttpResponse<Void> r = get(aliceContainer, token.serialize());
            boolean says = type != null && type.toLowerCase(java.util.Locale.ROOT).endsWith("at+jwt");
            assertThat(r.statusCode()).as("typ " + type).isEqualTo(says ? 200 : 401);
        }
    }

    @Test
    void validOwnerTokenGrantsAccess() throws Exception {
        assertThat(get(aliceContainer, tokens.valid("alice")).statusCode()).isEqualTo(200);
    }

    @Test
    void brokenTokensAllGet401() throws Exception {
        assertThat(get(aliceContainer, tokens.expired("alice")).statusCode()).isEqualTo(401);
        assertThat(get(aliceContainer, tokens.wrongAudience("alice")).statusCode()).isEqualTo(401);
        assertThat(get(aliceContainer, tokens.wrongIssuer("alice")).statusCode()).isEqualTo(401);
        assertThat(get(aliceContainer, tokens.badSignature("alice")).statusCode()).isEqualTo(401);
        assertThat(get(aliceContainer, tokens.unknownKey("alice")).statusCode()).isEqualTo(401);
        assertThat(get(aliceContainer, tokens.algNone("alice")).statusCode()).isEqualTo(401);

        HttpResponse<Void> expired = get(aliceContainer, tokens.expired("alice"));
        assertThat(expired.headers().firstValue("WWW-Authenticate").orElseThrow())
                .contains("error=\"invalid_token\"");
    }

    @Test
    void validNonOwnerGets403NotConfusedWith401() throws Exception {
        assertThat(get(aliceContainer, tokens.valid("bob")).statusCode()).isEqualTo(403);
    }

    @Test
    void keyRotatedMidSessionInvalidatesPreviouslyValidToken() throws Exception {
        try (RefAuthorizationServer rotating = RefAuthorizationServer.start(0);
             RefLwsServer secured = RefLwsServer.startSecured(0, rotating, "alice")) {
            AccessTokens issued = new AccessTokens(rotating, secured.baseUri().toString());
            String token = issued.valid("alice");
            // alice creates her space with the token, proving it is valid now
            HttpResponse<Void> created = http.send(HttpRequest.newBuilder(secured.baseUri())
                    .POST(HttpRequest.BodyPublishers.noBody())
                    .header("Link", "<https://www.w3.org/ns/lws#Container>; rel=\"type\"")
                    .header("Slug", "space")
                    .header("Authorization", "Bearer " + token)
                    .build(), HttpResponse.BodyHandlers.discarding());
            URI space = secured.baseUri().resolve(created.headers().firstValue("Location").orElseThrow());
            assertThat(get(space, token).statusCode()).isEqualTo(200);

            rotating.rotateKeys();

            // the same token no longer validates against the rotated JWKS
            assertThat(get(space, token).statusCode()).isEqualTo(401);
        }
    }

    private static HttpResponse<Void> get(URI uri, String token) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(uri).header("Accept", "application/ld+json; profile=\"https://www.w3.org/ns/lws/v1\"");
        if (token != null) {
            b.header("Authorization", "Bearer " + token);
        }
        return http.send(b.build(), HttpResponse.BodyHandlers.discarding());
    }
}

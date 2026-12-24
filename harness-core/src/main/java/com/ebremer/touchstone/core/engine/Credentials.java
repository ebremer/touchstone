package com.ebremer.touchstone.core.engine;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.text.ParseException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.ebremer.touchstone.core.definitions.IdentityDefinition;
import com.ebremer.touchstone.core.engine.Http.Req;
import com.ebremer.touchstone.core.engine.Http.Resp;
import com.ebremer.touchstone.core.exec.ProvisioningException;
import com.ebremer.touchstone.core.exec.Target;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.RSAKey;

/**
 * Identities and credentials (EXECUTION.md section 5): where each identity's access token
 * comes from, the single defect a fault identity adds, and the subject credentials minted for
 * the authentication suites. One instance per run; keys generated here live for the run.
 *
 * <p>Target properties it reads, all optional:
 * <ul>
 *   <li>{@code as.signingKey}: the authorization server's private JWK, for HarnessIssuedTokens;
 *       {@code as.clientId}: the {@code client_id} its tokens carry (default {@code touchstone});</li>
 *   <li>{@code token.<name>}, or the environment variable {@code TOUCHSTONE_TOKEN_<NAME>}: a
 *       static access token;</li>
 *   <li>{@code cidUrl.<name>}, or {@code TOUCHSTONE_CID_URL_<NAME>}: the identity's CID URL, its
 *       agent IRI. The names before format 0.15.0, {@code webid.<name>} and
 *       {@code TOUCHSTONE_WEBID_<NAME>}, are still read when the new ones are unset;</li>
 *   <li>{@code didkey.jwk.<name>}: a P-256 private JWK. For alice or bob, a subject credential
 *       the engine exchanges for their access token (5.2, item 2); for {@code didkey}, the
 *       pinned key (5.3);</li>
 *   <li>{@code saml.idpKey} (an RSA private JWK) and {@code saml.idpCertificate} (PEM): the
 *       harness identity provider the target trusts (SamlTrust);</li>
 *   <li>{@code oidc.opKey}: a P-256 private JWK, the key the harness OpenID Provider signs with in
 *       every run, in place of a new one for each (5.3, D-0166).</li>
 * </ul>
 */
final class Credentials {

    static final String HARNESS_ISSUED = "HarnessIssuedTokens";
    static final String TOKEN_EXCHANGE = "urn:ietf:params:oauth:grant-type:token-exchange";
    private static final String JWT_TOKEN_TYPE = "urn:ietf:params:oauth:token-type:jwt";

    private final RunSession run;
    private final Target target;
    private final Lazy<ECKey> didkeyKey;
    private final Lazy<ECKey> cidKey;
    private final Lazy<ECKey> opKey;
    private final Lazy<ECKey> rogueOpKey;
    private final Lazy<JWK> asKey;
    private final Lazy<RSAKey> samlKey;
    private final Map<String, Exchanged> exchanged = new ConcurrentHashMap<>();
    /** The realms beside the storage's that the run gets tokens for, by their URI. */
    private final Map<String, Realm> realms = new ConcurrentHashMap<>();
    /** Which of them a URL is in; a URL not here is taken to be in the storage's. */
    private final Map<String, Realm> realmOf = new ConcurrentHashMap<>();

    /**
     * A protection space of the target's beside the one its containers are in, such as a notification service's
     * (5.2): its realm URI, which a token's {@code aud} must include there, and the URL that answered 401 with it, which
     * is the {@code resource} of a token request.
     */
    record Realm(String uri, URI resource) {
    }

    /** An access token obtained by token exchange, and when to stop using it. */
    private record Exchanged(String token, long refreshAfter) {
    }

    Credentials(RunSession run) {
        this.run = run;
        this.target = run.target();
        String shortId = UUID.randomUUID().toString().substring(0, 8);
        this.didkeyKey = new Lazy<>(() -> pinnedOrFresh("didkey", null));
        this.cidKey = new Lazy<>(() -> Jwts.freshEc("key-" + shortId));
        ECKey pinned = pinnedOpKey(target);
        this.opKey = new Lazy<>(() -> pinned != null ? pinned : Jwts.freshEc("op-" + shortId));
        this.rogueOpKey = new Lazy<>(() -> Jwts.freshEc("rogue-" + shortId));
        this.asKey = new Lazy<>(this::parseAsKey);
        this.samlKey = new Lazy<>(this::parseSamlKey);
    }

    // ------------------------------------------------------------------ identities

    IdentityDefinition identity(String name) {
        return run.definitions().identity(name)
                .orElseThrow(() -> Unresolvable.cantTell("identity " + name + " is not registered"));
    }

    /**
     * The credential an identity mints. A CID-suite identity with no {@code cidUrl} template has
     * a DID subject, a did:key the engine derives from its key, rather than a document the
     * harness hosts (section 5.3).
     */
    private static String suite(IdentityDefinition id) {
        String s = id.suite() == null ? "" : id.suite();
        if (s.contains("ssi-cid")) {
            return id.cidUrl() == null ? "didkey" : "cid";
        }
        if (s.contains("openid")) {
            return "oidc";
        }
        if (s.contains("saml")) {
            return "saml";
        }
        throw Unresolvable.cantTell("identity " + id.name() + " names no suite the engine knows: " + id.suite());
    }

    /**
     * {@code ${identity.<name>.cidUrl}}, or {@code ${identity.<name>.webid}} as it was named before
     * format 0.15.0: the identity's CID URL, its agent IRI (section 5).
     */
    String cidUrl(String name, Scope scope) {
        IdentityDefinition id = identity(name);
        if (id.basis() != null) {
            return cidUrl(id.basis(), scope);
        }
        switch (id.kind()) {
            case IdentityDefinition.NO_CREDENTIAL:
                return RunSession.FOAF_AGENT;
            case IdentityDefinition.STORAGE_ACCESS_TOKEN: {
                String configured = setting("cidUrl." + name, "TOUCHSTONE_CID_URL_");
                if (configured == null) {
                    configured = setting("webid." + name, "TOUCHSTONE_WEBID_"); // before format 0.15.0
                }
                if (configured != null) {
                    return configured;
                }
                if (target.properties().containsKey("didkey.jwk." + name)) {
                    return DidKeys.did(pinnedOrFresh(name, null));
                }
                throw Unresolvable.inapplicable("no CID URL for " + name + ": set cidUrl." + name
                        + " or TOUCHSTONE_CID_URL_" + envName(name));
            }
            default: {
                if (suite(id).equals("didkey")) {
                    return DidKeys.did(didkeyKey.get());
                }
                if (id.cidUrl() == null) {
                    throw Unresolvable.cantTell("identity " + name + " defines no cidUrl");
                }
                return Templates.expand(id.cidUrl(), scope);
            }
        }
    }

    // ------------------------------------------------------------------ access tokens (5.2)

    /** Whether a request made as {@code name} carries no credential whatever the target is. */
    boolean isAnonymous(String name) {
        return identity(name).kind().equals(IdentityDefinition.NO_CREDENTIAL);
    }

    /**
     * The access token a request made as {@code name} carries, or empty for none: anonymous,
     * and alice or bob on a target that does not enforce authentication.
     *
     * @param realm the realm the token is for, or null for the storage's, {@code ${as.realm}}
     */
    Optional<String> accessToken(String name, Scope scope, Realm realm) {
        IdentityDefinition id = identity(name);
        if (id.kind().equals(IdentityDefinition.NO_CREDENTIAL)) {
            return Optional.empty();
        }
        if (!id.kind().equals(IdentityDefinition.STORAGE_ACCESS_TOKEN)) {
            throw Unresolvable.cantTell(name + " is a " + id.kind() + ", which cannot act on the storage");
        }
        if (id.basis() == null) {
            return baseToken(name, scope, realm);
        }
        String fault = id.fault();
        switch (fault) {
            case "SignatureCorrupted", "AlgNone", "UnknownKeyId",
                    "HmacWithPublicKey", "HmacWithPublicKeyDer", "HmacWithPublicKeyJwk" -> {
                String real = baseToken(id.basis(), scope, realm).orElseThrow(() -> Unresolvable.inapplicable(
                        name + " needs a real " + id.basis() + " token to derive " + fault + " from, and the target"
                                + " gives none"));
                try {
                    return Optional.of(switch (fault) {
                        case "SignatureCorrupted" -> Jwts.corruptSignature(real);
                        case "AlgNone" -> Jwts.algNone(real);
                        case "UnknownKeyId" -> Jwts.resignWithUnknownKey(real);
                        default -> hmacWithPublishedKey(real, fault, name, scope);
                    });
                } catch (IllegalArgumentException e) {
                    throw Unresolvable.inapplicable(id.basis() + "'s token is not a JWS, so " + fault
                            + " cannot be derived from it: " + e.getMessage());
                }
            }
            case "Expired" -> {
                if (harnessIssued()) {
                    return Optional.of(mint(cidUrl(id.basis(), scope), fault, scope, realm));
                }
                return Optional.of(waitForExpiry(id.basis(), scope, realm));
            }
            default -> {
                if (!harnessIssued()) {
                    throw Unresolvable.inapplicable(name + " (" + fault + ") needs " + HARNESS_ISSUED);
                }
                return Optional.of(mint(cidUrl(id.basis(), scope), fault, scope, realm));
            }
        }
    }

    /**
     * The HmacWithPublicKey faults on an access token: the key is the one the storage would verify it with, in the
     * JWKS of the authorization server (5.2). It is public, so any target's token will do.
     */
    private String hmacWithPublishedKey(String token, String fault, String name, Scope scope) {
        String kid = Jwts.decode(token).header().path("kid").asText(null);
        String url;
        try {
            url = scope.resolve("as.jwksUri").asText();
        } catch (Unresolvable e) {
            throw Unresolvable.inapplicable(name + " needs the key that the authorization server publishes: "
                    + e.getMessage());
        }
        JsonNode keys;
        try {
            Resp r = run.send(new Req("GET", URI.create(url), List.of(Http.header("Accept", "application/json")), null, null));
            if (r.status() != 200) {
                throw Unresolvable.cantTell("the JWKS at " + url + " answered " + r.status());
            }
            keys = Templates.JSON.readTree(r.body()).path("keys");
        } catch (IOException | IllegalArgumentException e) {
            throw Unresolvable.cantTell("cannot read the JWKS at " + url + ": " + e.getMessage());
        }
        JsonNode key = null;
        for (JsonNode k : keys) {
            if (key == null && (kid != null ? kid.equals(k.path("kid").asText(null)) : keys.size() == 1 || verifies(token, k))) {
                key = k;
            }
        }
        if (key == null) {
            throw Unresolvable.inapplicable(name + " needs the key that verifies the token, and the JWKS at " + url
                    + " has none for kid " + kid);
        }
        byte[] secret;
        try {
            secret = Jwts.macSecret(fault, key);
        } catch (IllegalArgumentException e) {
            throw Unresolvable.inapplicable(name + " needs a public key, and the one for kid " + kid + " in the JWKS at "
                    + url + " is " + e.getMessage());
        }
        return Jwts.hmacWithPublicKey(token, secret);
    }

    private static boolean verifies(String token, JsonNode key) {
        try {
            return Jwts.verify(token, JWK.parse(key.toString()));
        } catch (java.text.ParseException | UnsupportedOperationException e) {
            return false;
        }
    }

    /**
     * The CID URL of the subject of a credential that is an {@code http} URI, since the fixture host is at one; else
     * null. The LWS OAuth Profile has an authorization server take {@code https} subjects (section 5.2.4), and no draft
     * has it take these (5.3).
     */
    String httpSubject(String name, Scope scope) {
        IdentityDefinition id = identity(name);
        IdentityDefinition base = id.basis() == null ? id : identity(id.basis());
        String subject = suite(base).equals("didkey") ? "" : cidUrl(base.name(), scope);
        return subject.regionMatches(true, 0, "http:", 0, 5) ? subject : null;
    }

    // ------------------------------------------------------------------ other realms (5.2)

    /** The realm {@code url} is in, when it has said that it is not the storage's; else null. */
    Realm realmOf(URI url) {
        return realmOf.get(url.toString());
    }

    /**
     * {@code req} again, with a token for the realm its URL is in, when {@code resp} is a 401 whose Bearer challenge
     * names another than the one the token it carried is for; else null, and the answer stands. This is what a client
     * does that meets a protected resource it has no token for (LWS OAuth Profile sections 5.2.1 and 5.2.5.1): it is
     * no finding that a notification service with a realm of its own refuses a token for the storage, since section
     * 5.2.6.2 has it do so. What the challenge says is remembered, so the next request there needs no 401.
     */
    Req forItsRealm(Req req, Resp resp) {
        if (resp.status() != 401 || req.actor() == null || req.header("Authorization") == null) {
            return null;
        }
        Scope scope = req.actor().scope();
        String tokenFor;
        try {
            tokenFor = req.actor().realm() != null ? req.actor().realm().uri() : scope.resolve("as.realm").asText();
        } catch (Unresolvable e) {
            return null; // The realm of the token is unknown, so nothing says that this is another.
        }
        Challenges.Challenge other = null;
        for (Challenges.Challenge c : Challenges.parse(resp.header("WWW-Authenticate"))) {
            String realm = c.param("realm");
            if (!c.scheme().equalsIgnoreCase("Bearer") || realm == null || realm.isBlank()
                    || c.param("resource_metadata") == null) {
                continue;
            }
            if (realm.equals(tokenFor)) {
                return null;
            }
            other = other == null ? c : other;
        }
        if (other == null) {
            return null;
        }
        String uri = other.param("realm");
        Realm realm = realms.get(uri);
        if (realm == null) {
            run.requireOwnAuthorizationServer(scope, req.uri(), uri, other.param("resource_metadata"));
            realm = new Realm(uri, req.uri());
            realms.put(uri, realm);
        }
        realmOf.put(req.uri().toString(), realm);
        return req.as(req.actor().identity(), scope);
    }

    /** Section 5.2, items 1 to 4, in that order of preference. */
    private Optional<String> baseToken(String name, Scope scope, Realm realm) {
        if (harnessIssued()) {
            return Optional.of(mint(cidUrl(name, scope), null, scope, realm));
        }
        if (target.properties().containsKey("didkey.jwk." + name)) {
            return Optional.of(exchange(name, scope, realm));
        }
        String token = setting("token." + name, "TOUCHSTONE_TOKEN_");
        if (token != null) {
            if (realm != null) {
                throw Unresolvable.inapplicable(realm.resource() + " is in a realm of its own, " + realm.uri()
                        + ", and refuses the static token the target gives " + name + "; for a token there the target needs "
                        + HARNESS_ISSUED + " or didkey.jwk." + name);
            }
            return Optional.of(token);
        }
        if (!target.capabilities().contains("Authentication")) {
            return Optional.empty();
        }
        throw Unresolvable.inapplicable("no credential for " + name + " on target " + target.id()
                + ": set token." + name + " or TOUCHSTONE_TOKEN_" + envName(name)
                + ", or declare " + HARNESS_ISSUED + " with as.signingKey");
    }

    private boolean harnessIssued() {
        if (!target.capabilities().contains(HARNESS_ISSUED)) {
            return false;
        }
        asKey.get();
        return true;
    }

    /** An RFC 9068 access token from the authorization server's own key (5.2, item 1), with at most one fault. */
    private String mint(String subject, String fault, Scope scope, Realm realm) {
        JWK key = asKey.get();
        ObjectNode header = Templates.JSON.createObjectNode();
        header.put("alg", Jwts.algorithmFor(key));
        header.put("typ", "at+jwt");
        if (key.getKeyID() != null) {
            header.put("kid", key.getKeyID());
        }
        long now = Instant.now().getEpochSecond();
        // The audience is the challenge's realm URI (LWS OAuth Profile section 5.2.5.2, since 15
        // December 2026); for a target on the earlier drafts, the storage its 401 links to.
        String storage = realm != null ? realm.uri() : scope.resolve("as.realm").asText();
        ObjectNode claims = Templates.JSON.createObjectNode();
        claims.put("iss", scope.resolve("as.issuer").asText());
        claims.putArray("aud").add(storage);
        claims.put("sub", subject);
        claims.put("client_id", target.properties().getOrDefault("as.clientId", "touchstone"));
        // A minute old, as the subject credentials are (identities.yamlld): the storage's clock may be behind. The
        // lifetime stays the 300 seconds that the LWS OAuth Profile recommends at most.
        claims.put("iat", now - 60);
        claims.put("exp", now + 240);
        claims.put("jti", UUID.randomUUID().toString());
        if (fault != null) {
            switch (fault) {
                case "Expired" -> {
                    claims.put("iat", now - 3900);
                    claims.put("exp", now - 3600);
                }
                case "NotYetValid" -> claims.put("nbf", now + 3600);
                case "IssuedInFuture" -> {
                    claims.put("iat", now + 3600);
                    claims.put("exp", now + 3900);
                }
                case "WrongAudience" -> claims.set("aud", Templates.JSON.createArrayNode()
                        .add("https://not-this-storage.invalid/"));
                case "MultipleAudiences" -> claims.set("aud", Templates.JSON.createArrayNode()
                        .add(storage).add("https://another-storage.invalid/"));
                case "WrongIssuer" -> claims.put("iss", "https://untrusted-issuer.invalid/");
                default -> throw Unresolvable.cantTell("fault " + fault + " does not apply to an access token");
            }
        }
        return Jwts.sign(header, claims, key);
    }

    /** How long before its {@code exp} a token is replaced, in seconds (5.2). */
    private static final int REPLACED_BEFORE = 30;

    /**
     * Whether {@code token} is about to expire, so that a client would get another: a test may run longer than one lasts.
     * Never for a fault identity, whose token is what the test is about, nor for a static token, which has no other.
     */
    boolean runsOut(String name, String token) {
        if (isAnonymous(name) || identity(name).fault() != null
                || !harnessIssued() && !target.properties().containsKey("didkey.jwk." + name)) {
            return false;
        }
        try {
            long exp = Jwts.decode(token).claims().path("exp").asLong(0);
            return exp != 0 && exp - Instant.now().getEpochSecond() < REPLACED_BEFORE;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** How far off a real token's exp may be for the Expired fault to wait for it, in seconds (5.2). */
    private static final int EXPIRY_AWAITED = 600;
    /** How long a storage may take a token after its exp, in seconds (5.2): a skew of five minutes, and a margin for the clocks. */
    private static final int SKEW_ALLOWED = 330;
    /** How often a storage that still takes an expired token is asked again, in seconds. */
    private static final int ASKED_EVERY = 10;

    /**
     * Expired without the signing key (5.2): a real token, held until its exp and then until the storage refuses it, for
     * {@link #SKEW_ALLOWED} seconds at most. The LWS OAuth Profile checks time "subject to an allowable clock skew between systems" and
     * gives no bound, so a storage that takes the token for a while is no finding; one that takes it even then is judged
     * on that.
     */
    private String waitForExpiry(String basis, Scope scope, Realm realm) {
        String real = baseToken(basis, scope, realm).orElseThrow(() -> Unresolvable.inapplicable(
                "Expired needs a real " + basis + " token, and the target gives none"));
        long exp;
        try {
            exp = Jwts.decode(real).claims().path("exp").asLong(0);
        } catch (IllegalArgumentException e) {
            throw Unresolvable.inapplicable(basis + "'s token is not a JWT, so its expiry cannot be awaited");
        }
        if (exp == 0 || exp - Instant.now().getEpochSecond() > EXPIRY_AWAITED) {
            throw Unresolvable.inapplicable("Expired needs " + HARNESS_ISSUED + ", or a " + basis
                    + " token that expires within " + EXPIRY_AWAITED + " s");
        }
        sleepUntil(exp);
        URI resource = realm != null ? realm.resource() : URI.create(scope.resolve("test.container").asText());
        while (Instant.now().getEpochSecond() < exp + SKEW_ALLOWED && accepts(resource, real)) {
            sleepUntil(Math.min(Instant.now().getEpochSecond() + ASKED_EVERY, exp + SKEW_ALLOWED));
        }
        return real;
    }

    /** Whether a GET of {@code resource} with {@code token} is answered anything but a 401. */
    private boolean accepts(URI resource, String token) {
        try {
            return run.send(new Req("GET", resource, List.of(Http.header("Authorization", "Bearer " + token)), null, null))
                    .status() != 401;
        } catch (IOException e) {
            throw Unresolvable.cantTell("whether " + resource + " still takes an expired token is unknown: " + e);
        }
    }

    private static void sleepUntil(long epochSecond) {
        try {
            Thread.sleep(Math.max(0, epochSecond * 1000 - System.currentTimeMillis()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw Unresolvable.cantTell("interrupted while waiting for a token to expire");
        }
    }

    /**
     * 5.2, item 2: a configured did:key subject's credential exchanged at the token endpoint exactly as
     * the token-exchange tests do, for the storage or for {@code realm}. Kept for the run, and renewed a minute before
     * it expires.
     */
    private String exchange(String name, Scope scope, Realm realm) {
        String held = realm == null ? name : name + " " + realm.uri();
        Exchanged cached = exchanged.get(held);
        long now = Instant.now().getEpochSecond();
        if (cached != null && now < cached.refreshAfter()) {
            return cached.token();
        }
        ECKey key = pinnedOrFresh(name, null);
        String credential = mintJwt(identity("didkey"), key, didKeySelf(key), null, scope);
        Map<String, String> form = new LinkedHashMap<>();
        form.put("grant_type", TOKEN_EXCHANGE);
        form.put("resource", realm != null ? realm.resource().toString() : scope.resolve("as.resource").asText());
        form.put("subject_token", credential);
        form.put("subject_token_type", JWT_TOKEN_TYPE);
        URI endpoint = URI.create(scope.resolve("as.tokenEndpoint").asText());
        Req req = run.tokenClient().authenticate(tokenRequest(endpoint, form));
        Resp resp;
        try {
            resp = run.send(req);
        } catch (IOException e) {
            throw Unresolvable.cantTell("token exchange for " + name + " failed: " + e);
        }
        JsonNode json;
        try {
            json = Templates.JSON.readTree(resp.body());
        } catch (IOException e) {
            json = null;
        }
        if (RateLimits.isRefusal(resp.status())) {
            throw Unresolvable.cantTell("token exchange for " + name + " at " + endpoint + " answered "
                    + resp.status() + " even after waiting as asked (EXECUTION.md section 4.5)");
        }
        if (TokenClient.refused(resp)) {
            throw Unresolvable.inapplicable("token exchange for " + name + ": " + run.tokenClient().advice(endpoint));
        }
        if (resp.status() != 200 || json == null || !json.path("access_token").isTextual()) {
            throw Unresolvable.inapplicable("token exchange for " + name + " at " + endpoint + " answered "
                    + resp.status() + " without an access_token");
        }
        String token = json.path("access_token").asText();
        // "A client MUST verify that the aud claim of the access token includes the realm URI supplied in the 401 ...
        // If it does not, the client MUST NOT present the access token" (section 5.2.3).
        if (realm != null && !isFor(token, realm.uri())) {
            throw Unresolvable.inapplicable("token exchange for " + name + " at " + endpoint + " gave a token for "
                    + realm.resource() + " whose aud is not its realm, " + realm.uri());
        }
        long expiresIn = json.path("expires_in").asLong(300);
        exchanged.put(held, new Exchanged(token, now + Math.max(0, expiresIn - 60)));
        return token;
    }

    /** A POST of {@code fields} to the token endpoint, as RFC 8693 section 2.1 has it; not authenticated yet. */
    static Req tokenRequest(URI endpoint, Map<String, String> fields) {
        String body = form(fields);
        return new Req("POST", endpoint, List.of(
                Http.header("Content-Type", TokenClient.FORM), Http.header("Accept", "application/json")),
                body.getBytes(StandardCharsets.UTF_8), body);
    }

    /** Whether a token's {@code aud} includes {@code realm}; true for one that cannot be read, which its resource will judge. */
    private static boolean isFor(String token, String realm) {
        JsonNode aud;
        try {
            aud = Jwts.decode(token).claims().path("aud");
        } catch (IllegalArgumentException e) {
            return true;
        }
        for (JsonNode a : aud.isArray() ? aud : List.of(aud)) {
            if (realm.equals(a.asText())) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ subject credentials (5.3)

    /** {@code ${credential.<name>}}: the exact string presented as {@code subject_token}. */
    String subjectCredential(String name, Scope scope) {
        IdentityDefinition id = identity(name);
        if (!id.kind().equals(IdentityDefinition.SUBJECT_CREDENTIAL)) {
            throw Unresolvable.cantTell(name + " is not a SubjectCredential identity");
        }
        IdentityDefinition base = id.basis() == null ? id : identity(id.basis());
        String fault = id.fault();
        Map<String, JsonNode> self = new HashMap<>();
        switch (suite(base)) {
            case "didkey" -> {
                ECKey key = didkeyKey.get();
                return mintJwt(base, key, didKeySelf(key), fault, scope);
            }
            case "cid" -> {
                ECKey key = cidKey.get();
                putCidUrl(self, cidUrl(base.name(), scope));
                self.put("self.kid", TextNode.valueOf(key.getKeyID()));
                self.put("self.publicJwk", publicJwk(key));
                return mintJwt(base, key, self, fault, scope);
            }
            case "oidc" -> {
                ECKey key = opKey.get();
                putCidUrl(self, cidUrl(base.name(), scope));
                self.put("self.kid", TextNode.valueOf(key.getKeyID()));
                return mintJwt(base, key, self, fault, scope);
            }
            default -> {
                Map<String, JsonNode> saml = new HashMap<>();
                putCidUrl(saml, cidUrl(base.name(), scope));
                JsonNode fields = Templates.expandJson(base.samlAssertion(), scope.withSelf(saml));
                RSAKey key = samlKey.get();
                try {
                    return SamlAssertions.mint(fields, base.algorithm(), key.toRSAPrivateKey(), key.toRSAPublicKey(),
                            samlCertificate(), fault);
                } catch (JOSEException e) {
                    throw Unresolvable.inapplicable("saml.idpKey is not a usable RSA key: " + e.getMessage());
                }
            }
        }
    }

    /**
     * {@code self.cidUrl} and {@code self.kid} for a did:key subject: the identifier, and its
     * multibase value, which is the fragment of the one verification method the did:key method
     * derives ({@code did:key:z...#z...}).
     */
    private static Map<String, JsonNode> didKeySelf(ECKey key) {
        String did = DidKeys.did(key);
        Map<String, JsonNode> self = new HashMap<>();
        putCidUrl(self, did);
        self.put("self.kid", TextNode.valueOf(did.substring("did:key:".length())));
        return self;
    }

    /**
     * Binds {@code self.cidUrl}, the subject identifier a template names, and
     * {@code self.webid}, the same value under its name before format 0.15.0.
     */
    private static void putCidUrl(Map<String, JsonNode> self, String cidUrl) {
        self.put("self.cidUrl", TextNode.valueOf(cidUrl));
        self.put("self.webid", TextNode.valueOf(cidUrl));
    }

    /** A JWT credential from an identity's templates, with the fault vocab.yamlld defines applied. */
    private String mintJwt(IdentityDefinition base, ECKey key, Map<String, JsonNode> self, String fault, Scope scope) {
        Templates.Resolver resolver = scope.withSelf(self);
        ObjectNode header = (ObjectNode) Templates.expandJson(base.credentialHeader(), resolver);
        ObjectNode claims = (ObjectNode) Templates.expandJson(base.credentialClaims(), resolver);
        long now = Instant.now().getEpochSecond();
        JWK signer = key;
        if (fault != null) {
            switch (fault) {
                case "Expired" -> {
                    claims.put("iat", now - 3900);
                    claims.put("exp", now - 3600);
                }
                case "ClientIdMismatch" -> claims.put("client_id", "https://other-client.invalid/");
                case "AudienceExcludesAuthorizationServer" -> claims.set("aud", Templates.JSON.createArrayNode()
                        .add("https://not-the-authorization-server.invalid/"));
                case "MissingExpiration" -> claims.remove("exp");
                case "MissingIssuedAt" -> claims.remove("iat");
                case "MissingAuthorizedParty" -> claims.remove("azp");
                case "UntrustedIssuer" -> {
                    ECKey rogue = rogueOpKey.get();
                    claims.put("iss", scope.resolve("fixtures.baseUrl").asText() + "rogue-op");
                    header.put("kid", rogue.getKeyID());
                    signer = rogue;
                }
                case "SignatureCorrupted", "AlgNone", "UnknownKeyId", "HmacWithPublicKey", "HmacWithPublicKeyDer" -> {
                    // applied to the signed token below
                }
                case "HmacWithPublicKeyJwk" -> {
                    if (suite(base).equals("didkey")) {
                        throw Unresolvable.cantTell("fault " + fault + " does not apply to a did:key subject, whose key no"
                                + " document gives as a JWK");
                    }
                }
                default -> throw Unresolvable.cantTell("fault " + fault + " does not apply to a JWT credential");
            }
        }
        String token = Jwts.sign(header, claims, signer);
        if (fault == null) {
            return token;
        }
        return switch (fault) {
            case "SignatureCorrupted" -> Jwts.corruptSignature(token);
            case "AlgNone" -> Jwts.algNone(token);
            case "UnknownKeyId" -> Jwts.resignWithUnknownKey(token);
            case "HmacWithPublicKey", "HmacWithPublicKeyDer", "HmacWithPublicKeyJwk" ->
                    Jwts.hmacWithPublicKey(token, Jwts.macSecret(fault, publicJwk(key)));
            default -> token;
        };
    }

    // ------------------------------------------------------------------ fixture host documents

    /** The identity documents and OpenID Provider documents the fixture host serves, by path under its base. */
    Map<String, JsonNode> fixtureDocuments(Scope scope) {
        Map<String, JsonNode> docs = new LinkedHashMap<>();
        String base = run.fixturesBaseUrl();
        for (IdentityDefinition id : run.definitions().identities().values()) {
            if (id.basis() != null || id.identityDocument() == null || id.cidUrl() == null) {
                continue;
            }
            String cidUrl = cidUrl(id.name(), scope);
            if (!cidUrl.startsWith(base)) {
                continue;
            }
            Map<String, JsonNode> self = new HashMap<>();
            putCidUrl(self, cidUrl);
            if (suite(id).equals("cid")) {
                ECKey key = cidKey.get();
                self.put("self.kid", TextNode.valueOf(key.getKeyID()));
                self.put("self.publicJwk", publicJwk(key));
            } else if (suite(id).equals("oidc")) {
                self.put("self.kid", TextNode.valueOf(opKey.get().getKeyID()));
            }
            docs.put(cidUrl.substring(base.length()), Templates.expandJson(id.identityDocument(), scope.withSelf(self)));
        }
        provider(docs, base, "op", opKey.get());
        provider(docs, base, "rogue-op", rogueOpKey.get());
        return docs;
    }

    /** OpenID Connect Discovery and a JWKS for a harness OpenID Provider at {@code base + path}. */
    private static void provider(Map<String, JsonNode> docs, String base, String path, ECKey key) {
        ObjectNode discovery = Templates.JSON.createObjectNode();
        discovery.put("issuer", base + path);
        discovery.put("jwks_uri", base + path + "/jwks");
        discovery.put("authorization_endpoint", base + path + "/authorize");
        discovery.putArray("response_types_supported").add("id_token");
        discovery.putArray("subject_types_supported").add("public");
        // "The algorithm RS256 MUST be included" (OpenID Connect Discovery 1.0 section 3), whatever this provider signs with.
        discovery.putArray("id_token_signing_alg_values_supported").add("RS256").add("ES256");
        docs.put(path + "/.well-known/openid-configuration", discovery);
        ObjectNode jwks = Templates.JSON.createObjectNode();
        ((ArrayNode) jwks.putArray("keys")).add(publicJwk(key));
        docs.put(path + "/jwks", jwks);
    }

    private static JsonNode publicJwk(ECKey key) {
        try {
            ObjectNode jwk = (ObjectNode) Templates.JSON.readTree(key.toPublicJWK().toJSONString());
            jwk.put("alg", "ES256");
            return jwk;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ configuration

    private ECKey pinnedOrFresh(String name, String kid) {
        String jwk = target.properties().get("didkey.jwk." + name);
        if (jwk == null) {
            return Jwts.freshEc(kid);
        }
        try {
            JWK parsed = JWK.parse(jwk);
            if (!(parsed instanceof ECKey ec) || !ec.isPrivate()) {
                throw Unresolvable.inapplicable("didkey.jwk." + name + " is not a private P-256 JWK");
            }
            return ec;
        } catch (ParseException e) {
            throw Unresolvable.inapplicable("didkey.jwk." + name + " is not a JWK: " + e.getMessage());
        }
    }

    /**
     * The key the target pins for the harness OpenID Provider, or null. Its kid is the JWK's own, else
     * its RFC 7638 thumbprint, so that it too is the same in every run. A value that is no such key
     * stops the run here: the fixture host serves none of its documents when it cannot make one of
     * them, so going on would fail the CID suite's tests as well, against a server that did nothing
     * wrong. The message does not repeat the value, which may be a private key.
     */
    private static ECKey pinnedOpKey(Target target) {
        String jwk = target.properties().get("oidc.opKey");
        if (jwk == null) {
            return null;
        }
        try {
            if (JWK.parse(jwk) instanceof ECKey key && key.getD() != null && Curve.P_256.equals(key.getCurve())) {
                String kid = key.getKeyID() != null ? key.getKeyID() : key.computeThumbprint().toString();
                return new ECKey.Builder(Curve.P_256, key.getX(), key.getY()).d(key.getD()).keyID(kid).build();
            }
        } catch (ParseException | JOSEException e) {
            // Said below, without the parser's message: it may quote the value.
        }
        throw new ProvisioningException("target '" + target.id() + "': its oidc.opKey is a private P-256 JWK, and the"
                + " value given is not one");
    }

    private JWK parseAsKey() {
        String jwk = target.properties().get("as.signingKey");
        if (jwk == null) {
            throw Unresolvable.inapplicable("the target declares " + HARNESS_ISSUED + " but gives no as.signingKey");
        }
        try {
            JWK key = JWK.parse(jwk);
            if (!key.isPrivate()) {
                throw Unresolvable.inapplicable("as.signingKey is a public key; minting needs the private one");
            }
            return key;
        } catch (ParseException e) {
            throw Unresolvable.inapplicable("as.signingKey is not a JWK: " + e.getMessage());
        }
    }

    private RSAKey parseSamlKey() {
        String jwk = target.properties().get("saml.idpKey");
        if (jwk == null) {
            throw Unresolvable.inapplicable("no saml.idpKey: the harness identity provider has no key the"
                    + " target trusts");
        }
        try {
            JWK key = JWK.parse(jwk);
            if (!(key instanceof RSAKey rsa) || !rsa.isPrivate()) {
                throw Unresolvable.inapplicable("saml.idpKey is not a private RSA JWK");
            }
            return rsa;
        } catch (ParseException e) {
            throw Unresolvable.inapplicable("saml.idpKey is not a JWK: " + e.getMessage());
        }
    }

    private X509Certificate samlCertificate() {
        String pem = target.properties().get("saml.idpCertificate");
        if (pem == null) {
            return null;
        }
        try {
            return (X509Certificate) CertificateFactory.getInstance("X.509")
                    .generateCertificate(new ByteArrayInputStream(pem.getBytes(StandardCharsets.US_ASCII)));
        } catch (Exception e) {
            throw Unresolvable.inapplicable("saml.idpCertificate is not a PEM certificate: " + e.getMessage());
        }
    }

    /** A target property, else the environment variable {@code prefix + NAME}. */
    private String setting(String property, String envPrefix) {
        String value = target.properties().get(property);
        if (value == null) {
            String name = property.substring(property.indexOf('.') + 1);
            value = System.getenv(envPrefix + envName(name));
        }
        return value == null || value.isBlank() ? null : value;
    }

    private static String envName(String name) {
        return name.toUpperCase(Locale.ROOT).replace('-', '_');
    }

    static String form(Map<String, String> fields) {
        List<String> parts = new ArrayList<>();
        fields.forEach((k, v) -> parts.add(URLEncoder.encode(k, StandardCharsets.UTF_8) + "="
                + URLEncoder.encode(v, StandardCharsets.UTF_8)));
        return String.join("&", parts);
    }
}

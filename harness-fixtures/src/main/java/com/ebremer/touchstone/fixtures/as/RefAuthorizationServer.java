package com.ebremer.touchstone.fixtures.as;

import java.io.InputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.PublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.eclipse.jetty.http.HttpHeader;
import org.eclipse.jetty.io.Content;
import org.eclipse.jetty.server.Handler;
import org.eclipse.jetty.server.Request;
import org.eclipse.jetty.server.Response;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.eclipse.jetty.util.Callback;

/**
 * The reference authorization server (core WD section 5.2): RFC 8414 metadata at
 * {@code /.well-known/lws-configuration}, a JWKS, and an RFC 8693 token endpoint that
 * exchanges a did:key, CID, OpenID Connect or SAML 2.0 subject token for an RFC 9068 access
 * token to a storage it serves. Everything is validated before anything is issued
 * ({@link SubjectTokens}), and every refusal is an RFC 6749 error.
 *
 * <p>It is the authorization server the reference storage trusts, and the harness may hold its
 * signing key ({@link #currentKey()}), which is what the HarnessIssuedTokens capability means:
 * with it the harness mints otherwise-valid access tokens with one chosen defect. Supports
 * {@link #rotateKeys()} to retire the signing key mid-session.
 *
 * <p>It runs standalone, its issuer being its origin, or {@linkplain #mounted mounted} under a path
 * of another server, its issuer being that path: then its metadata is where RFC 8414 section 3.1
 * puts it, {@code /.well-known/lws-configuration} followed by the issuer's path.
 *
 * <p>Its broken twin ({@link #startBroken}) exchanges anything: no signature, claim, issuer or
 * resource is checked. Against it the authentication suites' negative tests must fail.
 */
public final class RefAuthorizationServer implements AutoCloseable {

    /**
     * A way to break the reference authorization server on purpose, as {@code lws.Defect} breaks
     * the storage: each is behaviour the drafts or the RFCs they rely on forbid (D-0117).
     */
    public enum Defect {
        /** The metadata's grant_types_supported leaves token exchange out, as RFC 8414's default does. */
        METADATA_WITHOUT_TOKEN_EXCHANGE,
        /** The metadata names no subject token types. */
        METADATA_WITHOUT_TOKEN_TYPES,
        /** The metadata names its subject token types by short names, not URIs. */
        METADATA_TOKEN_TYPES_NOT_URIS,
        /** The metadata names no subject identifier types. */
        METADATA_WITHOUT_IDENTIFIER_TYPES,
        /**
         * The metadata names its subject identifier types the way the profile did before 3 December 2026,
         * as "https:" and "did:key", so they do not include "https" (D-0127).
         */
        METADATA_IDENTIFIER_TYPES_WITHOUT_HTTPS,
        /** Access tokens are issued for the authorization server itself, not the storage asked for. */
        ACCESS_TOKENS_FOR_WRONG_AUDIENCE,
        /** Access tokens name a pairwise identifier of the server's own as their subject, not the subject the credential proved. */
        ACCESS_TOKEN_SUBJECT_REWRITTEN,
        /** A token request without a resource or a subject token is refused with invalid_grant, not invalid_request. */
        MISSING_PARAMETERS_MISREPORTED,
        /** Access tokens live an hour, and the token response says so. */
        ACCESS_TOKENS_LONG_LIVED,
        /** An ID Token's subject is dereferenced, and the document found there may give any id. */
        ID_TOKEN_DOCUMENT_ID_UNCHECKED,
        /** An ID Token's {@code aud} need not include the client that its {@code azp} names. */
        ID_TOKEN_CLIENT_NOT_IN_AUDIENCE,
        /** A JWT credential's {@code alg} decides how the key that signs it is used: with HS256, its PEM text is a secret. */
        PUBLIC_KEY_TAKEN_AS_MAC_SECRET,
        /** The same, by a server that holds the key as DER. */
        PUBLIC_KEY_DER_TAKEN_AS_MAC_SECRET,
        /** The same, by a server that holds the key as the text of the JWK it found. */
        PUBLIC_JWK_TAKEN_AS_MAC_SECRET,
        /** An invalid subject token is refused with invalid_client, as if the client had failed to authenticate, not invalid_request. */
        SUBJECT_BLAMED_ON_THE_CLIENT
    }

    /** Something the RFCs leave to an authorization server, done otherwise than the reference does it, as {@code lws.Choice} (D-0172). */
    public enum Choice {
        /** A token request without a resource is refused with invalid_target, which RFC 8707 section 2 has for a resource that is "invalid, missing, unknown, or malformed". */
        MISSING_RESOURCE_IS_INVALID_TARGET,
        /** Only did:key subjects are taken, and neither ID Tokens nor assertions; the metadata does not say so, since subject_token_types_supported is OPTIONAL (LWS OAuth Profile sections 4 and 5.2.4). */
        ONLY_DID_KEY_SUBJECTS_AND_UNLISTED,
        /** An OpenID Provider whose metadata does not list RS256 is not trusted: it "MUST be included" (OpenID Connect Discovery 1.0 section 3). */
        PROVIDER_METADATA_CHECKED,
        /** A service without an id in a controlled identifier document is not read (Controlled Identifiers 1.0 section 2.1.4). */
        SERVICES_WITHOUT_ID_IGNORED,
        /** The server's clock is 45 seconds behind, and so is its storage's, and neither allows for a difference: the suites leave a leeway to the implementer. */
        CLOCK_BEHIND,
        /** A subject with an http URI is refused with invalid_request: the server "MUST support the https subject identifier type", and need support no other (LWS OAuth Profile section 5.2.4). */
        ONLY_HTTPS_SUBJECTS,
        /** An access token does not name its key, though the server publishes two: kid is OPTIONAL (RFC 7515 section 4.1.4). */
        TOKENS_WITHOUT_KID,
        /** The metadata has no grant_types_supported, which is OPTIONAL (RFC 8414 section 2). */
        METADATA_WITHOUT_GRANT_TYPES,
        /** A client has to authenticate, as {@link #CLIENT_ID}, or its token exchange is refused with invalid_client: RFC 8693 section 2.1 leaves "the supported methods of client authentication and whether or not to allow unauthenticated or unidentified clients" to the server. */
        CLIENTS_AUTHENTICATE,
        /** No JWT is taken as a subject token, and the metadata says so, though it lists did:key: no draft ties the DID methods a server knows to a kind of credential (LWS OAuth Profile section 5.2.4). */
        NO_JWT_CREDENTIALS,
        /** A token request that names a container which is not there is refused with invalid_target, which RFC 8707 section 2 has for a resource that is "unknown". */
        RESOURCES_LOOKED_UP
    }

    /** The client {@link Choice#CLIENTS_AUTHENTICATE} knows, and its secret; both have characters that HTTP Basic needs encoded first (RFC 6749 section 2.3.1). */
    public static final String CLIENT_ID = "https://client.example/touchstone";
    public static final String CLIENT_SECRET = "a secret: 100% & more";

    /** How far a clock is behind that {@link Choice#CLOCK_BEHIND} says is. */
    public static final int SECONDS_BEHIND = 45;

    /** A key that is published and signs nothing yet, as before a rotation. */
    private final RSAKey standby = generateKey("standby");

    static final String TOKEN_EXCHANGE = "urn:ietf:params:oauth:grant-type:token-exchange";
    static final String ACCESS_TOKEN_TYPE = "urn:ietf:params:oauth:token-type:access_token";
    private static final JOSEObjectType AT_JWT = new JOSEObjectType("at+jwt");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final boolean broken;
    /** Null when mounted: then the server it is mounted in owns the lifecycle. */
    private final Server server;
    private final ServerConnector connector;
    /** A mounted server's issuer, with its path and no trailing slash; null when standalone. */
    private final String publicIssuer;
    /** A mounted server's issuer path, which its endpoints' paths start with. */
    private final String mount;
    private final Endpoints endpoints = new Endpoints();
    private final List<RSAKey> keys = new CopyOnWriteArrayList<>();
    private final Set<String> resources = ConcurrentHashMap.newKeySet();
    private final List<Predicate<String>> there = new CopyOnWriteArrayList<>();
    private final Map<String, PublicKey> samlIdps = new ConcurrentHashMap<>();
    private final Set<Defect> defects = ConcurrentHashMap.newKeySet();
    private final SubjectTokens subjectTokens = new SubjectTokens(samlIdps, defects::contains,
            choice -> this.choices.contains(choice));
    private volatile RSAKey current;

    private final Set<Choice> choices = ConcurrentHashMap.newKeySet();

    /** Has this authorization server make {@code choice} from now on: it is as compliant as before (D-0172). */
    public void choose(Choice choice) {
        choices.add(choice);
    }

    /** Whether the server makes {@code choice}. */
    public boolean chose(Choice choice) {
        return choices.contains(choice);
    }

    /** Breaks this authorization server on purpose: from now on it shows {@code defect} (D-0117). */
    public void inject(Defect defect) {
        defects.add(defect);
    }

    private RefAuthorizationServer(boolean broken, URI issuer) {
        this.broken = broken;
        this.current = generateKey("k1");
        this.keys.add(current);
        if (issuer == null) {
            this.publicIssuer = null;
            this.mount = null;
            this.server = new Server();
            this.connector = new ServerConnector(server);
            connector.setAcceptQueueSize(256);
            server.addConnector(connector);
            // Every request's content is read before it is handled, so that an answer given
            // before reading it never leaves Jetty to close the connection (RefLwsServer, D-0122).
            server.setHandler(new org.eclipse.jetty.server.handler.EagerContentHandler(endpoints,
                    new org.eclipse.jetty.server.handler.EagerContentHandler.RetainedContentLoaderFactory()));
        } else {
            this.publicIssuer = issuer.toString().replaceAll("/$", "");
            this.mount = URI.create(publicIssuer).getRawPath();
            this.server = null;
            this.connector = null;
        }
    }

    /**
     * An authorization server served by another server's handler, with {@code issuer} as its
     * issuer identifier: a URL with a path, which its endpoints sit under.
     */
    public static RefAuthorizationServer mounted(URI issuer) {
        if (issuer.getRawPath() == null || issuer.getRawPath().replaceAll("/$", "").isEmpty()) {
            throw new IllegalArgumentException("a mounted issuer has a path: " + issuer);
        }
        return new RefAuthorizationServer(false, issuer);
    }

    /** The handler that serves this authorization server, for a mounted one. */
    public Handler handler() {
        return endpoints;
    }

    /** The signing keys a storage in the same process validates access tokens with. */
    public JWKSource<SecurityContext> jwkSource() {
        return (selector, context) -> selector.select(publicJwks());
    }

    public static RefAuthorizationServer start(int port) {
        return start(port, false);
    }

    /** The broken twin: exchanges any subject token for any resource. */
    public static RefAuthorizationServer startBroken(int port) {
        return start(port, true);
    }

    private static RefAuthorizationServer start(int port, boolean broken) {
        RefAuthorizationServer as = new RefAuthorizationServer(broken, null);
        as.connector.setPort(port);
        try {
            as.server.start();
        } catch (Exception e) {
            throw new IllegalStateException("cannot start the reference authorization server", e);
        }
        return as;
    }

    /** The issuer identifier: this server's origin, with no path, so RFC 8414 needs no path insertion. */
    public String issuer() {
        return publicIssuer != null ? publicIssuer : baseUri().toString().replaceAll("/$", "");
    }

    public URI baseUri() {
        return publicIssuer != null ? URI.create(publicIssuer + "/")
                : URI.create("http://localhost:" + connector.getLocalPort() + "/");
    }

    /** Where the RFC 8414 metadata is: the well-known segment, then the issuer's path. */
    public URI metadataUri() {
        URI issuer = URI.create(issuer());
        String path = issuer.getRawPath() == null ? "" : issuer.getRawPath();
        return issuer.resolve("/.well-known/lws-configuration" + path);
    }

    public URI jwksUri() {
        return baseUri().resolve("jwks");
    }

    public URI tokenEndpoint() {
        return baseUri().resolve("token");
    }

    /**
     * A realm this server issues tokens for: a storage's URI, the realm URI of every resource in
     * the storage, which access tokens carry as aud (LWS OAuth Profile section 5.2.5, since 15
     * December 2026).
     */
    public void addResource(String storage) {
        resources.add(storage);
    }

    /** Lets this server ask a storage whether what a URI of its names is there ({@link Choice#RESOURCES_LOOKED_UP}). */
    public void askWhatIsThere(Predicate<String> storage) {
        there.add(storage);
    }

    /**
     * The realm URI of the resource a token request names: the realm it is, or is inside (a
     * storage's resources all share its URI as their prefix); null for a resource outside every
     * realm, which is refused with invalid_target.
     */
    String realmOf(String resource) {
        if (resources.contains(resource)) {
            return resource;
        }
        // A realm can be inside another, as a notification service with one of its own is: the nearest counts.
        return resources.stream().filter(realm -> realm.endsWith("/") && resource.startsWith(realm))
                .max(java.util.Comparator.comparingInt(String::length)).orElse(null);
    }

    /**
     * The documents a validator dereferences (CID documents, OpenID Connect discovery and JWKS),
     * when they come from the same process instead of the network.
     */
    @FunctionalInterface
    public interface Documents {
        /** The document at {@code url}, or null when this server does not trust that URL. */
        String get(String url);
    }

    /**
     * Makes this server dereference nothing but what {@code documents} holds: a subject, issuer or
     * key it does not hold is untrusted. A client-testing session uses this, so that a client
     * cannot make the session fetch a URL of its choosing (CLIENT-TESTING.md section 8.3).
     */
    public void dereferenceOnly(Documents documents) {
        subjectTokens.dereferenceOnly(documents);
    }

    /**
     * Makes this server fetch an OpenID Provider's JWKS once and keep it, and not fetch it again for
     * an ID Token whose {@code kid} it lacks. OpenID Connect Core section 10.1.1 describes a verifier
     * that does fetch it again, and requires it of none, so this is no defect (D-0166).
     */
    public void keepProviderKeys() {
        subjectTokens.keepProviderKeys();
    }

    /** Trusts a SAML identity provider's signing key; the SAML suite leaves this to configuration. */
    public void trustSamlIdentityProvider(String entityId, PublicKey signingKey) {
        samlIdps.put(entityId, signingKey);
    }

    /** The current signing key, private part included: what the harness holds as {@code as.signingKey}. */
    public RSAKey currentKey() {
        return current;
    }

    /** Public JWK set as served at {@link #jwksUri()} (only currently-trusted keys). */
    public JWKSet publicJwks() {
        return new JWKSet(java.util.stream.Stream.concat(
                chose(Choice.TOKENS_WITHOUT_KID) ? java.util.stream.Stream.of(standby) : java.util.stream.Stream.empty(), keys.stream())
                .map(k -> (com.nimbusds.jose.jwk.JWK) k.toPublicJWK()).toList());
    }

    /**
     * Retires the current signing key (drops it from the published JWKS) and installs a fresh
     * one. A token minted before rotation no longer validates: the "key rotated mid-session"
     * negative case (DESIGN.md section 5.4).
     */
    public RSAKey rotateKeys() {
        RSAKey next = generateKey("k" + (keys.size() + 1) + "-" + UUID.randomUUID().toString().substring(0, 4));
        keys.clear();
        keys.add(next);
        current = next;
        return next;
    }

    @Override
    public void close() {
        if (server == null) {
            return;
        }
        try {
            server.stop();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static RSAKey generateKey(String kid) {
        try {
            return new RSAKeyGenerator(2048).keyID(kid).generate();
        } catch (Exception e) {
            throw new IllegalStateException("cannot generate signing key", e);
        }
    }

    /**
     * An RFC 9068 access token for {@code subject} to {@code resource}, living {@code lifetime}
     * and signed with the current key: what the token endpoint issues, and what a party that
     * hands one out directly gives, as a client-testing session does to a client without
     * authentication yet.
     */
    public String issue(String subject, String clientId, String resource, java.time.Duration lifetime) {
        Instant now = chose(Choice.CLOCK_BEHIND) ? Instant.now().minusSeconds(SECONDS_BEHIND) : Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(issuer())
                .audience(resource)
                .subject(subject)
                .claim("client_id", clientId)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plus(lifetime)))
                .jwtID(UUID.randomUUID().toString())
                .build();
        try {
            RSAKey key = current;
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256)
                    .keyID(chose(Choice.TOKENS_WITHOUT_KID) ? null : key.getKeyID()).type(AT_JWT)
                    .build(), claims);
            jwt.sign(new RSASSASigner(key));
            return jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("cannot sign an access token", e);
        }
    }

    private final class Endpoints extends Handler.Abstract {

        @Override
        public boolean handle(Request request, Response response, Callback callback) throws Exception {
            String path = request.getHttpURI().getCanonicalPath();
            String method = request.getMethod();
            if (mount != null) {
                // RFC 8414 section 3.1: the well-known segment goes between the host and the path.
                if (path.equals("/.well-known/lws-configuration" + mount)
                        || path.equals("/.well-known/oauth-authorization-server" + mount)) {
                    path = "/.well-known/lws-configuration";
                } else if (path.startsWith(mount + "/")) {
                    path = path.substring(mount.length());
                } else {
                    path = "";
                }
            }
            if (path.equals("/token")) {
                if (!method.equals("POST")) {
                    response.getHeaders().put(HttpHeader.ALLOW, "POST");
                    write(response, callback, 405, null);
                    return true;
                }
                token(request, response, callback);
                return true;
            }
            if (!method.equals("GET") && !method.equals("HEAD")) {
                response.getHeaders().put(HttpHeader.ALLOW, "GET, HEAD");
                write(response, callback, 405, null);
                return true;
            }
            String body = switch (path) {
                case "/jwks" -> publicJwks().toString();
                case "/.well-known/lws-configuration", "/.well-known/oauth-authorization-server" -> metadata();
                default -> null;
            };
            write(response, callback, body == null ? 404 : 200, body);
            return true;
        }

        /**
         * RFC 8414 metadata. Token exchange is listed among the grant types because the RFC 8414
         * default excludes it, and the subject token and identifier types say which suites this
         * server takes (core WD section 5.2.2).
         */
        private String metadata() {
            ObjectNode m = JSON.createObjectNode();
            m.put("issuer", issuer());
            m.put("token_endpoint", tokenEndpoint().toString());
            m.put("jwks_uri", jwksUri().toString());
            if (!choices.contains(Choice.METADATA_WITHOUT_GRANT_TYPES)) {
                m.putArray("grant_types_supported")
                        .add(defects.contains(Defect.METADATA_WITHOUT_TOKEN_EXCHANGE) ? "authorization_code" : TOKEN_EXCHANGE);
            }
            if (defects.contains(Defect.METADATA_TOKEN_TYPES_NOT_URIS)) {
                m.putArray("subject_token_types_supported").add("jwt").add("id_token").add("saml2");
            } else if (!defects.contains(Defect.METADATA_WITHOUT_TOKEN_TYPES)
                    && !choices.contains(Choice.ONLY_DID_KEY_SUBJECTS_AND_UNLISTED)) {
                ArrayNode types = m.putArray("subject_token_types_supported");
                if (!choices.contains(Choice.NO_JWT_CREDENTIALS)) {
                    types.add(SubjectTokens.JWT);
                }
                types.add(SubjectTokens.ID_TOKEN).add(SubjectTokens.SAML2);
            }
            if (defects.contains(Defect.METADATA_IDENTIFIER_TYPES_WITHOUT_HTTPS)) {
                m.putArray("subject_identifier_types_supported").add("https:").add("did:key");
            } else if (!defects.contains(Defect.METADATA_WITHOUT_IDENTIFIER_TYPES)) {
                m.putArray("subject_identifier_types_supported").add("https").add("did:key");
            }
            ArrayNode methods = m.putArray("token_endpoint_auth_methods_supported");
            if (choices.contains(Choice.CLIENTS_AUTHENTICATE)) {
                methods.add("client_secret_basic").add("client_secret_post");
            } else {
                methods.add("none");
            }
            return m.toString();
        }

        private void token(Request request, Response response, Callback callback) throws Exception {
            Map<String, String> form;
            try (InputStream in = Content.Source.asInputStream(request)) {
                form = parseForm(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            } catch (IllegalArgumentException e) {
                // RFC 6749 section 5.2: a request that is otherwise malformed is invalid_request, in JSON.
                error(response, callback, "invalid_request", "the body is not a form: " + e.getMessage());
                return;
            }
            if (choices.contains(Choice.CLIENTS_AUTHENTICATE) && !authenticates(request, form)) {
                response.getHeaders().put(HttpHeader.WWW_AUTHENTICATE, "Basic realm=\"clients\"");
                error(response, callback, 401, "invalid_client", "this server exchanges tokens for clients it knows");
                return;
            }
            if (!TOKEN_EXCHANGE.equals(form.get("grant_type"))) {
                error(response, callback, "unsupported_grant_type", "only token exchange is supported");
                return;
            }
            String subjectToken = form.get("subject_token");
            String type = form.get("subject_token_type");
            String resource = form.get("resource");
            String missing = defects.contains(Defect.MISSING_PARAMETERS_MISREPORTED) ? "invalid_grant" : "invalid_request";
            if (subjectToken == null || subjectToken.isBlank() || type == null || type.isBlank()) {
                error(response, callback, missing, "subject_token and subject_token_type are required");
                return;
            }
            if (resource == null || resource.isBlank()) {
                error(response, callback, choices.contains(Choice.MISSING_RESOURCE_IS_INVALID_TARGET)
                        ? "invalid_target" : missing, "resource is required");
                return;
            }
            SubjectTokens.Subject subject;
            if (broken) {
                subject = subjectTokens.unverified(subjectToken, type);
            } else {
                // "The authorization server MUST determine the realm URI of the identified resource
                // ... MUST reject any request in which the resource parameter identifies a resource
                // that does not belong to a realm for which it issues access tokens, using the
                // invalid_target error code".
                if (realmOf(resource) == null || choices.contains(Choice.RESOURCES_LOOKED_UP)
                        && !there.stream().allMatch(storage -> storage.test(resource))) {
                    error(response, callback, "invalid_target", "this server issues no tokens for " + resource);
                    return;
                }
                try {
                    subject = subjectTokens.verify(subjectToken, type, issuer());
                } catch (SubjectTokens.Invalid e) {
                    // RFC 8693 section 2.2.2: an invalid or unacceptable subject_token is invalid_request.
                    error(response, callback, defects.contains(Defect.SUBJECT_BLAMED_ON_THE_CLIENT) ? "invalid_client"
                            : "invalid_request", e.getMessage());
                    return;
                }
            }
            ObjectNode body = JSON.createObjectNode();
            String sub = defects.contains(Defect.ACCESS_TOKEN_SUBJECT_REWRITTEN)
                    ? "urn:uuid:" + UUID.nameUUIDFromBytes(subject.subject().getBytes(StandardCharsets.UTF_8)) : subject.subject();
            // "Authorization servers SHOULD issue tokens with short lifetimes (RECOMMENDED: 300
            // seconds or less)".
            int lifetime = defects.contains(Defect.ACCESS_TOKENS_LONG_LIVED) ? 3600 : 300;
            body.put("access_token", issue(sub, subject.clientId(),
                    defects.contains(Defect.ACCESS_TOKENS_FOR_WRONG_AUDIENCE) ? issuer()
                            : realmOf(resource) != null ? realmOf(resource) : resource,
                    java.time.Duration.ofSeconds(lifetime)));
            body.put("issued_token_type", ACCESS_TOKEN_TYPE);
            body.put("token_type", "Bearer");
            body.put("expires_in", lifetime);
            response.getHeaders().put(HttpHeader.CACHE_CONTROL, "no-store");
            response.getHeaders().put(HttpHeader.PRAGMA, "no-cache");
            write(response, callback, 200, body.toString());
        }

        /** By client_secret_basic, or by client_secret_post (RFC 6749 section 2.3.1). */
        private boolean authenticates(Request request, Map<String, String> form) {
            String header = request.getHeaders().get(HttpHeader.AUTHORIZATION);
            if (header != null && header.startsWith("Basic ")) {
                String[] pair = new String(java.util.Base64.getDecoder().decode(header.substring(6)), StandardCharsets.UTF_8).split(":", 2);
                return pair.length == 2 && CLIENT_ID.equals(java.net.URLDecoder.decode(pair[0], StandardCharsets.UTF_8))
                        && CLIENT_SECRET.equals(java.net.URLDecoder.decode(pair[1], StandardCharsets.UTF_8));
            }
            return CLIENT_ID.equals(form.get("client_id")) && CLIENT_SECRET.equals(form.get("client_secret"));
        }

        private void error(Response response, Callback callback, String error, String description) {
            error(response, callback, 400, error, description);
        }

        private void error(Response response, Callback callback, int status, String error, String description) {
            ObjectNode body = JSON.createObjectNode();
            body.put("error", error);
            body.put("error_description", description);
            response.getHeaders().put(HttpHeader.CACHE_CONTROL, "no-store");
            write(response, callback, status, body.toString());
        }

        private void write(Response response, Callback callback, int status, String body) {
            response.setStatus(status);
            if (body == null) {
                callback.succeeded();
                return;
            }
            response.getHeaders().put(HttpHeader.CONTENT_TYPE, "application/json");
            response.write(true, ByteBuffer.wrap(body.getBytes(StandardCharsets.UTF_8)), callback);
        }
    }

    /** @throws IllegalArgumentException for a percent-encoding that is none, such as {@code %zz} */
    static Map<String, String> parseForm(String body) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String pair : body.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int eq = pair.indexOf('=');
            String name = URLDecoder.decode(eq < 0 ? pair : pair.substring(0, eq), StandardCharsets.UTF_8);
            String value = eq < 0 ? "" : URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
            out.putIfAbsent(name, value);
        }
        return out;
    }
}

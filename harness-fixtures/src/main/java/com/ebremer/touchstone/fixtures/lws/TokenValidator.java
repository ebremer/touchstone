package com.ebremer.touchstone.fixtures.lws;

import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import javax.crypto.spec.SecretKeySpec;

import com.ebremer.touchstone.fixtures.as.MacSecret;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.KeySourceException;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKMatcher;
import com.nimbusds.jose.jwk.JWKSelector;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.DefaultJOSEObjectTypeVerifier;
import com.nimbusds.jose.proc.JWSKeySelector;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.proc.DefaultJWTClaimsVerifier;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;

/**
 * Validates RFC 9068 access tokens the way a compliant LWS storage server must
 * (core WD authorization §): {@code typ} says it is one (RFC 9068 section 4), RS256 only
 * (so {@code alg=none} is rejected), signature
 * verified against the authorization server's {@code jwks_uri}, and {@code iss} /
 * {@code aud} / {@code exp} / {@code nbf} checked — {@code aud} must include the storage
 * URI. Returns the authenticated subject, or throws {@link InvalidTokenException}.
 *
 * Client-side JWK caching is disabled so a mid-session key rotation at the issuer is
 * observed immediately (the rotation negative case); the spec's caching guidance is a
 * SHOULD and not what these tests exercise.
 */
public final class TokenValidator {

    /** A token that fails any validation check — the storage must answer 401. */
    public static final class InvalidTokenException extends RuntimeException {
        public InvalidTokenException(String message) {
            super(message);
        }
    }

    /**
     * A check a broken twin of the reference storage leaves out ({@link Defect}): each is one a
     * compliant storage must make.
     */
    public enum Check { AUDIENCE, ISSUER, NOT_BEFORE, ISSUED_AT }

    private final DefaultJWTProcessor<SecurityContext> processor;
    private final String issuer;
    private final JWKSource<SecurityContext> jwks;
    private final String audience;
    private final Set<Check> unchecked;
    private final MacSecret confusion;
    /** The clock skew allowed, or null for Nimbus's own, a minute. */
    private final java.time.Duration skew;

    /** How long a fetch of the JWKS may take, in milliseconds. Nimbus's own limit, 500, refuses a good token on a busy computer. */
    private static final int JWKS_TIMEOUT = 10_000;

    /** @param audience the storage URI, which a valid token's {@code aud} includes */
    public TokenValidator(String issuer, URL jwksUri, String audience) {
        this(issuer, JWKSourceBuilder.<SecurityContext>create(jwksUri, new DefaultResourceRetriever(JWKS_TIMEOUT, JWKS_TIMEOUT))
                .cache(false)
                .refreshAheadCache(false)
                .rateLimited(false)
                .build(), audience);
    }

    /** With the keys from {@code jwks} directly, for an authorization server in the same process. */
    public TokenValidator(String issuer, JWKSource<SecurityContext> jwks, String audience) {
        this(issuer, jwks, audience, Set.of(), null, null);
    }

    private TokenValidator(String issuer, JWKSource<SecurityContext> jwks, String audience, Set<Check> unchecked,
            MacSecret confusion, java.time.Duration skew) {
        this.issuer = issuer;
        this.jwks = jwks;
        this.audience = audience;
        this.unchecked = Set.copyOf(unchecked);
        this.confusion = confusion;
        this.skew = skew;
        this.processor = new DefaultJWTProcessor<>();
        // RFC 9068 section 4: a resource server verifies that typ is one of these two, and rejects a token
        // with any other, so that no other JWT of the issuer, such as an ID Token, passes for an access token.
        processor.setJWSTypeVerifier(new DefaultJOSEObjectTypeVerifier<>(
                new JOSEObjectType("at+jwt"), new JOSEObjectType("application/at+jwt")));
        JWSKeySelector<SecurityContext> rs256 = new JWSVerificationKeySelector<>(JWSAlgorithm.RS256, jwks);
        processor.setJWSKeySelector(confusion == null ? rs256
                : (header, context) -> JWSAlgorithm.HS256.equals(header.getAlgorithm()) ? macSecrets(header, context)
                        : rs256.selectJWSKeys(header, context));
        DefaultJWTClaimsVerifier<SecurityContext> claims = new DefaultJWTClaimsVerifier<>(
                unchecked.contains(Check.AUDIENCE) ? null : audience,
                unchecked.contains(Check.ISSUER) ? new JWTClaimsSet.Builder().build()
                        : new JWTClaimsSet.Builder().issuer(issuer).build(),
                Set.of("sub", "iss", "aud", "exp"));
        if (skew != null) {
            claims.setMaxClockSkew((int) skew.toSeconds());
        }
        processor.setJWTClaimsSetVerifier(!unchecked.contains(Check.NOT_BEFORE) ? claims
                : (set, context) -> claims.verify(new JWTClaimsSet.Builder(set).notBeforeTime(null).build(), context));
    }

    /** This validator with {@code checks} left out: what a broken twin of the reference storage uses. */
    TokenValidator without(Set<Check> checks) {
        return new TokenValidator(issuer, jwks, audience, checks, confusion, skew);
    }

    /** This validator for resources whose realm URI is {@code realm}, which a token's {@code aud} must then include. */
    TokenValidator forAudience(String realm) {
        return realm.equals(audience) ? this : new TokenValidator(issuer, jwks, realm, unchecked, confusion, skew);
    }

    /** This validator allowing {@code clockSkew} between the clocks of the storage and the authorization server. */
    TokenValidator allowing(java.time.Duration clockSkew) {
        return new TokenValidator(issuer, jwks, audience, unchecked, confusion, clockSkew);
    }

    /**
     * This validator, but asking the token how to use the key: with HS256, the public key in {@code form} is the
     * secret of a MAC. What a broken twin of the reference storage uses.
     */
    TokenValidator confusedBy(MacSecret form) {
        return new TokenValidator(issuer, jwks, audience, unchecked, form, skew);
    }

    private List<SecretKeySpec> macSecrets(JWSHeader header, SecurityContext context) throws KeySourceException {
        JWKSelector named = new JWKSelector(new JWKMatcher.Builder().keyID(header.getKeyID()).build());
        List<SecretKeySpec> secrets = new ArrayList<>();
        for (JWK key : jwks.get(named, context)) {
            try {
                secrets.add(new SecretKeySpec(confusion.of(key.toRSAKey().toRSAPublicKey(), key.toJSONString()), "HmacSHA256"));
            } catch (JOSEException e) {
                throw new KeySourceException("not a usable RSA key: " + e.getMessage(), e);
            }
        }
        return secrets;
    }

    /** @return the validated subject (sub claim) */
    public String validate(String bearerToken) {
        return claims(bearerToken).getSubject();
    }

    /** @return the validated token's claims, for the subject and the client it names */
    public JWTClaimsSet claims(String bearerToken) {
        JWTClaimsSet claims;
        try {
            claims = processor.process(bearerToken, null);
        } catch (Exception e) {
            throw new InvalidTokenException(e.getMessage() == null ? e.toString() : e.getMessage());
        }
        // Nimbus accepts a token whose aud includes the storage, which is what the 19 October 2026
        // draft asks ("Verify the aud claim includes the URI of the storage"), and does not look at
        // iat. A token issued in the future was not issued.
        if (!unchecked.contains(Check.ISSUED_AT) && claims.getIssueTime() != null
                && claims.getIssueTime().toInstant().isAfter(java.time.Instant.now().plusSeconds(60))) {
            throw new InvalidTokenException("iat lies in the future");
        }
        return claims;
    }

    public String audience() {
        return audience;
    }
}

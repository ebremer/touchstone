package com.ebremer.touchstone.fixtures.lws;

import java.net.URL;
import java.util.Set;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.DefaultJOSEObjectTypeVerifier;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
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

    /** @param audience the storage URI, which a valid token's {@code aud} includes */
    public TokenValidator(String issuer, URL jwksUri, String audience) {
        this(issuer, JWKSourceBuilder.<SecurityContext>create(jwksUri)
                .cache(false)
                .refreshAheadCache(false)
                .rateLimited(false)
                .build(), audience);
    }

    /** With the keys from {@code jwks} directly, for an authorization server in the same process. */
    public TokenValidator(String issuer, JWKSource<SecurityContext> jwks, String audience) {
        this(issuer, jwks, audience, Set.of());
    }

    private TokenValidator(String issuer, JWKSource<SecurityContext> jwks, String audience, Set<Check> unchecked) {
        this.issuer = issuer;
        this.jwks = jwks;
        this.audience = audience;
        this.unchecked = Set.copyOf(unchecked);
        this.processor = new DefaultJWTProcessor<>();
        // RFC 9068 section 4: a resource server verifies that typ is one of these two, and rejects a token
        // with any other, so that no other JWT of the issuer, such as an ID Token, passes for an access token.
        processor.setJWSTypeVerifier(new DefaultJOSEObjectTypeVerifier<>(
                new JOSEObjectType("at+jwt"), new JOSEObjectType("application/at+jwt")));
        processor.setJWSKeySelector(new JWSVerificationKeySelector<>(JWSAlgorithm.RS256, jwks));
        DefaultJWTClaimsVerifier<SecurityContext> claims = new DefaultJWTClaimsVerifier<>(
                unchecked.contains(Check.AUDIENCE) ? null : audience,
                unchecked.contains(Check.ISSUER) ? new JWTClaimsSet.Builder().build()
                        : new JWTClaimsSet.Builder().issuer(issuer).build(),
                Set.of("sub", "iss", "aud", "exp"));
        processor.setJWTClaimsSetVerifier(!unchecked.contains(Check.NOT_BEFORE) ? claims
                : (set, context) -> claims.verify(new JWTClaimsSet.Builder(set).notBeforeTime(null).build(), context));
    }

    /** This validator with {@code checks} left out: what a broken twin of the reference storage uses. */
    TokenValidator without(Set<Check> checks) {
        return new TokenValidator(issuer, jwks, audience, checks);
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

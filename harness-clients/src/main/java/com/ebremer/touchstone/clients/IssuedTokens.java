package com.ebremer.touchstone.clients;

import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * The access tokens a session handed out, so that a request carrying one can be told from any other.
 * A session can ask for tokens for a day, so not all of them are kept: one is forgotten a while after it
 * expires, and the oldest first when there are more than {@value #MAX}, as the SAML identity
 * provider forgets its assertions.
 */
final class IssuedTokens {

    /** Access tokens remembered at most. */
    static final int MAX = 1000;
    /** How long an expired token is still known, for a client that has not noticed. */
    static final Duration AFTER_EXPIRY = Duration.ofMinutes(10);

    private final Map<String, Instant> expiries = new LinkedHashMap<>();
    private final int max;

    IssuedTokens() {
        this(MAX);
    }

    IssuedTokens(int max) {
        this.max = max;
    }

    void add(String token, Instant expires) {
        add(token, expires, Instant.now());
    }

    synchronized void add(String token, Instant expires, Instant now) {
        expiries.values().removeIf(e -> e.plus(AFTER_EXPIRY).isBefore(now));
        expiries.remove(token);
        expiries.put(token, expires);
        Iterator<String> oldest = expiries.keySet().iterator();
        while (expiries.size() > max) {
            oldest.next();
            oldest.remove();
        }
    }

    synchronized boolean contains(String token) {
        return expiries.containsKey(token);
    }

    /** Those it knows now. */
    synchronized Set<String> all() {
        return Set.copyOf(expiries.keySet());
    }
}

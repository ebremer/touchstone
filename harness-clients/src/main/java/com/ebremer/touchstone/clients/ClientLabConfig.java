package com.ebremer.touchstone.clients;

import java.net.URI;
import java.time.Duration;

/**
 * How a client-session service runs, and the bounds it keeps (CLIENT-TESTING.md section 8.2).
 *
 * @param publicBase the service's public URL, with a path and no trailing slash, such as
 *     {@code https://example.org/touchstone/clients}; requests arrive with that path (a reverse
 *     proxy keeps it), and every URL a session hands out starts with this
 * @param bindHost the interface to listen on, normally the loopback one behind a reverse proxy
 * @param port the port to listen on; 0 picks a free one
 * @param trustForwardedFor whether X-Forwarded-For names the client's address, as it does behind
 *     a reverse proxy that replaces it; otherwise the connection's address is used
 * @param maxSessions live sessions at once
 * @param sessionsPerAddressPerHour sessions one address may start in an hour
 * @param idleTimeout a session with no request for this long ends
 * @param maxLifetime a session ends this long after it started, busy or not
 * @param maxBodyBytes the largest request body a session accepts
 * @param maxRecordedResponseBytes how much of a response body the traffic log keeps
 * @param maxExchanges exchanges the traffic log keeps; older ones are dropped, and counted
 * @param maxResources resources one session's storage may hold
 * @param maxStorageBytes bytes one session's storage may hold
 * @param requestBurst requests a session may send at once
 * @param requestsPerSecond the sustained rate after a burst
 * @param tokenLifetime how long an access token handed out by the session lives
 * @param indexLag how long a write takes to reach the type index and search (Traps#indexLag)
 * @param maxDeliveries notifications one session may send to inboxes
 * @param allowPrivateInboxes whether notifications may go to http URLs and private addresses: for
 *     local development and the self-test only, never on a public service (section 8.3)
 * @param secondOrigin another origin, a scheme and an authority, that reaches the service too and
 *     serves one thing: the protected resource metadata the third decoy's 401 names (D-0126);
 *     null for none, and then sessions have no third decoy and the rule it is for is inapplicable
 * @param secondPort a port to listen on for the second origin, on {@code bindHost}, normally the one
 *     the second origin names; -1 when requests for it reach {@code port}, as behind a reverse proxy
 *     that keeps the Host header
 */
public record ClientLabConfig(URI publicBase, String bindHost, int port, boolean trustForwardedFor,
                              int maxSessions, int sessionsPerAddressPerHour, Duration idleTimeout,
                              Duration maxLifetime, int maxBodyBytes, int maxRecordedResponseBytes,
                              int maxExchanges, int maxResources, long maxStorageBytes, int requestBurst,
                              double requestsPerSecond, Duration tokenLifetime, Duration indexLag,
                              int maxDeliveries, boolean allowPrivateInboxes, URI secondOrigin, int secondPort) {

    public ClientLabConfig {
        String base = publicBase.toString();
        if (base.endsWith("/") || publicBase.getRawPath() == null || publicBase.getRawPath().isEmpty()
                || publicBase.getRawQuery() != null || publicBase.getRawFragment() != null) {
            throw new IllegalArgumentException("the public base is an http(s) URL with a path and no trailing slash: "
                    + publicBase);
        }
        if (secondOrigin != null) {
            String scheme = secondOrigin.getScheme();
            if (scheme == null || !(scheme.equals("http") || scheme.equals("https")) || secondOrigin.getRawAuthority() == null
                    || (secondOrigin.getRawPath() != null && !secondOrigin.getRawPath().isEmpty())
                    || secondOrigin.getRawQuery() != null || secondOrigin.getRawFragment() != null) {
                throw new IllegalArgumentException("the second origin is an http(s) scheme and an authority, without a path: "
                        + secondOrigin);
            }
            if ((secondOrigin.getScheme() + "://" + secondOrigin.getRawAuthority()).equalsIgnoreCase(
                    publicBase.getScheme() + "://" + publicBase.getRawAuthority())) {
                throw new IllegalArgumentException("the second origin is the public base's own: " + secondOrigin);
            }
        } else if (secondPort >= 0) {
            throw new IllegalArgumentException("a second port needs a second origin");
        }
        if (secondPort == 0 || secondPort < -1 || secondPort > 65535) {
            throw new IllegalArgumentException("the second port is a port, or -1 for none: " + secondPort);
        }
    }

    /** A service with no second origin. */
    public ClientLabConfig(URI publicBase, String bindHost, int port, boolean trustForwardedFor,
                           int maxSessions, int sessionsPerAddressPerHour, Duration idleTimeout,
                           Duration maxLifetime, int maxBodyBytes, int maxRecordedResponseBytes,
                           int maxExchanges, int maxResources, long maxStorageBytes, int requestBurst,
                           double requestsPerSecond, Duration tokenLifetime, Duration indexLag,
                           int maxDeliveries, boolean allowPrivateInboxes) {
        this(publicBase, bindHost, port, trustForwardedFor, maxSessions, sessionsPerAddressPerHour, idleTimeout,
                maxLifetime, maxBodyBytes, maxRecordedResponseBytes, maxExchanges, maxResources, maxStorageBytes,
                requestBurst, requestsPerSecond, tokenLifetime, indexLag, maxDeliveries, allowPrivateInboxes, null, -1);
    }

    /** The bounds CLIENT-TESTING.md section 8.2 gives, for a service at {@code publicBase}. */
    public static ClientLabConfig defaults(URI publicBase, String bindHost, int port) {
        return new ClientLabConfig(publicBase, bindHost, port, false,
                100, 20, Duration.ofHours(2), Duration.ofHours(24),
                1 << 20, 64 << 10, 5000, 500, 16L << 20, 200, 20,
                Duration.ofHours(1), Duration.ofSeconds(3), 500, false);
    }

    /** The path every request to the service starts with: the public base's path. */
    public String basePath() {
        return publicBase.getRawPath();
    }

    /** The scheme, host and port of the public base. */
    public String origin() {
        return publicBase.getScheme() + "://" + publicBase.getRawAuthority();
    }

    public ClientLabConfig withTrustForwardedFor(boolean trust) {
        return new ClientLabConfig(publicBase, bindHost, port, trust, maxSessions, sessionsPerAddressPerHour,
                idleTimeout, maxLifetime, maxBodyBytes, maxRecordedResponseBytes, maxExchanges, maxResources,
                maxStorageBytes, requestBurst, requestsPerSecond, tokenLifetime, indexLag, maxDeliveries,
                allowPrivateInboxes, secondOrigin, secondPort);
    }

    /** The same, with private inboxes allowed or not: allowed only for local development and the self-test. */
    public ClientLabConfig withPrivateInboxes(boolean allow) {
        return new ClientLabConfig(publicBase, bindHost, port, trustForwardedFor, maxSessions, sessionsPerAddressPerHour,
                idleTimeout, maxLifetime, maxBodyBytes, maxRecordedResponseBytes, maxExchanges, maxResources,
                maxStorageBytes, requestBurst, requestsPerSecond, tokenLifetime, indexLag, maxDeliveries, allow,
                secondOrigin, secondPort);
    }

    /**
     * The same, with {@code origin} as the second origin (D-0126), listened for on {@code port} of the
     * bind host, or, with port -1, reaching the service's own port.
     */
    public ClientLabConfig withSecondOrigin(URI origin, int port) {
        return new ClientLabConfig(publicBase, bindHost, this.port, trustForwardedFor, maxSessions,
                sessionsPerAddressPerHour, idleTimeout, maxLifetime, maxBodyBytes, maxRecordedResponseBytes, maxExchanges,
                maxResources, maxStorageBytes, requestBurst, requestsPerSecond, tokenLifetime, indexLag, maxDeliveries,
                allowPrivateInboxes, origin, port);
    }

    /** The second origin as a string, scheme and authority; null when there is none. */
    public String secondOriginString() {
        return secondOrigin == null ? null : secondOrigin.getScheme() + "://" + secondOrigin.getRawAuthority();
    }
}

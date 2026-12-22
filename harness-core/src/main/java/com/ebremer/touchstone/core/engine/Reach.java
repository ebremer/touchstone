package com.ebremer.touchstone.core.engine;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.ebremer.touchstone.core.exec.ProvisioningException;
import com.ebremer.touchstone.core.exec.Target;

/**
 * How far a run goes on a target's word (DESIGN.md section 7.1; EXECUTION.md sections 5.2 and 10,
 * D-0139). The target names nearly every URL the engine uses, in a {@code Location}, a {@code Link}
 * or a listing, and some of those URLs are sent alice's token or a DELETE. A server with a mistake
 * in it, such as one that builds its links from another deployment's name, must not turn the engine
 * on that deployment, or on what was in the storage before the run. So:
 *
 * <ul>
 * <li>an identity's credentials go only to the target's origins: that of the URL it is registered
 *     by, that of the storage root its description names, and those its {@code origins} property
 *     lists;</li>
 * <li>a URL is taken for something the run created, and so for something to delete, only when it is
 *     on one of those origins and is neither the resource it was created through, nor the
 *     registered URL, nor the run root, nor anything above one of them.</li>
 * </ul>
 */
final class Reach {

    /** The target property naming further origins, separated by spaces or commas. */
    static final String ORIGINS = "origins";

    private final Set<String> origins = ConcurrentHashMap.newKeySet();
    private final Set<URI> kept = ConcurrentHashMap.newKeySet();

    Reach(Target target) {
        for (String value : target.properties().getOrDefault(ORIGINS, "").trim().split("[\\s,]+")) {
            if (value.isEmpty()) {
                continue;
            }
            String origin = origin(value);
            if (origin == null) {
                throw new ProvisioningException("target '" + target.id() + "': its " + ORIGINS + " property names "
                        + value + ", which is not an http or https origin");
            }
            origins.add(origin);
        }
        if (target.storage() != null) {
            registered(target.storage());
        }
        if (target.baseUrl() != null) {
            registered(target.baseUrl());
        }
    }

    /** Adds a URL the target is known by: its origin is the target's, and it is never deleted. */
    void registered(URI url) {
        String origin = origin(url.toString());
        if (origin != null) {
            origins.add(origin);
        }
        keep(url);
    }

    /** Has nothing created later be taken for {@code url}, or for anything above it. */
    void keep(URI url) {
        kept.add(url);
    }

    /** Whether {@code url} is on one of the target's origins. */
    boolean admits(URI url) {
        String origin = origin(url.toString());
        return origin != null && origins.contains(origin);
    }

    /**
     * Why {@code url} cannot be something the run created through a request to {@code from}, or null
     * when it can be. What this refuses is neither used nor deleted.
     */
    String refusal(URI url, URI from) {
        if (!admits(url)) {
            return "it is not on an origin of the target (" + String.join(", ", new java.util.TreeSet<>(origins))
                    + "; the target's " + ORIGINS + " property can name more)";
        }
        if (reaches(url, from)) {
            return "it is " + from + " itself, or is above it";
        }
        for (URI k : kept) {
            if (reaches(url, k)) {
                return "it is " + k + ", which was there before it, or is above it";
            }
        }
        return null;
    }

    /** Whether {@code url} is {@code other} or, by its path, above it: a DELETE of it could take {@code other} along. */
    private static boolean reaches(URI url, URI other) {
        if (!java.util.Objects.equals(origin(url.toString()), origin(other.toString()))) {
            return false;
        }
        List<String> above = segments(url);
        List<String> path = segments(other);
        if (above.size() > path.size() || !path.subList(0, above.size()).equals(above)) {
            return false;
        }
        // A server that names its resources by query is registered by a URL with one; for any other,
        // a query on the registered path may well be ignored, and so does not tell the two apart.
        boolean byQuery = above.size() == path.size() && !query(url).isEmpty() && !query(other).isEmpty();
        return !byQuery || query(url).equals(query(other));
    }

    /** Whether {@code url} is on {@code container}'s origin with a path below its path. */
    static boolean below(URI url, URI container) {
        if (!java.util.Objects.equals(origin(url.toString()), origin(container.toString()))) {
            return false;
        }
        List<String> top = segments(container);
        List<String> path = segments(url);
        return path.size() > top.size() && path.subList(0, top.size()).equals(top);
    }

    /** Whether two URLs name the same resource, as far as their origin, path and query say. */
    static boolean same(URI a, URI b) {
        return java.util.Objects.equals(origin(a.toString()), origin(b.toString()))
                && segments(a).equals(segments(b)) && query(a).equals(query(b));
    }

    private static String query(URI url) {
        return url.getRawQuery() == null ? "" : url.getRawQuery();
    }

    /**
     * A path as a server might read it: escapes decoded, then empty and dot segments resolved, so
     * that {@code /data/run/%2e%2e//} is seen to be {@code /data/}.
     */
    private static List<String> segments(URI url) {
        List<String> out = new ArrayList<>();
        String path = url.getPath() == null ? "" : url.getPath();
        for (String s : path.split("/")) {
            if (s.equals("..")) {
                if (!out.isEmpty()) {
                    out.removeLast();
                }
            } else if (!s.isEmpty() && !s.equals(".")) {
                out.add(s);
            }
        }
        return out;
    }

    /** {@code scheme://host:port} of an http or https URL, lower case and with the port written out; else null. */
    private static String origin(String url) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            return null;
        }
        if (uri.getScheme() == null || uri.getHost() == null) {
            return null;
        }
        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        int port = switch (scheme) {
            case "https" -> uri.getPort() < 0 ? 443 : uri.getPort();
            case "http" -> uri.getPort() < 0 ? 80 : uri.getPort();
            default -> -1;
        };
        return port < 0 ? null : scheme + "://" + uri.getHost().toLowerCase(Locale.ROOT) + ":" + port;
    }
}

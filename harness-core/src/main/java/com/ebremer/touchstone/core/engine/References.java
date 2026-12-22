package com.ebremer.touchstone.core.engine;

import java.net.URI;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resolves a URI reference against a base as RFC 3986 section 5.2 says. {@link URI#resolve} follows the
 * RFC before it, 2396, which differs where a server is most likely to be terse: {@code ?page=2} against
 * {@code /search} is {@code /search?page=2} here and {@code /?page=2} there, and an empty reference, such as
 * {@code <>} in a {@code Link}, is the base itself and not its directory.
 */
public final class References {

    /** RFC 3986 appendix B: scheme, authority, path, query and fragment, the absent ones null. */
    private static final Pattern PARTS = Pattern.compile("^(?:([^:/?#]+):)?(?://([^/?#]*))?([^?#]*)(?:\\?([^#]*))?(?:#(.*))?$",
            Pattern.DOTALL);

    private References() {
    }

    /** The same, as a URI. Throws IllegalArgumentException when the outcome is not one {@link URI} can hold. */
    public static URI resolve(URI base, String reference) {
        return URI.create(resolve(base.toString(), reference));
    }

    /** What {@code reference} names on a resource at {@code base}, an absolute URI. Works on the text, and refuses none. */
    public static String resolve(String base, String reference) {
        Matcher r = parts(reference.trim());
        Matcher b = parts(base);
        String scheme = b.group(1);
        String authority = b.group(2);
        String path;
        String query = r.group(4);
        if (r.group(1) != null) {
            scheme = r.group(1);
            authority = r.group(2);
            path = withoutDots(r.group(3));
        } else if (r.group(2) != null) {
            authority = r.group(2);
            path = withoutDots(r.group(3));
        } else if (r.group(3).isEmpty()) {
            path = b.group(3);
            query = query != null ? query : b.group(4);
        } else if (r.group(3).startsWith("/")) {
            path = withoutDots(r.group(3));
        } else {
            // Merged with the base's path up to its last slash (section 5.2.3).
            String directory = authority != null && b.group(3).isEmpty() ? "/"
                    : b.group(3).substring(0, b.group(3).lastIndexOf('/') + 1);
            path = withoutDots(directory + r.group(3));
        }
        return (scheme == null ? "" : scheme + ":") + (authority == null ? "" : "//" + authority) + path
                + (query == null ? "" : "?" + query) + (r.group(5) == null ? "" : "#" + r.group(5));
    }

    private static Matcher parts(String uri) {
        Matcher m = PARTS.matcher(uri);
        if (!m.matches()) {
            throw new IllegalStateException("every string is a URI reference by RFC 3986 appendix B: " + uri);
        }
        return m;
    }

    /** RFC 3986 section 5.2.4: "." and ".." segments taken out, and never above the root. */
    private static String withoutDots(String path) {
        if (!path.contains(".")) {
            return path;
        }
        String[] segments = path.split("/", -1);
        java.util.ArrayDeque<String> out = new java.util.ArrayDeque<>();
        boolean rooted = path.startsWith("/");
        for (int i = rooted ? 1 : 0; i < segments.length; i++) {
            boolean last = i == segments.length - 1;
            switch (segments[i]) {
                case "." -> {
                    if (last) {
                        out.addLast("");
                    }
                }
                case ".." -> {
                    out.pollLast();
                    if (last) {
                        out.addLast("");
                    }
                }
                default -> out.addLast(segments[i]);
            }
        }
        return (rooted ? "/" : "") + String.join("/", out);
    }
}

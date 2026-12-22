package com.ebremer.touchstone.fixtures;

import java.net.URI;

/**
 * Reference resolution for the reference server and client. {@link URI#resolve} follows RFC 2396; this mends
 * the cases RFC 3986 section 5.2 changed: a reference that is empty or only a query, a base without a path, and
 * {@code ..} beyond the root. The engine has a resolver of its own, so that one of them can catch the other out.
 */
public final class Refs {

    private Refs() {
    }

    public static URI resolve(URI base, String reference) {
        String ref = reference.trim();
        String b = base.toString();
        int hash = b.indexOf('#');
        b = hash < 0 ? b : b.substring(0, hash);
        if (ref.isEmpty() || ref.startsWith("#")) {
            return URI.create(b + ref);
        }
        if (ref.startsWith("?")) {
            int q = b.indexOf('?');
            return URI.create((q < 0 ? b : b.substring(0, q)) + ref);
        }
        URI from = base.getRawAuthority() != null && base.getRawPath().isEmpty()
                ? URI.create(base.getScheme() + "://" + base.getRawAuthority() + "/") : base;
        return URI.create(from.resolve(ref).toString().replaceFirst("^([^:/?#]+://[^/?#]*)(?:/\\.\\.)+(?=[/?#]|$)", "$1"));
    }
}

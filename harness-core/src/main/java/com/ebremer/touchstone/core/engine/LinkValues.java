package com.ebremer.touchstone.core.engine;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * RFC 8288 section 3 {@code Link} header parsing, as EXECUTION.md section 7.4 requires:
 * comma-separated link-values in any number of field lines, quoted parameters, and
 * space-separated relation lists. Targets and anchors resolve against the request URL. The links of
 * a message are of one resource, the request URL's unless the caller says otherwise, and a link-value
 * whose {@code anchor} names another is about that one, so it is dropped.
 */
final class LinkValues {

    /** One link-value: its resolved target, its relation types and its other parameters (names lower case). */
    record Link(String target, List<String> rels, Map<String, String> params) {

        /** Registered relation names compare case-insensitively, extension relation types (URIs) exactly. */
        boolean hasRel(String rel) {
            boolean uri = rel.indexOf(':') >= 0;
            for (String r : rels) {
                if (uri ? r.equals(rel) : r.equalsIgnoreCase(rel)) {
                    return true;
                }
            }
            return false;
        }

        String param(String name) {
            return params.get(name.toLowerCase(Locale.ROOT));
        }
    }

    private LinkValues() {
    }

    /** Every link of every field line that is of the request URL's resource, in order. */
    static List<Link> parse(List<String> fieldLines, URI requestUrl) {
        return parse(fieldLines, requestUrl, requestUrl);
    }

    /** Every link of every field line that is of {@code context}, which one without an {@code anchor} is, in order. */
    static List<Link> parse(List<String> fieldLines, URI requestUrl, URI context) {
        List<Link> out = new ArrayList<>();
        for (String field : fieldLines) {
            for (String value : Headers.splitTopLevel(field)) {
                Link link = parseOne(value, requestUrl, context);
                if (link != null) {
                    out.add(link);
                }
            }
        }
        return out;
    }

    private static Link parseOne(String value, URI requestUrl, URI context) {
        String v = value.trim();
        int open = v.indexOf('<');
        int close = v.indexOf('>', open + 1);
        if (open != 0 || close < 0) {
            return null;
        }
        String target = v.substring(1, close).trim();
        Map<String, String> params = new LinkedHashMap<>();
        for (String part : Headers.splitParams(v.substring(close + 1))) {
            String p = part.trim();
            if (p.isEmpty()) {
                continue;
            }
            int eq = p.indexOf('=');
            String name = (eq < 0 ? p : p.substring(0, eq)).trim().toLowerCase(Locale.ROOT);
            String val = eq < 0 ? "" : Headers.unquote(p.substring(eq + 1).trim());
            // RFC 8288 section 3.3: occurrences after the first rel are ignored.
            params.putIfAbsent(name, val);
        }
        String resolved = resolve(requestUrl, target);
        String anchor = params.get("anchor");
        if (anchor != null && !resolve(requestUrl, anchor).equals(context.toString())) {
            return null;
        }
        List<String> rels = new ArrayList<>();
        String rel = params.get("rel");
        if (rel != null) {
            for (String r : rel.trim().split("\\s+")) {
                if (!r.isEmpty()) {
                    rels.add(r);
                }
            }
        }
        return new Link(resolved, List.copyOf(rels), Map.copyOf(params));
    }

    /** What {@code reference} names on a message whose URL is {@code base}, or null when it is no URI reference. */
    static String iri(URI base, String reference) {
        try {
            return References.resolve(base, reference).toString();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    static String resolve(URI base, String reference) {
        return base == null ? reference : References.resolve(base.toString(), reference);
    }

    /**
     * Whether two absolute URIs have the same scheme and authority (EXECUTION.md section 7.8,
     * {@code sameOrigin}): scheme and host compare case-insensitively, an absent port is the
     * scheme's default, and user information compares exactly. False when either is not an
     * absolute URI with a host.
     */
    static boolean sameOrigin(String a, String b) {
        try {
            URI x = URI.create(a);
            URI y = URI.create(b);
            if (x.getScheme() == null || y.getScheme() == null || x.getHost() == null || y.getHost() == null) {
                return false;
            }
            return x.getScheme().equalsIgnoreCase(y.getScheme()) && x.getHost().equalsIgnoreCase(y.getHost())
                    && port(x) == port(y) && java.util.Objects.equals(x.getRawUserInfo(), y.getRawUserInfo());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static int port(URI uri) {
        if (uri.getPort() >= 0) {
            return uri.getPort();
        }
        return switch (uri.getScheme().toLowerCase(Locale.ROOT)) {
            case "https", "wss" -> 443;
            case "http", "ws" -> 80;
            default -> -1;
        };
    }

    /** Serialises request links as EXECUTION.md section 6.2 says: {@code <href>; rel="rel"[; type="t"]}, joined by ", ". */
    static String serialize(List<String[]> links) {
        StringBuilder sb = new StringBuilder();
        for (String[] l : links) {
            if (!sb.isEmpty()) {
                sb.append(", ");
            }
            sb.append('<').append(l[0]).append(">; rel=\"").append(l[1]).append('"');
            if (l[2] != null) {
                sb.append("; type=\"").append(l[2]).append('"');
            }
        }
        return sb.toString();
    }
}

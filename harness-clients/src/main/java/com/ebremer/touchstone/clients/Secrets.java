package com.ebremer.touchstone.clients;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds credentials where no name gives them away (OBSERVATION.md section 9): a token under a query
 * parameter or a header of the client's own, echoed in an answer, or pasted into a body. {@link
 * Redaction} knows a credential by the field it is in; this knows it by what it looks like, or by
 * having seen it.
 *
 * <p>A JWT and a SAML assertion are known by their form, whoever made them. Any other token is known
 * once it has been in a place only a credential goes: a token response, or an {@code Authorization}
 * field.
 */
final class Secrets {

    /** A shorter credential, such as a client's {@code Bearer test}, would be found in ordinary text. */
    static final int SHORTEST = 16;
    /** Credentials without a form of their own that are remembered, the latest ones. */
    static final int REMEMBERED = 100;

    /** What a bearer token is made of (RFC 6750 section 2.1). A URL is not one, though a confused client may send it as one. */
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9._~+/-]+=*");
    /** The base64 of XML that starts as a SAML assertion does: {@code <saml:Assertion}, {@code <saml2:}, {@code <Assertion}. */
    private static final Pattern SAML = Pattern.compile("(?:PHNhbWw|PEFzc2VydGlvb)[A-Za-z0-9+/_-]{40,}+=*");

    private final IssuedTokens opaque = new IssuedTokens(REMEMBERED);

    /** Remembers a credential, unless its form tells it, or it is too short, or no token, to look for. */
    void remember(String credential) {
        if (credential != null && credential.length() >= SHORTEST && TOKEN.matcher(credential).matches()
                && scrubForms(credential).equals(credential)) {
            opaque.add(credential, Instant.now().plus(Duration.ofDays(1)));
        }
    }

    /** {@code text} with every credential in it replaced by its fingerprint, as {@link Redaction#redacted} writes it. */
    String scrub(String text) {
        if (text == null || text.length() < SHORTEST) {
            return text;
        }
        String out = text;
        for (String secret : opaque.all()) {
            out = out.replace(secret, Redaction.redacted(secret));
            String encoded = URLEncoder.encode(secret, StandardCharsets.UTF_8);
            if (!encoded.equals(secret)) {
                out = out.replace(encoded, encoded(Redaction.redacted(secret)));
            }
        }
        return scrubForms(out);
    }

    /** A URL, its credential fields redacted by name and the rest of it scrubbed, percent-encoded or not. */
    String url(String url) {
        if (url == null) {
            return null;
        }
        int q = url.indexOf('?');
        String path = q < 0 ? url : url.substring(0, q);
        StringBuilder out = new StringBuilder();
        for (String segment : path.split("/", -1)) {
            out.append(out.isEmpty() && !path.startsWith("/") ? "" : "/").append(component(segment));
        }
        // The first segment of a path that starts with a slash is empty, and the loop has written its slash.
        String scrubbed = path.startsWith("/") ? out.substring(1) : out.toString();
        return q < 0 ? scrubbed : scrubbed + "?" + form(url.substring(q + 1));
    }

    /** A query or a form body, its credential fields redacted by name and its other values scrubbed. */
    String form(String encoded) {
        StringBuilder out = new StringBuilder();
        String separator = "";
        for (String pair : Redaction.form(encoded).split("&", -1)) {
            int eq = pair.indexOf('=');
            out.append(separator).append(eq < 0 ? component(pair)
                    : component(pair.substring(0, eq)) + "=" + component(pair.substring(eq + 1)));
            separator = "&";
        }
        return out.toString();
    }

    /** Header field lines, scrubbed. */
    Map<String, List<String>> headers(Map<String, List<String>> headers) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        headers.forEach((name, lines) -> out.put(name, lines.stream().map(this::scrub).toList()));
        return out;
    }

    /** A body as rules judge it, whatever its media type; the same array when there is nothing in it to hide. */
    byte[] body(byte[] body) {
        // One character for each byte, so that what is not text comes back as it was.
        String text = new String(body, StandardCharsets.ISO_8859_1);
        String scrubbed = scrub(text);
        return scrubbed.equals(text) ? body : scrubbed.getBytes(StandardCharsets.ISO_8859_1);
    }

    /** A path segment, or a form's name or value: scrubbed as it is, or as it reads once decoded. */
    private String component(String encoded) {
        String scrubbed = scrub(encoded);
        if (!scrubbed.equals(encoded)) {
            return scrubbed.contains("[redacted ") ? scrubbed.replace("[redacted ", "%5Bredacted+").replace("]", "%5D") : scrubbed;
        }
        if (encoded.indexOf('%') < 0) {
            return encoded;
        }
        String decoded = decode(encoded);
        String clean = scrub(decoded);
        return clean.equals(decoded) ? encoded : encoded(clean);
    }

    private static String scrubForms(String text) {
        StringBuilder out = new StringBuilder();
        int from = 0;
        for (int at = 0; at < text.length(); ) {
            int step = tokenCharacter(text, at);
            if (step == 0) {
                at++;
                continue;
            }
            int start = at;
            while (step > 0) {
                at += step;
                step = tokenCharacter(text, at);
            }
            // Each run is read once, and nothing after it, whether the body is all one run or many.
            int jwt = at - start < SHORTEST ? -1 : text.indexOf("eyJ", start, at);
            if (jwt < 0) {
                continue;
            }
            String token = text.substring(jwt, at).replace("%2E", ".").replace("%2e", ".");
            long dots = token.chars().filter(c -> c == '.').count();
            if (dots < 2 || token.indexOf('.') == token.length() - 2) {
                continue;
            }
            // A sentence may end after the token. A JWT without a signature ends with its second dot.
            boolean sentence = dots > 2 && text.charAt(at - 1) == '.';
            out.append(text, from, jwt).append(Redaction.redacted(sentence ? token.substring(0, token.length() - 1) : token));
            from = sentence ? at - 1 : at;
        }
        String jwts = from == 0 ? text : out.append(text, from, text.length()).toString();
        return SAML.matcher(jwts).replaceAll(m -> Matcher.quoteReplacement(Redaction.redacted(m.group())));
    }

    /** How many characters of {@code text} at {@code at} are one of a compact JWT's: 3 for a dot written %2E, 0 for none. */
    private static int tokenCharacter(String text, int at) {
        if (at >= text.length()) {
            return 0;
        }
        char c = text.charAt(at);
        if (c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '-' || c == '_' || c == '.') {
            return 1;
        }
        return c == '%' && text.regionMatches(true, at, "%2E", 0, 3) ? 3 : 0;
    }

    private static String encoded(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    /** {@code encoded} without its percent-encoding, or as it is when that is malformed. */
    static String decode(String encoded) {
        try {
            return URLDecoder.decode(encoded, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return encoded;
        }
    }

    /** The first value of field {@code name} in a form, decoded, or null. */
    static String formValue(String encoded, String name) {
        if (encoded == null) {
            return null;
        }
        for (String pair : encoded.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && decode(pair.substring(0, eq)).equals(name)) {
                return decode(pair.substring(eq + 1));
            }
        }
        return null;
    }
}

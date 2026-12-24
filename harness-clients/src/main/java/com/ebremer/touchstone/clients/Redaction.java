package com.ebremer.touchstone.clients;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;

/**
 * What the traffic log never keeps (CLIENT-TESTING.md section 8.4): credentials. Each is replaced
 * by a fingerprint, the first twelve hex digits of its SHA-256, so two requests carrying the same
 * token can still be told apart from two carrying different ones without either being shown.
 */
final class Redaction {

    /** Request and response headers whose values are credentials. */
    static final Set<String> HEADERS = Set.of("authorization", "proxy-authorization", "cookie", "set-cookie", "dpop");
    /** Form fields and JSON members that carry credentials, in token requests and responses. */
    static final Set<String> FIELDS = Set.of("access_token", "refresh_token", "id_token", "subject_token",
            "actor_token", "client_secret", "client_assertion", "code", "code_verifier", "password", "assertion");
    /** What else is one where nothing but credentials is sent: RFC 7009 and RFC 7662 call the token just that. */
    private static final Set<String> AT_ENDPOINT = Set.of("token", "device_code");

    private static final ObjectMapper JSON = new ObjectMapper();
    /** A quoted string with a query: the URL before it, and the query. */
    private static final java.util.regex.Pattern QUOTED_QUERY = java.util.regex.Pattern.compile("\"([^\"?]*)\\?([^\"]*)\"");

    private Redaction() {
    }

    static String fingerprint(String secret) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(secret.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 6);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String redacted(String secret) {
        return "[redacted " + fingerprint(secret) + "]";
    }

    /**
     * A credential header's value, its scheme kept: {@code Bearer [redacted 1a2b3c4d5e6f]}; a
     * {@code Location}'s query with the values of credential fields replaced, such as the
     * authorization code an OpenID Provider redirects with; and the same of the URLs quoted in a
     * {@code WWW-Authenticate}, whose {@code resource_metadata} is built from the URL requested,
     * query and all (RFC 9728 section 3.1), so a server can echo a token a client put there.
     */
    static String header(String name, String value) {
        if (name.equalsIgnoreCase("location")) {
            int q = value.indexOf('?');
            return q < 0 ? value : value.substring(0, q + 1) + form(value.substring(q + 1));
        }
        if (name.equalsIgnoreCase("www-authenticate")) {
            java.util.regex.Matcher m = QUOTED_QUERY.matcher(value);
            StringBuilder out = new StringBuilder();
            while (m.find()) {
                m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(
                        "\"" + m.group(1) + "?" + form(m.group(2)) + "\""));
            }
            return m.appendTail(out).toString();
        }
        if (!HEADERS.contains(name.toLowerCase(Locale.ROOT))) {
            return value;
        }
        int space = value.indexOf(' ');
        if ((name.equalsIgnoreCase("authorization") || name.equalsIgnoreCase("proxy-authorization")) && space > 0) {
            return value.substring(0, space) + " " + redacted(value.substring(space + 1).trim());
        }
        return redacted(value);
    }

    /** A query string or form body with the values of credential fields replaced. */
    static String form(String encoded) {
        return form(encoded, Set.of());
    }

    private static String form(String encoded, Set<String> more) {
        if (encoded == null || encoded.isEmpty()) {
            return encoded;
        }
        StringBuilder out = new StringBuilder();
        for (String pair : encoded.split("&", -1)) {
            if (!out.isEmpty()) {
                out.append('&');
            }
            int eq = pair.indexOf('=');
            String name = eq < 0 ? pair : pair.substring(0, eq);
            String decoded = Secrets.decode(name);
            if (eq >= 0 && (FIELDS.contains(decoded) || more.contains(decoded))) {
                String value = Secrets.decode(pair.substring(eq + 1));
                out.append(name).append('=').append(URLEncoder.encode(redacted(value), StandardCharsets.UTF_8));
            } else {
                out.append(pair);
            }
        }
        return out.toString();
    }

    /**
     * A request body sent where credentials go, such as a token endpoint, whatever its media type
     * says: {@code fetch} labels a string {@code text/plain}, and a form in it holds the same
     * credentials. As a form or as JSON when it is one, and otherwise nothing of it is kept.
     */
    static String credentialRequest(String body, boolean form) {
        if (body == null || body.isBlank()) {
            return body;
        }
        JsonNode json = form ? null : parse(body);
        return json != null ? json(body, json) : form || isForm(body) ? form(body, AT_ENDPOINT) : redacted(body);
    }

    /** An answer from where credentials are handed out: its credential members or fields replaced, the rest kept. */
    static String credentialAnswer(String body) {
        if (body == null || body.isBlank()) {
            return body;
        }
        JsonNode json = parse(body);
        return json != null ? json(body, json) : isForm(body) ? form(body, AT_ENDPOINT) : body;
    }

    /** Whether text is a form: name and value pairs with nothing in them that a form would have encoded. */
    private static boolean isForm(String text) {
        for (String pair : text.strip().split("&", -1)) {
            if (pair.indexOf('=') < 1 || pair.chars().anyMatch(c -> c <= ' ' || c == '<' || c == '"' || c == '{')) {
                return false;
            }
        }
        return true;
    }

    /** Whether an answer, read by {@link #parse}, is a token endpoint's that issues a token (RFC 6749 section 5.1). */
    static boolean issuesToken(JsonNode answer) {
        return answer != null && answer.path("access_token").isTextual() && answer.path("token_type").isTextual();
    }

    /** {@code text} as a JSON object or array, or null when it is neither. */
    static JsonNode parse(String text) {
        try {
            JsonNode node = JSON.readTree(text);
            return node != null && node.isContainerNode() ? node : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** A JSON document with the values of its credential members replaced, at any depth, or {@code text} when it has none. */
    private static String json(String text, JsonNode node) {
        return redactMembers(node) ? node.toString() : text;
    }

    private static boolean redactMembers(JsonNode node) {
        boolean changed = false;
        if (node instanceof ObjectNode object) {
            for (Map.Entry<String, JsonNode> e : object.properties()) {
                String name = e.getKey();
                if (e.getValue().isTextual() && (FIELDS.contains(name) || AT_ENDPOINT.contains(name))) {
                    e.setValue(TextNode.valueOf(redacted(e.getValue().textValue())));
                    changed = true;
                }
            }
        }
        for (JsonNode child : node) {
            changed |= redactMembers(child);
        }
        return changed;
    }
}

package com.ebremer.touchstone.core.results;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Server-side redaction (DESIGN.md paragraph 7.2): credentials are stripped before a
 * trace object even exists, so no consumer — CLI, report, MCP tool — can leak them.
 *
 * <p>Headers were the whole of it for a long time, which was only ever true because the
 * suite had not yet exercised a flow that carries a credential anywhere else. The core
 * draft's token exchange (5.2.3) puts a {@code subject_token} in a request body and an
 * {@code access_token} in the response, and OAuth has always allowed a token in a query
 * string. A credential that reaches {@code run.json}, {@code report.html} and every MCP
 * {@code get_trace} is not less exposed for having arrived in a body, so bodies and URLs
 * are scrubbed too.
 *
 * <p>The scrub is deliberately name-based and generous: it matches the well-known
 * credential parameter names wherever they appear as a JSON member, a form field or a
 * query parameter. It cannot catch a credential under a name nobody standardised, so it
 * is a floor, not a guarantee — which is the other reason bodies stay truncated.
 */
public final class Redaction {

    public static final String REDACTED = "[REDACTED]";
    private static final int MAX_BODY_CHARS = 2048;

    private static final Set<String> SENSITIVE = Set.of(
            "authorization", "proxy-authorization", "cookie", "set-cookie", "dpop",
            "dpop-nonce", "x-api-key", "api-key", "authentication-info", "proxy-authenticate");

    /**
     * Parameter names that carry a credential in OAuth 2.0, OIDC and RFC 8693 token
     * exchange — the flows the authorization and authentication modules test.
     */
    private static final String CREDENTIAL_NAMES =
            "access_token|refresh_token|id_token|subject_token|actor_token|requested_token"
            + "|client_secret|client_assertion|assertion|code|device_code|password|token";

    /**
     * {@code "access_token": "..."} in a JSON body, capturing the name and the quoting. An escaped quote
     * is part of the value, and a value the body ends in the middle of is one all the same.
     */
    private static final Pattern JSON_MEMBER = Pattern.compile(
            "(\"(?:" + CREDENTIAL_NAMES + ")\"\\s*:\\s*\")([^\"\\\\]*+(?:\\\\.[^\"\\\\]*+)*+)(\"?)",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    /** {@code access_token=...} in a form body or a query string. */
    private static final Pattern PARAM = Pattern.compile(
            "((?:^|[?&])(?:" + CREDENTIAL_NAMES + ")=)([^&\\s]*)",
            Pattern.CASE_INSENSITIVE);

    /**
     * The same in a URL inside other text, such as a {@code Link}, where the URL's delimiter ends the
     * value too. In a fragment as well, which is where OAuth's implicit grant puts a token.
     */
    private static final Pattern PARAM_IN_TEXT = Pattern.compile(
            "([?&#](?:" + CREDENTIAL_NAMES + ")=)([^&\\s<>\"',;]*)",
            Pattern.CASE_INSENSITIVE);

    private Redaction() {
    }

    public static Map<String, List<String>> redactHeaders(Map<String, List<String>> headers) {
        if (headers == null) {
            return null;
        }
        Map<String, List<String>> out = new LinkedHashMap<>();
        headers.forEach((name, values) ->
                out.put(name, SENSITIVE.contains(name.toLowerCase(Locale.ROOT)) ? List.of(REDACTED)
                        : values.stream().map(Redaction::redactText).toList()));
        return Map.copyOf(out);
    }

    /**
     * Text a server had a hand in that is no body: a header field, or the engine's sentence that quotes
     * one. A credential in it, such as a token in a {@code Location}'s query or a JWT in a challenge's
     * description, is blanked, and the rest stays, since it is the evidence.
     */
    public static String redactText(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        return redactJwts(replace(PARAM_IN_TEXT, text));
    }

    /**
     * A request URI with any credential-bearing query parameter blanked, and any JWT in it.
     * Applied to the trace's URI, which is otherwise reproduced verbatim in every report.
     */
    public static URI redactUri(URI uri) {
        if (uri == null) {
            return uri;
        }
        // Percent-encoded where a JWT was: a path may not hold a bracket, though a query may.
        String redacted = redactJwts(uri.getRawQuery() == null ? uri.toString() : replace(PARAM, uri.toString()),
                "%5BREDACTED%5D");
        return redacted.equals(uri.toString()) ? uri : URI.create(redacted);
    }

    /**
     * What a compact JWS or JWE looks like: a base64url JSON header (which always starts {@code eyJ}),
     * then two or more dot-separated base64url parts, the last possibly empty (an unsecured JWT). Access
     * tokens, ID Tokens and self-issued credentials all have this shape, whatever they are
     * called, so shape is the second net under the names.
     *
     * <p>The pattern takes whole runs of base64url characters, each only once, and
     * {@link #redactJwts} then looks for the {@code eyJ}: a pattern that began with it would read
     * the rest of the run again from every one a body repeats.
     */
    private static final Pattern DOTTED = Pattern.compile(
            "(?<![A-Za-z0-9_-])([A-Za-z0-9_-]++)(?:\\.[A-Za-z0-9_-]*+){2,4}+");

    /**
     * A check on a credential-bearing member: its description names the member by JSON pointer,
     * as in {@code json /access_token}. Only a pointer segment counts: {@code code} is a
     * credential name in OAuth, and "status code" is not a check on one.
     */
    private static final Pattern CREDENTIAL_CHECK = Pattern.compile(
            "(?i)/(?:" + CREDENTIAL_NAMES + ")(?![A-Za-z0-9_])");

    /** A body with credential-bearing JSON members, form fields and JWTs blanked, then truncated. */
    public static String redactBody(String body) {
        if (body == null || body.isEmpty()) {
            return body;
        }
        return truncate(redactJwts(replace(PARAM, replace(JSON_MEMBER, body))));
    }

    /**
     * An expectation's expected or actual value, as it goes into a result. A check on a
     * credential-bearing member (the description names one, as in {@code json /access_token})
     * records the fact of the value, never the value; anywhere else a JWT is blanked by shape.
     * Without this the value a check examined went into run.json and every trace verbatim, and
     * a token exchange test examines a live access token.
     */
    public static String redactValue(String description, String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        // "absent", "nothing" and "a value at /subject_token" say whether there is a value, not what it is.
        if (description != null && CREDENTIAL_CHECK.matcher(description).find()
                && !value.equals("absent") && !value.equals("nothing") && !value.startsWith("a value at ")) {
            return REDACTED;
        }
        return redactText(value);
    }

    private static String redactJwts(String text) {
        return redactJwts(text, REDACTED);
    }

    private static String redactJwts(String text, String replacement) {
        if (!text.contains("eyJ")) {
            return text;
        }
        Matcher m = DOTTED.matcher(text);
        StringBuilder out = new StringBuilder();
        int copied = 0;
        int from = 0;
        while (from < text.length() && m.find(from)) {
            int jwt = m.group(1).indexOf("eyJ");
            if (jwt < 0 || m.end(1) - (m.start(1) + jwt) < 5) {
                // Its first part is no JWT header; the next one may be.
                from = m.end(1);
                continue;
            }
            out.append(text, copied, m.start(1) + jwt).append(replacement);
            copied = m.end();
            from = m.end();
        }
        return copied == 0 ? text : out.append(text, copied, text.length()).toString();
    }

    public static String truncate(String body) {
        if (body == null || body.length() <= MAX_BODY_CHARS) {
            return body;
        }
        return body.substring(0, MAX_BODY_CHARS) + "... [truncated " + (body.length() - MAX_BODY_CHARS) + " chars]";
    }

    private static String replace(Pattern pattern, String text) {
        Matcher m = pattern.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String tail = m.groupCount() >= 3 ? m.group(3) : "";
            m.appendReplacement(out, Matcher.quoteReplacement(m.group(1) + REDACTED + tail));
        }
        m.appendTail(out);
        return out.toString();
    }
}

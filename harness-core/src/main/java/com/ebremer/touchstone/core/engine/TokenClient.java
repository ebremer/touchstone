package com.ebremer.touchstone.core.engine;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.ebremer.touchstone.core.engine.Http.Req;
import com.ebremer.touchstone.core.engine.Http.Resp;
import com.ebremer.touchstone.core.exec.ProvisioningException;
import com.ebremer.touchstone.core.exec.Target;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * The run as a client of the authorization server's token endpoint (EXECUTION.md section 5.5). RFC 8693 section 2.1
 * leaves it to an authorization server whether a client authenticates for a token exchange. One that wants it to
 * refuses every request of a client it does not know, which says nothing about the tests; a target can name a client that
 * is registered there.
 *
 * <p>The secret is a credential, so it goes where alice's token would (section 5.2): to the target's origins and no other.
 */
final class TokenClient {

    /** The target property that names the client. */
    static final String ID = "client.id";
    /** The target property that says how it authenticates, with a method of RFC 7591 section 2. */
    static final String AUTH = "client.auth";
    /** The secret, for a throwaway client only; {@link #SECRET_ENV} otherwise. */
    static final String SECRET = "client.secret";
    static final String SECRET_ENV = "TOUCHSTONE_CLIENT_SECRET";

    static final String FORM = "application/x-www-form-urlencoded";
    private static final String TOKEN_ENDPOINT = "${as.tokenEndpoint}";
    private static final List<String> METHODS = List.of("client_secret_basic", "client_secret_post", "none");

    private final RunSession run;
    private final String id;
    private final String method;
    private final String secret;

    TokenClient(RunSession run) {
        this.run = run;
        Target target = run.target();
        this.id = value(target, ID);
        // The default of RFC 7591 section 2 and RFC 8414 section 2.
        this.method = target.properties().getOrDefault(AUTH, METHODS.getFirst()).trim();
        String own = value(target, SECRET);
        this.secret = own != null ? own : System.getenv(SECRET_ENV);
        if (!METHODS.contains(method)) {
            throw new ProvisioningException("target '" + target.id() + "': its " + AUTH + " is one of "
                    + String.join(", ", METHODS) + ", not \"" + method + "\"");
        }
        if (id != null && hasSecret() && (secret == null || secret.isBlank())) {
            throw new ProvisioningException("target '" + target.id() + "': its " + ID + " authenticates with " + method
                    + ", so it needs a secret, in the environment variable " + SECRET_ENV
                    + "; a client without one has " + AUTH + ": none");
        }
    }

    private static String value(Target target, String property) {
        String value = target.properties().get(property);
        return value == null || value.isBlank() ? null : value.trim();
    }

    private boolean hasSecret() {
        return !method.equals("none");
    }

    /** Whether a step's request is one to the token endpoint, which its URL says. */
    static boolean asksForAToken(JsonNode request) {
        return request.path("method").asText().equals("POST") && request.path("url").asText().equals(TOKEN_ENDPOINT);
    }

    /** Whether an answer of the token endpoint refuses the client: {@code invalid_client} of RFC 6749 section 5.2, a 400 or a 401. */
    static boolean refused(Resp resp) {
        if (resp.status() != 400 && resp.status() != 401) {
            return false;
        }
        try {
            JsonNode body = Templates.JSON.readTree(resp.body());
            return body != null && body.path("error").asText().equals("invalid_client");
        } catch (IOException e) {
            return false;
        }
    }

    /** {@code req}, which goes to the token endpoint, as the target's client; as it is when the target names none. */
    Req authenticate(Req req) {
        if (id == null || hasSecret() && !run.reach().admits(req.uri())) {
            return req;
        }
        if (method.equals("client_secret_basic")) {
            // RFC 6749 section 2.3.1: each is form-encoded before the two are joined.
            String pair = encoded(id) + ":" + encoded(secret);
            Req basic = req.withHeader("Authorization",
                    "Basic " + Base64.getEncoder().encodeToString(pair.getBytes(StandardCharsets.UTF_8)));
            return new Req(basic.method(), basic.uri(), basic.headers(), basic.body(), basic.bodyText());
        }
        if (!FORM.equals(req.header("Content-Type"))) {
            return req; // No form, so nowhere for the client to be: the request is to be refused in any case.
        }
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("client_id", id);
        if (hasSecret()) {
            fields.put("client_secret", secret);
        }
        String own = req.bodyText() == null ? "" : req.bodyText();
        String body = own + (own.isEmpty() ? "" : "&") + Credentials.form(fields);
        return new Req(req.method(), req.uri(), req.headers(), body.getBytes(StandardCharsets.UTF_8), body);
    }

    /** What to do about a token endpoint that refuses the client. */
    String advice(URI endpoint) {
        String refused = "the token endpoint " + endpoint + " answers invalid_client";
        if (id == null) {
            return refused + ": it wants its clients to authenticate, as RFC 8693 section 2.1 leaves to it. Name one that is"
                    + " registered there in the target's " + ID + ", with its secret in " + SECRET_ENV;
        }
        if (hasSecret() && !run.reach().admits(endpoint)) {
            return refused + ": the secret of " + id + " was not sent, since the endpoint is not on an origin of the target"
                    + "; the target's " + Reach.ORIGINS + " property can name it";
        }
        return refused + " for " + id + ", which the target names: check its " + ID + ", " + AUTH + " (" + method + ")"
                + (hasSecret() ? " and " + SECRET_ENV : "");
    }

    private static String encoded(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}

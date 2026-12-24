package com.ebremer.touchstone.core.engine;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;

import com.ebremer.touchstone.core.engine.Http.Req;
import com.ebremer.touchstone.core.engine.Http.Resp;
import com.ebremer.touchstone.core.results.AssertionResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.nimbusds.jose.jwk.JWK;

/**
 * Evaluates a step's {@code response} against what came back (EXECUTION.md section 7), in the
 * order the contract fixes: status, content type, location, links, other headers, challenge,
 * body, JSON, JWT, content negotiation, RDF isomorphism. A capture is bound as soon as its
 * expectation passes, and the first failure ends the evaluation: it is the finding the test reports.
 */
final class Evaluator {

    /** What a step's evaluation found, and the locations it registered for cleanup. */
    record Evaluation(boolean passed, List<AssertionResult> results, List<URI> cleanup) {
    }

    private final JsonNode expect;
    private final Req req;
    private final Resp resp;
    private final Scope scope;
    private final Path directory;
    private final Function<String, Req> refetch;
    /** The JSON the {@code json} expectations read instead of the body: a paged result read whole (section 4.6). */
    private final JsonNode jsonOverride;
    private final List<AssertionResult> results = new ArrayList<>();
    private final List<URI> cleanup = new ArrayList<>();

    private Evaluator(JsonNode expect, Req req, Resp resp, Scope scope, Path directory, Function<String, Req> refetch,
                      JsonNode jsonOverride) {
        this.expect = expect;
        this.req = req;
        this.resp = resp;
        this.scope = scope;
        this.directory = directory;
        this.refetch = refetch;
        this.jsonOverride = jsonOverride;
    }

    /** @param refetch builds the step's request again with another Accept, for {@code connegEquivalent} */
    static Evaluation evaluate(JsonNode expect, Req req, Resp resp, Scope scope, Path directory,
                               Function<String, Req> refetch) {
        return evaluate(expect, req, resp, scope, directory, refetch, null);
    }

    /**
     * @param json what the {@code json} expectations read in place of the response body, or null
     *             for the body: the first page of a paged result with every page's items (section 4.6)
     */
    static Evaluation evaluate(JsonNode expect, Req req, Resp resp, Scope scope, Path directory,
                               Function<String, Req> refetch, JsonNode json) {
        Evaluator e = new Evaluator(expect, req, resp, scope, directory, refetch, json);
        boolean passed = e.statusCode() && e.contentType() && e.location() && e.linkHeaders() && e.otherHeaders()
                && e.challenge() && e.body() && e.json() && e.jwt() && e.conneg() && e.isomorphic();
        return new Evaluation(passed, List.copyOf(e.results), List.copyOf(e.cleanup));
    }

    private boolean check(boolean ok, String description, String expected, String actual) {
        results.add(ok ? AssertionResult.ok(description, expected, actual)
                : AssertionResult.failed(description, expected, actual));
        return ok;
    }

    // 1. statusCode
    private boolean statusCode() {
        JsonNode sc = expect.path("statusCode");
        return check(MessageChecks.statusMatches(sc, resp.status()), "status code", MessageChecks.statusText(sc),
                String.valueOf(resp.status()));
    }

    // 2. contentType
    private boolean contentType() {
        if (!expect.has("contentType")) {
            return true;
        }
        // A template since 0.18.0: ${media.lws} expects its essence, application/ld+json; a test
        // about the profile parameter checks the Content-Type header itself (D-0115).
        String want = Headers.essence(Templates.expand(expect.get("contentType").asText(), scope));
        String actual = Headers.essence(resp.first("Content-Type"));
        return check(want.equals(actual), "Content-Type", want, String.valueOf(actual));
    }

    // 3. location
    private boolean location() {
        if (!expect.has("location")) {
            return true;
        }
        JsonNode l = expect.get("location");
        String location = resp.first("Location");
        if (!check(location != null, "Location", "present", location == null ? "absent" : location)) {
            return false;
        }
        URI resolved;
        try {
            resolved = References.resolve(req.uri(), location);
        } catch (IllegalArgumentException e) {
            return check(false, "Location", "a URI reference", location);
        }
        scope.bind(l.path("capture").asText(), resolved.toString());
        if (l.path("cleanup").asBoolean(false)) {
            cleanup.add(resolved);
        }
        return true;
    }

    // 4. linkHeaders
    private boolean linkHeaders() {
        if (!expect.has("linkHeaders")) {
            return true;
        }
        return MessageChecks.links(expect.get("linkHeaders"), resp.header("Link"), req.uri(), linkContext(), scope,
                scope::bind, results);
    }

    /** What the links of the response are links of: on a 201, the new resource its Location names; else what was asked for. */
    private URI linkContext() {
        String location = resp.status() == 201 ? resp.first("Location") : null;
        try {
            return location == null ? req.uri() : References.resolve(req.uri(), location);
        } catch (IllegalArgumentException e) {
            return req.uri();
        }
    }

    // 5. otherHeaders
    private boolean otherHeaders() {
        return MessageChecks.headers(expect.path("otherHeaders"), resp::header, req.uri(), scope, scope::bind, results);
    }

    // 6. authenticationChallenge
    private boolean challenge() {
        if (!expect.has("authenticationChallenge")) {
            return true;
        }
        JsonNode e = expect.get("authenticationChallenge");
        String scheme = e.path("wwwAuthenticate").asText();
        List<JsonNode> params = new ArrayList<>();
        shorthand(e, "asUri", "as_uri", params);
        shorthand(e, "realm", "realm", params);
        e.path("params").forEach(params::add);
        List<String> lines = resp.header("WWW-Authenticate");
        for (Challenges.Challenge c : Challenges.parse(lines)) {
            if (!c.scheme().equalsIgnoreCase(scheme)) {
                continue;
            }
            Map<String, String> captured = new HashMap<>();
            if (params.stream().allMatch(p -> param(c, p, captured))) {
                captured.forEach(scope::bind);
                return check(true, "WWW-Authenticate", describe(scheme, params), String.join(", ", lines));
            }
        }
        return check(false, "WWW-Authenticate", describe(scheme, params),
                lines.isEmpty() ? "no WWW-Authenticate" : String.join(" | ", lines));
    }

    private static void shorthand(JsonNode e, String key, String paramName, List<JsonNode> out) {
        if (!e.has(key)) {
            return;
        }
        JsonNode v = e.get(key);
        com.fasterxml.jackson.databind.node.ObjectNode p = Templates.JSON.createObjectNode();
        p.put("paramName", paramName);
        if (v.isTextual()) {
            p.put("paramValue", v.asText());
        } else {
            p.setAll((com.fasterxml.jackson.databind.node.ObjectNode) v);
        }
        out.add(p);
    }

    private boolean param(Challenges.Challenge c, JsonNode p, Map<String, String> captured) {
        String value = c.param(p.path("paramName").asText());
        if (p.has("present") && p.get("present").asBoolean() == (value == null)) {
            return false;
        }
        if (p.has("paramValue") && (value == null || !value.equals(Templates.expand(p.get("paramValue").asText(), scope)))) {
            return false;
        }
        if (p.has("matches") && (value == null || !Pattern.compile(p.get("matches").asText()).matcher(value).find())) {
            return false;
        }
        if (p.has("sameOrigin") && (value == null || !LinkValues.sameOrigin(LinkValues.resolve(req.uri(), value),
                Templates.expand(p.get("sameOrigin").asText(), scope)))) {
            return false;
        }
        if (p.has("capture")) {
            if (value == null) {
                return false;
            }
            captured.put(p.get("capture").asText(), value);
        }
        return true;
    }

    private static String describe(String scheme, List<JsonNode> params) {
        StringBuilder sb = new StringBuilder("a ").append(scheme).append(" challenge");
        for (JsonNode p : params) {
            sb.append(", ").append(p.path("paramName").asText());
            p.properties().forEach(op -> {
                if (!op.getKey().equals("paramName")) {
                    sb.append(' ').append(op.getKey()).append(' ').append(op.getValue().asText());
                }
            });
        }
        return sb.toString();
    }

    // 7. body
    private boolean body() {
        if (expect.path("bodyEmpty").asBoolean(false)
                && !check(resp.body().length == 0, "body", "empty", resp.body().length + " bytes")) {
            return false;
        }
        if (expect.has("bodyMatches")) {
            String pattern = expect.get("bodyMatches").asText();
            if (!check(Pattern.compile(pattern).matcher(resp.text()).find(), "body", "matches /" + pattern + "/",
                    abbreviate(resp.text()))) {
                return false;
            }
        }
        if (expect.has("bodyURL")) {
            String file = expect.get("bodyURL").asText();
            byte[] want = Requests.fixture(directory, file);
            return check(Arrays.equals(want, resp.body()), "body", "the bytes of " + file, abbreviate(resp.text()));
        }
        return true;
    }

    // 8. json
    private boolean json() {
        if (!expect.has("json")) {
            return true;
        }
        JsonNode root = jsonOverride;
        if (root == null) {
            try {
                root = Templates.JSON.readTree(resp.body());
            } catch (IOException e) {
                root = null;
            }
        }
        if (!check(root != null && !root.isMissingNode(), "body", "JSON", abbreviate(resp.text()))) {
            return false;
        }
        boolean holds = JsonChecks.check("json", root, expect.get("json"), scope, req.uri(), scope::bind, results);
        if (scope.isInbox(req.uri())) {
            // What the fixture host could not establish may be true or false: when that decides, nothing is decided.
            Inboxes.Undecided undecided = Inboxes.undecided(root);
            if (undecided != null && holds != JsonChecks.check("json", undecided.ifTrue(), expect.get("json"), scope, req.uri(),
                    (name, value) -> { }, new ArrayList<>())) {
                throw Unresolvable.cantTell("the fixture host cannot check the signature of a delivery: " + undecided.reason()
                        + " (EXECUTION.md section 5.4)");
            }
        }
        return holds;
    }

    // 9. jwt
    private boolean jwt() {
        if (!expect.has("jwt")) {
            return true;
        }
        JsonNode e = expect.get("jwt");
        String token = Templates.expand(e.path("token").asText(), scope);
        Jwts.Decoded decoded;
        try {
            decoded = Jwts.decode(token);
        } catch (IllegalArgumentException ex) {
            return check(false, "jwt", "a compact JWS", ex.getMessage());
        }
        if (e.has("jwks")) {
            String alg = decoded.header().path("alg").asText();
            if (!check(!alg.equalsIgnoreCase("none"), "jwt alg", "a signing algorithm", alg)) {
                return false;
            }
            Jwts.Keys keys = jwks(Templates.expand(e.get("jwks").asText(), scope));
            String kid = decoded.header().path("kid").asText(null);
            List<JWK> candidates = Jwts.candidates(kid, keys.known());
            String undecided = keys.unknownFor(kid);
            if (undecided == null && !check(!candidates.isEmpty(), "jwt key",
                    kid == null ? "a key in the JWKS" : "a key in the JWKS for kid " + kid, keys.known().size() + " keys")) {
                return false;
            }
            boolean verifies = false;
            for (JWK key : candidates) {
                try {
                    verifies |= Jwts.verify(token, key);
                } catch (UnsupportedOperationException ex) {
                    undecided = ex.getMessage();
                }
            }
            if (!verifies && undecided != null) {
                throw Unresolvable.cantTell("the signature of the token cannot be checked: " + undecided);
            }
            if (!check(verifies, "jwt signature", "verifies with " + (kid == null ? "a key in the JWKS" : kid), "does not verify")) {
                return false;
            }
        }
        return JsonChecks.check("jwt header", decoded.header(), e.path("header"), scope, req.uri(), scope::bind, results)
                && JsonChecks.check("jwt claims", decoded.claims(), e.path("claims"), scope, req.uri(), scope::bind, results);
    }

    private Jwts.Keys jwks(String url) {
        Req get = new Req("GET", URI.create(url), List.of(Http.header("Accept", "application/json")), null, null);
        try {
            Resp r = scope.run().send(get);
            if (r.status() != 200) {
                throw Unresolvable.cantTell("the JWKS at " + url + " answered " + r.status());
            }
            return Jwts.keys(Templates.JSON.readTree(r.text()));
        } catch (IOException | IllegalArgumentException ex) {
            throw Unresolvable.cantTell("cannot read the JWKS at " + url + ": " + ex.getMessage());
        }
    }

    // 10. connegEquivalent
    private boolean conneg() {
        if (!expect.has("connegEquivalent")) {
            return true;
        }
        List<byte[]> bodies = new ArrayList<>();
        for (JsonNode type : expect.get("connegEquivalent").path("accepts")) {
            String mediaType = type.asText();
            Req again = refetch.apply(mediaType);
            Resp r;
            try {
                r = scope.run().send(again);
            } catch (IOException ex) {
                throw Unresolvable.cantTell("conneg fetch as " + mediaType + " failed: " + ex);
            }
            if (RateLimits.isRefusal(r.status())) {
                throw Unresolvable.cantTell("conneg fetch as " + mediaType + " answered " + r.status()
                        + " even after waiting as asked (EXECUTION.md section 4.5)");
            }
            String essence = Headers.essence(r.first("Content-Type"));
            if (!check(r.status() == 200 && mediaType.equals(essence), "conneg " + mediaType,
                    "200 as " + mediaType, r.status() + " as " + essence)) {
                return false;
            }
            bodies.add(r.body());
        }
        boolean identical = bodies.stream().allMatch(b -> Arrays.equals(b, bodies.getFirst()));
        return check(identical, "conneg equivalence", "byte-identical representations",
                identical ? "byte-identical" : "different bytes; the JSON-LD graphs are "
                        + JsonLdGraphs.compare(bodies, req.uri()));
    }

    // 11. rdfIsomorphicWith (since 0.14.0)
    private boolean isomorphic() {
        if (!expect.has("rdfIsomorphicWith")) {
            return true;
        }
        String accept = Templates.expand(expect.get("rdfIsomorphicWith").asText(), scope);
        Req again = refetch.apply(accept);
        Resp r;
        try {
            r = scope.run().send(again);
        } catch (IOException ex) {
            throw Unresolvable.cantTell("the fetch as " + accept + " failed: " + ex);
        }
        if (RateLimits.isRefusal(r.status())) {
            throw Unresolvable.cantTell("the fetch as " + accept + " answered " + r.status()
                    + " even after waiting as asked (EXECUTION.md section 4.5)");
        }
        if (!check(r.status() == 200, "rdfIsomorphicWith " + accept, "200", String.valueOf(r.status()))) {
            return false;
        }
        org.apache.jena.sparql.core.DatasetGraph mine;
        org.apache.jena.sparql.core.DatasetGraph theirs;
        try {
            mine = JsonLdGraphs.dataset(resp.body(), resp.first("Content-Type"), req.uri());
        } catch (RuntimeException ex) {
            return check(false, "RDF of this response", "RDF in " + Headers.essence(resp.first("Content-Type")),
                    String.valueOf(ex.getMessage()));
        }
        try {
            theirs = JsonLdGraphs.dataset(r.body(), r.first("Content-Type"), again.uri());
        } catch (RuntimeException ex) {
            return check(false, "RDF of the response as " + accept, "RDF in " + Headers.essence(r.first("Content-Type")),
                    String.valueOf(ex.getMessage()));
        }
        String verdict = JsonLdGraphs.compare(mine, theirs);
        return check(verdict.equals("isomorphic"), "RDF isomorphism with " + accept,
                "the same RDF as the " + Headers.essence(r.first("Content-Type")) + " representation", verdict);
    }

    private static String abbreviate(String s) {
        return s.length() > 300 ? s.substring(0, 300) + "..." : s;
    }
}

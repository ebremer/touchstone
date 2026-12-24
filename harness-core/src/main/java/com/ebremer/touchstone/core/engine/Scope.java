package com.ebremer.touchstone.core.engine;

import java.net.URI;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.ebremer.touchstone.core.definitions.MediaTypes;
import com.ebremer.touchstone.core.definitions.TestDefinition;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.TextNode;

/**
 * The variables of one test (EXECUTION.md section 3): built-ins, the media types
 * ({@code ${media.<name>}}, since 0.18.0), derived variables (resolved and cached by the
 * {@link RunSession}), identities and credentials, and whatever a prerequisite or a capture bound. A scope without a test resolves the run-level subset,
 * which is what provisioning and the fixture host need.
 *
 * <p>Subject credentials and access tokens are minted once per test and reused within it, so
 * two references to {@code ${credential.didkey}} in one test are the same credential.
 */
final class Scope implements Templates.Resolver {

    private static final Pattern NOW = Pattern.compile("now([+-])(\\d+)");
    private static final Pattern DATE_TIME = Pattern.compile("dateTime(?:([+-])(\\d+))?");
    private static final Pattern SERVICE = Pattern.compile("service\\.([A-Za-z][A-Za-z0-9]*)");
    /** {@code identity.<name>.cidUrl}, or {@code .webid} as it was named before format 0.15.0. */
    private static final Pattern CID_URL = Pattern.compile("identity\\.([a-z][a-z0-9-]*)\\.(?:cidUrl|webid)");
    private static final Pattern CREDENTIAL = Pattern.compile("credential\\.([a-z][a-z0-9-]*)");

    private final RunSession run;
    private final TestDefinition test;
    private final Map<String, String> bound = new LinkedHashMap<>();
    private final Map<String, String> credentials = new HashMap<>();
    /** The access token of each identity, by its name and the realm it is for. */
    private final Map<String, Optional<String>> tokens = new HashMap<>();
    /** The id of this test's inbox once {@code ${test.inbox}} is first used (section 5.4). */
    private String inbox;

    Scope(RunSession run, TestDefinition test) {
        this.run = run;
        this.test = test;
    }

    RunSession run() {
        return run;
    }

    TestDefinition test() {
        return test;
    }

    /** Binds a prerequisite or capture. The lint guarantees a name is never bound twice. */
    void bind(String name, String value) {
        bound.put(name, value);
    }

    String bound(String name) {
        return bound.get(name);
    }

    /** The bindings as they stand, so a polled step can undo a failed attempt's captures (4.4). */
    Map<String, String> snapshot() {
        return new LinkedHashMap<>(bound);
    }

    void restore(Map<String, String> snapshot) {
        bound.clear();
        bound.putAll(snapshot);
    }

    /** Whether {@code url} is this test's inbox, whose record the fixture host answers with. */
    boolean isInbox(URI url) {
        return inbox != null && url.toString().equals(run.fixturesBaseUrl() + "inbox/" + inbox + "/");
    }

    /** Closes this test's inbox, if it opened one, discarding its record (section 5.4). */
    void closeInbox() {
        if (inbox != null) {
            run.inboxes().close(inbox);
            inbox = null;
        }
    }

    @Override
    public JsonNode resolve(String expression) {
        switch (expression) {
            case "uuid":
                return TextNode.valueOf(UUID.randomUUID().toString());
            case "now":
                return LongNode.valueOf(Instant.now().getEpochSecond());
            case "target.baseUrl":
                return TextNode.valueOf(run.target().baseUrl().toString());
            case "run.root":
                return TextNode.valueOf(run.runRoot().toString());
            case "run.id":
                return TextNode.valueOf(run.runId());
            default:
                break;
        }
        Matcher now = NOW.matcher(expression);
        if (now.matches()) {
            long offset = Long.parseLong(now.group(2));
            long base = Instant.now().getEpochSecond();
            return LongNode.valueOf(now.group(1).equals("+") ? base + offset : base - offset);
        }
        Matcher dateTime = DATE_TIME.matcher(expression);
        if (dateTime.matches()) {
            long offset = dateTime.group(1) == null ? 0 : Long.parseLong(dateTime.group(1) + dateTime.group(2));
            return TextNode.valueOf(Instant.ofEpochSecond(Instant.now().getEpochSecond() + offset).toString());
        }
        String mediaType = MediaTypes.of(expression);
        if (mediaType != null) {
            return TextNode.valueOf(mediaType);
        }
        String value = bound.get(expression);
        if (value != null) {
            return TextNode.valueOf(value);
        }
        switch (expression) {
            case "storage":
                return TextNode.valueOf(run.storage(this));
            case "as.uri":
                return TextNode.valueOf(run.asUri(this));
            case "as.resource":
                return TextNode.valueOf(run.challenge(this).resource());
            case "as.realm":
                return TextNode.valueOf(run.challenge(this).realm());
            case "as.metadataUrl":
                return TextNode.valueOf(run.metadataUrl(this));
            case "as.issuer":
                return TextNode.valueOf(run.metadataMember(this, "issuer"));
            case "as.tokenEndpoint":
                return TextNode.valueOf(run.metadataMember(this, "token_endpoint"));
            case "as.jwksUri":
                return TextNode.valueOf(run.metadataMember(this, "jwks_uri"));
            case "fixtures.baseUrl":
                return TextNode.valueOf(run.fixturesBaseUrl());
            case "test.inbox": {
                // Opened on first use and the same for the rest of the test; undefined (so the
                // test is inapplicable) without a fixture host the target can reach.
                String base = run.fixturesBaseUrl();
                if (inbox == null) {
                    inbox = run.inboxes().open();
                }
                return TextNode.valueOf(base + "inbox/" + inbox + "/");
            }
            default:
                break;
        }
        Matcher service = SERVICE.matcher(expression);
        if (service.matches()) {
            return TextNode.valueOf(run.service(this, service.group(1)));
        }
        Matcher cidUrl = CID_URL.matcher(expression);
        if (cidUrl.matches()) {
            return TextNode.valueOf(run.credentials().cidUrl(cidUrl.group(1), this));
        }
        Matcher credential = CREDENTIAL.matcher(expression);
        if (credential.matches()) {
            return TextNode.valueOf(credential(credential.group(1)));
        }
        if (expression.equals("test.container")) {
            throw Unresolvable.cantTell("${test.container} is not bound yet");
        }
        throw Unresolvable.cantTell("${" + expression + "} was never bound: the prerequisite or capture"
                + " that binds it did not happen");
    }

    /** The subject credential for a SubjectCredential identity, minted on first use in this test. */
    String credential(String identity) {
        String c = credentials.get(identity);
        if (c == null) {
            c = run.credentials().subjectCredential(identity, this);
            credentials.put(identity, c);
        }
        return c;
    }

    /**
     * The Authorization header a request to {@code url} made as {@code identity} carries: empty for
     * anonymous and on a target that does not enforce authentication (EXECUTION.md section 5.2).
     * An identity acts only on the target's origins, so for any other URL the test cannot tell:
     * its token is not sent there, and a request without one would be judged as if it had been.
     *
     * @param realm the realm {@code url} is in, or null for the storage's
     */
    Map<String, String> authorization(String identity, URI url, Credentials.Realm realm) {
        if (!run.reach().admits(url) && !run.credentials().isAnonymous(identity)) {
            throw Unresolvable.cantTell(url + " is not on an origin of the target, so no request is sent there as "
                    + identity + " (EXECUTION.md section 5.2); if it is part of the target, name its origin in the"
                    + " target's " + Reach.ORIGINS + " property");
        }
        String held = realm == null ? identity : identity + " " + realm.uri();
        Optional<String> token = tokens.get(held);
        if (token == null || token.isPresent() && run.credentials().runsOut(identity, token.get())) {
            token = run.credentials().accessToken(identity, this, realm);
            // A run outlives a minted token (exp is five minutes), so only a test's scope keeps one.
            if (test != null) {
                tokens.put(held, token);
            }
        }
        return token.map(t -> Map.of("Authorization", "Bearer " + t)).orElse(Map.of());
    }

    /** A resolver that sees {@code self.*} first: the identity being minted (EXECUTION.md section 3). */
    Templates.Resolver withSelf(Map<String, JsonNode> self) {
        return expression -> {
            JsonNode v = self.get(expression);
            return v != null ? v : resolve(expression);
        };
    }
}

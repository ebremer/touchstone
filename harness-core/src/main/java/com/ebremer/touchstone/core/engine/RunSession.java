package com.ebremer.touchstone.core.engine;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.regex.Matcher;

import com.ebremer.touchstone.core.definitions.DefinitionLint;
import com.ebremer.touchstone.core.definitions.Definitions;
import com.ebremer.touchstone.core.definitions.IdentityDefinition;
import com.ebremer.touchstone.core.definitions.MediaTypes;
import com.ebremer.touchstone.core.definitions.StepDefinition;
import com.ebremer.touchstone.core.definitions.TestDefinition;
import com.ebremer.touchstone.core.engine.Http.Req;
import com.ebremer.touchstone.core.engine.Http.Resp;
import com.ebremer.touchstone.core.exec.ProvisioningAdapter;
import com.ebremer.touchstone.core.exec.ProvisioningAdapters;
import com.ebremer.touchstone.core.exec.ProvisioningException;
import com.ebremer.touchstone.core.exec.Target;
import com.ebremer.touchstone.core.results.HttpExchangeTrace;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One run against one target (EXECUTION.md section 4.1): the run root, the variables derived
 * once per run ({@code storage}, {@code as.*}, the storage description), the credentials and
 * the fixture host. Thread-safe: tests run in parallel against one session.
 */
final class RunSession implements AutoCloseable {

    static final String LWS = "https://www.w3.org/ns/lws#";
    static final String CONTAINER_TYPE = "<" + LWS + "Container>; rel=\"type\"";
    /** The target property for how long a polled step waits at least, in seconds (section 4.4). */
    static final String POLL_WITHIN = "poll.within";
    static final String FOAF_AGENT = "http://xmlns.com/foaf/0.1/Agent";
    /** The media type of a container representation: JSON-LD in the LWS profile, {@code ${media.lws}}. */
    static final String LWS_PROFILE = MediaTypes.LWS;
    /**
     * The Accept with which the harness reads a container for its own purposes (deriving
     * {@code ${storage}}, clearing a run): the LWS profile, and at a lower weight
     * {@code application/lws+json}, the media type of the drafts before 23 November 2026, so a
     * target on an older draft is not cut off from them. The tests ask for the profile alone.
     */
    static final String CONTAINER = LWS_PROFILE + ", application/lws+json;q=0.5";
    /**
     * The Accept with which the harness reads a storage description for its own purposes (the
     * storage root, {@code ${service.<Type>}}): {@code application/cid}, and at a lower weight
     * {@code application/lws+cid}, the media type of the drafts before 23 November 2026, as for
     * {@link #CONTAINER}. The discovery tests ask for application/cid alone.
     */
    static final String STORAGE_DESCRIPTION = MediaTypes.STORAGE_DESCRIPTION + ", application/lws+cid;q=0.5";
    private static final Logger LOG = LoggerFactory.getLogger(RunSession.class);
    /**
     * A run id goes into URLs as it is ({@code ${run.id}}, EXECUTION.md section 3), so it is made
     * of RFC 3986 unreserved characters.
     */
    private static final java.util.regex.Pattern RUN_ID = java.util.regex.Pattern.compile("[A-Za-z0-9._~-]+");

    /**
     * What the 401 an anonymous request draws says about getting a token: the protected resource
     * metadata URL of its Bearer challenge; the resource a token is requested for, which is the
     * URI that drew the 401 (LWS OAuth Profile section 5.2.5.1, since 15 December 2026); and the
     * realm URI of the challenge, which the token's aud must include (D-0130). A challenge
     * without a realm, as the drafts from 19 October to 14 December 2026 had it, is read as they
     * had it: resource and realm are then the storage the 401's Link names. {@code asUri} is set
     * only for the challenge of the drafts before 19 October 2026, which named the authorization
     * server itself (D-0100); otherwise it is read from the protected resource metadata.
     */
    record Challenge(String resourceMetadata, String resource, String realm, String asUri) {
    }

    /** A container POST: the URI created, or why not, and the exchange either way. */
    record Created(URI uri, HttpExchangeTrace trace, String failure) {
    }

    private volatile Target target;
    private final Definitions definitions;
    private final String runId;
    private final Http http;
    private final RunTracing tracing;
    private final RateLimits rateLimits;
    private final long pollWithin;
    private final TokenClient tokenClient;
    private final Credentials credentials;
    private final Reach reach;
    private final ProvisioningAdapter adapter;
    private final Map<String, Lazy<?>> derived = new ConcurrentHashMap<>();
    private final Scope runScope;
    private FixtureHost fixtures;
    private final Inboxes inboxes = new Inboxes();
    private volatile URI runRoot;

    private RunSession(Target target, Definitions definitions, String runId, RunTracing tracing) {
        if (runId == null || !RUN_ID.matcher(runId).matches()) {
            throw new IllegalArgumentException("a run id is letters, digits, '.', '_', '~' or '-', not " + runId);
        }
        this.target = target;
        this.definitions = definitions;
        this.runId = runId;
        long seconds = whole(target, "timeout", 30, "seconds");
        this.tracing = tracing;
        long maxBody = whole(target, "maxBody", Http.DEFAULT_MAX_BODY_MIB, "MiB");
        this.http = new Http(Duration.ofSeconds(seconds), maxBody << 20, tracing);
        this.rateLimits = RateLimits.forTarget(target);
        this.pollWithin = whole(target, POLL_WITHIN, 0, "seconds");
        this.tokenClient = new TokenClient(this);
        this.adapter = ProvisioningAdapters.forTarget(target);
        this.reach = new Reach(target);
        this.credentials = new Credentials(this);
        this.runScope = new Scope(this, null);
    }

    /** How long a polled step waits at least, whatever its definition says, in seconds; 0 when the target does not say (section 4.4). */
    long pollWithin() {
        return pollWithin;
    }

    /** How the run authenticates to the token endpoint, if it does (section 5.5). */
    TokenClient tokenClient() {
        return tokenClient;
    }

    /**
     * Whether the token endpoint refuses the run as a client, and not what a request asks for (section 5.5). Asked once
     * a run, with a token exchange that has nothing but its grant type: an authorization server that takes the client says
     * {@code invalid_request} (RFC 8693 section 2.2.2), and one that answers {@code invalid_client} to a bad subject token
     * alone is not excused by it.
     */
    boolean refusesItsClient(Scope scope) {
        return derive("as.refusesItsClient", () -> {
            URI endpoint = URI.create(scope.resolve("as.tokenEndpoint").asText());
            Resp resp;
            try {
                resp = send(tokenClient.authenticate(Credentials.tokenRequest(endpoint,
                        Map.of("grant_type", Credentials.TOKEN_EXCHANGE))));
            } catch (IOException e) {
                throw Unresolvable.cantTell("whether " + endpoint + " takes the harness as a client is unknown: " + e);
            }
            if (RateLimits.isRefusal(resp.status())) {
                throw Unresolvable.cantTell("whether " + endpoint + " takes the harness as a client is unknown: it answered "
                        + resp.status() + " even after waiting as asked (EXECUTION.md section 4.5)");
            }
            return TokenClient.refused(resp);
        });
    }

    /** A target property that is a number of something, at least one of it. */
    private static long whole(Target target, String property, long fallback, String unit) {
        String value = target.properties().get(property);
        if (value == null) {
            return fallback;
        }
        if (!value.trim().matches("0*[1-9][0-9]{0,8}")) {
            throw new ProvisioningException("target '" + target.id() + "': its " + property + " is a whole number of "
                    + unit + ", 1 or more, not \"" + value + "\"");
        }
        return Long.parseLong(value.trim());
    }

    /**
     * Starts the fixture host when the target can reach one, finds the storage root when the
     * target is registered by its storage, then creates the run root: a POST to the target's base
     * URL as alice (section 4.1). If either fails there is no run, and no verdict: a
     * {@link ProvisioningException}.
     */
    static RunSession open(Target target, Definitions definitions, String runId) {
        return open(target, definitions, runId, RunTracing.NONE);
    }

    /** The same, its requests described to {@code tracing} (D-0136). */
    static RunSession open(Target target, Definitions definitions, String runId, RunTracing tracing) {
        RunSession s = new RunSession(target, definitions, runId, tracing);
        try {
            s.fixtures = FixtureHost.startFor(s);
            if (target.baseUrl() == null) {
                s.target = target.withBaseUrl(s.storageRoot());
                s.reach.registered(s.target.baseUrl());
            }
            Created root = s.createContainer(s.target.baseUrl(), "touchstone-run-" + runId, s.runScope);
            if (root.uri() == null) {
                throw new ProvisioningException("cannot create the run root: " + root.failure());
            }
            s.runRoot = root.uri();
            s.reach.keep(s.runRoot);
            return s;
        } catch (Unresolvable e) {
            s.close();
            throw new ProvisioningException("cannot create the run root as alice: " + e.getMessage());
        } catch (RuntimeException e) {
            s.close();
            throw e;
        }
    }

    Target target() {
        return target;
    }

    Definitions definitions() {
        return definitions;
    }

    Credentials credentials() {
        return credentials;
    }

    RunTracing tracing() {
        return tracing;
    }

    Reach reach() {
        return reach;
    }

    ProvisioningAdapter adapter() {
        return adapter;
    }

    String runId() {
        return runId;
    }

    URI runRoot() {
        if (runRoot == null) {
            throw Unresolvable.cantTell("${run.root} does not exist yet");
        }
        return runRoot;
    }

    /**
     * Sends a request the engine needs answered, waiting out a 429 or 503 as its Retry-After asks
     * (section 4.5). What comes back may still be one; the caller decides what that means.
     */
    Resp send(Req req) throws IOException {
        return sendStep(req, null).response();
    }

    /**
     * Sends a step's request (section 4.5): a 429 or 503 its {@code statusCode} does not name is
     * waited out as for any request, and the result says what was sent again and whether a
     * refusal is left. A request answered 401 because its URL is in another realm than its token is sent again,
     * once, with a token for that realm (section 5.2).
     */
    RateLimits.Result sendStep(Req req, JsonNode statusCode) throws IOException {
        RateLimits.Result first = rateLimits.send(req, this::sendOnce, statusCode);
        Req again = credentials.forItsRealm(req, first.response());
        if (again == null) {
            return first;
        }
        RateLimits.Result second = rateLimits.send(again, this::sendOnce, statusCode);
        List<RateLimits.Refusal> before = new ArrayList<>(first.retried());
        before.add(new RateLimits.Refusal(req, first.response(), "answered 401 for a token of another realm: sent again"
                + " with one for " + again.actor().realm().uri()));
        before.addAll(second.retried());
        return new RateLimits.Result(second.response(), List.copyOf(before), second.unresolved());
    }

    private Resp sendOnce(Req req) throws IOException {
        try {
            return http.send(req);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("interrupted");
        }
    }

    // ------------------------------------------------------------------ containers

    /** POSTs a container under {@code parent} as alice, the way section 4.1 creates the run root. */
    Created createContainer(URI parent, String slug, Scope scope) {
        List<Map.Entry<String, String>> headers = new ArrayList<>();
        headers.add(Http.header("Link", CONTAINER_TYPE));
        // Not standardised, and nothing depends on it: a hint that makes a run root
        // recognisable in the storage it was left in (D-0040).
        headers.add(Http.header("Slug", slug));
        Req req = new Req("POST", parent, List.copyOf(headers), null, null).as("alice", scope);
        Resp resp;
        try {
            resp = send(req);
        } catch (IOException e) {
            return new Created(null, Http.trace(req, null), "POST " + parent + " as alice failed: " + e);
        }
        String location = resp.first("Location");
        if (resp.status() != 201 || location == null) {
            return new Created(null, Http.trace(req, resp), "POST " + parent + " as alice answered "
                    + resp.status() + (location == null ? " without a Location" : "") + ", not 201");
        }
        String where = "POST " + parent + " as alice answered 201 with Location " + location + ", ";
        URI created;
        try {
            created = References.resolve(parent, location);
        } catch (IllegalArgumentException e) {
            return new Created(null, Http.trace(req, resp), where + "which is not a URL");
        }
        // The run works in what it created and deletes it at the end, so a Location that cannot be
        // that ends it here; whatever the server did create stays where it is (D-0139).
        String refusal = reach.refusal(created, parent);
        if (refusal != null) {
            return new Created(null, Http.trace(req, resp), where + "which cannot be the new container: " + refusal);
        }
        return new Created(created, Http.trace(req, resp), null);
    }

    /**
     * The storage root of a target registered by its storage (section 4.1): the
     * {@code serviceEndpoint} of the StorageRoot service in the storage description, which is
     * fetched anonymously as {@code application/cid} ({@link #STORAGE_DESCRIPTION}), and again as
     * alice if that answers 401.
     */
    private URI storageRoot() {
        URI storage = target.storage();
        try {
            Resp resp = fetch("the storage description", get(storage, STORAGE_DESCRIPTION));
            if (resp.status() == 401) {
                resp = fetch("the storage description", get(storage, STORAGE_DESCRIPTION).as("alice", runScope));
            }
            String root = endpoint(json("the storage description", resp, storage.toString()), "StorageRoot", storage);
            if (root == null) {
                throw new ProvisioningException("cannot find the storage root: the storage description at " + storage
                        + " has no StorageRoot service with a serviceEndpoint");
            }
            URI uri = URI.create(root);
            if (!"https".equalsIgnoreCase(uri.getScheme()) && !"http".equalsIgnoreCase(uri.getScheme())) {
                throw new ProvisioningException("cannot find the storage root: the storage description at " + storage
                        + " names " + root + ", which is not an http or https URL");
            }
            LOG.info("target '{}': the storage description at {} names the storage root {}", target.id(), storage, uri);
            return uri;
        } catch (Unresolvable | IllegalArgumentException e) {
            throw new ProvisioningException("cannot find the storage root: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ derived variables

    @SuppressWarnings("unchecked")
    private <T> T derive(String name, Supplier<T> supplier) {
        return ((Lazy<T>) derived.computeIfAbsent(name, k -> new Lazy<>(supplier))).get();
    }

    /** {@code ${storage}}: the lws#storage link on a GET of the test container as alice. */
    String storage(Scope scope) {
        return derive("storage", () -> {
            String container = scope.bound("test.container");
            if (container == null) {
                throw Unresolvable.cantTell("${storage} is derived from ${test.container}, which is not bound");
            }
            URI uri = URI.create(container);
            Resp resp = fetch("${storage}", get(uri, CONTAINER).as("alice", scope));
            for (LinkValues.Link link : LinkValues.parse(resp.header("Link"), uri)) {
                if (link.hasRel(LWS + "storage")) {
                    return link.target();
                }
            }
            throw Unresolvable.cantTell("${storage}: GET " + uri + " as alice answered " + resp.status()
                    + " with no Link whose rel is " + LWS + "storage");
        });
    }

    /**
     * The Bearer challenge an anonymous GET draws, from which {@code ${as.resource}} and
     * {@code ${as.uri}} are derived (section 3). The probe is the test container, as section 3
     * says. Provisioning needs the values before any test container exists, when alice's token is
     * minted to create the run root, and then probes the base URL the same way; either way they
     * are derived once per run.
     */
    Challenge challenge(Scope scope) {
        return derive("as.challenge", () -> {
            String container = scope.bound("test.container");
            // Before the storage root is known, only a storage description that drew a 401 asks
            // for alice's token, so the storage is then the probe that answers with the challenge.
            URI base = target.baseUrl() != null ? target.baseUrl() : target.storage();
            URI uri = container != null ? URI.create(container) : runRoot != null ? runRoot : base;
            Resp resp = fetch("${as.uri}", get(uri, null));
            if (RateLimits.isRefusal(resp.status())) {
                throw Unresolvable.cantTell("an anonymous GET of " + uri + " answered " + resp.status()
                        + " even after waiting as asked, so whether the target enforces authentication is unknown");
            }
            if (resp.status() != 401) {
                throw Unresolvable.inapplicable("an anonymous GET of " + uri + " answered " + resp.status()
                        + ", not 401, so the target does not enforce authentication and ${as.*} does not exist");
            }
            String storage = null;
            for (LinkValues.Link link : LinkValues.parse(resp.header("Link"), uri)) {
                if (link.hasRel(LWS + "storage")) {
                    storage = link.target();
                    break;
                }
            }
            List<Challenges.Challenge> challenges = Challenges.parse(resp.header("WWW-Authenticate"));
            for (Challenges.Challenge c : challenges) {
                if (c.scheme().equalsIgnoreCase("Bearer") && c.param("resource_metadata") != null) {
                    String metadata = LinkValues.resolve(uri, c.param("resource_metadata"));
                    String realm = c.param("realm");
                    if (realm != null && !realm.isBlank()) {
                        return new Challenge(metadata, uri.toString(), realm, null);
                    }
                    // The challenge of the drafts from 19 October to 14 December 2026: no realm,
                    // and the storage the 401 links to is the token's resource and audience.
                    // Accepted so that a server not yet following the new draft can still be
                    // tested; the tests of the realm fail it (D-0130).
                    if (storage == null) {
                        throw Unresolvable.cantTell("an anonymous GET of " + uri + " answered 401 with a challenge"
                                + " that carries no realm, and no Link whose rel is " + LWS + "storage, so the"
                                + " audience of a token is unknown");
                    }
                    LOG.warn("target '{}': the 401 challenge carries no realm; ${as.realm} and ${as.resource} are"
                            + " the storage its Link names, as the drafts before 15 December 2026 had it", target.id());
                    return new Challenge(metadata, storage, storage, null);
                }
            }
            // The challenge of the drafts before 19 October 2026: as_uri named the authorization
            // server and realm the audience. Accepted so that a server not yet following the new
            // draft can still be tested; the tests of the challenge itself fail it (D-0100).
            for (Challenges.Challenge c : challenges) {
                if (c.scheme().equalsIgnoreCase("Bearer") && c.param("as_uri") != null && c.param("realm") != null) {
                    LOG.warn("target '{}': the 401 challenge carries as_uri and realm, not resource_metadata;"
                            + " ${as.*} is derived from them as the drafts before 19 October 2026 had it",
                            target.id());
                    return new Challenge(null, c.param("realm"), c.param("realm"), c.param("as_uri"));
                }
            }
            throw Unresolvable.cantTell("an anonymous GET of " + uri + " answered 401 without a Bearer challenge"
                    + " carrying resource_metadata");
        });
    }

    /**
     * {@code ${as.uri}}: the first issuer in {@code authorization_servers} of the protected
     * resource metadata the challenge names (RFC 9728), fetched anonymously as application/json.
     */
    String asUri(Scope scope) {
        Challenge c = challenge(scope);
        if (c.asUri() != null) {
            return c.asUri();
        }
        return derive("as.uri", () -> {
            String url = c.resourceMetadata();
            JsonNode metadata = json("the protected resource metadata",
                    fetch("the protected resource metadata", get(URI.create(url), "application/json")), url);
            for (JsonNode server : metadata.path("authorization_servers")) {
                if (server.isTextual() && !server.asText().isBlank()) {
                    return server.asText();
                }
            }
            throw Unresolvable.cantTell("the protected resource metadata at " + url
                    + " names no issuer in authorization_servers");
        });
    }

    /**
     * That {@code realm}, which a 401 from {@code requested} names, is one the run can get tokens for (section 5.2): the
     * run's credentials are for the storage's authorization server, {@code ${as.uri}}, so the protected resource
     * metadata of {@code requested} must name it too.
     */
    void requireOwnAuthorizationServer(Scope scope, URI requested, String realm, String resourceMetadata) {
        String url = LinkValues.resolve(requested, resourceMetadata);
        URI metadata;
        try {
            metadata = URI.create(url);
        } catch (IllegalArgumentException e) {
            throw Unresolvable.cantTell(requested + " is in the realm " + realm + ", and its resource_metadata, " + url
                    + ", is not a URL");
        }
        JsonNode servers = json("the protected resource metadata",
                fetch("the protected resource metadata", get(metadata, "application/json")), url).path("authorization_servers");
        String own = asUri(scope);
        for (JsonNode server : servers) {
            if (own.equals(server.asText())) {
                return;
            }
        }
        throw Unresolvable.inapplicable(requested + " is in a realm of its own, " + realm + ", whose authorization servers, "
                + servers + ", do not include the storage's, " + own + ", the only one the run has credentials for");
    }

    /** {@code ${as.metadataUrl}}: RFC 8414 section 3.1, the well-known segment before the issuer's path. */
    String metadataUrl(Scope scope) {
        URI as = URI.create(asUri(scope));
        String path = as.getRawPath() == null ? "" : as.getRawPath();
        if (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return as.getScheme() + "://" + as.getRawAuthority() + "/.well-known/lws-configuration" + path;
    }

    String metadataMember(Scope scope, String member) {
        String url = metadataUrl(scope);
        JsonNode metadata = derive("as.metadata", () -> json("${as.*}",
                fetch("the authorization server metadata", get(URI.create(url), "application/json")), url));
        JsonNode value = metadata.get(member);
        if (value == null || !value.isTextual()) {
            throw Unresolvable.cantTell("the authorization server metadata at " + url + " has no " + member);
        }
        return value.asText();
    }

    /** {@code ${service.<Type>}}: from the storage description, fetched as alice as application/cid. */
    String service(Scope scope, String type) {
        String storage = storage(scope);
        JsonNode description = derive("storage.description", () -> json("the storage description",
                fetch("the storage description", get(URI.create(storage), STORAGE_DESCRIPTION).as("alice", scope)), storage));
        String endpoint = endpoint(description, type, URI.create(storage));
        if (endpoint == null) {
            throw Unresolvable.inapplicable("the storage description at " + storage + " advertises no " + type);
        }
        return endpoint;
    }

    /**
     * The storage description as {@code prereqs.advertises} reads it (EXECUTION.md section 4.3,
     * since 0.20.0): as alice, with {@code application/cid} alone and no fallback, as the
     * precondition steps it replaced read it. Computed on first use and kept for the run, like a
     * derived variable. {@code body} is null when the answer is not a 200 whose body is a JSON
     * object, and {@code problem} then says why: such a storage advertises nothing. A 429 or 503
     * that waiting did not overcome is no answer, so what the storage advertises is then unknown, and
     * the tests that ask cannot tell (section 4.5, D-0144).
     */
    record AdvertisedDescription(String url, JsonNode body, String problem) {
    }

    AdvertisedDescription advertisedDescription(Scope scope) {
        String storage = storage(scope);
        return derive("storage.description.advertised", () -> {
            Resp resp = fetch("the storage description",
                    get(URI.create(storage), MediaTypes.STORAGE_DESCRIPTION).as("alice", scope));
            if (RateLimits.isRefusal(resp.status())) {
                throw Unresolvable.cantTell("the storage description at " + storage + " answered " + resp.status()
                        + " even after waiting as asked, so what the storage advertises is unknown"
                        + " (EXECUTION.md section 4.5)");
            }
            if (resp.status() != 200) {
                return new AdvertisedDescription(storage, null,
                        "answered " + resp.status() + " to Accept: " + MediaTypes.STORAGE_DESCRIPTION);
            }
            try {
                JsonNode node = Templates.JSON.readTree(resp.body());
                if (node != null && node.isObject()) {
                    return new AdvertisedDescription(storage, node, null);
                }
            } catch (IOException e) {
                // not JSON: falls through
            }
            return new AdvertisedDescription(storage, null, "is not a JSON object");
        });
    }

    /**
     * The first service or capability of a {@code prereqs.advertises} declaration that the
     * description does not advertise, described for the report; null when it advertises them all.
     * An item is advertised when the description's {@code service} (or {@code capability}) array
     * has an entry whose {@code type} has the item's type, and, for an item that names another
     * member, whose member has that value too, "has" as {@code hasValue} means it (section 7,
     * item 8): equal to it, or an array with an element equal to it.
     */
    static String unadvertised(JsonNode declaration, AdvertisedDescription description) {
        for (String kind : List.of("service", "capability")) {
            for (JsonNode item : declaration.path(kind)) {
                if (description.body() == null) {
                    return "the storage description at " + description.url() + " " + description.problem()
                            + ", so it advertises no " + describe(kind, item);
                }
                boolean advertised = false;
                JsonNode entries = description.body().path(kind);
                if (entries.isArray()) {
                    for (JsonNode entry : entries) {
                        if (advertises(entry, item)) {
                            advertised = true;
                            break;
                        }
                    }
                }
                if (!advertised) {
                    return "the storage description at " + description.url() + " advertises no " + describe(kind, item);
                }
            }
        }
        return null;
    }

    private static boolean advertises(JsonNode entry, JsonNode item) {
        if (item.isTextual()) {
            return hasValue(entry.path("type"), item);
        }
        for (java.util.Iterator<Map.Entry<String, JsonNode>> it = item.fields(); it.hasNext();) {
            Map.Entry<String, JsonNode> member = it.next();
            if (!hasValue(entry.path(member.getKey()), member.getValue())) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasValue(JsonNode actual, JsonNode expected) {
        if (actual.equals(expected)) {
            return true;
        }
        if (actual.isArray()) {
            for (JsonNode element : actual) {
                if (element.equals(expected)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String describe(String kind, JsonNode item) {
        if (item.isTextual()) {
            return kind + " of type " + item.asText();
        }
        StringBuilder out = new StringBuilder(kind).append(" of type ").append(item.path("type").asText());
        for (java.util.Iterator<Map.Entry<String, JsonNode>> it = item.fields(); it.hasNext();) {
            Map.Entry<String, JsonNode> member = it.next();
            if (!member.getKey().equals("type")) {
                out.append(" with ").append(member.getKey()).append(' ').append(member.getValue().asText());
            }
        }
        return out.toString();
    }

    /**
     * The {@code serviceEndpoint}, resolved against the storage, of the first entry of a storage
     * description's {@code service} array whose type is {@code type}; null when there is none.
     */
    private static String endpoint(JsonNode description, String type, URI storage) {
        JsonNode services = description.path("service");
        for (JsonNode s : services.isArray() ? services : List.of(services)) {
            if (hasType(s.path("type"), type)) {
                JsonNode endpoint = s.path("serviceEndpoint");
                String value = endpoint.isTextual() ? endpoint.asText() : endpoint.path("id").asText(null);
                if (value != null) {
                    try {
                        return References.resolve(storage, value).toString();
                    } catch (IllegalArgumentException e) {
                        throw Unresolvable.cantTell("the storage description at " + storage + " gives its " + type
                                + " the serviceEndpoint " + value + ", which is not a URL");
                    }
                }
            }
        }
        return null;
    }

    private static boolean hasType(JsonNode type, String wanted) {
        for (JsonNode t : type.isArray() ? type : List.of(type)) {
            String v = t.asText();
            if (v.equals(wanted) || v.equals(LWS + wanted)) {
                return true;
            }
        }
        return false;
    }

    /** The per-test inboxes the fixture host serves (EXECUTION.md section 5.4). */
    Inboxes inboxes() {
        return inboxes;
    }

    /** {@code ${fixtures.baseUrl}}: only for a target that declares it can reach the fixture host. */
    String fixturesBaseUrl() {
        if (!target.capabilities().contains("ReachableFixtures")) {
            throw Unresolvable.inapplicable("the target does not declare ReachableFixtures, so ${fixtures.baseUrl}"
                    + " is undefined");
        }
        String base = target.properties().get("fixtures.baseUrl");
        if (base == null || base.isBlank()) {
            throw Unresolvable.inapplicable("the target declares ReachableFixtures but no fixtures.baseUrl");
        }
        return base.endsWith("/") ? base : base + "/";
    }

    private static Req get(URI uri, String accept) {
        return new Req("GET", uri, accept == null ? List.of() : List.of(Http.header("Accept", accept)), null, null);
    }

    private Resp fetch(String what, Req req) {
        try {
            return send(req);
        } catch (IOException e) {
            throw Unresolvable.cantTell(what + ": GET " + req.uri() + " failed: " + e);
        }
    }

    private static JsonNode json(String what, Resp resp, String url) {
        if (resp.status() != 200) {
            throw Unresolvable.cantTell(what + ": GET " + url + " answered " + resp.status());
        }
        try {
            JsonNode node = Templates.JSON.readTree(resp.body());
            if (node == null || !node.isObject()) {
                throw new IOException("not a JSON object");
            }
            return node;
        } catch (IOException e) {
            throw Unresolvable.cantTell(what + " at " + url + " is not a JSON object");
        }
    }

    // ------------------------------------------------------------------ capabilities

    /**
     * The capabilities a test needs that the target lacks: its own {@code requires}, and those
     * of every identity it acts as or mints a credential for (section 4.2).
     */
    Set<String> missingCapabilities(TestDefinition test) {
        Set<String> needed = new LinkedHashSet<>(test.requires());
        Set<String> identities = new LinkedHashSet<>();
        for (StepDefinition step : test.steps()) {
            identities.add(step.identity() != null ? step.identity() : test.identity() != null ? test.identity() : "alice");
            collectCredentials(step.request(), identities);
            collectCredentials(step.response(), identities);
        }
        for (String name : identities) {
            definitions.identity(name).ifPresent(id -> {
                needed.addAll(id.requires());
                if (id.basis() != null) {
                    definitions.identity(id.basis()).map(IdentityDefinition::requires).ifPresent(needed::addAll);
                }
            });
        }
        needed.removeAll(target.capabilities());
        return needed;
    }

    static void collectCredentials(JsonNode node, Set<String> out) {
        if (node == null) {
            return;
        }
        if (node.isTextual()) {
            Matcher m = DefinitionLint.VARIABLE.matcher(node.asText());
            while (m.find()) {
                if (m.group(1).startsWith("credential.")) {
                    out.add(m.group(1).substring("credential.".length()));
                }
            }
        } else if (node.isContainerNode()) {
            node.forEach(child -> collectCredentials(child, out));
        }
    }

    // ------------------------------------------------------------------ cleanup

    /**
     * Deletes a container and everything in it (section 10): {@code Depth: infinity} with
     * {@code If-Match: current}, and, when the server refuses recursive delete (a MAY),
     * bottom-up by listing. Failures are logged with what was left behind, never thrown.
     *
     * @param container one the run created: {@link #createContainer} vouches for no other
     */
    void deleteContainer(URI container, Scope scope) {
        try {
            if (delete(container, scope, true)) {
                return;
            }
            deleteMembers(container, scope, 0);
            if (!delete(container, scope, false)) {
                LOG.warn("run {}: {} left on the target: it could not be deleted", runId, container);
            }
        } catch (RuntimeException e) {
            LOG.warn("run {}: {} left on the target: {}", runId, container, e.getMessage());
        }
    }

    /** DELETE as alice, conditional on the current ETag if it is a strong one; true when the resource is gone. */
    boolean delete(URI uri, Scope scope, boolean recursive) {
        try {
            List<Map.Entry<String, String>> headers = new ArrayList<>();
            Resp head = head(uri, scope);
            if (head.status() == 404 || head.status() == 410) {
                return true;
            }
            if (recursive) {
                headers.add(Http.header("Depth", "infinity"));
            }
            String etag = Headers.strong(head.first("ETag"));
            if (etag != null) {
                headers.add(Http.header("If-Match", etag));
            }
            int status = send(new Req("DELETE", uri, List.copyOf(headers), null, null).as("alice", scope)).status();
            return status / 100 == 2 || status == 404 || status == 410;
        } catch (IOException e) {
            return false;
        }
    }

    private Resp head(URI uri, Scope scope) throws IOException {
        return send(new Req("HEAD", uri, List.of(), null, null).as("alice", scope));
    }

    /**
     * Why a member that {@code container} lists is not to be deleted with it, or null when it is
     * (section 10). A listing is the server's word, and a wrong id in one could name anything. So
     * the member must be something a run can have created, and must be in the container by more
     * than the listing: its URL is below the container's, or, since a server may name its
     * resources as it likes, its own {@code rel="up"} link names the container, as LWS Core has
     * every resource but the root say.
     */
    private String leftAlone(URI member, URI container, Scope scope) {
        String refusal = reach.refusal(member, container);
        if (refusal != null || Reach.below(member, container)) {
            return refusal;
        }
        try {
            for (LinkValues.Link link : LinkValues.parse(head(member, scope).header("Link"), member)) {
                if (link.hasRel("up") && Reach.same(URI.create(link.target()), container)) {
                    return null;
                }
            }
        } catch (IOException | IllegalArgumentException e) {
            return "whether it is in the container is unknown: " + e.getMessage();
        }
        return "its URL is not below the container's, and it has no rel=\"up\" link to the container";
    }

    private void deleteMembers(URI container, Scope scope, int depth) {
        if (depth > 16) {
            return;
        }
        JsonNode listing;
        try {
            Resp resp = send(get(container, CONTAINER).as("alice", scope));
            listing = resp.status() == 200 ? Templates.JSON.readTree(resp.body()) : null;
        } catch (IOException e) {
            return;
        }
        if (listing == null) {
            return;
        }
        for (JsonNode item : listing.path("items")) {
            String id = item.path("id").asText(null);
            if (id == null) {
                continue;
            }
            URI member;
            String leftAlone;
            try {
                member = References.resolve(container, id);
                leftAlone = leftAlone(member, container, scope);
            } catch (IllegalArgumentException e) {
                member = null;
                leftAlone = "it is not a URL";
            }
            if (leftAlone != null) {
                LOG.warn("run {}: {}, which {} lists, is left as it is: {}", runId, id, container, leftAlone);
                continue;
            }
            boolean isContainer = id.endsWith("/") || item.path("type").toString().contains("Container");
            if (isContainer && !delete(member, scope, true)) {
                deleteMembers(member, scope, depth + 1);
            }
            delete(member, scope, false);
        }
    }

    /** Deletes the run root, then stops the fixture host (section 10, "At run end"). */
    @Override
    public void close() {
        try {
            if (runRoot != null) {
                deleteContainer(runRoot, runScope);
            }
        } finally {
            if (fixtures != null) {
                fixtures.close();
            }
        }
    }

}

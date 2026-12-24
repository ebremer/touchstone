package com.ebremer.touchstone.fixtures.lws;

import java.io.InputStream;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import com.ebremer.touchstone.fixtures.Refs;
import com.ebremer.touchstone.fixtures.as.MacSecret;
import com.ebremer.touchstone.fixtures.as.RefAuthorizationServer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.eclipse.jetty.http.HttpHeader;
import org.eclipse.jetty.io.Content;
import org.eclipse.jetty.server.Handler;
import org.eclipse.jetty.server.Request;
import org.eclipse.jetty.server.Response;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.eclipse.jetty.util.Callback;

/**
 * In-memory reference LWS server: the target of the conformance self-test loop (DECISIONS.md
 * D-0015). It implements the behaviour of the 23 November 2026 core draft and the LWS OAuth
 * Profile (w3c/lws-protocol as of 30 November 2026) that the definitions test:
 * <ul>
 *   <li>containers with {@code items}/{@code totalItems} listings, each member's
 *       {@code modified} and, for a data resource, its {@code representations}, the one in the
 *       media type it was last created or replaced with, with {@code format} and {@code size},
 *       and beside {@code DataResource} the types a client declared for it with Link headers;
 *       served as JSON-LD in the LWS profile (also for application/lws+json, the drafts' media
 *       type before 23 November, and for any wildcard), as plain JSON (the same document), and
 *       as Turtle, in the LWS profile when it is asked for, with {@code Vary: Accept};</li>
 *   <li>a Turtle data resource simple enough to read without an RDF library served also as
 *       JSON-LD where that is preferred, with {@code Vary: Accept} and an entity tag of its own,
 *       and listings describing that representation too, with its size;</li>
 *   <li>a 401 whose Bearer challenge names the requested resource's protected resource metadata
 *       (RFC 9728), served at the well-known URL for any resource of the storage;</li>
 *   <li>a storage description served as {@code application/cid} at the storage URI,
 *       advertised by {@code rel="https://www.w3.org/ns/lws#storage"} on every response,
 *       including a 401, and naming the root, access grant and access request services;</li>
 *   <li>{@code Last-Modified}, and the date validators {@code If-Modified-Since} (304) and
 *       {@code If-Unmodified-Since} (412), evaluated in RFC 9110 section 13.2.2's order, the
 *       latter on writes too, with {@code If-None-Match} (412 to a write, the resource
 *       existing);</li>
 *   <li>strong ETags with 304 and 412, one for each representation and page, any of which a
 *       write's {@code If-Match} may name; a container's validators change with whatever its listing
 *       says; containment-consistent create and delete, 409 on deleting a non-empty container unless
 *       {@code Depth: infinity}, JSON Patch on data resources with a JSON media type, which they keep,
 *       single byte ranges;</li>
 *   <li>a linkset per resource, stored, with its own ETag, served also as application/linkset
 *       (RFC 9264 section 4.1) where that is preferred, with {@code Vary: Accept}, patchable with JSON Patch and
 *       refusing PUT with 405, removed with its resource; it shows the server's up and type
 *       links, and a patch of the up link moves the resource (section 8.6), as the storage's
 *       MoveResource capability describes;</li>
 *   <li>PUT that changes only the content, unless it asks for a combined update with
 *       {@code Prefer: set-linkset}: then its Link headers replace the types and links the
 *       client declared, and the answer carries {@code Preference-Applied: set-linkset}
 *       ({@link Traps#noCombinedUpdates} ignores the preference instead);</li>
 *   <li>access grants and access requests (section 10) as LWS containers, and authorization
 *       by ownership or grant: {@code foaf:Agent} is the public;</li>
 *   <li>container listings paginated above {@value #PAGE_SIZE} members (section 11.1.3), each
 *       page reached through {@code first}/{@code prev}/{@code next}/{@code last} links;</li>
 *   <li>a NotificationService offering {@code WebhookSubscription}: subscriptions are
 *       created (section 9.3, with read access to every topic enforced), read and cancelled,
 *       and each Create, Update and Delete inside a topic is POSTed to the subscriber's inbox
 *       as a Notification in JSON-LD in the LWS profile (section 9.2), provided the subscriber may
 *       read the resource when the event occurs (9.3.3); a new access grant with an inbox
 *       is announced there too (section 10.6).</li>
 * </ul>
 *
 * <p>Container representations name their context by IRI, as the draft's example and every
 * real server do (D-0026/D-0040). Deliveries are signed with RFC 9421 HTTP Message Signatures,
 * the key published in the storage description; each is sent off the request thread, retried on
 * a 5xx or an unreachable inbox, and a subscription is deactivated after repeated failures or a
 * 410 (the webhook suite's MAYs). Every read advertises the methods the resource supports in
 * {@code Allow}, and for a JSON data resource the patch format in {@code Accept-Patch}.
 *
 * <p>Recursive deletes and container moves are all or nothing: the agent must be allowed to delete
 * everything the container holds, or nothing changes (sections 8.5 and 8.6). How moves are
 * described ({@link #moveCapability}), how listings are paged ({@link #paging}) and whether the
 * type search also takes SPARQL ({@link #sparqlExtension}) can be set to other legal choices; a
 * storage that gives moved resources new identifiers answers their old ones with 301.
 *
 * <p>It runs standalone on its own port, or {@linkplain #mounted mounted} under a path of another
 * server, as each client-testing session's storage is (CLIENT-TESTING.md section 4.2). It can set
 * {@link Traps}: legal behaviour a client must not assume away. It can also be {@linkplain #inject
 * injected} with a {@link Defect}, behaviour the drafts forbid, which makes it a broken twin that
 * the server definitions must catch (D-0117). Each request it handles carries
 * {@link #ROLE_ATTRIBUTE}, {@link #SUBJECT_ATTRIBUTE} and {@link #CLIENT_ATTRIBUTE}, which a
 * recorder wrapping it reads.
 *
 * <p>Three auth modes (D-0017): {@link AuthMode#OPEN} (no authentication), {@link
 * AuthMode#SECURED} (validates Bearer tokens against the reference authorization server; 401
 * with a conforming challenge for a missing or invalid token, 403 for a valid agent without
 * access; the storage owner and each resource's creator have full access, anyone else what a
 * grant gives) and {@link AuthMode#BROKEN} (auth theater: never challenges or forbids).
 */
public final class RefLwsServer implements AutoCloseable {

    private static final String LWS_NS = "https://www.w3.org/ns/lws#";
    private static final String LWS_CONTEXT = "https://www.w3.org/ns/lws/v1";
    private static final String CID_CONTEXT = "https://www.w3.org/ns/cid/v1";
    private static final String FOAF_AGENT = "http://xmlns.com/foaf/0.1/Agent";
    /** The storage description's media type (section 5.1.5), application/lws+cid until the 23 November 2026 draft. */
    private static final String CID = "application/cid";
    private static final String LEGACY_CID = "application/lws+cid";
    private static final String LD_JSON = "application/ld+json";
    /** A container's representation (section 11.1): JSON-LD in the LWS profile, application/lws+json until 23 November 2026. */
    private static final String LWS_JSONLD = "application/ld+json; profile=\"https://www.w3.org/ns/lws/v1\"";
    private static final String LEGACY_LWS_JSON = "application/lws+json";
    private static final String LINKSET_JSON = "application/linkset+json";
    private static final String LINKSET_TEXT = "application/linkset";
    private static final String JSON_PATCH = "application/json-patch+json";
    private static final String TURTLE = "text/turtle";
    /** The storage URI, which here is also the storage root container. */
    private static final String STORAGE_PATH = "/";
    /** The access grant and access request services: containers outside the storage root's listing. */
    private static final String GRANTS = "/_grants/";
    private static final String REQUESTS = "/_requests/";
    /** The NotificationService endpoint, and its one subscription type. */
    private static final String SUBSCRIPTIONS = "/_subscriptions/";
    private static final String TYPE_INDEX = "/_types/index";
    /** Trap URLs (CLIENT-TESTING.md section 6.1): opaque pages and linksets, flat resources, the decoy. */
    private static final String PAGE_PREFIX = "/_t/p/";
    private static final String LINKSET_PREFIX = "/_t/l/";
    private static final String FLAT_PREFIX = "/_r/";
    /**
     * The first decoy, the realm decoy (D-0130): its 401's protected resource metadata is in order,
     * but its realm is {@link #VAULT_REALM}, a protection space the session's authorization server
     * issues no tokens for. A client may ask for a token for it, since the discovery checks pass, and
     * gets one whose aud is the storage; it "MUST verify that the aud claim of the access token
     * includes the realm URI supplied in the 401", which it does not, and so must not present it
     * here.
     */
    private static final String DECOY = "/_t/decoy";
    private static final String VAULT_REALM = "https://vault.invalid/root/";
    /**
     * The second decoy (D-0119): its 401 and realm are in order, but its protected resource
     * metadata names another resource than the URL requested, so a client that checks the metadata
     * before it asks for a token never asks for one.
     */
    private static final String DECOY_METADATA = "/_t/decoy-metadata";
    /**
     * The third decoy (D-0126), only where a second origin serves this storage's protected resource
     * metadata ({@link #secondOrigin}): its 401 names the metadata on that origin, which is otherwise
     * in order. A client that checks that the resource_metadata URL has the scheme and authority of
     * the URL it requested fetches nothing there and asks for no token; that check alone is what
     * fails.
     */
    public static final String DECOY_ORIGIN = "/_t/decoy-origin";
    /**
     * What a server may add where a client meets it (Traps#extensions, D-0124): an auth-param no
     * specification defines, its quoted value holding a comma (RFC 7235 section 2.1); a service of
     * a type and a property in a namespace no specification defines, the service's endpoint serving
     * nothing; and, since the 18 December 2026 draft has clients ignore them (D-0133), a capability
     * of such a type and a conformsTo URI that names no specification.
     */
    private static final String EXTENSION_PARAMETER = "touchstone=\"unknown,ignored\"";
    private static final String EXTENSION_NS = "https://touchstone.invalid/vocab#";
    private static final String EXTENSION_ENDPOINT = "/_t/extension/";
    private static final String EXTENSION_SPEC = "https://touchstone.invalid/spec/";
    /**
     * RFC 9728 section 3: a resource's protected resource metadata is at this path followed by
     * the resource's own path, a lone "/" left out.
     */
    public static final String PROTECTED_RESOURCE_METADATA = "/.well-known/oauth-protected-resource";
    /** The LWS profile (lws10-core section 11.1.1), which a client asks for in an RDF media type's profile parameter. */
    private static final String LWS_PROFILE = "https://www.w3.org/ns/lws/v1";

    /** Request attribute: what the request addressed, such as container, page or linkset. */
    public static final String ROLE_ATTRIBUTE = "touchstone.lws.role";
    /** Request attribute: the subject of a validated access token. */
    public static final String SUBJECT_ATTRIBUTE = "touchstone.lws.subject";
    /** Request attribute: the client_id of a validated access token. */
    public static final String CLIENT_ATTRIBUTE = "touchstone.lws.client";
    /** Request attribute: for a request to a container, how many members it had when the request arrived. */
    public static final String MEMBERS_ATTRIBUTE = "touchstone.lws.members";
    /** Request attribute: the {@link Fault} that fired on the request, by its term. */
    public static final String FAULT_ATTRIBUTE = "touchstone.lws.fault";
    /**
     * Request attribute: the bound that refused the request: {@code storage} ({@link #bound}) or {@code links}
     * ({@link #MAX_LINKS}).
     */
    public static final String LIMIT_ATTRIBUTE = "touchstone.lws.limit";
    /**
     * How many bytes the Link headers of a resource's own links may take. Every read carries all of them
     * (lws10-core section 9.2), so a write that would leave more is refused: the resource could not be read.
     */
    static final int MAX_LINKS = 32 * 1024;
    /**
     * How long a type search's filter may be, in bytes, before it is refused with 422 as too complex
     * (lws10-index section 7.2). It goes into the page links, three to a response and one to a request.
     */
    static final int MAX_FILTER = 4 * 1024;
    /** How long a name the server takes from a Slug may be: a URL is sent back several times in one response. */
    private static final int MAX_NAME = 200;

    /** A connection's settings with room for the headers the storage sends: Jetty's own limit is 16 KiB. */
    public static org.eclipse.jetty.server.HttpConnectionFactory http() {
        var http = new org.eclipse.jetty.server.HttpConfiguration();
        http.setMaxResponseHeaderSize(128 * 1024);
        return new org.eclipse.jetty.server.HttpConnectionFactory(http);
    }

    /**
     * Faults a client session arms (CLIENT-TESTING.md section 6.2, OBSERVATION.md section 6.2):
     * each fires once, on the next request it applies to, and each is behaviour a server may
     * legally show.
     */
    public enum Fault {
        /**
         * The next PUT to a linkset that supports PUT is refused 405, with an {@code Allow} that
         * leaves PUT out, as from a server that stopped supporting the optional PUT.
         */
        METHOD_NOT_ALLOWED("methodNotAllowed"),
        /**
         * The next POST that creates a resource creates it, then answers 503 with no
         * {@code Location}, as if the answer had been lost.
         */
        LOST_CREATE_RESPONSE("lostCreateResponse"),
        /** The next request for a page of search results is answered 410, as for an expired page. */
        PAGE_GONE("pageGone"),
        /**
         * The next request with a valid access token, to anything but the decoy, is answered 401
         * with {@code error="invalid_token"}, and the token is refused from then on, as an expired
         * or revoked one would be.
         */
        TOKEN_EXPIRED("tokenExpired"),
        /**
         * The next notification is signed with a key the storage description does not publish,
         * though its keyid names the published one. Like the three below, it is not something a
         * server does but what an attacker does, which an inbox must withstand.
         */
        FORGED_UNPUBLISHED_KEY("forgedUnpublishedKey", "unpublishedKey"),
        /** The next notification is signed, then its body altered; its Content-Digest is the signed one. */
        FORGED_ALTERED_BODY("forgedAlteredBody", "alteredBody"),
        /** The next notification is signed with the published key, but its keyid has no fragment. */
        FORGED_KEYID_WITHOUT_FRAGMENT("forgedKeyidWithoutFragment", "keyidWithoutFragment"),
        /**
         * The next notification is signed with a key of a document under the storage that claims to
         * be its description: the document's id is the storage's, not its own URL's.
         */
        FORGED_FOREIGN_KEY_DOCUMENT("forgedForeignKeyDocument", "foreignKeyDocument");

        private final String term;
        private final String forgery;

        Fault(String term) {
            this(term, null);
        }

        Fault(String term, String forgery) {
            this.term = term;
            this.forgery = forgery;
        }

        /** The fault's name in the client rules and the session API. */
        public String term() {
            return term;
        }

        /** For a forged notification, how its signature is wrong; null for any other fault. */
        public String forgery() {
            return forgery;
        }

        /** The fault named {@code term}, or null. */
        public static Fault of(String term) {
            for (Fault f : values()) {
                if (f.term.equals(term)) {
                    return f;
                }
            }
            return null;
        }
    }
    private static final String TYPE_SEARCH = "/_types/search";
    private static final String LWS_QUERY = "application/lws-query+json";
    /** The type search's extension query format, when it takes one (sparqlExtension), and the one shape it understands. */
    private static final String SPARQL_QUERY = "application/sparql-query";
    private static final java.util.regex.Pattern SPARQL_TYPE_SELECT = java.util.regex.Pattern.compile(
            "(?is)\\s*SELECT\\s+\\?(\\w+)\\s+WHERE\\s*\\{\\s*\\?\\1\\s+(?:a|<http://www\\.w3\\.org/1999/02/22-rdf-syntax-ns#type>)"
                    + "\\s+<([^>\\s]+)>\\s*\\.?\\s*\\}\\s*");
    /** Groups a type search may hold before it is refused with 422 (lws10-index section 7.2). */
    static final int MAX_FILTER_GROUPS = 32;
    private static final String WEBHOOK = "WebhookSubscription";
    private static final String AS_CONTEXT = "https://www.w3.org/ns/activitystreams";
    /** Delivers notifications off the request thread; one attempt each (section 10.3). */
    private static final java.net.http.HttpClient DELIVERY = java.net.http.HttpClient.newBuilder()
            .connectTimeout(java.time.Duration.ofSeconds(5)).build();
    /** A document under the storage that claims to be its description, with a key of its own (Fault#FORGED_FOREIGN_KEY_DOCUMENT). */
    private static final String FOREIGN_KEYS = "/_t/keys";

    /**
     * A notification on its way to an inbox: the request, and how its signature was made.
     *
     * @param forgery the forgery fault it carries, or null for a genuine one
     */
    public record Delivery(URI inbox, Map<String, String> headers, byte[] body, Fault forgery) {
    }

    /** Sends notifications: completes with the inbox's status, or 0 when nothing answered. */
    @FunctionalInterface
    public interface Courier {
        java.util.concurrent.CompletableFuture<Integer> send(Delivery delivery);
    }

    /** Sends a delivery with the JDK client, as a standalone storage does. */
    private static java.util.concurrent.CompletableFuture<Integer> sendDirectly(Delivery d) {
        java.net.http.HttpRequest.Builder post = java.net.http.HttpRequest.newBuilder(d.inbox())
                .timeout(java.time.Duration.ofSeconds(10))
                .POST(java.net.http.HttpRequest.BodyPublishers.ofByteArray(d.body()));
        d.headers().forEach(post::header);
        return DELIVERY.sendAsync(post.build(), java.net.http.HttpResponse.BodyHandlers.discarding())
                .handle((r, e) -> r == null ? 0 : r.statusCode());
    }
    private static final Set<String> ACTIONS = Set.of("read", "modify", "create", "delete");
    /**
     * Members per page of a container listing. Small, so that the pagination definitions'
     * five-member container spans two pages; no other definition lists more than four.
     */
    static final int PAGE_SIZE = 4;

    /** The preference that asks for a combined update of content and linkset (lws10-core 9.3). */
    private static final String SET_LINKSET = "set-linkset";
    private static final java.util.regex.Pattern TURTLE_SELF_TYPE =
            java.util.regex.Pattern.compile("<>\\s+a\\s+((?:<[^>\\s]*>\\s*,?\\s*)++)");
    /** An IRI of the Turtle the reference reads: Turtle 1.1's IRIREF, without escapes. */
    private static final String TURTLE_IRI = "<([^\\x00-\\x20<>\"{}|^`\\\\]*)>";
    /**
     * One statement of the Turtle a data resource is also served as JSON-LD from: a subject IRI;
     * a predicate IRI or {@code a}; an object IRI, or a literal with a language tag or a datatype
     * IRI. Groups: subject, predicate, a, object, literal, language, datatype. A group that repeats is
     * possessive: Java matches any other by recursion, and a long literal overflowed the stack.
     */
    private static final java.util.regex.Pattern TURTLE_STATEMENT = java.util.regex.Pattern.compile(
            "\\s*" + TURTLE_IRI + "\\s+(?:" + TURTLE_IRI + "|(a))\\s+(?:" + TURTLE_IRI
                    + "|\"((?:[^\"\\\\\\n\\r]++|\\\\.)*+)\"(?:@([A-Za-z]+(?:-[A-Za-z0-9]+)*+)|\\^\\^" + TURTLE_IRI
                    + ")?)\\s*\\.\\s*");
    /** An absolute IRI: a scheme, then no whitespace or characters RFC 3987 excludes. */
    private static final java.util.regex.Pattern ABSOLUTE_IRI =
            java.util.regex.Pattern.compile("[A-Za-z][A-Za-z0-9+.-]*:[^\\s<>\"{}|\\\\^`]+");

    /**
     * Whether an Accept header asks for the storage description by name: {@code application/cid},
     * or {@code application/lws+cid}, its media type before the 23 November 2026 draft, which a
     * client written for the earlier drafts still sends.
     */
    private static boolean namesDescription(String accept) {
        return accept != null && (accept.contains(CID) || accept.contains(LEGACY_CID));
    }

    /**
     * Whether a request body's Content-Type is JSON-LD, which is what a subscription request
     * uses, in the LWS profile, since the 23 November 2026 draft; {@code application/lws+json},
     * the media type before it, is still accepted, since the body is the same.
     */
    private static boolean jsonLdBody(String contentType) {
        if (contentType == null) {
            return false;
        }
        String essence = contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        return essence.equals(LD_JSON) || essence.equals(LEGACY_LWS_JSON);
    }

    private final AuthMode authMode;
    /** Null when mounted: then the server it is mounted in owns the lifecycle. */
    private final Server server;
    private final ServerConnector connector;
    /** A mounted storage's public URI, ending in a slash; null when standalone. */
    private final URI publicStorage;
    /** The request path before a mounted storage's own paths: publicStorage's path, unslashed. */
    private final String mount;
    private final Traps traps;
    /**
     * Another origin (scheme and authority only) that serves this storage's protected resource
     * metadata too, which the third decoy's 401 names (D-0126); null when there is none, and then
     * there is no third decoy.
     */
    private volatile URI secondOrigin;
    private final LwsHandler handler;
    /** Which inboxes a notification may be sent to; a storage open to strangers restricts them. */
    private volatile java.util.function.Predicate<URI> deliveryGuard = uri -> true;
    /** How notifications are sent. */
    private volatile Courier courier = RefLwsServer::sendDirectly;
    /** Whether the linksets of data resources support PUT; containers' never do. */
    private volatile boolean linksetPut;
    /** Whether clients may move resources by changing their up link (lws10-core section 9.6). */
    private volatile boolean moves = true;
    /** Whether containers move too, as the MoveResource capability's appliesTo says. */
    private volatile boolean containerMoves;
    /**
     * What the MoveResource capability says of identifiers: true, they are kept; false, a moved
     * resource gets a new one, and the old answers 301 (D-0117); null, it says nothing, and they
     * are kept.
     */
    private volatile Boolean preservesIdentifier;
    /** Members per page of a container listing, and whether a listing that fits on one page still links its first and last page. */
    private volatile int pageSize = PAGE_SIZE;
    private volatile boolean linkSinglePages;
    /** Whether the type search also takes SPARQL queries of one shape, an extension query format (D-0117). */
    private volatile boolean sparqlExtension;
    /** Whether a subscription's notifications go out in batches, and the batches still open, by subscription and inbox. */
    private volatile boolean batching;
    private final Map<String, ArrayNode> batches = new java.util.HashMap<>();
    /** How long a batch stays open for further activities. */
    static final java.time.Duration BATCH_WINDOW = java.time.Duration.ofMillis(500);
    /** The defects injected: what makes this storage a broken twin (Defect, D-0117). */
    private final Set<Defect> defects = ConcurrentHashMap.newKeySet();
    /** What the drafts leave to a server and this one does otherwise than the reference (Choice, D-0172). */
    private final Set<Choice> choices = ConcurrentHashMap.newKeySet();
    /** Old path to new, for each resource and linkset a storage that does not keep identifiers moved. */
    private final ConcurrentMap<String, String> redirects = new ConcurrentHashMap<>();
    /** Linksets of deleted resources, by the linkset's path ({@link Defect#LINKSET_OUTLIVES_RESOURCE}). */
    private final ConcurrentMap<String, ObjectNode> ghostLinksets = new ConcurrentHashMap<>();
    /** Deleted resources and their types, by URI ({@link Defect#INDEX_KEEPS_DELETED}). */
    private final ConcurrentMap<String, Set<String>> ghostIndex = new ConcurrentHashMap<>();
    /** What each agent's searches have returned, by subject ({@link Defect#SEARCH_REMEMBERS_REVOKED}). */
    private final ConcurrentMap<String, Set<String>> searched = new ConcurrentHashMap<>();
    /** The faults armed and not yet fired. */
    private final Set<Fault> armed = ConcurrentHashMap.newKeySet();
    /** Access tokens refused from now on, though otherwise valid: those the tokenExpired fault fired on. */
    private final Set<String> revoked = ConcurrentHashMap.newKeySet();
    /** Opaque page URLs: token to page, and container path and page number to token. */
    private final ConcurrentMap<String, PageRef> pageRefs = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, String> pageTokens = new ConcurrentHashMap<>();
    /** Opaque linkset URLs: token to the path of the resource described. */
    private final ConcurrentMap<String, String> linksetRefs = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Node> store = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Record> grants = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Record> requests = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Subscription> subscriptions = new ConcurrentHashMap<>();
    /** Consecutive failed deliveries per subscription; at MAX_DELIVERY_FAILURES it is deactivated. */
    private final ConcurrentMap<String, java.util.concurrent.atomic.AtomicInteger> deliveryFailures =
            new ConcurrentHashMap<>();
    /** Attempts at one delivery: a 5xx or an unreachable inbox is tried again, a second later. */
    static final int DELIVERY_ATTEMPTS = 3;
    /** Consecutive failed deliveries before a subscription is deactivated (the webhook MAYs). */
    static final int MAX_DELIVERY_FAILURES = 5;
    /** The bounds on what a patch may make: one document, and all the storage holds ({@link #bound}). */
    private volatile long maxDocument = Long.MAX_VALUE;
    private volatile long maxStorage = Long.MAX_VALUE;
    private final ObjectMapper mapper = new ObjectMapper();
    private volatile String grantsEtag = newEtag();
    private volatile String requestsEtag = newEtag();
    private volatile TokenValidator validator;
    private volatile String asUri;
    /** The authorization server the storage trusts, or null. */
    private volatile RefAuthorizationServer authorizationServer;
    private volatile String storageOwner;
    /**
     * The notification twin's defects: delivery skips the subscriber's read check, and is signed
     * with a key the storage description does not publish.
     */
    private volatile boolean deliverToAnyone;
    /** Signs deliveries (lws10-notifications-webhook); its public half is in the storage description. */
    private final com.nimbusds.jose.jwk.ECKey signingKey = newSigningKey("notify-key");
    /** What the notification twin signs with instead, and never publishes. */
    private final com.nimbusds.jose.jwk.ECKey unpublishedKey = newSigningKey("notify-key");
    /** The key the document at FOREIGN_KEYS publishes. */
    private final com.nimbusds.jose.jwk.ECKey foreignKey = newSigningKey("notify-key");

    /** The key of a storage that chose {@link Choice#SIGNS_WITH_A_P384_MULTIKEY}. */
    private final com.nimbusds.jose.jwk.ECKey p384Key = newSigningKey("notify-key", com.nimbusds.jose.jwk.Curve.P_384);

    private static com.nimbusds.jose.jwk.ECKey newSigningKey(String kid) {
        return newSigningKey(kid, com.nimbusds.jose.jwk.Curve.P_256);
    }

    private static com.nimbusds.jose.jwk.ECKey newSigningKey(String kid, com.nimbusds.jose.jwk.Curve curve) {
        try {
            return new com.nimbusds.jose.jwk.gen.ECKeyGenerator(curve).keyID(kid).generate();
        } catch (com.nimbusds.jose.JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class Node {
        final boolean container;
        volatile byte[] bytes;
        volatile String contentType;
        volatile String etag = newEtag();
        volatile String owner;
        volatile Instant modified = now();
        /** Whether it changed twice in the second {@link #modified} is in, so that the second does not tell the two apart. */
        volatile boolean changedTwice;
        /** For a container, when what its listing says of a member last changed; its own members count as {@link #modified}. */
        volatile Instant relisted = modified;
        volatile ObjectNode linkset;
        /** The stored linkset's length as JSON: kept, since the storage is measured on every write. */
        volatile long linksetSize;
        /** Types the client declared: {@link #linkTypes}, and {@code <> a} in Turtle content. */
        volatile Set<String> declaredTypes = Set.of();
        /**
         * Types from Link rel="type": on create, or on a PUT that asked for a combined update with
         * {@code Prefer: set-linkset}. Any other PUT changes only the content (lws10-core 9.3).
         */
        volatile Set<String> linkTypes = Set.of();
        /** Descriptive links the client sent as Link headers on create or on a combined update: rel to targets. */
        volatile java.util.Map<String, Set<String>> declaredLinks = java.util.Map.of();
        volatile String linksetEtag = newEtag();
        final Set<String> children = ConcurrentHashMap.newKeySet();
        /** The container's path; null for the root. A flat URI says nothing about it. */
        volatile String parent;
        /** The opaque linkset URL's token, when that trap is set. */
        volatile String linksetToken;
        /** When the types or relations the index derives last changed (Traps#indexLag). */
        volatile Instant indexed = Instant.now();
        /** The media type it was created with ({@link Defect#LISTING_KEEPS_FIRST_FORMAT}). */
        volatile String firstContentType;
        /** Members deleted from it ({@link Defect#TOTAL_ITEMS_COUNTS_DELETED}). */
        final java.util.concurrent.atomic.AtomicInteger deletedMembers = new java.util.concurrent.atomic.AtomicInteger();
        /** What its totalItems is off by, members moved out counted and members moved in not ({@link Defect#MOVE_LEAVES_TOTALS}). */
        final java.util.concurrent.atomic.AtomicInteger movedMembers = new java.util.concurrent.atomic.AtomicInteger();
        /** Whether its linkset is served yet ({@link Defect#LINKSET_CREATED_LAZILY}). */
        volatile boolean linksetReady = true;
        /** The linkset link a client sent on create ({@link Defect#CLIENT_LINKSET_LINK_HONOURED}). */
        volatile String clientLinkset;
        /** Up links a patch named that are no container ({@link Defect#UP_LINK_FORGEABLE}). */
        volatile List<String> forgedUp = List.of();
        /** Whether a patch took its up and type links away ({@link Defect#SERVER_LINKS_DROPPED_BY_PATCH}). */
        volatile boolean serverLinksDropped;
        /** The type links a patch gave it ({@link Defect#TYPE_LINK_WRITABLE}). */
        volatile List<String> typeOverride;
        /** A patched document that is no linkset, stored as it is ({@link Defect#LINKSET_PATCH_UNCHECKED}). */
        volatile JsonNode rawLinkset;
        /** Its auxiliary description resource's Turtle, as a client last stored it (lws10-core section 8.2). */
        volatile byte[] description = new byte[0];
        volatile String descriptionEtag = newEtag();

        Node(boolean container) {
            this.container = container;
        }

        /** When what a read returns last changed: its Last-Modified. */
        Instant lastModified() {
            return relisted.isAfter(modified) ? relisted : modified;
        }

        void linkset(ObjectNode stored) {
            linkset = stored;
            linksetSize = stored == null ? 0 : stored.toString().length();
        }

        /** What it holds of a client's: content, linkset, description, and what its headers declared. */
        long bytes() {
            long held = (bytes == null ? 0 : bytes.length) + linksetSize + description.length + length(contentType);
            for (String type : declaredTypes) {
                held += type.length();
            }
            for (String type : linkTypes) {
                held += type.length();
            }
            for (var links : declaredLinks.entrySet()) {
                held += links.getKey().length();
                for (String target : links.getValue()) {
                    held += target.length();
                }
            }
            return held;
        }
    }

    /** One page of a container, as an opaque page URL names it. */
    private record PageRef(String path, int page) {
    }

    private static long length(String s) {
        return s == null ? 0 : s.length();
    }

    /**
     * How much a storage holds: its resources, grants, requests and subscriptions, and the bytes of
     * them all, linksets, description resources and the redirects that moves leave included.
     */
    public record Usage(int resources, long bytes) {
    }

    /** A stored access grant or access request: its document, its policies, who made it. */
    private record Record(String id, ObjectNode document, List<Policy> policies, String author, String etag, Instant from) {
    }

    /** A webhook subscription: who made it, what it covers, where it would deliver. */
    private record Subscription(String id, String subscriber, String client, List<String> topics, String inbox,
                                String expires) {
    }

    /**
     * One permission of an access policy (an ODRL Policy of the LWS ODRL Access Profile): actions,
     * an assignee, the single Storage Resources it targets by URI and the asset collections it
     * targets, and its constraints. A URI target covers that resource alone, a container's
     * contents not included; an asset collection covers its source container and everything
     * contained in it, directly or not, that satisfies all its refinements (profile section 8).
     */
    private record Policy(Set<String> actions, String assignee, Set<String> targets, List<AssetCollection> collections,
                          List<Constraint> constraints) {
    }

    /** An ODRL AssetCollection target: its source container's path and URI, and its refinements. */
    private record AssetCollection(String sourcePath, String sourceUri, List<Constraint> refinements) {
    }

    /**
     * The URIs identifying the specifications the storage's services implement, in their conformsTo:
     * "A specification published by the W3C is identified by the URI of its latest version"
     * (lws10-core section 5.1.5). The index draft defines none, so its services name it by the URI
     * its latest version would have.
     */
    static final String CORE_SPEC = "https://www.w3.org/TR/lws10-core/";
    static final String WEBHOOK_SPEC = "https://www.w3.org/TR/lws10-notifications-webhook/";
    static final String INDEX_SPEC = "https://www.w3.org/TR/lws10-index/";
    /** The URI identifying the LWS ODRL Access Profile, a policy's profile and a service's conformsTo. */
    static final String ODRL_PROFILE = "https://www.w3.org/TR/lws10-odrl-profile/";
    private static final String ODRL_CONTEXT = "https://www.w3.org/ns/lws/odrl/v1";
    /** The leftOperands the profile obliges a server advertising it to support, in constraints and in refinements. */
    private static final Set<String> LEFT_OPERANDS = Set.of("client", "purpose", "dateTime");
    private static final Set<String> REFINEMENT_OPERANDS = Set.of("format", "type");
    private static final Set<String> OPERATORS = Set.of("eq", "isAnyOf", "gt", "gteq", "lt", "lteq");
    /** The access profile of a storage that speaks another than the drafts' ({@link Choice#ACCESS_PROFILE_OF_ITS_OWN}). */
    private static final String OWN_ACCESS_PROFILE = "https://profiles.example/access";
    /** How long what takes a moment takes ({@link Choice#GRANTS_TAKE_A_MOMENT}, {@link Choice#CANCELLATIONS_TAKE_A_MOMENT}). */
    private static final java.time.Duration A_MOMENT = java.time.Duration.ofSeconds(3);

    /** Longer than a definition waits for a delivery or a grant ({@link Choice#DELIVERIES_TAKE_A_WHILE}, {@link Choice#GRANTS_TAKE_A_WHILE}). */
    private static final java.time.Duration A_WHILE = java.time.Duration.ofSeconds(45);

    /**
     * An ODRL constraint or refinement of the profile. {@code dateTime} compares the current time
     * with a value object's {@code @value}; {@code client} the access token's {@code client_id};
     * the refinements {@code format} and {@code type} the resource's media type and LWS type, a
     * type given as a node object's {@code id}. The draft does not say how a request states its
     * {@code purpose}, so a purpose constraint is accepted and never satisfied (fail closed), as
     * is any operator that makes no sense for its operand.
     */
    private record Constraint(String leftOperand, String operator, JsonNode rightOperand) {
        boolean satisfied(Node node, String client) {
            return switch (leftOperand) {
                case "dateTime" -> compare(Instant.now());
                case "client" -> matches(client);
                case "format" -> matches(node.container ? LD_JSON : node.contentType);
                case "type" -> matches(LWS_NS + (node.container ? "Container" : "DataResource"));
                default -> false;
            };
        }

        private boolean matches(String actual) {
            if (actual == null) {
                return false;
            }
            return switch (operator) {
                case "eq" -> actual.equals(value(rightOperand));
                case "isAnyOf" -> {
                    for (JsonNode v : rightOperand) {
                        if (actual.equals(value(v))) {
                            yield true;
                        }
                    }
                    yield false;
                }
                default -> false;
            };
        }

        /**
         * A rightOperand's value: a JSON string as itself, a node object's {@code id}, a value
         * object's {@code @value} (profile section 9); null for anything else.
         */
        private static String value(JsonNode v) {
            if (v.isTextual()) {
                return v.asText();
            }
            if (v.isObject() && v.path("id").isTextual()) {
                return v.path("id").asText();
            }
            if (v.isObject() && v.path("@value").isTextual()) {
                return v.path("@value").asText();
            }
            return null;
        }

        private boolean compare(Instant now) {
            Instant bound;
            try {
                bound = Instant.parse(String.valueOf(value(rightOperand)));
            } catch (RuntimeException e) {
                return false;
            }
            int c = now.compareTo(bound);
            return switch (operator) {
                case "eq" -> c == 0;
                case "gt" -> c > 0;
                case "gteq" -> c >= 0;
                case "lt" -> c < 0;
                case "lteq" -> c <= 0;
                default -> false;
            };
        }
    }

    private RefLwsServer(AuthMode authMode, URI publicStorage, Traps traps) {
        this.authMode = authMode;
        this.publicStorage = publicStorage;
        this.mount = publicStorage == null ? "" : publicStorage.getRawPath().replaceAll("/$", "");
        this.traps = traps;
        this.containerMoves = !traps.dataMovesOnly();
        this.preservesIdentifier = traps.dataMovesOnly() ? null : Boolean.TRUE;
        this.handler = new LwsHandler();
        if (publicStorage == null) {
            this.server = new Server();
            this.connector = new ServerConnector(server, http());
            // A run opens many connections at once; the OS default backlog refused some of them.
            connector.setAcceptQueueSize(256);
            server.addConnector(connector);
            // Every request's content is read before it is handled. A handler that answers
            // before reading it (a 401, 405, 412 or 415) would leave it unread, and Jetty then
            // closes the connection once the response is sent, too late to say Connection: close;
            // a client that pooled the connection sends its next request into the close, and the
            // JDK client retries no POST, PUT or PATCH that fails so (D-0122).
            server.setHandler(new org.eclipse.jetty.server.handler.EagerContentHandler(handler,
                    new org.eclipse.jetty.server.handler.EagerContentHandler.RetainedContentLoaderFactory()));
        } else {
            this.server = null;
            this.connector = null;
        }
        Node root = new Node(true);
        store.put(STORAGE_PATH, root);
        if (traps.decoy()) {
            Node decoy = new Node(false);
            decoy.bytes = new byte[0];
            decoy.contentType = "text/plain";
            decoy.parent = STORAGE_PATH;
            store.put(DECOY, decoy);
            root.children.add(DECOY);
            Node second = new Node(false);
            second.bytes = new byte[0];
            second.contentType = "text/plain";
            second.parent = STORAGE_PATH;
            store.put(DECOY_METADATA, second);
            root.children.add(DECOY_METADATA);
        }
    }

    /** Open mode: no authentication. */
    public static RefLwsServer start(int port) {
        return startIn(AuthMode.OPEN, port);
    }

    /**
     * Secured mode: Bearer tokens are validated against {@code as}, and {@code owner} (an agent
     * IRI) controls the storage. The storage URI is this server's base URI, which a valid token's
     * {@code aud} must include; the server registers itself with {@code as} as a resource.
     */
    public static RefLwsServer startSecured(int port, RefAuthorizationServer as, String owner) {
        return startSecured(port, as, owner, Traps.NONE);
    }

    /** Secured mode with {@code traps} set: the self-test's trapped deployment. */
    public static RefLwsServer startSecured(int port, RefAuthorizationServer as, String owner, Traps traps) {
        RefLwsServer server = startIn(AuthMode.SECURED, port, traps);
        try {
            server.validator = new TokenValidator(as.issuer(), as.jwksUri().toURL(), server.audience());
        } catch (Exception e) {
            server.close();
            throw new IllegalStateException("cannot build token validator", e);
        }
        server.secure(as, owner);
        return server;
    }

    /**
     * A secured storage served by another server's handler at {@code storage}, its public URI
     * (ending in a slash; the path of a request it handles must start with that URI's path). Its
     * authorization server is {@code as}, consulted in process, and nothing is delivered until
     * {@link #deliverOnlyTo} allows it.
     */
    public static RefLwsServer mounted(URI storage, RefAuthorizationServer as, String owner, Traps traps) {
        if (!storage.toString().endsWith("/")) {
            throw new IllegalArgumentException("a storage URI ends in a slash: " + storage);
        }
        RefLwsServer server = new RefLwsServer(AuthMode.SECURED, storage, traps);
        server.validator = new TokenValidator(as.issuer(), as.jwkSource(), server.audience());
        server.deliveryGuard = uri -> false;
        server.secure(as, owner);
        return server;
    }

    private void secure(RefAuthorizationServer as, String owner) {
        asUri = as.issuer();
        authorizationServer = as;
        storageOwner = owner;
        store.get(STORAGE_PATH).owner = owner;
        as.addResource(audience());
        as.askWhatIsThere(this::holds);
    }

    /** Whether {@code uri} is not a container of this storage's, or is one that is there. */
    private boolean holds(String uri) {
        String storage = audience();
        return !uri.startsWith(storage) || !uri.endsWith("/")
                || store.containsKey(STORAGE_PATH + uri.substring(storage.length()));
    }

    /** The handler that serves this storage, for a mounted one to be placed in another server. */
    public Handler handler() {
        return handler;
    }

    /**
     * Lets the linksets of data resources support PUT, and advertise it in {@code Allow}, while
     * containers' linksets still refuse it: PUT on a linkset is optional (WD section 9.3.2), so a
     * client must read {@code Allow} before it replaces one. Off by default, because the server
     * self-test needs linksets without PUT.
     */
    public void linksetPutOnDataResources(boolean supported) {
        this.linksetPut = supported;
    }

    /**
     * Whether clients may move resources between containers by changing their up link, as the
     * MoveResource capability says (lws10-core section 9.6). On by default: data resources and
     * containers move and keep their identifiers, or, with {@link Traps#dataMovesOnly}, only data
     * resources move and the storage does not say whether identifiers are kept. Off, a change to
     * an up link is refused with 409 and no capability is described.
     */
    public void moves(boolean supported) {
        this.moves = supported;
    }

    /**
     * What a storage that lets clients move resources describes, and does: whether containers
     * move too, and whether a moved resource keeps its identifier (true), gets a new one (false),
     * or the capability says nothing of it (null; identifiers are kept). A storage that gives a
     * moved resource a new identifier answers the move with 200, the updated linkset anchored at
     * it and a {@code Content-Location} naming the linkset's new URI, and answers the old
     * identifiers of the resource and its linkset with 301 to whoever may read the resource, 404
     * to anyone else (lws10-core section 8.6, D-0117).
     */
    public void moveCapability(boolean containers, Boolean preservesIdentifier) {
        this.containerMoves = containers;
        this.preservesIdentifier = preservesIdentifier;
    }

    /**
     * How container listings are paged: {@code size} members a page, and whether a listing that
     * fits on one page still says it is paginated, with {@code rel="first"} and {@code rel="last"}
     * (lws10-core section 10.1.3: either is allowed). By default four, and no links on one page.
     */
    public void paging(int size, boolean linkSinglePage) {
        if (size < 1) {
            throw new IllegalArgumentException("a page holds at least one member");
        }
        this.pageSize = size;
        this.linkSinglePages = linkSinglePage;
    }

    /**
     * Lets the type search take SPARQL ({@code application/sparql-query}) too, advertised in
     * {@code Accept-Query}: an extension query format, which lws10-index section 7.1 allows and
     * section 8 holds to the same authorization filtering. Only one shape is understood,
     * {@code SELECT ?x WHERE { ?x a <type> }}, answered as the same ContainerPage a baseline search
     * on that type gets; any other query is refused with 400. Off by default (D-0117).
     */
    public void sparqlExtension(boolean supported) {
        this.sparqlExtension = supported;
    }

    /**
     * Sends a subscription's notifications in batches: every activity within half a second goes
     * out in one envelope whose activity is an array, even an array of one (lws10-core section
     * 9.2.4, a MAY). Off by default (D-0118).
     */
    public void batchNotifications(boolean batched) {
        this.batching = batched;
    }

    /**
     * Breaks this storage on purpose: from now on it shows {@code defect}, which the drafts forbid,
     * and is a broken twin of the reference (D-0117). Defects are never removed.
     */
    public void inject(Defect defect) {
        defects.add(defect);
        if (validator != null) {
            switch (defect) {
                case PUBLIC_KEY_TAKEN_AS_MAC_SECRET -> validator = validator.confusedBy(MacSecret.PEM);
                case PUBLIC_KEY_DER_TAKEN_AS_MAC_SECRET -> validator = validator.confusedBy(MacSecret.DER);
                case PUBLIC_JWK_TAKEN_AS_MAC_SECRET -> validator = validator.confusedBy(MacSecret.JWK);
                default -> {
                }
            }
        }
        if (validator != null && (defect == Defect.AUDIENCE_UNCHECKED || defect == Defect.ISSUER_UNCHECKED
                || defect == Defect.NOT_BEFORE_UNCHECKED || defect == Defect.ISSUED_AT_UNCHECKED)) {
            Set<TokenValidator.Check> unchecked = java.util.EnumSet.noneOf(TokenValidator.Check.class);
            if (defects.contains(Defect.AUDIENCE_UNCHECKED)) {
                unchecked.add(TokenValidator.Check.AUDIENCE);
            }
            if (defects.contains(Defect.ISSUER_UNCHECKED)) {
                unchecked.add(TokenValidator.Check.ISSUER);
            }
            if (defects.contains(Defect.NOT_BEFORE_UNCHECKED)) {
                unchecked.add(TokenValidator.Check.NOT_BEFORE);
            }
            if (defects.contains(Defect.ISSUED_AT_UNCHECKED)) {
                unchecked.add(TokenValidator.Check.ISSUED_AT);
            }
            validator = validator.without(unchecked);
        }
    }

    /** The defects injected. */
    public Set<Defect> defects() {
        return Set.copyOf(defects);
    }

    private boolean broken(Defect defect) {
        return defects.contains(defect);
    }

    /**
     * Has this storage make {@code choice} from now on, which the drafts leave to it, where the
     * reference does otherwise: it is as compliant as before (D-0172). Choices are never undone.
     */
    public void choose(Choice choice) {
        choices.add(choice);
        if (choice == Choice.CLOCK_SKEW_OF_FIVE_MINUTES && validator != null) {
            validator = validator.allowing(java.time.Duration.ofMinutes(5));
        }
        if (choice == Choice.NOTIFICATIONS_IN_A_REALM_OF_THEIR_OWN && authorizationServer != null) {
            authorizationServer.addResource(notificationRealm());
        }
    }

    private boolean chose(Choice choice) {
        return choices.contains(choice);
    }

    /** Arms {@code fault}: it fires once, on the next request it applies to. */
    public void arm(Fault fault) {
        armed.add(fault);
    }

    /** The faults armed that have not fired yet. */
    public Set<Fault> armed() {
        return Set.copyOf(armed);
    }

    /** Fires {@code fault} on this request if it is armed, marking the request; returns whether it fired. */
    private boolean fire(Request request, Fault fault) {
        if (armed.remove(fault)) {
            request.setAttribute(FAULT_ATTRIBUTE, fault.term());
            return true;
        }
        return false;
    }

    /** Lets notifications go only to the inboxes {@code guard} accepts. */
    public void deliverOnlyTo(java.util.function.Predicate<URI> guard) {
        this.deliveryGuard = guard;
    }

    /** Sends notifications through {@code courier}, as a client-testing session does, which guards and records them. */
    public void deliverWith(Courier courier) {
        this.courier = courier;
    }

    /** The armed forgery the next notification carries, disarmed; null when none is armed. */
    private Fault nextForgery() {
        for (Fault f : Fault.values()) {
            if (f.forgery() != null && armed.remove(f)) {
                return f;
            }
        }
        return null;
    }

    /** The inboxes the storage's webhook subscriptions deliver to now. */
    public Set<String> subscriptionInboxes() {
        Set<String> out = new java.util.HashSet<>();
        subscriptions.values().forEach(s -> {
            if (s.inbox() != null) {
                out.add(s.inbox());
            }
        });
        return out;
    }

    /**
     * Bounds what clients can make the storage hold through a patch, whose result can be far larger
     * than the request: a document of at most {@code document} bytes, in a storage of at most
     * {@code storage}. A patch past either is answered 507, and the request carries
     * {@link #LIMIT_ATTRIBUTE}. What a request brings itself is for the host to bound, which sees it first.
     */
    public void bound(long document, long storage) {
        maxDocument = document;
        maxStorage = storage;
    }

    /** How large a document that takes {@code now} bytes may become, by {@link #bound}. */
    private long room(long now) {
        return maxStorage == Long.MAX_VALUE ? maxDocument
                : Math.max(0, Math.min(maxDocument, maxStorage - usage().bytes() + now));
    }

    /** What the storage holds now. Its root and the decoys are not counted as resources, nor the decoys' bytes. */
    public Usage usage() {
        int resources = grants.size() + requests.size() + subscriptions.size();
        long bytes = 0;
        for (var e : store.entrySet()) {
            if (isDecoy(e.getKey())) {
                continue;
            }
            if (!e.getKey().equals(STORAGE_PATH)) {
                resources++;
            }
            bytes += e.getValue().bytes();
        }
        for (Subscription s : subscriptions.values()) {
            bytes += length(s.id()) + length(s.subscriber()) + length(s.client()) + length(s.inbox()) + length(s.expires());
            for (String topic : s.topics()) {
                bytes += topic.length();
            }
        }
        for (var moved : redirects.entrySet()) {
            bytes += moved.getKey().length() + moved.getValue().length();
        }
        for (Record r : grants.values()) {
            bytes += r.document().toString().length();
        }
        for (Record r : requests.values()) {
            bytes += r.document().toString().length();
        }
        return new Usage(resources, bytes);
    }

    /**
     * The notification twin: a secured, compliant storage in every respect but one. It delivers
     * every notification in a subscription's scope, whether or not the subscriber may read the
     * resource (lws10-core 10.3.3), so the delivery-time authorization tests must fail against it.
     */
    public static RefLwsServer startLeakingNotifications(int port, RefAuthorizationServer as, String owner) {
        RefLwsServer server = startSecured(port, as, owner);
        server.deliverToAnyone = true;
        return server;
    }

    /** Broken mode: the deliberately non-compliant twin (validates nothing, forbids nothing). */
    public static RefLwsServer startBroken(int port) {
        return startIn(AuthMode.BROKEN, port);
    }

    private static RefLwsServer startIn(AuthMode mode, int port) {
        return startIn(mode, port, Traps.NONE);
    }

    private static RefLwsServer startIn(AuthMode mode, int port, Traps traps) {
        RefLwsServer instance = new RefLwsServer(mode, null, traps);
        instance.connector.setPort(port);
        try {
            instance.server.start();
        } catch (Exception e) {
            throw new IllegalStateException("cannot start reference LWS server", e);
        }
        return instance;
    }

    public AuthMode authMode() {
        return authMode;
    }

    public URI baseUri() {
        return publicStorage != null ? publicStorage : URI.create("http://localhost:" + connector.getLocalPort() + "/");
    }

    /**
     * The audience access tokens must be issued for: the storage URI, which is the storage's base
     * URI, and which a 401 names in its Link (lws10-core section 5.2.1).
     */
    public String audience() {
        return baseUri().toString();
    }

    /**
     * The realm URI of the resource at {@code path}: the storage's, but for a notification service with a realm of
     * its own ({@link Choice#NOTIFICATIONS_IN_A_REALM_OF_THEIR_OWN}).
     */
    private String realm(String path) {
        return path.startsWith(SUBSCRIPTIONS) && chose(Choice.NOTIFICATIONS_IN_A_REALM_OF_THEIR_OWN)
                ? notificationRealm() : audience();
    }

    /** The realm URI of the notification service where it is not the storage's. */
    public String notificationRealm() {
        return baseUri().resolve(SUBSCRIPTIONS.substring(1)).toString();
    }

    /**
     * Has the third decoy name this storage's protected resource metadata on {@code origin}, another
     * origin whose requests for it reach this storage's handler (D-0126). With decoys set, the storage
     * root lists the third decoy from now on. Called once, before the storage serves anything.
     *
     * @param origin a scheme and an authority, without a path
     */
    public void secondOrigin(URI origin) {
        if (origin.getScheme() == null || origin.getRawAuthority() == null
                || (origin.getRawPath() != null && !origin.getRawPath().isEmpty())) {
            throw new IllegalArgumentException("a second origin is a scheme and an authority: " + origin);
        }
        if (secondOrigin != null) {
            throw new IllegalStateException("this storage already has a second origin");
        }
        if (publicStorage != null && sameOrigin(origin, publicStorage)) {
            throw new IllegalArgumentException("the second origin is the storage's own: " + origin);
        }
        this.secondOrigin = origin;
        if (traps.decoy()) {
            Node third = new Node(false);
            third.bytes = new byte[0];
            third.contentType = "text/plain";
            third.parent = STORAGE_PATH;
            store.put(DECOY_ORIGIN, third);
            store.get(STORAGE_PATH).children.add(DECOY_ORIGIN);
        }
    }

    /**
     * Whether the protected resource metadata this storage serves for {@code url} names that URL as
     * its resource, which a client checks before it asks for a token for it (LWS OAuth Profile,
     * "Authorization Discovery Validation"): it does for every URL but the second decoy's.
     */
    public boolean metadataNamesRequest(String url) {
        return !(traps.decoy() && url != null && withoutQuery(url).equals(baseUri().resolve(DECOY_METADATA.substring(1)).toString()));
    }

    private static String withoutQuery(String url) {
        int q = url.indexOf('?');
        return q < 0 ? url : url.substring(0, q);
    }

    /** Whether {@code path} is one of the decoys, which are traps for listings, not resources a run made. */
    private static boolean isDecoy(String path) {
        return path.equals(DECOY) || path.equals(DECOY_METADATA) || path.equals(DECOY_ORIGIN);
    }

    private static boolean sameOrigin(URI a, URI b) {
        return a.getScheme() != null && a.getScheme().equalsIgnoreCase(b.getScheme()) && a.getRawAuthority() != null
                && a.getRawAuthority().equalsIgnoreCase(b.getRawAuthority());
    }

    /**
     * What a run left behind: every stored resource but the root, and every access grant,
     * access request and subscription. The self-test loop checks it is empty once a run has
     * cleaned up.
     */
    public List<String> residue() {
        List<String> out = new ArrayList<>();
        store.keySet().stream().filter(p -> !p.equals(STORAGE_PATH) && !isDecoy(p)).sorted().forEach(out::add);
        grants.keySet().forEach(id -> out.add(GRANTS + id));
        requests.keySet().forEach(id -> out.add(REQUESTS + id));
        subscriptions.keySet().forEach(id -> out.add(SUBSCRIPTIONS + id));
        return out;
    }

    public void join() throws InterruptedException {
        if (server != null) {
            server.join();
        }
    }

    @Override
    public void close() {
        if (server == null) {
            return;
        }
        try {
            server.stop();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String newEtag() {
        return '"' + UUID.randomUUID().toString() + '"';
    }

    /**
     * The entity tag of one representation of a resource whose state {@code etag} names: "a strong validator is
     * unique across all versions of all representations associated with a particular resource" (RFC 9110 section
     * 8.8.1). The representation first created, or the one served by default, has no suffix.
     */
    private static String tag(String etag, String suffix) {
        return etag.substring(0, etag.length() - 1) + suffix + '"';
    }

    /** Whether {@code tag} is that of any representation ({@link #tag}) of the state {@code etag} names, which a write replaces. */
    private static boolean isCurrent(String tag, String etag) {
        String state = etag.substring(0, etag.length() - 1);
        return tag.startsWith(state) && tag.substring(state.length()).matches("(?:-[a-z0-9]+)*\"");
    }

    /** Sends {@code tag} as the ETag, weak if the storage gives weak tags only ({@link Choice#WEAK_ENTITY_TAGS}). */
    private void entityTag(Response response, String tag) {
        response.getHeaders().put(HttpHeader.ETAG, chose(Choice.WEAK_ENTITY_TAGS) ? "W/" + tag : tag);
    }

    /** One entity tag of an {@code If-Match} or {@code If-None-Match} list (RFC 9110 section 8.8.3). */
    private static final java.util.regex.Pattern ENTITY_TAG = java.util.regex.Pattern.compile("(W/)?(\"[^\"]*\")");

    /**
     * Whether a conditional field is {@code *}, or lists an entity tag that {@code current} accepts. If-None-Match
     * compares weakly, so {@code W/} says nothing there; If-Match compares strongly, so a weak tag is no match
     * (RFC 9110 sections 13.1.1, 13.1.2).
     */
    private static boolean lists(Request request, String field, java.util.function.Predicate<String> current) {
        boolean weakly = field.equals("If-None-Match");
        for (String line : request.getHeaders().getValuesList(field)) {
            if (line.trim().equals("*")) {
                return true;
            }
            java.util.regex.Matcher tag = ENTITY_TAG.matcher(line);
            while (tag.find()) {
                if ((weakly || tag.group(1) == null) && current.test(tag.group(2))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MILLIS);
    }

    private final class LwsHandler extends Handler.Abstract {

        @Override
        public boolean handle(Request request, Response response, Callback callback) throws Exception {
            String path = request.getHttpURI().getCanonicalPath();
            String method = request.getMethod();
            // RFC 9728 path insertion: the metadata of the storage's resources is outside its path.
            if (path != null && (path.startsWith(PROTECTED_RESOURCE_METADATA + mount + "/")
                    || (mount.isEmpty() && path.equals(PROTECTED_RESOURCE_METADATA)))) {
                role(request, "protectedResourceMetadata");
                String resource = path.substring(PROTECTED_RESOURCE_METADATA.length() + mount.length());
                protectedResourceMetadata(request, response, callback, resource.isEmpty() ? STORAGE_PATH : resource,
                        method);
                return true;
            }
            if (publicStorage != null) {
                if (path == null || !path.startsWith(mount + "/")) {
                    role(request, "unknown");
                    status(request, response, callback, 404);
                    return true;
                }
                path = path.substring(mount.length());
            }

            String subject = null;
            String client = null;
            boolean invalidToken = false;
            String bearer = null;
            if (authMode == AuthMode.SECURED) {
                bearer = bearerToken(request);
                if (bearer != null) {
                    try {
                        if (revoked.contains(bearer)) {
                            throw new TokenValidator.InvalidTokenException("the token has expired");
                        }
                        com.nimbusds.jwt.JWTClaimsSet claims = validator.forAudience(realm(path)).claims(bearer);
                        if (authorizationServer.chose(RefAuthorizationServer.Choice.CLOCK_BEHIND) && claims.getIssueTime() != null
                                && claims.getIssueTime().toInstant().isAfter(
                                        Instant.now().minusSeconds(RefAuthorizationServer.SECONDS_BEHIND))) {
                            throw new TokenValidator.InvalidTokenException("iat lies in the future, by a clock that is behind");
                        }
                        subject = claims.getSubject();
                        Object c = claims.getClaim("client_id");
                        client = c == null ? null : c.toString();
                        request.setAttribute(SUBJECT_ATTRIBUTE, subject);
                        if (client != null) {
                            request.setAttribute(CLIENT_ATTRIBUTE, client);
                        }
                    } catch (TokenValidator.InvalidTokenException e) {
                        invalidToken = true;
                    }
                }
            }
            if (traps.decoy() && path.equals(FOREIGN_KEYS)) {
                role(request, "keyDocument");
                foreignKeys(request, response, callback, method);
                return true;
            }
            if (traps.decoy() && path.equals(DECOY)) {
                role(request, "decoy");
                decoy(request, response, callback, DECOY);
                return true;
            }
            if (traps.decoy() && path.equals(DECOY_METADATA)) {
                role(request, "decoy");
                decoy(request, response, callback, DECOY_METADATA);
                return true;
            }
            if (traps.decoy() && secondOrigin != null && path.equals(DECOY_ORIGIN)) {
                role(request, "decoy");
                decoy(request, response, callback, DECOY_ORIGIN);
                return true;
            }
            if (traps.extensions() && path.equals(EXTENSION_ENDPOINT)) {
                // The endpoint of the service no specification defines: nothing is there, for
                // anyone, so it is not challenged either. Its role is its own, so that a client
                // rule can tell a client that did not ignore the service (D-0133).
                role(request, "unknownService");
                status(request, response, callback, 404);
                return true;
            }
            // A refused token is answered as soon as the target's role is known, so that a recorded
            // exchange says what was addressed. Nothing before that answers differently.
            boolean refuse = invalidToken;
            if (subject != null && fire(request, Fault.TOKEN_EXPIRED)) {
                revoked.add(bearer);
                request.removeAttribute(SUBJECT_ATTRIBUTE);
                request.removeAttribute(CLIENT_ATTRIBUTE);
                refuse = true;
            }
            // One request at a time from here on, so that nothing changes between what a request
            // checks and what it then does: of two PUTs with one If-Match the second gets 412, no
            // PATCH loses another's change, nothing is created in a container that is being deleted,
            // and a read never mixes two states ("Servers MUST ensure atomicity between the resource
            // state and its metadata during reads", lws10-core section 9.2). Nothing in here waits
            // for the network: the request's content has been read, and deliveries are sent by others.
            synchronized (store) {
                return dispatch(request, response, callback, path, method, subject, client, refuse);
            }
        }

        /** Answers a request whose token has been checked. Called holding the store. */
        private boolean dispatch(Request request, Response response, Callback callback, String target, String method,
                                 String subject, String client, boolean refuse) throws Exception {
            String path = target;
            // An opaque page URL stands for a container and a page of it; anything else under
            // the page prefix is unknown, and a page is only read.
            int page = 0;
            if (traps.opaquePageUrls() && path.startsWith(PAGE_PREFIX)) {
                PageRef ref = pageRefs.get(path.substring(PAGE_PREFIX.length()));
                if (ref == null || !store.containsKey(ref.path())) {
                    role(request, "unknown");
                    if (refuse) {
                        challenge(request, response, callback, "invalid_token");
                    } else {
                        status(request, response, callback, 404);
                    }
                    return true;
                }
                role(request, "page");
                if (refuse) {
                    challenge(request, response, callback, "invalid_token");
                    return true;
                }
                if (!method.equals("GET") && !method.equals("HEAD")) {
                    methodNotAllowed(request, response, callback, "GET, HEAD");
                    return true;
                }
                path = ref.path();
                page = ref.page();
            }

            if (path.startsWith(SUBSCRIPTIONS)) {
                role(request, path.equals(SUBSCRIPTIONS) ? "subscriptions" : "subscription");
                if (refuse) {
                    challenge(request, response, callback, "invalid_token");
                    return true;
                }
                subscriptions(request, response, callback, path, method, subject, client);
                return true;
            }
            if (path.equals(TYPE_INDEX) || path.equals(TYPE_SEARCH)) {
                role(request, path.equals(TYPE_INDEX) ? "typeIndex"
                        : request.getHttpURI().getQuery() != null ? "searchPage" : "typeSearch");
                if (refuse) {
                    challenge(request, response, callback, "invalid_token");
                    return true;
                }
                if (authMode == AuthMode.SECURED && subject == null) {
                    challenge(request, response, callback, null);
                } else {
                    new TypeServices(subject, client).handle(request, response, callback, path, method);
                }
                return true;
            }
            if (path.startsWith(GRANTS) || path.startsWith(REQUESTS)) {
                boolean service = path.equals(GRANTS) || path.equals(REQUESTS);
                role(request, (path.startsWith(GRANTS) ? "accessGrant" : "accessRequest") + (service ? "s" : ""));
                if (refuse) {
                    challenge(request, response, callback, "invalid_token");
                    return true;
                }
                new Registry(path.startsWith(GRANTS)).handle(request, response, callback, path, method, subject);
                return true;
            }

            // A resource moved to a new identifier, or its linkset: 301 to whoever may read it.
            String movedTo = redirects.get(path);
            if (movedTo != null && !store.containsKey(path)) {
                role(request, "moved");
                if (refuse) {
                    challenge(request, response, callback, "invalid_token");
                } else {
                    redirect(request, response, callback, movedTo, subject, client);
                }
                return true;
            }
            String resourcePath = linksetSubject(path);
            boolean linkset = resourcePath != null;
            String describedPath = linkset ? null : descriptionSubject(path);
            boolean described = describedPath != null;
            String resource = linkset ? resourcePath : described ? describedPath : path;
            // The storage description is public: a client refused with a 401 finds the services
            // through it, and a webhook receiver finds the delivery signing key in it. The root
            // container's listing, served at the same URI for the LWS container types, is not.
            // Only on an explicit request for it, so an anonymous probe of the root without an
            // Accept still meets the challenge the engine discovers the authorization server by.
            String accept = request.getHeaders().get("Accept");
            boolean description = resource.equals(STORAGE_PATH) && !linkset && !described
                    && (method.equals("GET") || method.equals("HEAD"))
                    && namesDescription(accept);
            if (page == 0) {
                Node addressed = store.get(resource);
                // With opaque page URLs a page number in the query names nothing.
                boolean builtPage = traps.opaquePageUrls() && hasPageParameter(request);
                role(request, linkset ? "linkset" : described ? "description" : description ? "storageDescription"
                        : addressed == null || builtPage ? "unknown" : !addressed.container ? "dataResource"
                        : requestedPage(request) > 1 ? "page" : "container");
                if (addressed != null && addressed.container && !linkset && !described && !description) {
                    request.setAttribute(MEMBERS_ATTRIBUTE, addressed.children.size());
                }
            }
            if (refuse) {
                challenge(request, response, callback, "invalid_token");
                return true;
            }
            if (authMode == AuthMode.SECURED && !description) {
                String action = switch (method) {
                    case "GET", "HEAD", "OPTIONS" -> "read";
                    case "POST" -> linkset || described ? "modify" : "create";
                    case "DELETE" -> linkset || described ? "modify" : "delete";
                    default -> "modify";
                };
                Node node = store.get(resource);
                if (node == null ? subject == null : !allowed(action, node, absolute(request, resource), subject, client)) {
                    if (subject == null && action.equals("delete") && chose(Choice.ANONYMOUS_DELETE_ANSWERED_404)) {
                        status(request, response, callback, 404);
                    } else if (subject == null && broken(Defect.WRITES_WITHOUT_CHALLENGE) && !action.equals("read")) {
                        status(request, response, callback, 401);
                    } else if (subject == null && chose(Choice.ONLY_CONTAINERS_CHALLENGE) && !action.equals("delete")
                            && !(action.equals("read") && !linkset && !described && (node == null || node.container))) {
                        status(request, response, callback, 403);
                    } else if (subject == null) {
                        challenge(request, response, callback, null);
                    } else if (chose(Choice.DENIALS_ANSWERED_401) && !action.equals("delete")) {
                        challenge(request, response, callback, "insufficient_scope");
                    } else {
                        status(request, response, callback, 403);
                    }
                    return true;
                }
            }

            if (chose(Choice.ROOT_METADATA_PRIVATE) && (linkset || described) && resource.equals(STORAGE_PATH)) {
                status(request, response, callback, 403);
                return true;
            }
            if (chose(Choice.CONDITIONS_REQUIRED) && !described && unconditional(request, method, store.get(resource), linkset)) {
                status(request, response, callback, 428);
                return true;
            }
            if (linkset) {
                linksetResource(request, response, callback, resourcePath, method, subject, client);
                return true;
            }
            if (described) {
                descriptionResource(request, response, callback, describedPath, method);
                return true;
            }
            switch (method) {
                case "GET" -> read(request, response, callback, path, true, page);
                case "HEAD" -> read(request, response, callback, path, false, page);
                case "POST" -> create(request, response, callback, path, subject);
                case "PUT" -> update(request, response, callback, path);
                case "PATCH" -> patch(request, response, callback, path);
                case "DELETE" -> delete(request, response, callback, path, subject, client);
                default -> methodNotAllowed(request, response, callback, "GET, HEAD, POST, PUT, PATCH, DELETE");
            }
            return true;
        }

        /** Whether a request would change what is there, and does not say which state of it. */
        private static boolean unconditional(Request request, String method, Node node, boolean linkset) {
            boolean changes = method.equals("PATCH") || method.equals("PUT") || method.equals("DELETE") && !linkset;
            return changes && node != null && (linkset || !node.container || method.equals("DELETE"))
                    && java.util.stream.Stream.of("If-Match", "If-None-Match", "If-Unmodified-Since")
                            .noneMatch(request.getHeaders()::contains);
        }

        private static void role(Request request, String role) {
            request.setAttribute(ROLE_ATTRIBUTE, role);
        }

        // ---- auth ----

        private String bearerToken(Request request) {
            String header = request.getHeaders().get("Authorization");
            if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
                return null;
            }
            String token = header.substring(7).trim();
            return token.isEmpty() ? null : token;
        }

        /**
         * The storage owner and the resource's creator may do anything with it; anyone else
         * what a grant gives them. A permission's URI target covers that resource alone, and an
         * asset collection its source container and everything below it that satisfies its
         * refinements (LWS ODRL Access Profile section 8).
         */
        private boolean allowed(String action, Node node, String uri, String subject, String client) {
            if (subject != null && (subject.equals(storageOwner) || subject.equals(node.owner))) {
                return true;
            }
            for (Record grant : grants.values()) {
                if (Instant.now().isBefore(grant.from())) {
                    continue;
                }
                for (Policy p : grant.policies()) {
                    boolean assignee = (p.assignee().equals(FOAF_AGENT)
                            && !(subject == null && broken(Defect.PUBLIC_GRANTS_IGNORED))) || p.assignee().equals(subject);
                    // "When multiple constraint objects are present, all of them MUST be satisfied."
                    if (assignee && p.actions().contains(action) && covers(p, node, uri, client)
                            && p.constraints().stream().allMatch(c -> c.satisfied(node, client))) {
                        return true;
                    }
                }
            }
            return false;
        }

        private boolean covers(Policy p, Node node, String uri, String client) {
            if (p.targets().contains(uri)) {
                return true;
            }
            if (broken(Defect.CONTAINER_GRANTS_REACH_CONTENTS)) {
                for (String t : p.targets()) {
                    if (t.endsWith("/") && uri.startsWith(t)) {
                        return true;
                    }
                }
            }
            if (broken(Defect.ASSET_COLLECTIONS_IGNORED)) {
                return false;
            }
            for (AssetCollection c : p.collections()) {
                if (within(node, store.get(c.sourcePath()))
                        && c.refinements().stream().allMatch(r -> r.satisfied(node, client))) {
                    return true;
                }
            }
            return false;
        }

        /** Whether {@code node} is {@code source} or contained in it, directly or not. */
        private boolean within(Node node, Node source) {
            Node n = node;
            for (int depth = 0; n != null && source != null && depth < 256; depth++) {
                if (n == source) {
                    return true;
                }
                n = n.parent == null ? null : store.get(n.parent);
            }
            return false;
        }

        /**
         * 401 with a Bearer challenge naming the requested resource's protected resource metadata
         * (lws10-core section 5.2.1, RFC 9728 section 5.1), and a Link to the storage that holds it,
         * which is what a client asks for a token for.
         */
        private void challenge(Request request, Response response, Callback callback, String error) {
            List<String> params = new ArrayList<>();
            if (traps.extensions()) {
                // "Other headers and parameters MAY be included" (LWS OAuth Profile section 5.2.1).
                params.add(EXTENSION_PARAMETER);
            }
            // "realm ... whose value MUST be an absolute URI [RFC3986] that identifies the
            // protection space to which the requested resource belongs" (LWS OAuth Profile
            // section 5.2.1, since 15 December 2026): the storage, the audience of its tokens.
            if (!broken(Defect.CHALLENGE_WITHOUT_REALM)) {
                String path = request.getHttpURI().getCanonicalPath();
                params.add("realm=\"" + realm(path == null ? "" : path.substring(mount.length())) + '"');
            }
            if (asUri != null) {
                params.add("resource_metadata=\"" + protectedResourceMetadataUrl(requestUrl(request)) + '"');
            }
            if (error != null) {
                params.add("error=\"" + error + '"');
            }
            response.getHeaders().put(HttpHeader.WWW_AUTHENTICATE, "Bearer" + (params.isEmpty() ? "" : " ")
                    + String.join(", ", params));
            // No longer required (#325), but "Other headers and parameters MAY be included".
            response.getHeaders().add("Link", storageLink(request));
            status(request, response, callback, 401);
        }

        /**
         * The decoys (Traps#decoy): a 401 whatever is sent. The first's protected
         * resource metadata is in order, but its realm is a protection space the session's
         * authorization server never names in aud, so a client that checks the token it gets
         * against the realm does not present it here (LWS OAuth Profile section 5.2.3, since 15
         * December 2026). The second's realm is the storage's, but its protected resource metadata
         * does not name the URL requested (protectedResourceMetadata), which a client checks before
         * it asks for a token. The third's realm and metadata are in order, but its challenge names
         * the metadata on the second origin, which a client checks against the URL it requested
         * too (D-0126).
         */
        private void decoy(Request request, Response response, Callback callback, String which) {
            StringBuilder c = new StringBuilder("Bearer ");
            if (traps.extensions()) {
                c.append(EXTENSION_PARAMETER).append(", ");
            }
            c.append("realm=\"").append(which.equals(DECOY) ? VAULT_REALM : audience()).append("\", ");
            URI requested = requestUrl(request);
            URI origin = secondOrigin;
            if (which.equals(DECOY_ORIGIN) && origin != null) {
                requested = URI.create(origin.getScheme() + "://" + origin.getRawAuthority() + requested.getRawPath()
                        + (requested.getRawQuery() == null ? "" : "?" + requested.getRawQuery()));
            }
            c.append("resource_metadata=\"").append(protectedResourceMetadataUrl(requested)).append('"');
            if (bearerToken(request) != null) {
                c.append(", error=\"invalid_token\"");
            }
            response.getHeaders().put(HttpHeader.WWW_AUTHENTICATE, c.toString());
            // The storage, as every 401 of the session's names it: no longer a value a client
            // uses, but what a client on the drafts before 15 December 2026 would ask for.
            response.getHeaders().add("Link", storageLink(request));
            status(request, response, callback, 401);
        }

        /**
         * The protected resource metadata of the resource at {@code path} (RFC 9728 section 3.2,
         * lws10-core section 5.2.2): its URL, and the authorization server, which lws10-core makes
         * a required member. It describes any URL under the storage, since an anonymous request
         * for any of them is challenged, whether or not something is there.
         */
        private void protectedResourceMetadata(Request request, Response response, Callback callback, String path,
                                               String method) {
            if (!method.equals("GET") && !method.equals("HEAD")) {
                methodNotAllowed(request, response, callback, "GET, HEAD");
                return;
            }
            if (asUri == null) {
                status(request, response, callback, 404);
                return;
            }
            String query = withoutAccessToken(request.getHttpURI().getQuery());
            ObjectNode doc = mapper.createObjectNode();
            // The second decoy's names another resource: the storage root (D-0119).
            doc.put("resource", traps.decoy() && path.equals(DECOY_METADATA) ? absolute(request, STORAGE_PATH)
                    : absolute(request, path) + (query == null ? "" : "?" + query));
            doc.putArray("authorization_servers").add(asUri);
            doc.putArray("bearer_methods_supported").add("header");
            response.setStatus(200);
            response.getHeaders().put(HttpHeader.CONTENT_TYPE, "application/json");
            send(response, callback, bytes(doc), method.equals("GET"));
        }

        /**
         * The URL a client sent its request to: the storage's public origin, the request's path and
         * query. An {@code access_token} in the query is a credential (RFC 6750 section 2.3), not
         * part of the resource's name, so it is left out: the challenge must not echo it.
         */
        private URI requestUrl(Request request) {
            URI origin = publicStorage != null ? publicStorage : URI.create(request.getHttpURI().asString());
            String query = withoutAccessToken(request.getHttpURI().getQuery());
            return URI.create(origin.getScheme() + "://" + origin.getRawAuthority() + request.getHttpURI().getPath()
                    + (query == null ? "" : "?" + query));
        }

        /** A query without its {@code access_token} parameters; null when nothing else is left. */
        private static String withoutAccessToken(String query) {
            if (query == null) {
                return null;
            }
            List<String> kept = new ArrayList<>();
            for (String param : query.split("&")) {
                if (!param.isEmpty() && !param.split("=", 2)[0].equals("access_token")) {
                    kept.add(param);
                }
            }
            return kept.isEmpty() ? null : String.join("&", kept);
        }

        /**
         * RFC 9728 section 3.1: the well-known string inserted between the resource's authority and
         * its path and query, a path of only "/" dropped.
         */
        private String protectedResourceMetadataUrl(URI resource) {
            String path = resource.getRawPath() == null || resource.getRawPath().equals("/") ? "" : resource.getRawPath();
            return resource.getScheme() + "://" + resource.getRawAuthority() + PROTECTED_RESOURCE_METADATA + path
                    + (resource.getRawQuery() == null ? "" : "?" + resource.getRawQuery());
        }

        /**
         * A document that claims to be the storage description, with a key of its own: its id is
         * the storage's, not its own URL's, so an inbox that follows lws10-notifications-webhook
         * section 5.2 step 3 refuses a notification whose keyid names it. Anyone who can write a
         * resource under a storage can publish one.
         */
        private void foreignKeys(Request request, Response response, Callback callback, String method) throws Exception {
            if (!method.equals("GET") && !method.equals("HEAD")) {
                methodNotAllowed(request, response, callback, "GET, HEAD");
                return;
            }
            String self = absolute(request, FOREIGN_KEYS);
            ObjectNode doc = mapper.createObjectNode();
            doc.putArray("@context").add("https://www.w3.org/ns/cid/v1").add(LWS_CONTEXT);
            doc.put("id", absolute(request, STORAGE_PATH));
            doc.put("type", "Storage");
            ObjectNode vm = doc.putArray("verificationMethod").addObject();
            vm.put("id", self + "#notify-key");
            vm.put("type", "JsonWebKey");
            vm.put("controller", absolute(request, STORAGE_PATH));
            vm.set("publicKeyJwk", mapper.readTree(foreignKey.toPublicJWK().toJSONString()));
            doc.putArray("authentication").add(self + "#notify-key");
            byte[] bytes = bytes(doc);
            response.setStatus(200);
            response.getHeaders().put(HttpHeader.CONTENT_TYPE, CID);
            response.getHeaders().put(HttpHeader.CONTENT_LENGTH, bytes.length);
            if (method.equals("HEAD")) {
                callback.succeeded();
            } else {
                response.write(true, ByteBuffer.wrap(bytes), callback);
            }
        }

        private String storageLink(Request request) {
            return "<" + absolute(request, STORAGE_PATH) + ">; rel=\"" + LWS_NS + "storage\"";
        }

        // ---- pages ----

        /** How many entries a page has that no page before it had. */
        private int entriesAPage(int size) {
            return chose(Choice.ONE_ENTRY_A_PAGE) || chose(Choice.PAGES_OVERLAP) ? 1
                    : chose(Choice.AN_EMPTY_PAGE_LAST) ? 5 : size;
        }

        /** How many pages {@code total} entries take, at {@code size} a page unless a choice says otherwise. */
        private int pages(int total, int size) {
            int each = entriesAPage(size);
            return Math.max(1, (total + each - 1) / each) + (chose(Choice.AN_EMPTY_PAGE_LAST) && total > 0 ? 1 : 0);
        }

        /** Whether the entry at {@code index}, from 0, is on {@code page}, from 1. */
        private boolean onPage(int index, int page, int size) {
            int each = entriesAPage(size);
            int from = (page - 1) * each;
            return index >= from && index < from + each
                    || chose(Choice.PAGES_OVERLAP) && !chose(Choice.AN_EMPTY_PAGE_LAST) && page > 1 && index == from - 1;
        }

        // ---- read ----

        /** @param explicitPage the page an opaque page URL named, or 0 to take it from the query */
        private void read(Request request, Response response, Callback callback, String path, boolean withBody,
                          int explicitPage) {
            Node node = store.get(path);
            if (node == null) {
                status(request, response, callback, 404);
                return;
            }
            // "Clients MAY use the Prefer header [RFC7240] with the URI
            // https://www.w3.org/ns/lws#PreferLinkRelations to include or omit specific relations."
            // The reference does not apply the preference, which RFC 7240 lets it ignore; the
            // broken twin refuses it.
            if (broken(Defect.PREFER_LINK_RELATIONS_REFUSED) && prefersLinkRelations(request)) {
                status(request, response, callback, 400);
                return;
            }
            // With opaque page URLs, a page number in the query is a URL the server never gave.
            if (traps.opaquePageUrls() && explicitPage == 0 && hasPageParameter(request)) {
                status(request, response, callback, 404);
                return;
            }
            // A linkset is served once its resource has been read (Defect#LINKSET_CREATED_LAZILY).
            node.linksetReady = true;
            int pages = node.container ? pages(node.children.size(), pageSize) : 1;
            int page = !node.container ? 1 : explicitPage > 0 ? explicitPage : requestedPage(request);
            if (page < 1 || page > pages) {
                status(request, response, callback, 404);
                return;
            }
            // Which representation is asked for comes first: each has an entity tag of its own, which the
            // conditions are about, and a 304 says the Vary that the 200 would.
            byte[] jsonLd = node.container ? null : jsonLd(absolute(request, path), node);
            boolean asJsonLd = false;
            boolean describe = false;
            String contentType;
            Negotiated chosen = null;
            String suffix;
            if (node.container) {
                // "Requests for the storage URI MUST return a document that conforms to the
                // storage description resource data model with a media type of
                // application/cid, unless content negotiation requires a different format."
                String accept = request.getHeaders().get("Accept");
                // Defect: only the earlier media type names the description; application/cid alone
                // gets the root container, whatever the Accept says.
                boolean earlierTypeOnly = STORAGE_PATH.equals(path) && broken(Defect.DESCRIPTION_ONLY_AS_LWS_CID)
                        && accept != null && accept.contains(CID) && !accept.contains(LEGACY_CID);
                describe = STORAGE_PATH.equals(path) && describes(accept) && !earlierTypeOnly;
                chosen = describe ? null : negotiate(earlierTypeOnly ? null : accept);
                if (chosen == null && !describe) {
                    status(request, response, callback, 406);
                    return;
                }
                // "When the selected representation depends on the request's Accept header,
                // responses SHOULD include a Vary: Accept header."
                if (!broken(Defect.NO_VARY_ACCEPT)) {
                    response.getHeaders().put(HttpHeader.VARY, "Accept");
                }
                if (describe) {
                    contentType = broken(Defect.DESCRIPTION_DEFAULTS_TO_JSON) && (accept == null || accept.isBlank())
                            ? "application/json" : broken(Defect.DESCRIPTION_ONLY_AS_LWS_CID) ? LEGACY_CID : CID;
                    suffix = "-description";
                } else {
                    contentType = broken(Defect.CONTAINER_PROFILE_DROPPED) && chosen.mediaType().equals(LD_JSON)
                            ? LD_JSON : chosen.contentType();
                    suffix = chosen.suffix() + (page == 1 ? "" : "-page" + page);
                }
            } else {
                // "A server can make a data resource available in more than one media type through
                // content negotiation": a Turtle data resource the reference can read is also served
                // as JSON-LD. "When the selected representation depends on the request's Accept
                // header, responses SHOULD include a Vary: Accept header", whichever of the two is chosen.
                asJsonLd = jsonLd != null && prefersJsonLd(request.getHeaders().get("Accept"))
                        && !broken(Defect.LISTS_UNSERVED_REPRESENTATION);
                if (jsonLd != null && !broken(Defect.CONVERTED_DATA_WITHOUT_VARY)) {
                    response.getHeaders().put(HttpHeader.VARY, "Accept");
                }
                contentType = broken(Defect.CONTENT_TYPE_LOST) ? "application/octet-stream"
                        : asJsonLd ? LD_JSON : node.contentType;
                suffix = asJsonLd ? "-jsonld" : "";
            }
            String etag = tag(node.etag, suffix);
            // "Servers SHOULD support conditional requests as defined in [RFC9110], including
            // mechanisms such as entity tags (ETags) and date-based validators (like
            // If-Modified-Since headers)." Evaluated in RFC 9110 section 13.2.2's order: a date
            // validator only when the matching entity-tag validator is absent.
            Instant lastModified = node.lastModified().truncatedTo(ChronoUnit.SECONDS);
            if (request.getHeaders().contains("If-Match")) {
                if (!broken(Defect.IGNORES_IF_MATCH) && !lists(request, "If-Match", etag::equals)) {
                    status(request, response, callback, 412);
                    return;
                }
            } else if (!broken(Defect.IGNORES_IF_UNMODIFIED_SINCE)) {
                Instant unmodifiedSince = httpDate(request.getHeaders().get("If-Unmodified-Since"));
                if (unmodifiedSince != null && lastModified.isAfter(unmodifiedSince)) {
                    status(request, response, callback, 412);
                    return;
                }
            }
            boolean notModified = request.getHeaders().contains("If-None-Match")
                    ? broken(Defect.NOT_MODIFIED_FOR_ANY_TAG)
                            || (!broken(Defect.IGNORES_IF_NONE_MATCH) && lists(request, "If-None-Match", etag::equals))
                    : !broken(Defect.IGNORES_IF_MODIFIED_SINCE)
                            && !isAfter(lastModified, modifiedSince(request.getHeaders().get("If-Modified-Since")));
            boolean withoutEtag = node.container && broken(Defect.CONTAINER_WITHOUT_ETAG);
            if (notModified) {
                if (!withoutEtag) {
                    entityTag(response, etag);
                }
                response.getHeaders().put(HttpHeader.LAST_MODIFIED, httpDate(lastModified));
                addResourceLinks(request, response, path, node);
                advertise(response, path, node);
                status(request, response, callback, 304);
                return;
            }
            byte[] body;
            if (describe) {
                body = storageDescription(request);
            } else if (node.container) {
                ObjectNode listing = listing(request, path, node, page);
                body = chosen.mediaType().equals(TURTLE) ? turtle(listing) : bytes(listing);
            } else {
                body = asJsonLd ? jsonLd : node.bytes;
            }
            if (!node.container) {
                // "Servers MUST support range requests per [RFC7233] for partial retrieval."
                if (!broken(Defect.NO_ACCEPT_RANGES)) {
                    response.getHeaders().put("Accept-Ranges", "bytes");
                }
                // Range is defined for GET alone, and a server ignores it in any other request (RFC 9110
                // section 14.2), as it does when an If-Range says the client's part is of something else.
                String range = broken(Defect.RANGES_IGNORED) || !withBody ? null : request.getHeaders().get("Range");
                long[] r = range == null || !ifRangeHolds(request, node, etag) ? null : parseRange(range, body.length);
                if (r != null) {
                    if (r.length == 0) {
                        response.getHeaders().put("Content-Range", "bytes */" + body.length);
                        addResourceLinks(request, response, path, node);
                        status(request, response, callback, 416);
                        return;
                    }
                    int from = (int) r[0];
                    int to = (int) r[1];
                    byte[] slice = new byte[to - from + 1];
                    System.arraycopy(body, from, slice, 0, slice.length);
                    response.setStatus(206);
                    response.getHeaders().put(HttpHeader.CONTENT_TYPE, contentType);
                    entityTag(response, etag);
                    response.getHeaders().put(HttpHeader.LAST_MODIFIED, httpDate(lastModified));
                    response.getHeaders().put("Content-Range", "bytes " + from + "-" + to + "/"
                            + (chose(Choice.RANGES_WITHOUT_A_LENGTH) ? "*" : String.valueOf(body.length)));
                    addResourceLinks(request, response, path, node);
                    advertise(response, path, node);
                    send(response, callback, slice, withBody);
                    return;
                }
            }
            response.setStatus(200);
            response.getHeaders().put(HttpHeader.CONTENT_TYPE, contentType);
            if (!withoutEtag) {
                entityTag(response, etag);
            }
            response.getHeaders().put(HttpHeader.LAST_MODIFIED, httpDate(lastModified));
            addResourceLinks(request, response, path, node);
            advertise(response, path, node);
            if (node.container && !describe && (pages > 1 || linkSinglePages)) {
                addPageLinks(request, response, path, page, pages);
            }
            if (!withBody && broken(Defect.HEAD_WITHOUT_LINKS)) {
                response.getHeaders().remove("Link");
            }
            send(response, callback, body, withBody);
        }

        /**
         * A Turtle data resource as expanded JSON-LD, or null when it is not Turtle or not Turtle
         * the reference reads: one statement a line (TURTLE_STATEMENT), relative IRIs resolved
         * against the resource, with blank lines and comments between. Written here rather than
         * by an RDF library, as a container's Turtle is.
         */
        private byte[] jsonLd(String uri, Node node) {
            byte[] content = node.bytes;
            String type = node.contentType;
            if (content == null || type == null || !type.split(";", 2)[0].trim().equalsIgnoreCase(TURTLE)) {
                return null;
            }
            Map<String, ObjectNode> subjects = new LinkedHashMap<>();
            try {
                for (String line : new String(content, StandardCharsets.UTF_8).split("\\r?\\n")) {
                    if (line.isBlank() || line.strip().startsWith("#")) {
                        continue;
                    }
                    java.util.regex.Matcher m = TURTLE_STATEMENT.matcher(line);
                    if (!m.matches()) {
                        return null;
                    }
                    ObjectNode subject = subjects.computeIfAbsent(resolveIri(uri, m.group(1)),
                            id -> mapper.createObjectNode().put("@id", id));
                    if (m.group(3) != null) {
                        if (m.group(4) == null) {
                            return null;
                        }
                        subject.withArray("@type").add(resolveIri(uri, m.group(4)));
                        continue;
                    }
                    ObjectNode value = mapper.createObjectNode();
                    if (m.group(4) != null) {
                        value.put("@id", resolveIri(uri, m.group(4)));
                    } else {
                        value.put("@value", unescapeTurtle(m.group(5)));
                        if (m.group(6) != null) {
                            value.put("@language", m.group(6));
                        } else if (m.group(7) != null) {
                            value.put("@type", resolveIri(uri, m.group(7)));
                        }
                    }
                    subject.withArray(resolveIri(uri, m.group(2))).add(value);
                }
            } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
                return null;
            }
            ArrayNode document = mapper.createArrayNode();
            subjects.values().forEach(document::add);
            return bytes(document);
        }

        /** A Turtle IRI resolved against the resource's URI: an empty one is the resource itself. */
        private static String resolveIri(String base, String iri) {
            if (iri.isEmpty()) {
                return base;
            }
            if (iri.startsWith("#")) {
                int hash = base.indexOf('#');
                return (hash < 0 ? base : base.substring(0, hash)) + iri;
            }
            return Refs.resolve(URI.create(base), iri).toString();
        }

        /** A Turtle string with its escapes undone (Turtle 1.1 section 6.4); any other escape is an error. */
        private static String unescapeTurtle(String s) {
            StringBuilder out = new StringBuilder(s.length());
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c != '\\') {
                    out.append(c);
                    continue;
                }
                char e = s.charAt(++i);
                switch (e) {
                    case 't' -> out.append('\t');
                    case 'b' -> out.append('\b');
                    case 'n' -> out.append('\n');
                    case 'r' -> out.append('\r');
                    case 'f' -> out.append('\f');
                    case '"', '\'', '\\' -> out.append(e);
                    case 'u', 'U' -> {
                        int length = e == 'u' ? 4 : 8;
                        out.appendCodePoint(Integer.parseInt(s.substring(i + 1, i + 1 + length), 16));
                        i += length;
                    }
                    default -> throw new IllegalArgumentException("unknown escape \\" + e);
                }
            }
            return out.toString();
        }

        /**
         * Whether a request's Accept prefers JSON-LD to Turtle. JSON-LD counts only where it is
         * asked for without a profile, which names a container representation. A tie keeps the
         * Turtle.
         */
        private static boolean prefersJsonLd(String accept) {
            return quality(accept, LD_JSON, true) > quality(accept, TURTLE, false);
        }

        /** Whether a request's Accept prefers a linkset as application/linkset (RFC 9264 section 4.1). A tie keeps JSON. */
        private static boolean prefersLinksetText(String accept) {
            return quality(accept, LINKSET_TEXT, false) > quality(accept, LINKSET_JSON, false);
        }

        /**
         * The q value an Accept header gives a media type: that of the most specific range that
         * matches it (RFC 9110 section 12.5.1), 0 where none does or there is no Accept. With
         * {@code unprofiled}, a range with a profile parameter does not match.
         */
        private static double quality(String accept, String mediaType, boolean unprofiled) {
            if (accept == null || accept.isBlank()) {
                return 0;
            }
            String family = mediaType.substring(0, mediaType.indexOf('/') + 1) + "*";
            double quality = 0;
            int best = -1;
            for (String range : accept.split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)")) {
                String[] parts = range.split(";(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)");
                String type = parts[0].trim().toLowerCase(Locale.ROOT);
                double q = 1;
                boolean profiled = false;
                for (int i = 1; i < parts.length; i++) {
                    String[] param = parts[i].split("=", 2);
                    String name = param[0].trim().toLowerCase(Locale.ROOT);
                    if (name.equals("q")) {
                        try {
                            q = param.length < 2 ? 0 : Double.parseDouble(param[1].trim());
                        } catch (NumberFormatException e) {
                            q = 0;
                        }
                    } else if (name.equals("profile")) {
                        profiled = true;
                    }
                }
                int specificity = type.equals(mediaType) ? 2 : type.equals(family) ? 1 : type.equals("*/*") ? 0 : -1;
                if (specificity > best && !(unprofiled && profiled)) {
                    quality = q;
                    best = specificity;
                }
            }
            return quality;
        }

        /**
         * A linkset as application/linkset (RFC 9264 section 4.1): one link a line, in the Link
         * header field's syntax, each with its context as anchor and its relation as rel, and the
         * target attributes whose values are strings, or arrays of strings, as parameters.
         * Internationalised attributes (section 4.2.4.2), which the reference never writes, are
         * left out.
         */
        private static byte[] linksetText(JsonNode doc) {
            List<String> links = new ArrayList<>();
            for (JsonNode context : doc.path("linkset")) {
                String anchor = context.path("anchor").asText(null);
                context.properties().forEach(relation -> {
                    if (relation.getKey().equals("anchor")) {
                        return;
                    }
                    for (JsonNode target : relation.getValue()) {
                        StringBuilder link = new StringBuilder("<").append(target.path("href").asText()).append('>');
                        linkParameter(link, "rel", relation.getKey());
                        if (anchor != null) {
                            linkParameter(link, "anchor", anchor);
                        }
                        target.properties().forEach(attribute -> {
                            JsonNode value = attribute.getValue();
                            if (attribute.getKey().equals("href")) {
                                return;
                            }
                            if (value.isTextual()) {
                                linkParameter(link, attribute.getKey(), value.asText());
                            } else if (value.isArray()) {
                                value.forEach(v -> {
                                    if (v.isTextual()) {
                                        linkParameter(link, attribute.getKey(), v.asText());
                                    }
                                });
                            }
                        });
                        links.add(link.toString());
                    }
                });
            }
            return String.join(",\n", links).getBytes(StandardCharsets.UTF_8);
        }

        /** A link parameter with its value as a quoted string (RFC 9110 section 5.6.4). */
        private static void linkParameter(StringBuilder link, String name, String value) {
            link.append("; ").append(name).append("=\"")
                    .append(value.replace("\\", "\\\\").replace("\"", "\\\"")).append('"');
        }

        /**
         * The methods a resource supports, and for a data resource the patch format: "servers MUST
         * use standard HTTP headers to advertise their capabilities", and a client should not
         * assume PUT or a patch format it was not told of.
         */
        private void advertise(Response response, String path, Node node) {
            if (node.container) {
                response.getHeaders().put(HttpHeader.ALLOW,
                        path.equals(STORAGE_PATH) ? "GET, HEAD, POST" : "GET, HEAD, POST, DELETE");
            } else {
                response.getHeaders().put(HttpHeader.ALLOW, dataResourceMethods(node));
                if (isJson(node.contentType)) {
                    response.getHeaders().put("Accept-Patch", JSON_PATCH);
                }
            }
        }

        private String dataResourceMethods(Node node) {
            return "GET, HEAD, " + (puttable(node) ? "PUT, " : "") + (isJson(node.contentType) ? "PATCH, " : "") + "DELETE";
        }

        /** Whether PUT replaces this data resource: always, unless Traps#putOnlyForText excludes it. */
        private boolean puttable(Node node) {
            if (!traps.putOnlyForText()) {
                return true;
            }
            String type = node.contentType == null ? "" : node.contentType.toLowerCase(Locale.ROOT);
            return type.startsWith("text/") || type.contains("json") || type.contains("xml")
                    || type.contains("n-triples") || type.contains("n-quads") || type.contains("trig");
        }

        private static boolean hasPageParameter(Request request) {
            String query = request.getHttpURI().getQuery();
            if (query == null) {
                return false;
            }
            for (String param : query.split("&")) {
                if (param.startsWith("page=")) {
                    return true;
                }
            }
            return false;
        }

        /** The page a container read asks for: 1 without a page parameter, 0 for a malformed one. */
        private static int requestedPage(Request request) {
            String query = request.getHttpURI().getQuery();
            if (query == null) {
                return 1;
            }
            for (String param : query.split("&")) {
                if (param.startsWith("page=")) {
                    try {
                        return Integer.parseInt(param.substring("page=".length()));
                    } catch (NumberFormatException e) {
                        return 0;
                    }
                }
            }
            return 1;
        }

        /**
         * "rel=first ... MUST be present on paginated responses", next "MUST be omitted on the
         * last page", prev "MUST be omitted on the first page"; last is a MAY, given here.
         */
        private void addPageLinks(Request request, Response response, String path, int page, int pages) {
            response.getHeaders().add("Link", "<" + pageUri(request, path, 1) + ">; rel=\"first\"");
            if (page > 1 || broken(Defect.FIRST_PAGE_LINKS_BACK)) {
                response.getHeaders().add("Link", "<" + pageUri(request, path, Math.max(1, page - 1)) + ">; rel=\"prev\"");
            }
            if (page < pages || broken(Defect.LAST_PAGE_LINKS_ON)) {
                response.getHeaders().add("Link", "<" + pageUri(request, path, page + 1) + ">; rel=\"next\"");
            }
            response.getHeaders().add("Link", "<" + pageUri(request, path, pages) + ">; rel=\"last\"");
        }

        private String pageUri(Request request, String path, int page) {
            if (!traps.opaquePageUrls()) {
                return absolute(request, path) + "?page=" + page;
            }
            String token = pageTokens.computeIfAbsent(path + "#" + page, k -> {
                String t = UUID.randomUUID().toString();
                pageRefs.put(t, new PageRef(path, page));
                return t;
            });
            return absolute(request, PAGE_PREFIX + token);
        }

        /** True unless {@code since} is a date and {@code modified} is no later than it. */
        private static boolean isAfter(Instant modified, Instant since) {
            return since == null || modified.isAfter(since);
        }

        /** If-Modified-Since's date; one later than now is invalid and ignored (RFC 9110 13.1.3). */
        private static Instant modifiedSince(String value) {
            Instant since = httpDate(value);
            return since != null && since.isAfter(Instant.now()) ? null : since;
        }

        /** An HTTP-date, or {@code null} when absent or invalid (RFC 9110 13.1.3: then ignored). */
        private static Instant httpDate(String value) {
            if (value == null) {
                return null;
            }
            try {
                return ZonedDateTime.parse(value.trim(), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
            } catch (RuntimeException e) {
                return null;
            }
        }

        private static String httpDate(Instant instant) {
            return DateTimeFormatter.RFC_1123_DATE_TIME.format(instant.atZone(ZoneOffset.UTC));
        }

        private void send(Response response, Callback callback, byte[] body, boolean withBody) {
            if (withBody) {
                response.write(true, ByteBuffer.wrap(body), callback);
            } else {
                response.getHeaders().put(HttpHeader.CONTENT_LENGTH, body.length);
                callback.succeeded();
            }
        }

        /** One range of bytes: the first and the last, or the last so many. More digits than a long has are read as the largest. */
        private static final java.util.regex.Pattern BYTE_RANGE =
                java.util.regex.Pattern.compile("(?i)bytes=\\s*(\\d*)\\s*-\\s*(\\d*)\\s*");

        /**
         * One byte range against an entity of {@code length} bytes, as {@code first,last} inclusive;
         * empty when it cannot be satisfied, which is a 416; or null when the field is ignored and the
         * whole entity sent. That goes for a unit the server does not know, which it MUST ignore, for a
         * range that is not valid, and for more than one range, both of which it MAY (RFC 9110 section
         * 14.2): "minimally support" asks for single ranges.
         */
        private static long[] parseRange(String header, int length) {
            java.util.regex.Matcher range = BYTE_RANGE.matcher(header.trim());
            if (!range.matches() || range.group(1).isEmpty() && range.group(2).isEmpty()) {
                return null;
            }
            long last = range.group(2).isEmpty() ? Long.MAX_VALUE : position(range.group(2));
            if (range.group(1).isEmpty()) {
                // The last so many bytes. Of an empty entity they are all it has, which no Content-Range can say.
                return last == 0 ? new long[0] : length == 0 ? null : new long[] {Math.max(0, length - last), length - 1};
            }
            long first = position(range.group(1));
            return last < first ? null : first >= length ? new long[0] : new long[] {first, Math.min(last, length - 1)};
        }

        private static long position(String digits) {
            try {
                return Long.parseLong(digits);
            } catch (NumberFormatException e) {
                return Long.MAX_VALUE;
            }
        }

        /**
         * Whether a Range applies: with an If-Range, only if it names the representation there is, by its
         * entity tag, compared strongly, or by its exact Last-Modified date, which says so only when the
         * resource did not change twice in that second (RFC 9110 sections 13.1.5, 8.8.2.2).
         */
        private static boolean ifRangeHolds(Request request, Node node, String etag) {
            String validator = request.getHeaders().get("If-Range");
            if (validator == null) {
                return true;
            }
            Instant date = httpDate(validator);
            return date == null ? validator.trim().equals(etag)
                    : !node.changedTwice && date.equals(node.lastModified().truncatedTo(ChronoUnit.SECONDS));
        }

        // ---- linksets ----

        /** The path of the resource whose linkset {@code path} is, or null when it is not a linkset. */
        private String linksetSubject(String path) {
            if (traps.opaqueLinksetUrls()) {
                if (!path.startsWith(LINKSET_PREFIX)) {
                    return null;
                }
                // A token for a resource that is gone, or none at all, answers 404 as a linkset.
                String described = linksetRefs.get(path.substring(LINKSET_PREFIX.length()));
                return described != null ? described : path;
            }
            if (!path.endsWith(".meta")) {
                return null;
            }
            String stem = path.substring(0, path.length() - ".meta".length());
            if (store.containsKey(stem)) {
                return stem;
            }
            if (store.containsKey(stem + "/")) {
                return stem + "/";
            }
            // The resource is gone, and its linkset with it: the path answers 404 as a linkset.
            return stem.isEmpty() ? null : stem;
        }

        /**
         * A resource's linkset (RFC 9264): GET and HEAD, and PATCH with JSON Patch, which
         * the Allow and Accept-Patch headers advertise. PUT is not supported, so it is 405 with
         * the methods that are, unless {@link #linksetPutOnDataResources} lets a data resource's
         * linkset be replaced. A PATCH that changes the up link moves the resource (section 9.6).
         */
        private void linksetResource(Request request, Response response, Callback callback, String path, String method,
                                     String subject, String client) throws Exception {
            Node node = store.get(path);
            if (node == null) {
                ObjectNode ghost = ghostLinksets.get(linksetOf(path));
                if (ghost != null && (method.equals("GET") || method.equals("HEAD"))) {
                    response.setStatus(200);
                    response.getHeaders().put(HttpHeader.CONTENT_TYPE, LINKSET_JSON);
                    send(response, callback, mapper.writeValueAsBytes(ghost), method.equals("GET"));
                    return;
                }
                status(request, response, callback, chose(Choice.METADATA_OF_NOTHING_FORBIDDEN) ? 403 : 404);
                return;
            }
            if (!node.linksetReady) {
                status(request, response, callback, 404);
                return;
            }
            boolean puttable = linksetPut && !node.container;
            String allow = puttable ? "GET, HEAD, PUT, PATCH" : "GET, HEAD, PATCH";
            response.getHeaders().put(HttpHeader.ALLOW, allow);
            response.getHeaders().put("Accept-Patch", JSON_PATCH);
            boolean checkIfMatch = !broken(Defect.LINKSET_IGNORES_IF_MATCH);
            switch (method) {
                case "GET", "HEAD" -> {
                    JsonNode doc = node.rawLinkset != null ? node.rawLinkset : linksetDocument(request, path, node);
                    // The linkset is served also in RFC 9264's application/linkset where the request
                    // prefers it, a representation with an entity tag of its own; "when the selected
                    // representation depends on the request's Accept header, responses SHOULD
                    // include a Vary: Accept header", whichever is chosen.
                    boolean asText = prefersLinksetText(request.getHeaders().get("Accept"));
                    byte[] body = asText ? linksetText(doc) : mapper.writeValueAsBytes(doc);
                    response.setStatus(200);
                    if (!broken(Defect.LINKSET_WITHOUT_VARY)) {
                        response.getHeaders().put(HttpHeader.VARY, "Accept");
                    }
                    response.getHeaders().put(HttpHeader.CONTENT_TYPE, asText ? LINKSET_TEXT
                            : broken(Defect.LINKSET_SERVED_AS_JSON) ? "application/json" : LINKSET_JSON);
                    entityTag(response, tag(node.linksetEtag, asText ? "-text" : ""));
                    send(response, callback, body, method.equals("GET"));
                }
                case "PATCH" -> {
                    String contentType = request.getHeaders().get("Content-Type");
                    if (contentType == null || !contentType.toLowerCase(Locale.ROOT).startsWith(JSON_PATCH)) {
                        status(request, response, callback, 415);
                        return;
                    }
                    boolean conditional = request.getHeaders().contains("If-Match");
                    if (conditional ? checkIfMatch && !lists(request, "If-Match", t -> isCurrent(t, node.linksetEtag))
                            : broken(Defect.UNCONDITIONAL_LINKSET_PATCH_412)) {
                        status(request, response, callback, 412);
                        return;
                    }
                    ObjectNode rendered = linksetDocument(request, path, node);
                    JsonNode patched;
                    long room = room(node.linksetSize);
                    try (InputStream in = Content.Source.asInputStream(request)) {
                        patched = JsonPatch.apply(rendered, mapper.readTree(in.readAllBytes()), room);
                    } catch (JsonPatch.Failure e) {
                        patchFailed(request, response, callback, e);
                        return;
                    } catch (Exception e) {
                        status(request, response, callback, 400);
                        return;
                    }
                    if (broken(Defect.LINKSET_PATCH_DISCARDED)) {
                        status(request, response, callback, 204);
                        return;
                    }
                    if (!patched.isObject() || !patched.path("linkset").isArray()) {
                        if (broken(Defect.LINKSET_PATCH_UNCHECKED)) {
                            node.rawLinkset = patched;
                            node.linksetEtag = newEtag();
                            status(request, response, callback, 204);
                            return;
                        }
                        status(request, response, callback, 422);
                        return;
                    }
                    // The type link is the server's: "Servers MUST preserve the links a client is
                    // not permitted to modify when applying a patch" (section 9.1.1).
                    String uri = absolute(request, path);
                    ObjectNode own = ownContext(patched, uri);
                    if (broken(Defect.SERVER_LINKS_DROPPED_BY_PATCH) && (own == null || !own.has("type") || !own.has("up"))) {
                        node.linkset((ObjectNode) patched);
                        node.serverLinksDropped = true;
                        node.linksetEtag = newEtag();
                        status(request, response, callback, 204);
                        return;
                    }
                    if (own == null) {
                        status(request, response, callback, 409);
                        return;
                    }
                    // "Links described in this section can not be modified by clients. Any attempt by
                    // a client to modify them is an error and MUST be rejected as such by the server"
                    // (section 8.1.1): linkset, describedby and the storage link.
                    if (!readOnlyLinksKept(own, ownContext(rendered, uri)) && !broken(Defect.READ_ONLY_LINKS_WRITABLE)) {
                        status(request, response, callback, 409);
                        return;
                    }
                    if (!java.util.Objects.equals(own.get("type"), ownContext(rendered, uri).get("type"))) {
                        if (!broken(Defect.TYPE_LINK_WRITABLE)) {
                            status(request, response, callback, 409);
                            return;
                        }
                        List<String> types = new ArrayList<>();
                        own.path("type").forEach(t -> types.add(t.path("href").asText()));
                        node.typeOverride = List.copyOf(types);
                    }
                    String destination = null;
                    boolean upChanged = !java.util.Objects.equals(own.get("up"), ownContext(rendered, uri).get("up"));
                    if (upChanged) {
                        destination = moveDestination(request, path, own.get("up"));
                        if (destination == null && broken(Defect.UP_LINK_FORGEABLE)) {
                            List<String> forged = new ArrayList<>();
                            own.path("up").forEach(t -> forged.add(t.path("href").asText()));
                            node.forgedUp = List.copyOf(forged);
                        } else if (destination == null && broken(Defect.MOVE_ACCEPTS_ANY_DESTINATION)) {
                            status(request, response, callback, 204);
                            return;
                        } else if (destination == null) {
                            status(request, response, callback, 409);
                            return;
                        }
                        if (destination != null && destination.equals(parentOf(path))) {
                            destination = null;
                        }
                    }
                    if (destination != null) {
                        int refused = refuseMove(request, path, node, destination, subject, client);
                        if (refused != 0) {
                            status(request, response, callback, refused);
                            return;
                        }
                    }
                    own.remove("up");
                    own.remove("type");
                    if (!broken(Defect.READ_ONLY_LINKS_WRITABLE)) {
                        READ_ONLY_RELATIONS.forEach(own::remove);
                    }
                    if (tooManyLinks(request, response, callback, uri, node.linkTypes, (ObjectNode) patched)) {
                        return;
                    }
                    if (destination != null && broken(Defect.MOVE_IGNORED)) {
                        destination = null;
                    }
                    String moved = path;
                    if (destination != null) {
                        moved = move(request, path, node, destination);
                    }
                    node.linkset((ObjectNode) patched);
                    if (!moved.equals(path)) {
                        // A new identifier: the link context is anchored at it (section 8.6).
                        own.put("anchor", absolute(request, moved));
                    }
                    if (destination != null && broken(Defect.MOVE_DROPS_LINKS)) {
                        node.linkset(null);
                        node.declaredLinks = Map.of();
                    }
                    onlyTheLinksetSays(node);
                    node.linksetEtag = newEtag();
                    node.indexed = Instant.now();
                    entityTag(response, node.linksetEtag);
                    if (destination != null) {
                        response.getHeaders().add("Link", "<" + absolute(request, destination) + ">; rel=\"up\"");
                    }
                    if (!moved.equals(path) && !broken(Defect.RENAMING_MOVE_ANSWERS_204)) {
                        // "A server that does not preserve the identifier of a moved resource MUST
                        // respond with 200 OK and a representation of the updated linkset resource
                        // whose anchor is the new identifier of the resource, and MUST include a
                        // Content-Location header field carrying the new identifier of the linkset
                        // resource itself."
                        response.setStatus(200);
                        response.getHeaders().put(HttpHeader.CONTENT_TYPE, LINKSET_JSON);
                        boolean relative = chose(Choice.MOVE_ANSWERED_WITH_RELATIVE_REFERENCES);
                        String origin = absolute(request, "/").replaceAll("/$", "");
                        String linkset = absolute(request, linksetOf(moved));
                        String document = mapper.writeValueAsString(linksetDocument(request, moved, node));
                        response.getHeaders().put(HttpHeader.CONTENT_LOCATION,
                                relative ? linkset.substring(origin.length()) : linkset);
                        response.write(true, ByteBuffer.wrap((relative ? document.replace('"' + origin + "/", "\"/")
                                : document).getBytes(StandardCharsets.UTF_8)), callback);
                        return;
                    }
                    status(request, response, callback, 204);
                }
                case "PUT" -> {
                    if (!puttable) {
                        methodNotAllowed(request, response, callback, allow);
                        return;
                    }
                    if (fire(request, Fault.METHOD_NOT_ALLOWED)) {
                        methodNotAllowed(request, response, callback, "GET, HEAD, PATCH");
                        return;
                    }
                    String contentType = request.getHeaders().get("Content-Type");
                    if (contentType == null || !contentType.toLowerCase(Locale.ROOT).startsWith(LINKSET_JSON)) {
                        status(request, response, callback, 415);
                        return;
                    }
                    if (checkIfMatch && request.getHeaders().contains("If-Match")
                            && !lists(request, "If-Match", t -> isCurrent(t, node.linksetEtag))) {
                        status(request, response, callback, 412);
                        return;
                    }
                    JsonNode replacement;
                    try (InputStream in = Content.Source.asInputStream(request)) {
                        replacement = mapper.readTree(in.readAllBytes());
                    } catch (Exception e) {
                        status(request, response, callback, 400);
                        return;
                    }
                    if (replacement == null || !replacement.isObject() || !replacement.path("linkset").isArray()) {
                        status(request, response, callback, 422);
                        return;
                    }
                    // The read-only links must be in the replacement as they are (section 8.1.1); the up
                    // and type links are kept as they are, whatever the replacement says of them.
                    ObjectNode own = ownContext(replacement, absolute(request, path));
                    if ((own == null || !readOnlyLinksKept(own, ownContext(linksetDocument(request, path, node),
                            absolute(request, path)))) && !broken(Defect.READ_ONLY_LINKS_WRITABLE)) {
                        status(request, response, callback, 409);
                        return;
                    }
                    if (own != null) {
                        own.remove("up");
                        own.remove("type");
                        READ_ONLY_RELATIONS.forEach(own::remove);
                    }
                    if (tooManyLinks(request, response, callback, absolute(request, path), node.linkTypes, (ObjectNode) replacement)) {
                        return;
                    }
                    node.linkset((ObjectNode) replacement);
                    onlyTheLinksetSays(node);
                    node.linksetEtag = newEtag();
                    node.indexed = Instant.now();
                    entityTag(response, node.linksetEtag);
                    status(request, response, callback, 204);
                }
                default -> methodNotAllowed(request, response, callback, allow);
            }
        }

        /**
         * The linkset as served: the links the client stored, with the server's own added to the
         * resource's link context, the first: its up link, which is how a client moves it
         * (section 9.6), and its types, LWS's own first and then those the client's Link headers
         * gave it. Neither is stored, so both always say what is so.
         */
        private ObjectNode linksetDocument(Request request, String path, Node node) {
            ObjectNode doc;
            String uri = absolute(request, path);
            if (node.linkset != null) {
                doc = node.linkset.deepCopy();
            } else {
                doc = mapper.createObjectNode();
                doc.putArray("linkset").addObject().put("anchor", uri);
            }
            ObjectNode own = ownContext(doc, uri);
            if (own == null) {
                ArrayNode contexts = (ArrayNode) doc.get("linkset");
                own = contexts.insertObject(chose(Choice.ANOTHER_CONTEXT_FIRST) ? contexts.size() : 0);
                own.put("anchor", uri);
            }
            // The read-only links, exactly one of each, anchored at the resource (section 8.1.1).
            if (!broken(Defect.READ_ONLY_LINKS_MISSING)) {
                ObjectNode self = own.putArray("linkset").addObject();
                self.put("href", absolute(request, linksetOf(path)));
                self.put("type", LINKSET_JSON);
                ObjectNode describedBy = own.putArray("describedby").addObject();
                describedBy.put("href", absolute(request, descriptionOf(path)));
                describedBy.put("type", TURTLE);
                own.putArray(LWS_NS + "storage").addObject().put("href", absolute(request, STORAGE_PATH));
            }
            if (!path.equals(STORAGE_PATH) || broken(Defect.ROOT_LINKSET_HAS_UP)) {
                own.putArray("up").addObject().put("href", absolute(request, path.equals(STORAGE_PATH)
                        ? STORAGE_PATH : parentOf(path)));
            }
            ArrayNode type = own.putArray("type");
            if (node.typeOverride != null) {
                node.typeOverride.forEach(t -> type.addObject().put("href", t));
            } else {
                // "type ... MAY have additional targets, managed by clients" (section 8.1.2).
                type.addObject().put("href", LWS_NS + (node.container ? "Container" : "DataResource"));
                new java.util.TreeSet<>(node.linkTypes).forEach(t -> type.addObject().put("href", t));
            }
            if (broken(Defect.LINKSET_CONTEXT_WITHOUT_ANCHOR)) {
                own.remove("anchor");
            }
            return doc;
        }

        /** The relations of the read-only server-managed links of a linkset (section 8.1.1). */
        private static final List<String> READ_ONLY_RELATIONS = List.of("linkset", "describedby", LWS_NS + "storage");

        /**
         * What a linkset written itself does to the links that Link headers gave its resource: they were
         * in it, so what it says now is all there is of them, but for a relation it never held.
         */
        private void onlyTheLinksetSays(Node node) {
            Map<String, Set<String>> kept = new java.util.HashMap<>(node.declaredLinks);
            kept.keySet().retainAll(READ_ONLY_RELATIONS);
            node.declaredLinks = Map.copyOf(kept);
        }

        /** Whether a patched link context keeps the read-only links of the one served, all of them as they were. */
        private static boolean readOnlyLinksKept(JsonNode patched, JsonNode served) {
            for (String rel : READ_ONLY_RELATIONS) {
                if (!java.util.Objects.equals(patched.get(rel), served == null ? null : served.get(rel))) {
                    return false;
                }
            }
            return true;
        }

        // ---- auxiliary description resources ----

        /** A resource's auxiliary description resource lives beside it; the suffix is this fixture's convention. */
        private String descriptionOf(String path) {
            if (path.equals(STORAGE_PATH)) {
                return "/.desc";
            }
            return path.endsWith("/") ? path.substring(0, path.length() - 1) + ".desc" : path + ".desc";
        }

        /**
         * The path of the resource whose description {@code path} is, or null when it is not one.
         * A resource of the storage's own whose name ends .desc is itself.
         */
        private String descriptionSubject(String path) {
            if (!path.endsWith(".desc") || store.containsKey(path)) {
                return null;
            }
            String stem = path.substring(0, path.length() - ".desc".length());
            if (stem.isEmpty() || stem.equals("/")) {
                return STORAGE_PATH;
            }
            if (store.containsKey(stem)) {
                return stem;
            }
            if (store.containsKey(stem + "/")) {
                return stem + "/";
            }
            // The resource is gone, and its description with it: the path answers 404.
            return stem;
        }

        /**
         * A resource's auxiliary description resource (section 8.2): created with it, deleted with
         * it, served as text/turtle, and replaced by a PUT of Turtle. The fixture does not read the
         * Turtle, and exposes none of it in container listings, so it describes no ExposedMetadata
         * capability.
         */
        private void descriptionResource(Request request, Response response, Callback callback, String path,
                                         String method) throws Exception {
            Node node = store.get(path);
            if (node == null || broken(Defect.DESCRIPTION_RESOURCE_UNSERVED)) {
                if (node == null && broken(Defect.DESCRIPTION_OUTLIVES_RESOURCE)) {
                    response.setStatus(200);
                    response.getHeaders().put(HttpHeader.CONTENT_TYPE, TURTLE);
                    send(response, callback, new byte[0], method.equals("GET"));
                    return;
                }
                status(request, response, callback, node == null && chose(Choice.METADATA_OF_NOTHING_FORBIDDEN) ? 403 : 404);
                return;
            }
            response.getHeaders().put(HttpHeader.ALLOW, "GET, HEAD, PUT");
            switch (method) {
                case "GET", "HEAD" -> {
                    response.setStatus(200);
                    response.getHeaders().put(HttpHeader.CONTENT_TYPE, TURTLE);
                    entityTag(response, node.descriptionEtag);
                    send(response, callback, node.description, method.equals("GET"));
                }
                case "PUT" -> {
                    String contentType = request.getHeaders().get("Content-Type");
                    if (contentType == null || !contentType.toLowerCase(Locale.ROOT).startsWith(TURTLE)) {
                        status(request, response, callback, 415);
                        return;
                    }
                    if (request.getHeaders().contains("If-Match") && !lists(request, "If-Match", node.descriptionEtag::equals)) {
                        status(request, response, callback, 412);
                        return;
                    }
                    try (InputStream in = Content.Source.asInputStream(request)) {
                        node.description = in.readAllBytes();
                    }
                    node.descriptionEtag = newEtag();
                    entityTag(response, node.descriptionEtag);
                    status(request, response, callback, 204);
                }
                default -> methodNotAllowed(request, response, callback, "GET, HEAD, PUT");
            }
        }

        /** The link context object of a linkset document whose anchor is {@code uri}, or null. */
        private static ObjectNode ownContext(JsonNode doc, String uri) {
            for (JsonNode context : doc.path("linkset")) {
                if (context.isObject() && uri.equals(context.path("anchor").asText(null))) {
                    return (ObjectNode) context;
                }
            }
            return null;
        }

        // ---- moves ----

        /**
         * Where a patched up link points, as a path of this storage: exactly one target, a URI of
         * a container here. Null for anything else, which is refused with 409: no up link, more
         * than one, or one to a container that does not exist, to a data resource, or to another
         * storage, which "servers are not required to support" (section 9.6).
         */
        private String moveDestination(Request request, String path, JsonNode up) {
            if (path.equals(STORAGE_PATH) || up == null || !up.isArray() || up.size() != 1
                    || !up.get(0).path("href").isTextual()) {
                return null;
            }
            String target;
            try {
                target = URI.create(absolute(request, linksetOf(path))).resolve(up.get(0).get("href").asText()).toString();
            } catch (IllegalArgumentException e) {
                return null;
            }
            String destination = pathOf(request, target);
            Node node = destination == null ? null : store.get(destination);
            return node != null && node.container ? destination : null;
        }

        /**
         * Why a move of {@code path} into {@code destination} is refused, as a status, or 0 when it
         * is not: 409 when the storage does not move such resources or the move would put a
         * container inside itself, 403 when the agent may not both delete the resource, with all
         * it holds, and create in the destination (section 9.6, "Authorization").
         */
        private int refuseMove(Request request, String path, Node node, String destination, String subject,
                               String client) {
            if (!moves && !broken(Defect.MOVES_WITHOUT_CAPABILITY)) {
                return 409;
            }
            if (node.container && !containerMoves && !broken(Defect.CONTAINER_MOVES_WITHOUT_CAPABILITY)) {
                return 409;
            }
            if (!node.container && chose(Choice.ONLY_CONTAINERS_MOVE)) {
                return 409;
            }
            if (node.container && !broken(Defect.MOVE_ALLOWS_CYCLES)
                    && (destination.equals(path) || inside(destination, path))) {
                return 409;
            }
            if (authMode != AuthMode.SECURED) {
                return 0;
            }
            Node target = store.get(destination);
            if (!allowed("create", target, absolute(request, destination), subject, client)) {
                return 403;
            }
            // "the authorization required to move a container is the authorization required to
            // delete it recursively ... A server MUST evaluate that authorization for the whole
            // subtree before applying the change, and MUST NOT apply the change partially."
            List<String> subtree = new ArrayList<>();
            if (broken(Defect.MOVE_CHECKS_ONLY_THE_CONTAINER)) {
                subtree.add(path);
            } else {
                subtree(path, subtree);
            }
            List<String> refused = new ArrayList<>();
            for (String member : subtree) {
                Node m = store.get(member);
                if (m != null && !allowed("delete", m, absolute(request, member), subject, client)) {
                    refused.add(member);
                }
            }
            if (refused.isEmpty()) {
                return 0;
            }
            if (broken(Defect.MOVE_APPLIED_PARTIALLY) && !refused.contains(path)) {
                // Moves the container, and leaves what the agent may not delete where it was.
                String origin = parentOf(path);
                synchronized (store) {
                    for (String member : refused) {
                        Node m = store.get(member);
                        Node holder = store.get(parentOf(member));
                        if (holder != null) {
                            holder.children.remove(member);
                        }
                        store.get(origin).children.add(member);
                        m.parent = origin;
                    }
                }
                move(request, path, node, destination);
            }
            return 403;
        }

        /** {@code path} and everything inside it, each once. */
        private void subtree(String path, List<String> out) {
            if (out.contains(path)) {
                return;
            }
            out.add(path);
            Node node = store.get(path);
            if (node != null && node.container) {
                for (String child : node.children) {
                    subtree(child, out);
                }
            }
        }

        /**
         * Moves {@code path} into {@code destination}, atomically: it leaves its parent's items and
         * joins the destination's, and both containers get a new ETag. It keeps its identifier,
         * unless the storage says it does not keep them: then it and everything inside it get new
         * ones under the destination, and the old ones redirect. Subscribers whose topic covered it
         * before or covers it now hear one Move activity.
         *
         * @return the moved resource's path now
         */
        private String move(Request request, String path, Node node, String destination) {
            String origin = parentOf(path);
            Set<String> before = covering(request, path);
            String now = path;
            synchronized (store) {
                Node from = store.get(origin);
                Node to = store.get(destination);
                if (Boolean.FALSE.equals(preservesIdentifier)) {
                    now = rename(request, path, destination);
                }
                if (from != null) {
                    from.children.remove(path);
                    if (!broken(Defect.MOVE_KEEPS_CONTAINER_ETAGS)) {
                        from.etag = newEtag();
                    }
                    from.modified = now();
                }
                to.children.add(now);
                if (!broken(Defect.MOVE_KEEPS_CONTAINER_ETAGS)) {
                    to.etag = newEtag();
                }
                if (broken(Defect.MOVE_LEAVES_TOTALS)) {
                    if (from != null) {
                        from.movedMembers.incrementAndGet();
                    }
                    to.movedMembers.decrementAndGet();
                }
                to.modified = now();
                node.parent = destination;
                if (!broken(Defect.MOVE_KEEPS_CONTAINER_ETAGS)) {
                    // The listings the two are in give the times they were modified.
                    relist(origin);
                    relist(destination);
                }
                if (node.container && broken(Defect.MOVE_CONTAINER_LOSES_MEMBERS)) {
                    for (String child : List.copyOf(node.children)) {
                        removeRecursively(request, child);
                    }
                    node.children.clear();
                }
            }
            if (!broken(Defect.MOVE_NOT_ANNOUNCED)) {
                announceMove(request, path, now, node, origin, destination, before);
            }
            return now;
        }

        /**
         * Gives the resource at {@code path}, and everything inside it, new identifiers under
         * {@code destination}, its name kept where it is free; the old identifiers of each, and of
         * each linkset, redirect to the new. The links stored with them are anchored at the new,
         * and grants and subscriptions that name the old name the new. Called holding the store.
         *
         * @return the resource's new path
         */
        private String rename(Request request, String path, String destination) {
            boolean container = path.endsWith("/");
            String trimmed = container ? path.substring(0, path.length() - 1) : path;
            String name = trimmed.substring(trimmed.lastIndexOf('/') + 1);
            String renamed = destination + unique(destination, name, container) + (container ? "/" : "");
            List<String> subtree = new ArrayList<>();
            subtree(path, subtree);
            Map<String, String> paths = new LinkedHashMap<>();
            for (String old : subtree) {
                paths.put(old, renamed + old.substring(path.length()));
            }
            Map<String, String> uris = new java.util.HashMap<>();
            paths.forEach((old, now) -> uris.put(absolute(request, old), absolute(request, now)));
            Map<String, String> renames = new java.util.HashMap<>(paths);
            paths.forEach((old, now) -> {
                String oldLinkset = linksetOf(old);
                Node n = store.remove(old);
                store.put(now, n);
                renames.put(oldLinkset, linksetOf(now));
                if (n.parent != null && paths.containsKey(n.parent)) {
                    n.parent = paths.get(n.parent);
                }
                Set<String> children = new LinkedHashSet<>(n.children);
                n.children.clear();
                children.forEach(c -> n.children.add(paths.getOrDefault(c, c)));
                if (n.linkset != null) {
                    for (JsonNode context : n.linkset.path("linkset")) {
                        String anchor = context.path("anchor").asText(null);
                        if (anchor != null && uris.containsKey(anchor)) {
                            ((ObjectNode) context).put("anchor", uris.get(anchor));
                        }
                    }
                }
                if (n.linksetToken != null) {
                    linksetRefs.put(n.linksetToken, now);
                }
            });
            // An identifier it had before this one leads to the new one too, and one it has again leads nowhere.
            redirects.replaceAll((from, to) -> renames.getOrDefault(to, to));
            redirects.putAll(renames);
            redirects.keySet().removeAll(List.copyOf(renames.values()));
            grants.replaceAll((id, grant) -> new Record(grant.id(), grant.document(), grant.policies().stream()
                    .map(p -> new Policy(p.actions(), p.assignee(),
                            Set.copyOf(p.targets().stream().map(t -> uris.getOrDefault(t, t)).toList()),
                            p.collections().stream().map(c -> new AssetCollection(paths.getOrDefault(c.sourcePath(),
                                    c.sourcePath()), uris.getOrDefault(c.sourceUri(), c.sourceUri()), c.refinements())).toList(),
                            p.constraints()))
                    .toList(), grant.author(), grant.etag(), grant.from()));
            subscriptions.replaceAll((id, s) -> new Subscription(s.id(), s.subscriber(), s.client(),
                    s.topics().stream().map(t -> uris.getOrDefault(t, t)).toList(), s.inbox(), s.expires()));
            return renamed;
        }

        /**
         * The answer at an identifier a resource or linkset had before it was moved and given a new
         * one: 301 to it, for whoever may read the resource there, as for the resource itself; 404 to
         * anyone else, so the redirect discloses nothing (lws10-core section 15.3).
         */
        private void redirect(Request request, Response response, Callback callback, String now, String subject,
                              String client) {
            String resource = linksetSubject(now);
            Node node = store.get(resource != null ? resource : now);
            if (node == null || broken(Defect.OLD_IDENTIFIERS_FORGOTTEN)
                    || resource != null && broken(Defect.OLD_LINKSETS_FORGOTTEN)) {
                status(request, response, callback, 404);
                return;
            }
            boolean readable = authMode != AuthMode.SECURED || broken(Defect.REDIRECTS_DISCLOSED)
                    || allowed("read", node, absolute(request, resource != null ? resource : now), subject, client);
            if (!readable) {
                status(request, response, callback, 404);
                return;
            }
            response.getHeaders().put(HttpHeader.LOCATION, absolute(request, now));
            status(request, response, callback, 301);
        }

        // ---- create ----

        private void create(Request request, Response response, Callback callback, String path, String subject)
                throws Exception {
            Node parent = store.get(path);
            if (parent == null) {
                status(request, response, callback, 404);
                return;
            }
            if (!parent.container) {
                methodNotAllowed(request, response, callback, dataResourceMethods(parent));
                return;
            }
            // "Any attempt by a client to modify them is an error and MUST be rejected as such by the
            // server" (section 8.1.1). The reference creates the resource without the link, which the
            // client learns from the linkset link it is answered; this storage says so with a 409.
            String forged = sentLinksetLink(request);
            if (forged != null && chose(Choice.FORGED_LINKSET_LINK_REFUSED)) {
                status(request, response, callback, 409);
                return;
            }
            if (chose(Choice.DESCRIBEDBY_LINK_REFUSED) && !declaredLinks(request, absolute(request, path))
                    .getOrDefault("describedby", Set.of()).isEmpty()) {
                status(request, response, callback, 409);
                return;
            }
            if (chose(Choice.OTHER_TYPES_REFUSED) && !typesOfItsOwn(request).isEmpty()) {
                status(request, response, callback, 409);
                return;
            }
            boolean isContainer = typeLinks(request).contains(LWS_NS + "Container");
            String slug = sanitize(request.getHeaders().get("Slug"));
            String childPath;
            Node child = new Node(isContainer);
            child.owner = subject;
            if (!isContainer) {
                try (InputStream in = Content.Source.asInputStream(request)) {
                    child.bytes = in.readAllBytes();
                }
                String contentType = request.getHeaders().get("Content-Type");
                child.contentType = contentType != null ? contentType : "application/octet-stream";
                child.firstContentType = child.contentType;
                if (broken(Defect.SAME_BODY_SAME_RESOURCE)) {
                    for (String sibling : parent.children) {
                        Node existing = store.get(sibling);
                        if (existing != null && !existing.container && java.util.Arrays.equals(existing.bytes, child.bytes)) {
                            response.setStatus(201);
                            response.getHeaders().put(HttpHeader.LOCATION, absolute(request, sibling));
                            callback.succeeded();
                            return;
                        }
                    }
                }
            }
            child.parent = path;
            child.linksetReady = !broken(Defect.LINKSET_CREATED_LAZILY);
            if (broken(Defect.CLIENT_LINKSET_LINK_HONOURED)) {
                child.clientLinkset = forged;
            }
            childPath = traps.flatResourceUris()
                    ? FLAT_PREFIX + UUID.randomUUID() + (isContainer ? "/" : "")
                    : path + unique(path, slug, isContainer) + (isContainer ? "/" : "");
            // "Clients MAY provide initial user-managed metadata for the new resource by including one
            // or more Link headers in the POST request" (section 9.1). It is read before the resource
            // is stored, so that a request that fails here has made nothing.
            String uri = absolute(request, childPath);
            if (!isContainer) {
                child.linkTypes = linkTypes(request);
                child.declaredTypes = declaredTypes(uri, child.linkTypes, child.contentType, child.bytes);
            }
            child.declaredLinks = declaredLinks(request, uri);
            ObjectNode sent = broken(Defect.CREATE_LINKS_NOT_KEPT) ? null : sentLinkset(request, uri, isContainer);
            if (chose(Choice.ANOTHER_CONTEXT_FIRST)) {
                ObjectNode links = sent == null ? mapper.createObjectNode() : sent;
                links.withArray("linkset").insertObject(0).put("anchor", absolute(request, descriptionOf(childPath)))
                        .putArray("describes").addObject().put("href", uri);
                sent = links;
            }
            child.linkset(sent);
            if (tooManyLinks(request, response, callback, uri, child.linkTypes, child.linkset)) {
                return;
            }
            store.put(childPath, child);
            // A name a moved resource left behind is a new resource's now, and so is its linkset's.
            redirects.remove(childPath);
            redirects.remove(linksetOf(childPath));
            if (!broken(Defect.CREATED_NOT_LISTED)) {
                parent.children.add(childPath);
            }
            parent.etag = newEtag();
            parent.modified = now();
            relist(path);
            if (!broken(Defect.CREATES_NOT_ANNOUNCED)) {
                announce(request, "Create", childPath, child, "target", path);
            }
            if (fire(request, Fault.LOST_CREATE_RESPONSE)) {
                // Created, but the client never learns it: no Location, a server error.
                response.getHeaders().put(HttpHeader.RETRY_AFTER, "1");
                status(request, response, callback, 503);
                return;
            }

            response.setStatus(201);
            response.getHeaders().put(HttpHeader.LOCATION, absolute(request, childPath));
            entityTag(response, child.etag);
            String of = "";
            if (chose(Choice.LINKS_OF_A_CREATE_ANCHORED)) {
                // The container's own linkset first, each link saying whose it is.
                response.getHeaders().add("Link", "<" + absolute(request, linksetOf(path)) + ">; rel=\"linkset\"; type=\""
                        + LINKSET_JSON + "\"; anchor=\"" + absolute(request, path) + '"');
                of = "; anchor=\"" + absolute(request, childPath) + '"';
            }
            if (!broken(Defect.CREATE_WITHOUT_SERVER_LINKS)) {
                response.getHeaders().add("Link", "<" + absolute(request, path) + ">; rel=\"up\"" + of);
            }
            if (!broken(Defect.CREATE_WITHOUT_TYPE_LINK)) {
                response.getHeaders().add("Link", "<" + LWS_NS + (isContainer ? "Container" : "DataResource")
                        + ">; rel=\"type\"" + of);
            }
            if (child.clientLinkset != null) {
                response.getHeaders().add("Link", "<" + child.clientLinkset + ">; rel=\"linkset\"" + of);
            } else if (!broken(Defect.CREATE_WITHOUT_SERVER_LINKS)) {
                response.getHeaders().add("Link", "<" + absolute(request, linksetOf(childPath))
                        + ">; rel=\"linkset\"; type=\"" + LINKSET_JSON + "\"" + of);
            }
            callback.succeeded();
        }

        /** The target of the linkset link the request's Link headers name, or null. */
        private String sentLinksetLink(Request request) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("<([^>]*)>\\s*;[^,<]*\\brel=\"?linkset\"?")
                    .matcher(String.join(", ", request.getHeaders().getValuesList("Link")));
            return m.find() ? m.group(1) : null;
        }

        // ---- update ----

        /**
         * A conditional PUT is honoured; an unconditional one is accepted, because the 21
         * September 2026 draft dropped the MUST that answered it with 428 ("Clients SHOULD use
         * conditional requests").
         */
        private void update(Request request, Response response, Callback callback, String path) throws Exception {
            Node node = store.get(path);
            if (node == null) {
                status(request, response, callback, 404);
                return;
            }
            if (node.container) {
                methodNotAllowed(request, response, callback, "GET, HEAD, POST, DELETE");
                return;
            }
            if (!puttable(node)) {
                methodNotAllowed(request, response, callback, dataResourceMethods(node));
                return;
            }
            if (stale(request, node) || otherPreconditionFails(request, node)) {
                status(request, response, callback, preconditionFailed(request, node));
                return;
            }
            if (broken(Defect.PUT_IGNORED)) {
                response.setStatus(204);
                entityTag(response, node.etag);
                callback.succeeded();
                return;
            }
            byte[] content;
            try (InputStream in = Content.Source.asInputStream(request)) {
                content = in.readAllBytes();
            }
            String sentType = request.getHeaders().get("Content-Type");
            String contentType = sentType != null ? sentType : node.contentType;
            if (chose(Choice.PUT_IN_ANOTHER_TYPE_REFUSED) && !contentType.split(";", 2)[0].trim()
                    .equalsIgnoreCase(node.contentType.split(";", 2)[0].trim())) {
                status(request, response, callback, 415);
                return;
            }
            // A PUT changes the content only, "with no default impact on the associated linkset";
            // its Link headers replace the client's links only in a combined update, which the
            // client asks for with Prefer: set-linkset (lws10-core section 9.3). The reference
            // supports combined updates on PUT, and says so with Preference-Applied (RFC 7240),
            // unless Traps#noCombinedUpdates has it ignore the preference, as the draft allows. "In this
            // case, the server MUST interpret the provided Link headers as a replacement (for PUT)
            // ... to the linkset, in addition to applying the content changes."
            boolean combined = !traps.noCombinedUpdates() && prefersSetLinkset(request);
            boolean reindexed = !broken(Defect.INDEX_STALE_AFTER_UPDATE);
            // All of it is read before any of it is stored: the two change together, or not at all.
            String uri = absolute(request, path);
            if (combined && chose(Choice.OTHER_TYPES_REFUSED) && !typesOfItsOwn(request).isEmpty()) {
                status(request, response, callback, 409);
                return;
            }
            Set<String> linkTypes = combined && reindexed ? linkTypes(request) : node.linkTypes;
            Map<String, Set<String>> links = combined ? declaredLinks(request, uri) : null;
            ObjectNode linkset = combined ? sentLinkset(request, uri, false) : null;
            if (combined && broken(Defect.COMBINED_UPDATE_CONTENT_ONLY)) {
                linkset = node.linkset;
            } else if (combined && broken(Defect.COMBINED_UPDATE_ADDS_LINKS) && node.linkset != null && linkset != null) {
                ArrayNode sent = (ArrayNode) linkset.get("linkset");
                node.linkset.path("linkset").forEach(context -> sent.add(context.deepCopy()));
            }
            Set<String> types = declaredTypes(uri, linkTypes, contentType, content);
            if (combined && tooManyLinks(request, response, callback, uri, linkTypes, linkset)) {
                return;
            }
            node.bytes = content;
            node.contentType = contentType;
            if (combined && reindexed) {
                node.linkTypes = linkTypes;
                node.declaredLinks = links;
                node.linkset(linkset);
                node.linksetEtag = newEtag();
            } else if (!combined) {
                touchLinks(request, uri, node, Defect.CONTENT_UPDATE_ADDS_LINKS, Defect.CONTENT_UPDATE_CLEARS_LINKS);
            }
            if (reindexed) {
                node.declaredTypes = types;
            }
            node.indexed = Instant.now();
            touch(path, node);
            if (!broken(Defect.UPDATES_NOT_ANNOUNCED)) {
                announce(request, "Update", path, node, null, null);
            }
            response.setStatus(204);
            entityTag(response, node.etag);
            if (combined) {
                response.getHeaders().put("Preference-Applied", SET_LINKSET);
            }
            callback.succeeded();
        }

        /** What a content update must not do to the linkset: with {@code adds} it gains the request's links, with {@code clears} it loses the client's. */
        private void touchLinks(Request request, String uri, Node node, Defect adds, Defect clears) {
            if (broken(adds)) {
                ObjectNode sent = sentLinkset(request, uri, false);
                if (sent != null && node.linkset != null) {
                    ArrayNode all = (ArrayNode) sent.get("linkset");
                    node.linkset.path("linkset").forEach(context -> all.add(context.deepCopy()));
                }
                if (sent != null) {
                    node.linkset(sent);
                    node.linksetEtag = newEtag();
                }
            } else if (broken(clears)) {
                node.linkset(null);
                node.linksetEtag = newEtag();
            }
        }

        /** Whether a request's {@code If-Match} names only entity tags no representation of the resource has any longer. */
        private boolean stale(Request request, Node node) {
            return !broken(Defect.IGNORES_IF_MATCH) && request.getHeaders().contains("If-Match")
                    && !lists(request, "If-Match", t -> isCurrent(t, node.etag));
        }

        /** The status of a write whose preconditions fail. */
        private int preconditionFailed(Request request, Node node) {
            return stale(request, node) && chose(Choice.STALE_WRITES_ANSWERED_409) ? 409 : 412;
        }

        /**
         * Whether a write's other preconditions fail, in RFC 9110 section 13.2.2's order after
         * If-Match: without one, an {@code If-Unmodified-Since} earlier than the resource's last
         * modification; and an {@code If-None-Match} of {@code *}, or naming the resource's entity
         * tag by weak comparison, since the resource exists. "Servers SHOULD support conditional
         * requests as defined in [RFC9110]."
         */
        private boolean otherPreconditionFails(Request request, Node node) {
            if (broken(Defect.WRITES_IGNORE_DATE_AND_NONE_MATCH)) {
                return false;
            }
            if (request.getHeaders().get("If-Match") == null) {
                Instant since = httpDate(request.getHeaders().get("If-Unmodified-Since"));
                if (since != null && node.lastModified().truncatedTo(ChronoUnit.SECONDS).isAfter(since)) {
                    return true;
                }
            }
            return lists(request, "If-None-Match", t -> isCurrent(t, node.etag));
        }

        /** A changed member changes its own validators, and those of the listing that describes it. */
        private void touch(String path, Node node) {
            if (!broken(Defect.ETAG_UNCHANGED_BY_UPDATE)) {
                node.etag = newEtag();
            }
            Instant before = node.modified;
            node.modified = now();
            node.changedTwice = before.truncatedTo(ChronoUnit.SECONDS).equals(node.modified.truncatedTo(ChronoUnit.SECONDS));
            relist(path);
        }

        /** What a container's listing says of the resource at {@code path} has changed, and with it the listing's validators. */
        private void relist(String path) {
            Node parent = store.get(parentOf(path));
            if (parent != null) {
                parent.etag = newEtag();
                parent.relisted = now();
            }
        }

        // ---- patch ----

        /**
         * JSON Patch (RFC 6902), the baseline every server has to understand, on a data resource
         * whose representation is JSON, by its media type and in fact; any other is 415, as a format
         * the resource does not support (RFC 5789 section 2.2). A patch changes the content alone, so
         * the resource keeps its media type. Containers are not patchable: their representation is
         * derived from containment, not stored. {@code If-Match} is honoured when sent and not
         * demanded. A patch applies whole or not at all.
         */
        private void patch(Request request, Response response, Callback callback, String path) throws Exception {
            Node node = store.get(path);
            if (node == null) {
                status(request, response, callback, 404);
                return;
            }
            if (node.container) {
                methodNotAllowed(request, response, callback, "GET, HEAD, POST, DELETE");
                return;
            }
            String contentType = request.getHeaders().get("Content-Type");
            if (contentType == null || !contentType.toLowerCase(Locale.ROOT).startsWith(JSON_PATCH)
                    || broken(Defect.JSON_PATCH_REFUSED)) {
                if (isJson(node.contentType)) {
                    response.getHeaders().put("Accept-Patch", JSON_PATCH);
                }
                status(request, response, callback, 415);
                return;
            }
            if (!broken(Defect.PATCH_IGNORES_IF_MATCH) && stale(request, node)
                    || otherPreconditionFails(request, node)) {
                status(request, response, callback, preconditionFailed(request, node));
                return;
            }
            byte[] body;
            try (InputStream in = Content.Source.asInputStream(request)) {
                body = in.readAllBytes();
            }
            JsonNode target;
            try {
                if (!isJson(node.contentType)) {
                    throw new IllegalArgumentException(node.contentType + " is not JSON");
                }
                target = node.bytes == null || node.bytes.length == 0 ? mapper.createObjectNode() : wholeJson(node.bytes);
            } catch (Exception e) {
                // The stored representation is not JSON, so JSON Patch does not apply to it, nor does any other format.
                status(request, response, callback, 415);
                return;
            }
            JsonNode patched;
            long room = room(node.bytes == null ? 0 : node.bytes.length);
            try {
                JsonNode operations = wholeJson(body);
                if (broken(Defect.PATCH_NOT_ATOMIC) && operations != null && operations.isArray()) {
                    // One operation at a time, each kept: what came before a failure stays applied.
                    patched = target;
                    for (JsonNode op : operations) {
                        try {
                            patched = JsonPatch.apply(patched, mapper.createArrayNode().add(op));
                        } catch (JsonPatch.Failure e) {
                            node.bytes = mapper.writeValueAsBytes(patched);
                            touch(path, node);
                            throw e;
                        }
                    }
                } else {
                    patched = JsonPatch.apply(target, operations, room);
                }
            } catch (JsonPatch.Failure e) {
                patchFailed(request, response, callback, e);
                return;
            } catch (Exception e) {
                // The patch document is not JSON.
                status(request, response, callback, 400);
                return;
            }
            byte[] result = mapper.writeValueAsBytes(patched);
            if (result.length > Math.max(room, node.bytes == null ? 0 : node.bytes.length)) {
                // The patch was measured in characters, before escapes and UTF-8 were written.
                tooLarge(request, response, callback);
                return;
            }
            node.bytes = result;
            // "no default impact on the associated linkset" (lws10-core section 9.3): Link headers are not read here,
            // and the reference does no combined update by PATCH, which is optional.
            touchLinks(request, absolute(request, path), node, Defect.CONTENT_PATCH_ADDS_LINKS, Defect.CONTENT_PATCH_CLEARS_LINKS);
            touch(path, node);
            if (!broken(Defect.UPDATES_NOT_ANNOUNCED)) {
                announce(request, "Update", path, node, null, null);
            }
            response.setStatus(204);
            entityTag(response, node.etag);
            callback.succeeded();
        }

        /** Whether a media type is JSON: application/json, or one with the +json suffix (RFC 6839 section 3.1). */
        private static boolean isJson(String contentType) {
            String type = contentType == null ? "" : contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
            return type.equals("application/json") || type.equals("text/json") || type.endsWith("+json");
        }

        /** Content that is one JSON text and no more: a parser stops after the first, as at the 3 of "3 apples". */
        private JsonNode wholeJson(byte[] content) throws java.io.IOException {
            return mapper.reader().with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readTree(content);
        }

        /** Answers a patch that did not apply: 507 when it is a {@link #bound} that refused it. */
        private void patchFailed(Request request, Response response, Callback callback, JsonPatch.Failure failure) {
            if (failure.status() == 507) {
                tooLarge(request, response, callback);
            } else {
                status(request, response, callback, failure.status());
            }
        }

        private void tooLarge(Request request, Response response, Callback callback) {
            refused(request, response, callback, "storage", 507);
        }

        /** Refuses a request for a bound of the reference's own, which no other server need have. */
        private void refused(Request request, Response response, Callback callback, String limit, int code) {
            request.setAttribute(LIMIT_ATTRIBUTE, limit);
            status(request, response, callback, code);
        }

        // ---- delete ----

        /**
         * Deletes a resource, or a container with all it holds when the request asks for it with
         * {@code Depth: infinity}. A recursive delete is all or nothing: "the client has permissions
         * for all contents" or nothing is deleted (lws10-core section 8.5), since an operation
         * "either succeeds completely or fails without partial side effects" (section 8).
         */
        private void delete(Request request, Response response, Callback callback, String path, String subject,
                            String client) {
            Node node = store.get(path);
            if (node == null) {
                status(request, response, callback, 404);
                return;
            }
            if (path.equals(STORAGE_PATH)) {
                methodNotAllowed(request, response, callback, "GET, HEAD, POST");
                return;
            }
            if (stale(request, node) || otherPreconditionFails(request, node)) {
                status(request, response, callback, preconditionFailed(request, node));
                return;
            }
            boolean recursive = node.container && !node.children.isEmpty();
            if (recursive && !broken(Defect.DELETES_NON_EMPTY_CONTAINERS)) {
                String depth = request.getHeaders().get("Depth");
                if (!"infinity".equalsIgnoreCase(depth)) {
                    status(request, response, callback, 409);
                    return;
                }
            }
            if (recursive && authMode == AuthMode.SECURED && !broken(Defect.RECURSIVE_DELETE_UNCHECKED)) {
                List<String> subtree = new ArrayList<>();
                subtree(path, subtree);
                List<String> refused = subtree.stream().filter(m -> store.get(m) != null
                        && !allowed("delete", store.get(m), absolute(request, m), subject, client)).toList();
                if (!refused.isEmpty()) {
                    if (broken(Defect.RECURSIVE_DELETE_PARTIAL)) {
                        // What may go goes; the rest stays, and the client is told 403.
                        for (String m : subtree) {
                            Node member = store.get(m);
                            if (member != null && !refused.contains(m) && (!member.container || member.children.isEmpty())) {
                                removeRecursively(request, m);
                                Node holder = store.get(parentOf(m));
                                if (holder != null) {
                                    holder.children.remove(m);
                                }
                            }
                        }
                    }
                    status(request, response, callback, 403);
                    return;
                }
            }
            // Announced before the resource goes, while who may read it can still be decided.
            String parentPath = parentOf(path);
            if (!broken(Defect.DELETES_NOT_ANNOUNCED)) {
                // Everything in it goes too, and "the subscriber receives notifications for the container
                // itself and for all resources transitively contained in that container" (section 10.3.2).
                List<String> going = new ArrayList<>();
                subtree(path, going);
                for (String gone : going) {
                    Node member = store.get(gone);
                    if (member != null) {
                        announce(request, "Delete", gone, member, "origin", parentOf(gone));
                    }
                }
            }
            if (broken(Defect.RECURSIVE_DELETE_ORPHANS_MEMBERS)) {
                store.remove(path);
            } else {
                removeRecursively(request, path);
            }
            Node parent = store.get(parentPath);
            if (parent != null) {
                if (!broken(Defect.DELETED_STILL_LISTED)) {
                    parent.children.remove(path);
                }
                parent.deletedMembers.incrementAndGet();
                if (!broken(Defect.CONTAINER_ETAG_UNCHANGED_BY_DELETE)) {
                    parent.etag = newEtag();
                }
                parent.modified = now();
                relist(parentPath);
            }
            // An old identifier of what is gone leads nowhere, and not to what a client may make there next.
            redirects.values().removeIf(to -> {
                String described = linksetSubject(to);
                return !store.containsKey(described != null ? described : to);
            });
            status(request, response, callback, 204);
        }

        private void removeRecursively(Request request, String path) {
            Node existing = store.get(path);
            if (existing != null && broken(Defect.LINKSET_OUTLIVES_RESOURCE)) {
                ghostLinksets.put(linksetOf(path), linksetDocument(request, path, existing));
            }
            if (existing != null && !existing.container && broken(Defect.INDEX_KEEPS_DELETED)) {
                Set<String> types = new LinkedHashSet<>();
                types.add(LWS_NS + "DataResource");
                types.addAll(existing.declaredTypes);
                ghostIndex.put(absolute(request, path), types);
            }
            Node node = store.remove(path);
            if (node != null && node.linksetToken != null) {
                linksetRefs.remove(node.linksetToken);
            }
            if (node != null && node.container) {
                pageRefs.values().removeIf(page -> page.path().equals(path));
                pageTokens.values().removeIf(token -> !pageRefs.containsKey(token));
                for (String child : List.copyOf(node.children)) {
                    removeRecursively(request, child);
                }
            }
        }

        // ---- representations ----

        /**
         * One page of a container's listing: id, type and totalItems describe the whole
         * container, items only the members on this page (section 12.1.2.1).
         */
        private ObjectNode listing(Request request, String path, Node node, int page) {
            ObjectNode root = mapper.createObjectNode();
            // The context is sent by IRI, as the draft's own example does and as a real server
            // does; harness-core resolves it from its bundled copy, offline (D-0026).
            if (!broken(Defect.LISTING_WITHOUT_CONTEXT)) {
                root.put("@context", LWS_CONTEXT);
            }
            root.put("id", absolute(request, path));
            root.put("type", path.equals(STORAGE_PATH) && broken(Defect.STORAGE_ROOT_NOT_A_CONTAINER) ? "Storage" : "Container");
            List<String> children = new ArrayList<>(node.children);
            // The decoys come first, so a client reading only the first page still meets them.
            children.sort(java.util.Comparator.comparing((String c) -> c.equals(DECOY) ? 0 : c.equals(DECOY_METADATA) ? 1
                            : c.equals(DECOY_ORIGIN) ? 2 : 3)
                    .thenComparing(java.util.Comparator.naturalOrder()));
            int shown = broken(Defect.PAGES_REPEAT_THE_FIRST) ? 1 : page;
            int total = 0;
            List<String> onPage = new ArrayList<>();
            for (String childPath : children) {
                if (store.containsKey(childPath) || broken(Defect.DELETED_STILL_LISTED)) {
                    if (onPage(total, shown, pageSize)) {
                        onPage.add(childPath);
                    }
                    total++;
                }
            }
            Object reader = request.getAttribute(SUBJECT_ATTRIBUTE);
            boolean filtered = broken(Defect.FILTERED_LISTING_WITHOUT_METADATA) && authMode == AuthMode.SECURED
                    && (reader == null || !reader.equals(storageOwner));
            ArrayNode items = mapper.createArrayNode();
            for (String childPath : onPage) {
                Node child = store.get(childPath);
                if (child == null) {
                    // Only a defect lists what is gone (Defect#DELETED_STILL_LISTED).
                    ObjectNode ghost = items.addObject();
                    ghost.put("id", absolute(request, childPath));
                    ghost.put("type", childPath.endsWith("/") ? "Container" : "DataResource");
                    continue;
                }
                ObjectNode item = items.addObject();
                item.put("id", chose(Choice.MEMBERS_LISTED_BY_RELATIVE_REFERENCES) ? relative(path, childPath)
                        : absolute(request, childPath));
                item.put("type", child.container && !broken(Defect.LISTING_MISTYPES_CONTAINERS) ? "Container" : "DataResource");
                // "Servers MAY include additional user-defined types as URIs (e.g., ["DataResource",
                // "http://example.org/customType"])": the types a client declared with Link headers.
                if (!child.container && !filtered && !child.linkTypes.isEmpty()) {
                    ArrayNode types = item.putArray("type").add("DataResource");
                    for (String declared : new java.util.TreeSet<>(child.linkTypes)) {
                        types.add(broken(Defect.LISTING_EXTRA_TYPES_NOT_URIS)
                                ? declared.replaceFirst("^.*[#/]", "") : declared);
                    }
                }
                if (!child.container && !filtered && !broken(Defect.LISTING_WITHOUT_REPRESENTATIONS)) {
                    // "The description of a data resource MUST also include: representations",
                    // which "MUST describe the representation in the media type with which a
                    // client most recently created or replaced the resource", first, "and MAY
                    // describe other representations that the server can produce through content
                    // negotiation": the JSON-LD of Turtle the reference reads. A representation
                    // description MUST include its format and SHOULD its size (section 7.1.3).
                    ArrayNode representations = item.putArray("representations");
                    ObjectNode representation = representations.addObject();
                    representation.put("format", broken(Defect.LISTING_KEEPS_FIRST_FORMAT) && child.firstContentType != null
                            ? child.firstContentType : child.contentType);
                    representation.put("size", child.bytes == null ? 0 : child.bytes.length);
                    byte[] jsonLd = jsonLd(absolute(request, childPath), child);
                    if (jsonLd != null) {
                        ObjectNode converted = representations.addObject().put("format", LD_JSON);
                        if (!broken(Defect.EXTRA_REPRESENTATIONS_UNSIZED)) {
                            converted.put("size", jsonLd.length);
                        }
                    }
                }
                if (!filtered) {
                    item.put("modified", child.modified.toString());
                }
            }
            root.put("totalItems", broken(Defect.TOTAL_ITEMS_PER_PAGE) ? items.size()
                    : total + (broken(Defect.TOTAL_ITEMS_COUNTS_DELETED) ? node.deletedMembers.get() : 0)
                            + (broken(Defect.MOVE_LEAVES_TOTALS) ? node.movedMembers.get() : 0));
            root.set("items", items);
            return root;
        }

        /**
         * The storage description: a Controlled Identifier document extended with the LWS
         * vocabulary, naming the storage by its canonical URI and its services.
         */
        private byte[] storageDescription(Request request) {
            String storage = absolute(request, STORAGE_PATH);
            ObjectNode root = mapper.createObjectNode();
            ArrayNode context = root.putArray("@context");
            if (!broken(Defect.DESCRIPTION_WITHOUT_CID_CONTEXT)) {
                context.add(CID_CONTEXT);
            }
            context.add(LWS_CONTEXT);
            root.put("id", storage);
            root.put("type", "Storage");
            ArrayNode capabilities = mapper.createArrayNode();
            if (traps.extensions()) {
                // "Clients MUST ignore URIs they do not recognize, as well as services and
                // capabilities whose types they do not recognize" (section 5.1.5).
                capabilities.addObject().put("type", EXTENSION_NS + "ExtensionCapability")
                        .putArray("conformsTo").add(EXTENSION_SPEC);
            }
            if (moves) {
                // A storage that lets clients change an up link "MUST describe a capability whose
                // type equals MoveResource" (section 6.1.3). It has no conformsTo, which is OPTIONAL:
                // it is then read by the version of the core the StorageRoot lists (section 5.1.5).
                ObjectNode move = capabilities.addObject();
                move.put("type", "MoveResource");
                if (broken(Defect.CAPABILITY_CONFORMS_TO_NOT_URIS)) {
                    move.putArray("conformsTo").add("lws10-core");
                }
                if (broken(Defect.MOVE_CAPABILITY_MALFORMED)) {
                    move.put("appliesTo", containerMoves ? "DataResource Container" : "DataResource");
                    move.put("preservesIdentifier", String.valueOf(preservesIdentifier));
                } else {
                    // appliesTo is left out where only data resources move: absent, the capability
                    // covers data resources only (section 6.1.3).
                    if (containerMoves) {
                        ArrayNode types = move.putArray("appliesTo");
                        if (!chose(Choice.ONLY_CONTAINERS_MOVE)) {
                            types.add("DataResource");
                        }
                        if (!chose(Choice.A_CAPABILITY_FOR_EACH_KIND_OF_MOVE)) {
                            types.add("Container");
                        }
                        if (chose(Choice.MOVES_OF_A_TYPE_OF_ITS_OWN)) {
                            types.add(EXTENSION_NS + "Notebook");
                        }
                    }
                    if (preservesIdentifier != null) {
                        move.put("preservesIdentifier", preservesIdentifier);
                    }
                    if (containerMoves && chose(Choice.A_CAPABILITY_FOR_EACH_KIND_OF_MOVE)) {
                        ObjectNode containers = move.deepCopy();
                        containers.putArray("appliesTo").add("Container");
                        capabilities.add(containers);
                    }
                }
            }
            if (broken(Defect.EXPOSED_METADATA_MALFORMED)) {
                // A storage that exposes description properties in listings "MUST describe a
                // capability whose type equals ExposedMetadata", whose properties "MUST be a set
                // of IRIs" (section 5.1.3.2); the fixture exposes none, so only its twin has one.
                ObjectNode exposed = capabilities.addObject();
                exposed.put("type", "ExposedMetadata");
                exposed.put("properties", "http://purl.org/dc/terms/title");
            }
            if (!capabilities.isEmpty()) {
                root.set("capability", capabilities);
            }
            String prefix = broken(Defect.DESCRIPTION_IDS_NOT_URIS) ? "" : storage + "#";
            ArrayNode services = root.putArray("service");
            if (traps.extensions()) {
                // "Additional services connected to a storage MAY also be present", and
                // "Additional properties MAY be present" (section 5.1.1): listed first, so that a
                // client which takes a service by its place instead of its type meets this one.
                ObjectNode extension = service(services, prefix + "extension", EXTENSION_NS + "ExtensionService",
                        absolute(request, EXTENSION_ENDPOINT));
                extension.put(EXTENSION_NS + "note", "a service no client knows");
                extension.putArray("conformsTo").add(EXTENSION_SPEC);
                root.put(EXTENSION_NS + "note", "a property no client knows");
            }
            // "The conformsTo property of the StorageRoot service MUST contain the URI
            // https://www.w3.org/TR/lws10-core/" (section 5.1.4); the trap puts one no client knows before it.
            ObjectNode storageRoot = service(services, prefix + "storage-root", "StorageRoot", storage);
            if (broken(Defect.STORAGE_ROOT_NAMES_DATED_DRAFT)) {
                storageRoot.putArray("conformsTo").add("https://www.w3.org/TR/2026/WD-lws10-core-20261218/");
            } else if (!broken(Defect.STORAGE_ROOT_WITHOUT_CONFORMS_TO)) {
                ArrayNode conformsTo = storageRoot.putArray("conformsTo");
                if (traps.extensions()) {
                    conformsTo.add(EXTENSION_SPEC);
                }
                conformsTo.add(CORE_SPEC);
            }
            String accessProfile = chose(Choice.ACCESS_PROFILE_OF_ITS_OWN) ? OWN_ACCESS_PROFILE : ODRL_PROFILE;
            service(services, prefix + "access-grants", "AccessGrantService", absolute(request, GRANTS))
                    .putArray("conformsTo").add(accessProfile);
            ObjectNode requestService = service(services, prefix + "access-requests", "AccessRequestService",
                    absolute(request, REQUESTS));
            if (!broken(Defect.REQUEST_SERVICE_WITHOUT_CONFORMS_TO)) {
                requestService.putArray("conformsTo").add(accessProfile);
            }
            ObjectNode notifications = service(services, prefix + "notifications", "NotificationService",
                    absolute(request, SUBSCRIPTIONS));
            if (!broken(Defect.NOTIFICATION_SERVICE_WITHOUT_TYPES)) {
                notifications.putArray("subscriptionType").add(WEBHOOK);
            }
            // The webhook suite's URI, which a NotificationService supporting WebhookSubscription
            // SHOULD include (lws10-notifications-webhook section 9).
            if (broken(Defect.SERVICE_CONFORMS_TO_NOT_A_SET)) {
                notifications.put("conformsTo", WEBHOOK_SPEC);
            } else {
                notifications.putArray("conformsTo")
                        .add(broken(Defect.NOTIFICATION_SERVICE_OMITS_SUITE) ? CORE_SPEC : WEBHOOK_SPEC);
            }
            ObjectNode index = service(services, prefix + "type-index", "TypeIndexService", absolute(request, TYPE_INDEX));
            ObjectNode search = service(services, prefix + "type-search", "TypeSearchService", absolute(request, TYPE_SEARCH));
            if (!broken(Defect.INDEX_SERVICES_WITHOUT_CONFORMS_TO)) {
                index.putArray("conformsTo").add(INDEX_SPEC);
                search.putArray("conformsTo").add(INDEX_SPEC);
            }
            if (broken(Defect.DESCRIPTION_ENUMERATES_RELATIONS)) {
                search.putArray("indexedRelations").add("license");
            }
            if (broken(Defect.INDEX_SERVICE_WITHOUT_ENDPOINT)) {
                ObjectNode second = services.addObject();
                second.put("id", prefix + "type-index-2");
                second.put("type", "TypeIndexService");
            }
            // The key deliveries are signed with, as the webhook suite requires: a verification
            // method in verificationMethod, referenced from authentication.
            ObjectNode vm = root.putArray("verificationMethod").addObject();
            vm.put("id", storage + "#notify-key");
            vm.put("controller", storage);
            if (chose(Choice.SIGNS_WITH_A_BLS_MULTIKEY)) {
                // bls12_381-g2-pub, whose 96 bytes no JDK and no library here can use.
                byte[] bls = new byte[98];
                bls[0] = (byte) 0xeb;
                bls[1] = 0x01;
                vm.put("type", "Multikey");
                vm.put("publicKeyMultibase", "z" + com.ebremer.touchstone.fixtures.ssi.Base58.encode(bls));
            } else if (chose(Choice.SIGNS_WITH_A_P384_MULTIKEY)) {
                byte[] x = fixed(p384Key.getX().decodeToBigInteger(), 48);
                byte[] point = new byte[51];
                point[0] = (byte) 0x81;
                point[1] = 0x24;
                point[2] = (byte) (p384Key.getY().decodeToBigInteger().testBit(0) ? 3 : 2);
                System.arraycopy(x, 0, point, 3, 48);
                vm.put("type", "Multikey");
                vm.put("publicKeyMultibase", "z" + com.ebremer.touchstone.fixtures.ssi.Base58.encode(point));
            } else {
                vm.put("type", "JsonWebKey");
                try {
                    vm.set("publicKeyJwk", mapper.readTree(signingKey.toPublicJWK().toJSONString()));
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
            root.putArray("authentication").add(storage + "#notify-key");
            return bytes(root);
        }

        /** The {@code size} last bytes of a number that is not negative. */
        private static byte[] fixed(java.math.BigInteger n, int size) {
            byte[] raw = n.toByteArray();
            byte[] out = new byte[size];
            int length = Math.min(raw.length, size);
            System.arraycopy(raw, raw.length - length, out, size - length, length);
            return out;
        }

        private ObjectNode service(ArrayNode services, String id, String type, String endpoint) {
            ObjectNode s = services.addObject();
            s.put("id", id);
            s.put("type", type);
            s.put("serviceEndpoint", endpoint);
            return s;
        }

        private void addResourceLinks(Request request, Response response, String path, Node node) {
            if (!path.equals(STORAGE_PATH) && !node.serverLinksDropped) {
                String up = broken(Defect.UP_LINK_NAMES_STORAGE_ROOT) ? STORAGE_PATH : parentOf(path);
                response.getHeaders().add("Link", "<" + absolute(request, up) + ">; rel=\"up\"");
            }
            for (String forged : node.forgedUp) {
                response.getHeaders().add("Link", "<" + forged + ">; rel=\"up\"");
            }
            // "All responses to GET and HEAD requests targeting storage resources MUST include a
            // Link header whose target is the canonical URI of the storage".
            if (node.container || !broken(Defect.STORAGE_LINK_MISSING_ON_DATA_RESOURCES)) {
                response.getHeaders().add("Link", storageLink(request));
            }
            if (!node.serverLinksDropped) {
                List<String> types = node.typeOverride != null ? node.typeOverride
                        : List.of(LWS_NS + (path.equals(STORAGE_PATH) && broken(Defect.STORAGE_ROOT_NOT_A_CONTAINER) ? "Storage"
                                : node.container ? "Container" : "DataResource"));
                types.forEach(t -> response.getHeaders().add("Link", "<" + t + ">; rel=\"type\""));
            }
            // The creation clause names rel="linkset" beside rel="up", and a client has no other
            // way to find where a resource's metadata is edited: there is no path convention it
            // is entitled to assume.
            if (node.clientLinkset != null) {
                response.getHeaders().add("Link", "<" + node.clientLinkset + ">; rel=\"linkset\"");
            } else {
                response.getHeaders().add("Link", "<" + absolute(request, linksetOf(path))
                        + ">; rel=\"linkset\"; type=\"" + LINKSET_JSON + "\"");
            }
            // "All responses MUST include all the links described in the associated linkset
            // resource, as HTTP Link headers" (section 9.2): the description resource, and the
            // links a client stored in the linkset, with an anchor where it is not the resource.
            if (!broken(Defect.LINKSET_LINKS_NOT_IN_HEADERS)) {
                response.getHeaders().add("Link", "<" + absolute(request, descriptionOf(path))
                        + ">; rel=\"describedby\"; type=\"" + TURTLE + "\"");
                clientLinks(absolute(request, path), node.typeOverride == null && !node.serverLinksDropped ? node.linkTypes : Set.of(),
                        node.linkset).forEach(link -> response.getHeaders().add("Link", link));
            }
        }

        /** The Link headers of what a client gave a resource: the types it declared, and the links in its linkset. */
        private static List<String> clientLinks(String uri, Set<String> types, ObjectNode stored) {
            List<String> links = new ArrayList<>();
            new java.util.TreeSet<>(types).forEach(t -> links.add("<" + t + ">; rel=\"type\""));
            if (stored == null) {
                return links;
            }
            for (JsonNode context : stored.path("linkset")) {
                String anchor = context.path("anchor").asText(uri);
                context.fields().forEachRemaining(f -> {
                    if (f.getKey().equals("anchor") || !f.getValue().isArray()) {
                        return;
                    }
                    for (JsonNode target : f.getValue()) {
                        String href = target.path("href").asText(null);
                        String resolved = href == null ? null : resolved(uri, href);
                        if (resolved != null) {
                            links.add("<" + resolved + ">; rel=\"" + f.getKey().replace("\"", "") + "\""
                                    + (anchor.equals(uri) ? "" : "; anchor=\"" + anchor.replace("\"", "") + "\""));
                        }
                    }
                });
            }
            return links;
        }

        /**
         * Refuses a write that would give a resource more links than a response's headers have room for
         * ({@link #MAX_LINKS}), with 507: the server cannot keep what it could not serve.
         *
         * @return whether it was refused, and is answered
         */
        private boolean tooManyLinks(Request request, Response response, Callback callback, String uri, Set<String> types,
                                     ObjectNode linkset) {
            long bytes = 0;
            for (String link : clientLinks(uri, types, linkset)) {
                bytes += "Link: \r\n".length() + link.length();
            }
            if (bytes <= MAX_LINKS) {
                return false;
            }
            refused(request, response, callback, "links", 507);
            return true;
        }

        /**
         * A resource's linkset lives beside it; the suffix is this fixture's convention, not the
         * spec's. With Traps#opaqueLinksetUrls it is a random URL instead, made on first use.
         */
        private String linksetOf(String path) {
            if (traps.opaqueLinksetUrls()) {
                Node node = store.get(path);
                if (node != null) {
                    synchronized (node) {
                        if (node.linksetToken == null) {
                            String token = UUID.randomUUID().toString();
                            linksetRefs.put(token, path);
                            node.linksetToken = token;
                        }
                        return LINKSET_PREFIX + node.linksetToken;
                    }
                }
            }
            if (path.equals(STORAGE_PATH)) {
                return "/.meta";
            }
            return path.endsWith("/") ? path.substring(0, path.length() - 1) + ".meta" : path + ".meta";
        }

        /**
         * Whether a request for the storage URI gets the storage description: when it asks for
         * {@code application/cid}, for anything, or for nothing in particular. The description
         * is the default there rather than one option among equals.
         */
        private boolean describes(String accept) {
            return accept == null || accept.isBlank() || accept.contains("*/*") || namesDescription(accept);
        }

        /**
         * The representation of a container a request's Accept selects (section 11.1.2), in the
         * order of its q values: JSON-LD, always in the LWS profile, which any wildcard and
         * application/lws+json (the drafts' media type before 23 November 2026) also get; plain
         * JSON, the same document; or Turtle. Turtle asked for with a profile is served in the
         * LWS profile, and says so. A media type asked for with another profile only is not
         * served. Null when nothing acceptable can be produced.
         */
        private Negotiated negotiate(String accept) {
            if (accept == null || accept.isBlank()) {
                return new Negotiated(LD_JSON, true);
            }
            List<String[]> ranges = new ArrayList<>();
            for (String range : accept.split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)")) {
                String[] parts = range.split(";(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)");
                String type = parts[0].trim().toLowerCase(Locale.ROOT);
                double q = 1;
                String profile = null;
                for (int i = 1; i < parts.length; i++) {
                    String[] param = parts[i].split("=", 2);
                    String name = param[0].trim().toLowerCase(Locale.ROOT);
                    String value = param.length < 2 ? "" : param[1].trim().replaceAll("^\"|\"$", "");
                    if (name.equals("q")) {
                        try {
                            q = Double.parseDouble(value);
                        } catch (NumberFormatException e) {
                            q = 0;
                        }
                    } else if (name.equals("profile")) {
                        profile = value;
                    }
                }
                if (q > 0) {
                    ranges.add(new String[] {type, profile, Double.toString(q)});
                }
            }
            if (broken(Defect.ACCEPT_WEIGHTS_IGNORED) && ranges.size() > 1) {
                ranges = ranges.subList(0, 1);
            }
            ranges.sort(java.util.Comparator.comparingDouble((String[] r) -> -Double.parseDouble(r[2])));
            for (String[] r : ranges) {
                String type = r[0];
                String profile = r[1];
                boolean lwsProfile = profile != null && List.of(profile.split("\\s+")).contains(LWS_PROFILE);
                if (profile != null && !lwsProfile) {
                    continue;
                }
                switch (type) {
                    case LD_JSON, LEGACY_LWS_JSON, "*/*", "application/*" -> {
                        return new Negotiated(LD_JSON, true);
                    }
                    case TURTLE -> {
                        return new Negotiated(type, lwsProfile);
                    }
                    case "application/json" -> {
                        return new Negotiated(type, false);
                    }
                    case "text/*" -> {
                        return new Negotiated(TURTLE, false);
                    }
                    default -> {
                    }
                }
            }
            return null;
        }

        /** A container's chosen representation: a media type, and whether it was asked for in the LWS profile. */
        private record Negotiated(String mediaType, boolean profiled) {
            String contentType() {
                return profiled ? mediaType + "; profile=\"" + LWS_PROFILE + '"' : mediaType;
            }

            /** What tells its entity tag from the others' ({@link #tag}). */
            String suffix() {
                return switch (mediaType) {
                    case LD_JSON -> "";
                    case TURTLE -> profiled ? "-turtle-lws" : "-turtle";
                    default -> "-json";
                };
            }
        }

        /**
         * The Turtle of a container listing: the RDF its JSON-LD form in the LWS profile encodes,
         * as JSON-LD reads it with the LWS context (section 11.1.1). That context defines items
         * and totalItems only on a Container, and representations and modified only on a
         * DataResource, with format and size only on a representation, a blank node, so a
         * contained container is said to be one and nothing more. Written here from the listing,
         * not converted by an RDF library, so that the harness's own conversion is checked
         * against an independent one.
         */
        private byte[] turtle(ObjectNode listing) {
            StringBuilder ttl = new StringBuilder();
            ttl.append("@prefix lws: <").append(LWS_NS).append("> .\n");
            ttl.append("@prefix dcterms: <http://purl.org/dc/terms/> .\n");
            ttl.append("@prefix schema: <http://schema.org/> .\n");
            ttl.append("@prefix xsd: <http://www.w3.org/2001/XMLSchema#> .\n\n");
            ttl.append(iri(listing.get("id").asText())).append(" a lws:Container");
            if (!broken(Defect.TURTLE_LISTING_INCOMPLETE)) {
                ttl.append(" ;\n  lws:totalItems ").append(listing.get("totalItems").asLong());
            }
            List<String> members = new ArrayList<>();
            listing.get("items").forEach(item -> members.add(iri(item.get("id").asText())));
            if (!members.isEmpty()) {
                ttl.append(" ;\n  lws:items ").append(String.join(", ", members));
            }
            ttl.append(" .\n");
            for (JsonNode item : listing.get("items")) {
                ttl.append('\n').append(iri(item.get("id").asText()));
                if (item.get("type").asText().equals("Container")) {
                    ttl.append(" a lws:Container .\n");
                    continue;
                }
                ttl.append(" a lws:DataResource");
                for (JsonNode type : item.path("type")) {
                    if (ABSOLUTE_IRI.matcher(type.asText()).matches()) {
                        ttl.append(", ").append(iri(type.asText()));
                    }
                }
                for (JsonNode representation : item.path("representations")) {
                    ttl.append(" ;\n  lws:representations [");
                    String sep = "";
                    if (representation.hasNonNull("format")) {
                        ttl.append(" dcterms:format ").append(literal(representation.get("format").asText()));
                        sep = " ;";
                    }
                    if (representation.has("size")) {
                        ttl.append(sep).append(" schema:size \"").append(representation.get("size").asLong())
                                .append("\"^^xsd:long");
                    }
                    ttl.append(" ]");
                }
                if (item.has("modified")) {
                    ttl.append(" ;\n  dcterms:modified ").append(literal(item.get("modified").asText()))
                            .append("^^xsd:dateTime");
                }
                ttl.append(" .\n");
            }
            return ttl.toString().getBytes(StandardCharsets.UTF_8);
        }

        private static String iri(String iri) {
            return "<" + iri + ">";
        }

        /** A Turtle string literal, with the characters a short string escapes escaped. */
        private static String literal(String value) {
            StringBuilder sb = new StringBuilder("\"");
            for (char c : value.toCharArray()) {
                switch (c) {
                    case '"' -> sb.append("\\\"");
                    case '\\' -> sb.append("\\\\");
                    case '\n' -> sb.append("\\n");
                    case '\r' -> sb.append("\\r");
                    default -> sb.append(c);
                }
            }
            return sb.append('"').toString();
        }

        /** A relative reference that names {@code path} where the base is {@code container}, a path that ends in a slash. */
        private static String relative(String container, String path) {
            StringBuilder up = new StringBuilder("./");
            String above = container;
            while (!path.startsWith(above)) {
                above = above.substring(0, above.lastIndexOf('/', above.length() - 2) + 1);
                up.append("../");
            }
            return up + path.substring(above.length());
        }

        private String absolute(Request request, String path) {
            if (publicStorage != null) {
                return publicStorage.resolve(path.substring(1)).toString();
            }
            return URI.create(request.getHttpURI().asString()).resolve(path).toString();
        }

        /** The storage path of an absolute URI this storage serves, or null for any other URI. */
        private String pathOf(Request request, String uri) {
            try {
                if (publicStorage != null) {
                    String base = publicStorage.toString();
                    return uri.startsWith(base) && uri.indexOf('?') < 0 && uri.indexOf('#') < 0
                            ? "/" + uri.substring(base.length()) : null;
                }
                String path = URI.create(uri).getRawPath();
                return path != null && absolute(request, path).equals(uri) ? path : null;
            } catch (IllegalArgumentException e) {
                return null;
            }
        }

        /** The container a resource was created in; for a path the store no longer has, its path's parent. */
        private String parentOf(String path) {
            Node node = store.get(path);
            if (node != null && node.parent != null) {
                return node.parent;
            }
            String trimmed = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
            return trimmed.substring(0, trimmed.lastIndexOf('/') + 1);
        }

        /** Whether {@code path} lies inside the container {@code container}, at any depth. */
        private boolean inside(String path, String container) {
            String p = path;
            for (int depth = 0; depth < 1024 && p != null && !p.isEmpty() && !p.equals(STORAGE_PATH); depth++) {
                p = parentOf(p);
                if (p.equals(container)) {
                    return true;
                }
            }
            return false;
        }

        private String sanitize(String slug) {
            if (slug == null || slug.isBlank()) {
                return "resource";
            }
            String clean = slug.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9-]", "-");
            return clean.isBlank() ? "resource" : clean.substring(0, Math.min(clean.length(), MAX_NAME));
        }

        private String unique(String parentPath, String name, boolean container) {
            String candidate = name;
            int i = 1;
            while (store.containsKey(parentPath + candidate + (container ? "/" : ""))
                    || store.containsKey(parentPath + candidate + (container ? "" : "/"))) {
                i++;
                candidate = name + "-" + i;
            }
            return candidate;
        }

        private byte[] bytes(JsonNode node) {
            try {
                return mapper.writeValueAsBytes(node);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }

        /**
         * A bodiless status, or for an error RFC 9457 problem details: "Servers SHOULD use the
         * standard format defined in [RFC9457] for structured error responses". HEAD never
         * carries a body.
         */
        private void status(Request request, Response response, Callback callback, int code) {
            response.setStatus(code);
            if (code < 400 || "HEAD".equals(request.getMethod())) {
                callback.succeeded();
                return;
            }
            if (broken(Defect.ERRORS_WITHOUT_PROBLEM_DETAILS)) {
                response.getHeaders().put(HttpHeader.CONTENT_TYPE, "text/plain");
                response.write(true, ByteBuffer.wrap(org.eclipse.jetty.http.HttpStatus.getMessage(code)
                        .getBytes(StandardCharsets.UTF_8)), callback);
                return;
            }
            ObjectNode problem = mapper.createObjectNode();
            problem.put("type", "about:blank");
            problem.put("title", org.eclipse.jetty.http.HttpStatus.getMessage(code));
            problem.put("status", code);
            response.getHeaders().put(HttpHeader.CONTENT_TYPE, "application/problem+json");
            response.write(true, ByteBuffer.wrap(bytes(problem)), callback);
        }

        /** A 405 with the methods the resource does support, and problem details as for any other error. */
        private void methodNotAllowed(Request request, Response response, Callback callback, String allow) {
            if (!broken(Defect.METHOD_NOT_ALLOWED_WITHOUT_ALLOW)) {
                response.getHeaders().put(HttpHeader.ALLOW, allow);
            }
            status(request, response, callback, 405);
        }

        // ---- type index and type search (lws10-index) ----

        /**
         * The types a client declared for a data resource: each Link rel="type" outside the LWS
         * namespace (section 5, the SHOULD), and, for Turtle, the objects of {@code <> a ...}
         * statements (the MAY: a reference server reads that one form, not Turtle at large).
         */
        /** The types a request's Link rel="type" headers declare, LWS's own classes aside. */
        private Set<String> linkTypes(Request request) {
            return chose(Choice.OTHER_TYPES_LEFT_OUT) ? Set.of() : typesOfItsOwn(request);
        }

        /** The types a client gives a resource of its own accord, whatever the storage makes of them. */
        private static Set<String> typesOfItsOwn(Request request) {
            Set<String> types = typeLinks(request);
            types.removeIf(iri -> iri.startsWith(LWS_NS) || !ABSOLUTE_IRI.matcher(iri).matches());
            return Set.copyOf(types);
        }

        /** The targets of a request's type links, those with an anchor aside, which are about something else. */
        private static Set<String> typeLinks(Request request) {
            Set<String> types = new LinkedHashSet<>();
            for (LinkField link : LinkField.parse(request.getHeaders().getValuesList("Link"))) {
                if (link.relations().contains("type") && link.parameter("anchor") == null) {
                    types.add(link.target());
                }
            }
            return types;
        }

        /** Whether a request's Prefer header names {@code lws#PreferLinkRelations} anywhere. */
        private static boolean prefersLinkRelations(Request request) {
            return request.getHeaders().getValuesList("Prefer").stream()
                    .anyMatch(field -> field.contains(LWS_NS + "PreferLinkRelations"));
        }

        /** Whether a request's Prefer header lists set-linkset (RFC 7240: tokens are case-insensitive). */
        private boolean prefersSetLinkset(Request request) {
            for (String field : request.getHeaders().getValuesList("Prefer")) {
                for (String preference : field.split(",")) {
                    String token = preference.split("[;=]", 2)[0].trim();
                    if (token.equalsIgnoreCase(SET_LINKSET)) {
                        return true;
                    }
                }
            }
            return false;
        }

        /** A resource's declared types: those from Link headers, and those its Turtle content states. */
        private Set<String> declaredTypes(String uri, Set<String> linkTypes, String contentType, byte[] content) {
            Set<String> types = new LinkedHashSet<>(linkTypes);
            if (contentType != null && contentType.toLowerCase(Locale.ROOT).startsWith("text/turtle") && content != null) {
                java.util.regex.Matcher a = TURTLE_SELF_TYPE.matcher(new String(content, StandardCharsets.UTF_8));
                while (a.find()) {
                    java.util.regex.Matcher iri = java.util.regex.Pattern.compile("<([^>\\s]*)>").matcher(a.group(1));
                    while (iri.find()) {
                        // The content is the client's, and stored as it is; what is no IRI names no type.
                        String type = resolved(uri, iri.group(1));
                        if (type != null) {
                            types.add(type);
                        }
                    }
                }
            }
            return Set.copyOf(types);
        }

        /** Relations the search never indexes: structural or protocol ones (section 7.1). */
        private static final Set<String> STRUCTURAL_RELATIONS = Set.of("type", "up", "linkset", "acl",
                "first", "prev", "next", "last", "self", "describes", LWS_NS + "storage", "storagedescription");

        /** The descriptive Link headers of a create or update, by relation (lower-cased if registered). */
        private java.util.Map<String, Set<String>> declaredLinks(Request request, String uri) {
            java.util.Map<String, Set<String>> out = new java.util.HashMap<>();
            for (LinkField link : LinkField.parse(request.getHeaders().getValuesList("Link"))) {
                String target = resolved(uri, link.target());
                String anchor = link.parameter("anchor");
                if (target == null || anchor != null && !uri.equals(resolved(uri, anchor))) {
                    continue;
                }
                for (String rel : link.relations()) {
                    if (!STRUCTURAL_RELATIONS.contains(rel)) {
                        out.computeIfAbsent(rel, k -> new LinkedHashSet<>()).add(target);
                    }
                }
            }
            java.util.Map<String, Set<String>> frozen = new java.util.HashMap<>();
            out.forEach((k, v) -> frozen.put(k, Set.copyOf(v)));
            return java.util.Map.copyOf(frozen);
        }

        /**
         * The linkset (RFC 9264 section 4.2) a create or a combined update gives a resource with its Link
         * headers, or null when they hold no link of the client's own. "Server-managed metadata ... MUST
         * NOT be overridden by client-provided links" (section 9.1): links of the server's relations are
         * left out, whatever their anchor, and so are a container's paging links, which its reads carry.
         * A target attribute is kept but for the internationalised ones, which the reference never writes;
         * a link whose target or anchor is no URI reference is no link.
         */
        private ObjectNode sentLinkset(Request request, String uri, boolean container) {
            // The resource's own context comes first, where a client looks for it.
            Map<String, ObjectNode> contexts = new LinkedHashMap<>();
            contexts.put(uri, mapper.createObjectNode().put("anchor", uri));
            for (LinkField link : LinkField.parse(request.getHeaders().getValuesList("Link"))) {
                String target = resolved(uri, link.target());
                String anchor = link.parameter("anchor") == null ? uri : resolved(uri, link.parameter("anchor"));
                if (target == null || anchor == null) {
                    continue;
                }
                for (String rel : link.relations()) {
                    // A link context cannot hold a relation called anchor: that member is the context's own.
                    if (rel.equals("type") || rel.equals("up") || rel.equals("anchor") || READ_ONLY_RELATIONS.contains(rel)
                            || container && PAGING_RELATIONS.contains(rel)) {
                        continue;
                    }
                    ObjectNode described = mapper.createObjectNode().put("href", target);
                    link.parameters().forEach((name, values) -> {
                        if (name.equals("rel") || name.equals("rev") || name.equals("anchor") || name.equals("href")
                                || name.endsWith("*")) {
                            return;
                        }
                        if (name.equals("type") || name.equals("title") || name.equals("media")) {
                            described.put(name, values.getFirst());
                        } else {
                            values.forEach(array(described, name)::add);
                        }
                    });
                    array(contexts.computeIfAbsent(anchor, a -> mapper.createObjectNode().put("anchor", a)), rel).add(described);
                }
            }
            if (contexts.size() == 1 && contexts.get(uri).size() == 1) {
                return null;
            }
            ObjectNode linkset = mapper.createObjectNode();
            ArrayNode all = linkset.putArray("linkset");
            contexts.values().forEach(all::add);
            return linkset;
        }

        private static final Set<String> PAGING_RELATIONS = Set.of("first", "prev", "next", "last");

        /** The array {@code in} has under {@code name}, made when it has none. */
        private static ArrayNode array(ObjectNode in, String name) {
            return in.get(name) instanceof ArrayNode there ? there : in.putArray(name);
        }

        /** A URI reference resolved against {@code base}, or null when it is none. */
        private static String resolved(String base, String reference) {
            try {
                return Refs.resolve(URI.create(base), reference).toString();
            } catch (IllegalArgumentException e) {
                return null;
            }
        }

        /**
         * A resource's targets for a relation, from its Link headers and its linkset alike: the
         * draft has every source of a relation treated the same (section 7.1). What the headers gave
         * is in the linkset too, so each broken twin leaves out what came the one way.
         */
        private Set<String> relationTargets(String uri, Node node, String rel) {
            String key = rel.contains(":") ? rel : rel.toLowerCase(Locale.ROOT);
            if (STRUCTURAL_RELATIONS.contains(key)) {
                if (key.equals("up") && node.parent != null && broken(Defect.STRUCTURAL_RELATIONS_INDEXED)) {
                    return Set.of(Refs.resolve(URI.create(uri), node.parent).toString());
                }
                return Set.of();
            }
            Set<String> sent = node.declaredLinks.getOrDefault(key, Set.of());
            Set<String> out = new LinkedHashSet<>(sent);
            ObjectNode linkset = broken(Defect.LINKSET_RELATIONS_NOT_INDEXED) ? null : node.linkset;
            if (linkset != null) {
                for (JsonNode entry : linkset.path("linkset")) {
                    if (!uri.equals(entry.path("anchor").asText())) {
                        continue;
                    }
                    entry.fields().forEachRemaining(f -> {
                        String k = f.getKey().contains(":") ? f.getKey() : f.getKey().toLowerCase(Locale.ROOT);
                        if (k.equals(key)) {
                            for (JsonNode target : f.getValue()) {
                                if (target.hasNonNull("href")) {
                                    try {
                                        out.add(Refs.resolve(URI.create(uri), target.get("href").asText()).toString());
                                    } catch (IllegalArgumentException e) {
                                        // a linkset may hold a target that is no URI; it matches nothing
                                    }
                                }
                            }
                        }
                    });
                }
            }
            if (broken(Defect.LINK_HEADER_RELATIONS_NOT_INDEXED)) {
                out.removeAll(sent);
            }
            return out;
        }

        /**
         * The Type Index Service (GET) and the Type Search Service (QUERY). Both list only what the
         * client may read now (section 8): nothing is cached, so a revoked grant is gone from the
         * next response. The type index answers in one page; the search pages at PAGE_SIZE, with
         * stateless page links. Descriptive relations are indexed from Link headers and the linkset; structural
         * ones never are, so a key naming one matches nothing (section 7.1).
         */
        private final class TypeServices {
            private final String subject;
            private final String client;

            TypeServices(String subject, String client) {
                this.subject = subject;
                this.client = client;
            }

            void handle(Request request, Response response, Callback callback, String path, String method)
                    throws Exception {
                boolean search = path.equals(TYPE_SEARCH);
                String allow = search ? "OPTIONS, QUERY" : "GET, HEAD, OPTIONS";
                String acceptQuery = sparqlExtension ? LWS_QUERY + ", " + SPARQL_QUERY : LWS_QUERY;
                if (method.equals("OPTIONS")) {
                    response.getHeaders().put(HttpHeader.ALLOW, allow);
                    if (search && !broken(Defect.NO_ACCEPT_QUERY)) {
                        response.getHeaders().put("Accept-Query", acceptQuery);
                    }
                    response.setStatus(204);
                    callback.succeeded();
                    return;
                }
                // A page link of a result set is the filter, base64url-encoded, and a page number:
                // the server keeps nothing, and the link is dereferenced with GET (section 7.1).
                String q = search ? queryParam(request, "q") : null;
                boolean pageLink = q != null && (method.equals("GET") || method.equals("HEAD"));
                if (!pageLink && (search ? !method.equals("QUERY") : !(method.equals("GET") || method.equals("HEAD")))) {
                    if (search && !broken(Defect.NO_ACCEPT_QUERY)) {
                        response.getHeaders().put("Accept-Query", acceptQuery);
                    }
                    methodNotAllowed(request, response, callback, allow);
                    return;
                }
                if (chose(Choice.ONLY_READERS_SEARCH) && readable(request, false, false).isEmpty()) {
                    status(request, response, callback, 403);
                    return;
                }
                List<List<String>> typeGroups = List.of();
                java.util.Map<String, List<List<String>>> relationGroups = new java.util.LinkedHashMap<>();
                byte[] filterBytes = null;
                boolean sparql = false;
                boolean matchNothing = false;
                if (pageLink && fire(request, Fault.PAGE_GONE)) {
                    status(request, response, callback, 410);
                    return;
                }
                if (pageLink) {
                    try {
                        filterBytes = java.util.Base64.getUrlDecoder().decode(q);
                    } catch (IllegalArgumentException e) {
                        if (!broken(Defect.UNKNOWN_PAGE_LINKS_ANSWERED)) {
                            status(request, response, callback, 404);
                            return;
                        }
                        filterBytes = new byte[0];
                    }
                }
                if (search && !pageLink) {
                    String contentType = request.getHeaders().get("Content-Type");
                    if ((contentType == null || contentType.isBlank()) && !broken(Defect.QUERY_WITHOUT_CONTENT_TYPE_ACCEPTED)) {
                        status(request, response, callback, 400);
                        return;
                    }
                    String essence = contentType == null ? LWS_QUERY : contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
                    sparql = sparqlExtension && essence.equals(SPARQL_QUERY);
                    if (!essence.equals(LWS_QUERY) && !sparql && !broken(Defect.ANY_QUERY_FORMAT_ACCEPTED)) {
                        if (!broken(Defect.NO_ACCEPT_QUERY)) {
                            response.getHeaders().put("Accept-Query", acceptQuery);
                        }
                        status(request, response, callback, 415);
                        return;
                    }
                    try (InputStream in = Content.Source.asInputStream(request)) {
                        filterBytes = in.readAllBytes();
                    }
                    if (sparql) {
                        // The one SPARQL shape the extension understands, as the baseline filter
                        // it means; its page links are that filter's.
                        java.util.regex.Matcher select = SPARQL_TYPE_SELECT.matcher(new String(filterBytes, StandardCharsets.UTF_8));
                        if (!select.matches() || !ABSOLUTE_IRI.matcher(select.group(2)).matches()) {
                            status(request, response, callback, 400);
                            return;
                        }
                        ObjectNode equivalent = mapper.createObjectNode();
                        equivalent.putArray("type").add(select.group(2));
                        filterBytes = bytes(equivalent);
                    }
                }
                if (search) {
                    JsonNode filter;
                    try {
                        filter = filterBytes.length == 0 ? mapper.createObjectNode() : mapper.readTree(filterBytes);
                    } catch (Exception e) {
                        filter = broken(Defect.MALFORMED_QUERY_ACCEPTED) ? mapper.createObjectNode() : null;
                    }
                    if (filter == null || !filter.isObject()) {
                        status(request, response, callback, 400);
                        return;
                    }
                    int groups = 0;
                    List<List<String>> types = new ArrayList<>();
                    for (var field : (Iterable<java.util.Map.Entry<String, JsonNode>>) filter::fields) {
                        if (field.getKey().startsWith("@") && !broken(Defect.AT_MEMBERS_CONSTRAIN)) {
                            continue;
                        }
                        List<List<String>> parsed = groups(field.getValue());
                        if (parsed == null) {
                            status(request, response, callback, 400);
                            return;
                        }
                        groups += parsed.size();
                        if (field.getKey().equals("type")) {
                            types.addAll(parsed);
                        } else if (!parsed.isEmpty()) {
                            relationGroups.computeIfAbsent(field.getKey(), k -> new ArrayList<>()).addAll(parsed);
                        } else if (broken(Defect.EMPTY_KEYS_MATCH_NOTHING)) {
                            matchNothing = true;
                        }
                    }
                    if (groups > MAX_FILTER_GROUPS || filterBytes.length > MAX_FILTER) {
                        if (chose(Choice.COMPLEX_FILTERS_REFUSED_IN_TEXT)) {
                            response.setStatus(422);
                            response.getHeaders().put(HttpHeader.CONTENT_TYPE, "text/plain");
                            response.write(true, ByteBuffer.wrap("too many groups".getBytes(StandardCharsets.UTF_8)), callback);
                            return;
                        }
                        if (!broken(Defect.COMPLEX_FILTERS_NARROWED)) {
                            status(request, response, callback, 422);
                            return;
                        }
                        // Cut down to the first group, silently, and paged as that filter.
                        types = new ArrayList<>(types.subList(0, Math.min(types.size(), 1)));
                        relationGroups.clear();
                        ObjectNode narrowed = mapper.createObjectNode();
                        ArrayNode kept = narrowed.putArray("type");
                        types.forEach(g -> {
                            ArrayNode group = kept.addArray();
                            g.forEach(group::add);
                        });
                        filterBytes = bytes(narrowed);
                    }
                    typeGroups = types;
                }
                String accept = request.getHeaders().get("Accept");
                String mediaType = broken(Defect.SEARCH_IGNORES_ACCEPT) && search ? LWS_JSONLD : indexMediaType(accept);
                if (mediaType == null) {
                    status(request, response, callback, 406);
                    return;
                }
                if (search && mediaType.equals(LWS_JSONLD) && broken(Defect.SEARCH_PROFILE_DROPPED)) {
                    mediaType = LD_JSON;
                }
                // JSON-LD in the LWS profile, or the same document as plain JSON for a client that
                // prefers application/json: the response is negotiated, so it varies on Accept
                // (section 7.2).
                ObjectNode doc = mapper.createObjectNode();
                doc.put("@context", LWS_CONTEXT);
                ArrayNode items = mapper.createArrayNode();
                if (search) {
                    doc.put("type", "ContainerPage");
                    java.util.TreeMap<String, Set<String>> matches = new java.util.TreeMap<>();
                    readable(request, sparql && broken(Defect.EXTENSION_FORMAT_UNFILTERED), false)
                            .forEach((uri, types) -> matches.put(uri, types));
                    if (broken(Defect.UNINDEXED_RELATIONS_IGNORED)) {
                        // A relation no resource here has a target for is no constraint at all.
                        relationGroups.keySet().removeIf(rel -> matches.keySet().stream().noneMatch(uri -> {
                            String p = pathOf(request, uri);
                            Node n = p == null ? null : store.get(p);
                            return n != null && !relationTargets(uri, n, rel).isEmpty();
                        }));
                    }
                    final List<List<String>> typeFilter = typeGroups;
                    boolean nothing = matchNothing;
                    for (var e : matches.entrySet()) {
                        String matchPath = pathOf(request, e.getKey());
                        Node node = matchPath == null ? null : store.get(matchPath);
                        java.util.function.Predicate<List<String>> typeMatch = g -> g.stream().anyMatch(e.getValue()::contains)
                                || (broken(Defect.NATIVE_CLASSES_IGNORED) && g.stream().anyMatch(v -> v.startsWith(LWS_NS)));
                        boolean typesHold = broken(Defect.TYPE_GROUPS_ORED) && !typeFilter.isEmpty()
                                ? typeFilter.stream().anyMatch(typeMatch) : typeFilter.stream().allMatch(typeMatch);
                        boolean all = !nothing && typesHold
                                && relationGroups.entrySet().stream().allMatch(r -> {
                                    Set<String> targets = node == null ? Set.of() : relationTargets(e.getKey(), node, r.getKey());
                                    java.util.function.Predicate<List<String>> held = g -> g.stream().anyMatch(targets::contains);
                                    return broken(Defect.RELATION_GROUPS_ORED) ? r.getValue().stream().anyMatch(held)
                                            : r.getValue().stream().allMatch(held);
                                });
                        if (all) {
                            ObjectNode item = items.addObject();
                            item.put("id", e.getKey());
                            ArrayNode t = item.putArray("type");
                            e.getValue().stream()
                                    .filter(v -> v.startsWith(LWS_NS) || !chose(Choice.SEARCH_ITEMS_WITHOUT_DECLARED_TYPES))
                                    .forEach(v -> t.add(v.startsWith(LWS_NS) ? v.substring(LWS_NS.length()) : v));
                            // A result item "MAY include additional descriptive metadata (such as
                            // representations or modified)": the reference gives what a listing does.
                            if (node != null) {
                                boolean malformed = broken(Defect.SEARCH_ITEM_METADATA_MALFORMED);
                                item.put("modified", malformed ? "yesterday" : node.modified.toString());
                                if (!node.container && malformed) {
                                    item.put("representations", String.valueOf(node.contentType));
                                } else if (!node.container) {
                                    ObjectNode representation = item.putArray("representations").addObject();
                                    representation.put("format", node.contentType);
                                    representation.put("size", node.bytes == null ? 0 : node.bytes.length);
                                }
                            }
                            if (subject != null && broken(Defect.SEARCH_REMEMBERS_REVOKED)) {
                                searched.computeIfAbsent(subject, k -> ConcurrentHashMap.newKeySet()).add(e.getKey());
                            }
                            if (node != null && broken(Defect.SEARCH_NOT_SAFE)) {
                                Node holder = store.get(parentOf(matchPath));
                                if (holder != null) {
                                    holder.etag = newEtag();
                                }
                            }
                        }
                    }
                    if (items.isEmpty() && broken(Defect.NO_MATCH_IS_404)) {
                        status(request, response, callback, 404);
                        return;
                    }
                } else {
                    doc.put("type", "TypeIndex");
                    java.util.TreeSet<String> types = new java.util.TreeSet<>();
                    if (!broken(Defect.TYPE_INDEX_EMPTY) && (!broken(Defect.TYPE_INDEX_FOR_THE_OWNER_ONLY)
                            || java.util.Objects.equals(subject, storageOwner))) {
                        readable(request, false, chose(Choice.TYPE_INDEX_LAGS)).values().forEach(types::addAll);
                    }
                    // In pages, the LWS vocabulary's own ("https:") come before the tests' ("http:").
                    (chose(Choice.TYPE_INDEX_IN_PAGES) ? types.descendingSet() : types)
                            .forEach(v -> items.addObject().put("id", v));
                }
                if (!search || !chose(Choice.SEARCH_WITHOUT_A_COUNT)) {
                    doc.put("totalItems", items.size());
                }
                ArrayNode shown = items;
                if (!search && chose(Choice.TYPE_INDEX_IN_PAGES)) {
                    // Page 1 has the LWS vocabulary's types, and the others follow, PAGE_SIZE to a page.
                    int own = 0;
                    while (own < items.size() && items.get(own).path("id").asText().startsWith(LWS_NS)) {
                        own++;
                    }
                    int page = requestedPage(request);
                    int pages = 1 + (items.size() - own + PAGE_SIZE - 1) / PAGE_SIZE;
                    if (page < 1 || page > pages) {
                        status(request, response, callback, 404);
                        return;
                    }
                    String base = absolute(request, TYPE_INDEX) + "?page=";
                    response.getHeaders().add("Link", "<" + base + 1 + ">; rel=\"first\"");
                    if (page < pages) {
                        response.getHeaders().add("Link", "<" + base + (page + 1) + ">; rel=\"next\"");
                    }
                    int from = page == 1 ? 0 : own + (page - 2) * PAGE_SIZE;
                    int to = page == 1 ? own : Math.min(items.size(), from + PAGE_SIZE);
                    ArrayNode slice = mapper.createArrayNode();
                    for (int i = from; i < to; i++) {
                        slice.add(items.get(i));
                    }
                    shown = slice;
                }
                if (search) {
                    // PAGE_SIZE results a page, so the paging definition spans pages here.
                    int page = pageLink && !broken(Defect.SEARCH_PAGES_REPEAT) ? requestedPage(request) : 1;
                    int pages = pages(items.size(), PAGE_SIZE);
                    if (page < 1 || page > pages) {
                        if (!broken(Defect.UNKNOWN_PAGE_LINKS_ANSWERED)) {
                            status(request, response, callback,
                                    chose(Choice.ALTERED_PAGE_LINKS_ARE_BAD_REQUESTS) ? 400 : 404);
                            return;
                        }
                        page = 1;
                    }
                    String token = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(filterBytes);
                    String base = absolute(request, TYPE_SEARCH) + "?q=" + token + "&page=";
                    response.getHeaders().add("Link", "<" + base + 1 + ">; rel=\"first\"");
                    if (!pageLink) {
                        // RFC 10008 lets a QUERY response name a resource representing its results.
                        // lws10-index defines none, but one that is exposed "MUST subject it to the
                        // same authorization filtering on every access and MUST prevent its reuse
                        // across clients": the first page link is such a resource, since every GET
                        // of it re-runs the filter for whoever asks, and so it is named here.
                        response.getHeaders().put("Content-Location", base + 1);
                    }
                    if (page < pages) {
                        response.getHeaders().add("Link", "<" + base + (page + 1) + ">; rel=\"next\"");
                    }
                    ArrayNode slice = mapper.createArrayNode();
                    for (int i = 0; i < items.size(); i++) {
                        if (onPage(i, page, PAGE_SIZE)) {
                            slice.add(items.get(i));
                        }
                    }
                    shown = slice;
                }
                doc.set("items", shown);
                response.setStatus(200);
                response.getHeaders().put(HttpHeader.CONTENT_TYPE, mediaType);
                // authorization-filtered, so never to be reused for another client (section 8)
                boolean shareable = broken(Defect.INDEX_RESPONSES_SHAREABLE);
                if (!chose(Choice.INDEX_RESPONSES_MARKED_BY_VARY)) {
                    response.getHeaders().put(HttpHeader.CACHE_CONTROL, shareable ? "public, max-age=60" : "private, no-store");
                }
                response.getHeaders().put(HttpHeader.VARY, shareable ? "Accept"
                        : search && broken(Defect.SEARCH_VARY_WITHOUT_ACCEPT) ? "Authorization" : "Authorization, Accept");
                send(response, callback, bytes(doc), !method.equals("HEAD"));
            }

            /** A key's value as CNF groups, or null when it breaks the grammar (section 7.2). */
            private List<List<String>> groups(JsonNode value) {
                boolean lenient = broken(Defect.FILTER_GRAMMAR_UNCHECKED);
                if (!value.isArray()) {
                    // A lenient parser takes a lone string for a one-element array.
                    return lenient && value.isTextual() ? List.of(List.of(value.asText())) : lenient ? List.of() : null;
                }
                List<List<String>> out = new ArrayList<>();
                for (JsonNode element : value) {
                    List<String> group = new ArrayList<>();
                    if (element.isTextual()) {
                        group.add(element.asText());
                    } else if (element.isArray() && !element.isEmpty()) {
                        for (JsonNode member : element) {
                            if (!member.isTextual()) {
                                if (lenient) {
                                    continue;
                                }
                                return null;
                            }
                            group.add(member.asText());
                        }
                    } else if (lenient) {
                        continue;
                    } else {
                        return null;
                    }
                    if (!lenient && !group.stream().allMatch(v -> ABSOLUTE_IRI.matcher(v).matches())) {
                        return null;
                    }
                    if (out.contains(group) && broken(Defect.DUPLICATE_GROUPS_REFUSED)) {
                        return null;
                    }
                    if (!group.isEmpty() && !out.contains(group)) {
                        out.add(group);
                    }
                }
                return out;
            }

            /**
             * Every resource the client may read now, with its types; with {@code anyone}, every
             * resource, read or not, which is what a broken extension does. {@code late} leaves out what is
             * younger than an hour, as an index does that has not caught up.
             */
            private java.util.Map<String, Set<String>> readable(Request request, boolean anyone, boolean late) {
                java.util.Map<String, Set<String>> out = new java.util.HashMap<>();
                Instant settled = Instant.now().minus(late ? java.time.Duration.ofHours(1) : traps.indexLag());
                Set<String> remembered = subject == null ? Set.of() : searched.getOrDefault(subject, Set.of());
                store.forEach((path, node) -> {
                    // The decoy is a trap for listings, not for the index; a write the index has
                    // not caught up with yet (Traps#indexLag) is left out, never shown stale.
                    if (isDecoy(path) || node.indexed.isAfter(settled)) {
                        return;
                    }
                    String uri = absolute(request, path);
                    if (anyone || authMode != AuthMode.SECURED || allowed("read", node, uri, subject, client)
                            || remembered.contains(uri)) {
                        Set<String> types = new LinkedHashSet<>();
                        types.add(LWS_NS + (node.container ? "Container" : "DataResource"));
                        Set<String> declared = new LinkedHashSet<>(node.declaredTypes);
                        if (broken(Defect.LINK_TYPES_NOT_INDEXED)) {
                            declared.removeAll(node.linkTypes);
                        }
                        if (broken(Defect.CONTENT_TYPES_NOT_INDEXED)) {
                            declared.retainAll(node.linkTypes);
                        }
                        types.addAll(declared);
                        out.put(uri, types);
                    }
                });
                ghostIndex.forEach(out::putIfAbsent);
                return out;
            }

            private static String queryParam(Request request, String name) {
                String query = request.getHttpURI().getQuery();
                if (query == null) {
                    return null;
                }
                for (String param : query.split("&")) {
                    if (param.startsWith(name + "=")) {
                        return param.substring(name.length() + 1);
                    }
                }
                return null;
            }

            /**
             * The media type these services answer an Accept with, in the order of its q values:
             * JSON-LD in the LWS profile, the default every server produces, for application/ld+json
             * (unless it names another profile only), application/lws+json (its media type before
             * the 23 November 2026 draft) or a wildcard; or the same document as plain JSON for
             * application/json. Null when Accept admits neither, which is a 406.
             */
            private String indexMediaType(String accept) {
                if (accept == null || accept.isBlank()) {
                    return LWS_JSONLD;
                }
                List<String[]> ranges = new ArrayList<>();
                for (String range : accept.split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)")) {
                    String[] parts = range.split(";(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)");
                    String type = parts[0].trim().toLowerCase(Locale.ROOT);
                    double q = 1;
                    String profile = null;
                    for (int i = 1; i < parts.length; i++) {
                        String[] param = parts[i].split("=", 2);
                        String name = param[0].trim().toLowerCase(Locale.ROOT);
                        String value = param.length < 2 ? "" : param[1].trim().replaceAll("^\"|\"$", "");
                        if (name.equals("q")) {
                            try {
                                q = Double.parseDouble(value);
                            } catch (NumberFormatException e) {
                                q = 0;
                            }
                        } else if (name.equals("profile")) {
                            profile = value;
                        }
                    }
                    if (q > 0) {
                        ranges.add(new String[] {type, profile, Double.toString(q)});
                    }
                }
                ranges.sort(java.util.Comparator.comparingDouble((String[] r) -> -Double.parseDouble(r[2])));
                for (String[] r : ranges) {
                    if (r[1] != null && !List.of(r[1].split("\\s+")).contains(LWS_PROFILE)) {
                        continue;
                    }
                    switch (r[0]) {
                        case LD_JSON, LEGACY_LWS_JSON, "*/*", "application/*" -> {
                            return LWS_JSONLD;
                        }
                        case "application/json" -> {
                            return "application/json";
                        }
                        default -> {
                        }
                    }
                }
                return null;
            }
        }

        // ---- notification delivery ----

        /**
         * Tells every subscriber whose topic covers {@code path} that it changed (section 10.2.3):
         * a topic covers itself and, for a container, everything inside it (10.3.2). A subscriber
         * that may not read the resource now hears nothing (10.3.3): that is decided here, at
         * the event, which for a Delete is before the resource is gone. The broken twin, which
         * forbids nothing, tells everyone.
         *
         * @param relation {@code target} for a Create, {@code origin} for a Delete, else null
         */
        private void announce(Request request, String type, String path, Node node, String relation, String related) {
            String uri = absolute(request, path);
            for (Subscription s : subscriptions.values()) {
                if (!covers(request, s, uri, path) || !hears(s, node, uri)) {
                    continue;
                }
                ObjectNode activity = activity(type, uri, node);
                if (broken(Defect.ACTOR_DISCLOSED)) {
                    Object actor = request.getAttribute(SUBJECT_ATTRIBUTE);
                    activity.put("actor", actor == null ? FOAF_AGENT : actor.toString());
                }
                if (relation != null) {
                    activity.put(relation, absolute(request, related));
                }
                deliver(request, s.inbox(), activity, s.id());
                if (traps.extensions() && type.equals("Create")) {
                    // "Other activity types MAY also be supported": the new member is announced as
                    // added to its container too, as Activity Streams' Add has it.
                    ObjectNode add = activity("Add", uri, node);
                    add.put("target", absolute(request, related));
                    deliver(request, s.inbox(), add, s.id());
                }
            }
        }

        /**
         * Tells every subscriber whose topic covered the moved resource before the move, or covers
         * it now, with one Move activity (section 9.6, "Notifications"): its origin the container
         * the resource left, its target the one it joined.
         */
        private void announceMove(Request request, String was, String path, Node node, String origin, String target,
                                  Set<String> before) {
            String uri = absolute(request, path);
            for (Subscription s : subscriptions.values()) {
                if ((!before.contains(s.id()) && !covers(request, s, uri, path)) || !hears(s, node, uri)) {
                    continue;
                }
                if (chose(Choice.MOVES_ANNOUNCED_AS_DELETE_AND_CREATE)) {
                    ObjectNode left = activity("Delete", absolute(request, was), node);
                    left.put("origin", absolute(request, origin));
                    deliver(request, s.inbox(), left, s.id());
                    ObjectNode joined = activity("Create", uri, node);
                    joined.put("target", absolute(request, target));
                    deliver(request, s.inbox(), joined, s.id());
                    continue;
                }
                ObjectNode activity = activity("Move", uri, node);
                if (!chose(Choice.MOVES_ANNOUNCED_WITHOUT_CONTAINERS)) {
                    boolean reversed = broken(Defect.MOVE_NAMES_CONTAINERS_REVERSED);
                    activity.put("origin", absolute(request, reversed ? target : origin));
                    activity.put("target", absolute(request, reversed ? origin : target));
                }
                deliver(request, s.inbox(), activity, s.id());
            }
        }

        /** The subscriptions whose topic covers {@code path} where it is now. */
        private Set<String> covering(Request request, String path) {
            String uri = absolute(request, path);
            Set<String> out = new java.util.HashSet<>();
            subscriptions.values().forEach(s -> {
                if (covers(request, s, uri, path)) {
                    out.add(s.id());
                }
            });
            return out;
        }

        /** Whether a topic of {@code s} is the resource, or a container it is in: containment, not URI prefixes. */
        private boolean covers(Request request, Subscription s, String uri, String path) {
            return s.topics().stream().anyMatch(t -> {
                if (t.equals(uri)) {
                    return true;
                }
                if (!t.endsWith("/") && broken(Defect.TOPICS_COVER_SIBLINGS)) {
                    String topicPath = pathOf(request, t);
                    return topicPath != null && parentOf(topicPath).equals(parentOf(path));
                }
                String topic = t.endsWith("/") ? pathOf(request, t) : null;
                if (topic != null && broken(Defect.TOPICS_SHALLOW)) {
                    return parentOf(path).equals(topic);
                }
                return topic != null && inside(path, topic);
            });
        }

        /** Whether the subscriber may read the resource now, or the broken twin tells everyone. */
        private boolean hears(Subscription s, Node node, String uri) {
            return authMode != AuthMode.SECURED || deliverToAnyone || allowed("read", node, uri, s.subscriber(), s.client());
        }

        private ObjectNode activity(String type, String uri, Node node) {
            ObjectNode activity = mapper.createObjectNode();
            activity.putArray("type").add(type);
            ObjectNode object = activity.putObject("object");
            object.put("id", uri);
            object.putArray("type").add(node.container ? "Container" : "DataResource");
            return activity;
        }

        /**
         * POSTs one Notification envelope around {@code activity} to {@code inbox}: lws+json with
         * the LWS and Activity Streams contexts, the storage, and an id and published time on the
         * activity (section 10.2). No actor: "The actor property SHOULD be omitted by default."
         */
        /**
         * Sends one notification. The webhook suite lets a server retry a failed delivery and
         * deactivate a subscription after repeated failures (both MAY), and the reference does
         * both: a 5xx or an unreachable inbox is tried up to DELIVERY_ATTEMPTS times, re-signed
         * each time; 410 Gone deactivates the subscription at once, and MAX_DELIVERY_FAILURES
         * failed deliveries in a row do too. {@code subscription} is null for a notification
         * that is not a subscription's (an access request's).
         */
        private void deliver(Request request, String inbox, ObjectNode activity, String subscription) {
            activity.put("id", "urn:uuid:" + UUID.randomUUID());
            activity.put("published", DateTimeFormatter.ISO_INSTANT.format(Instant.now().truncatedTo(ChronoUnit.SECONDS)));
            String storage = absolute(request, STORAGE_PATH);
            String foreignKeys = absolute(request, FOREIGN_KEYS);
            if (batching && subscription != null) {
                // Every activity of a subscription within BATCH_WINDOW goes out in one envelope,
                // its activity an array (section 9.2.4, a MAY).
                if (broken(Defect.BATCHED_ACTIVITIES_MALFORMED)) {
                    activity.remove("id");
                    activity.remove("published");
                }
                String key = subscription + ' ' + inbox;
                boolean opened;
                synchronized (batches) {
                    ArrayNode open = batches.get(key);
                    opened = open == null;
                    if (opened) {
                        open = mapper.createArrayNode();
                        batches.put(key, open);
                    }
                    open.add(activity);
                }
                if (opened) {
                    java.util.concurrent.CompletableFuture.delayedExecutor(BATCH_WINDOW.toMillis(),
                            java.util.concurrent.TimeUnit.MILLISECONDS).execute(() -> {
                                ArrayNode batch;
                                synchronized (batches) {
                                    batch = batches.remove(key);
                                }
                                send(storage, foreignKeys, inbox, batch, subscription);
                            });
                }
                return;
            }
            if (chose(Choice.DELIVERIES_TAKE_A_WHILE) && subscription != null) {
                java.util.concurrent.CompletableFuture.delayedExecutor(A_WHILE.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS)
                        .execute(() -> send(storage, foreignKeys, inbox, activity, subscription));
                return;
            }
            send(storage, foreignKeys, inbox, activity, subscription);
        }

        /** Sends one Notification envelope around {@code activity}, an activity or a batch of them, to {@code inbox}. */
        private void send(String storage, String foreignKeys, String inbox, JsonNode activity, String subscription) {
            ObjectNode envelope = mapper.createObjectNode();
            envelope.putArray("@context").add(LWS_CONTEXT).add(AS_CONTEXT);
            envelope.put("type", "Notification");
            if (!broken(Defect.ENVELOPE_WITHOUT_STORAGE)) {
                envelope.put("storage", storage);
            }
            envelope.set("activity", activity);
            try {
                URI target = URI.create(inbox);
                if (!deliveryGuard.test(target)) {
                    return;
                }
                byte[] body = bytes(envelope);
                Fault forgery = nextForgery();
                String keyid = forgery == Fault.FORGED_KEYID_WITHOUT_FRAGMENT || broken(Defect.KEYID_WITHOUT_FRAGMENT) ? storage
                        : forgery == Fault.FORGED_FOREIGN_KEY_DOCUMENT ? foreignKeys + "#notify-key"
                        : storage + "#notify-key";
                attempt(target, body, keyid, subscription, 1, forgery);
            } catch (RuntimeException e) {
                // best-effort: an inbox that cannot be reached loses the notification
            }
        }

        private void attempt(URI target, byte[] body, String keyid, String subscription, int attempt, Fault forgery) {
            com.nimbusds.jose.jwk.ECKey key = forgery == Fault.FORGED_UNPUBLISHED_KEY || deliverToAnyone ? unpublishedKey
                    : forgery == Fault.FORGED_FOREIGN_KEY_DOCUMENT ? foreignKey
                    : chose(Choice.SIGNS_WITH_A_P384_MULTIKEY) ? p384Key : signingKey;
            Signed signed = sign(target, body, keyid, key);
            byte[] sent = body;
            if (forgery == Fault.FORGED_ALTERED_BODY) {
                // Altered after signing: the Content-Digest and the signature are the original's.
                String text = new String(body, StandardCharsets.UTF_8);
                sent = (text.substring(0, text.lastIndexOf('}')) + ",\"summary\":\"altered after it was signed\"}")
                        .getBytes(StandardCharsets.UTF_8);
            }
            Map<String, String> headers = new LinkedHashMap<>();
            headers.put("Content-Type", broken(Defect.DELIVERIES_AS_PLAIN_JSON) ? "application/json" : LWS_JSONLD);
            headers.put("Content-Digest", signed.contentDigest());
            if (!broken(Defect.DELIVERIES_UNSIGNED)) {
                headers.put("Signature-Input", signed.signatureInput());
                headers.put("Signature", signed.signature());
            }
            courier.send(new Delivery(target, headers, sent, forgery)).whenComplete((answered, error) -> {
                int status = answered == null ? 0 : answered;
                if (status / 100 == 2) {
                    if (subscription != null) {
                        deliveryFailures.remove(subscription);
                    }
                    return;
                }
                if (broken(Defect.SUBSCRIPTIONS_NEVER_DEACTIVATED)) {
                    return;
                }
                boolean retryable = (status == 0 || status / 100 == 5) && !broken(Defect.DELIVERIES_NOT_RETRIED);
                if (retryable && attempt < DELIVERY_ATTEMPTS) {
                    java.util.concurrent.CompletableFuture.delayedExecutor(1, java.util.concurrent.TimeUnit.SECONDS)
                            .execute(() -> attempt(target, body, keyid, subscription, attempt + 1, forgery));
                    return;
                }
                if (subscription == null) {
                    return;
                }
                int failures = deliveryFailures.computeIfAbsent(subscription,
                        k -> new java.util.concurrent.atomic.AtomicInteger()).incrementAndGet();
                if (status == 410 || failures >= MAX_DELIVERY_FAILURES) {
                    subscriptions.remove(subscription);
                    deliveryFailures.remove(subscription);
                }
            });
        }

        private record Signed(String contentDigest, String signatureInput, String signature) {
        }

        /**
         * An RFC 9421 signature over the components the webhook suite requires (@method, @scheme,
         * @authority, @path, content-type, content-digest), with created and keyid, ES256 or ES384.
         */
        private Signed sign(URI target, byte[] body, String keyid, com.nimbusds.jose.jwk.ECKey key) {
            try {
                String digest = "sha-256=:" + java.util.Base64.getEncoder().encodeToString(
                        java.security.MessageDigest.getInstance("SHA-256").digest(body)) + ":";
                boolean digested = !broken(Defect.SIGNATURE_OMITS_DIGEST);
                boolean p384 = com.nimbusds.jose.jwk.Curve.P_384.equals(key.getCurve());
                String params = "(\"@method\" \"@scheme\" \"@authority\" \"@path\" \"content-type\""
                        + (digested ? " \"content-digest\")" : ")")
                        + ";created=" + Instant.now().getEpochSecond() + ";keyid=\"" + keyid + "\""
                        + (chose(Choice.SIGNS_WITH_A_BLS_MULTIKEY) ? "" : ";alg=\"" + (p384 ? "ecdsa-p384-sha384" : "ecdsa-p256-sha256") + "\"");
                String path = target.getRawPath() == null || target.getRawPath().isEmpty() ? "/" : target.getRawPath();
                String base = "\"@method\": POST\n\"@scheme\": " + target.getScheme() + "\n\"@authority\": "
                        + target.getRawAuthority() + "\n\"@path\": " + path + "\n\"content-type\": " + LWS_JSONLD
                        + (digested ? "\n\"content-digest\": " + digest : "") + "\n\"@signature-params\": " + params;
                java.security.Signature s = java.security.Signature.getInstance(
                        p384 ? "SHA384withECDSAinP1363Format" : "SHA256withECDSAinP1363Format");
                s.initSign(key.toECPrivateKey());
                s.update(base.getBytes(StandardCharsets.UTF_8));
                String signature = ":" + java.util.Base64.getEncoder().encodeToString(s.sign()) + ":";
                boolean gateway = chose(Choice.SIGNED_BY_A_GATEWAY_TOO);
                return new Signed(digest, (gateway ? "gateway=(\"@method\" \"content-digest\");created="
                        + Instant.now().getEpochSecond() + ";keyid=\"https://gateway.invalid/keys#edge\", " : "") + "sig1=" + params,
                        (gateway ? "gateway=:Z2F0ZXdheQ==:, " : "") + "sig1=" + signature);
            } catch (Exception e) {
                throw new IllegalStateException("cannot sign a delivery", e);
            }
        }

        // ---- subscriptions ----

        /**
         * The NotificationService (section 10.3). POST creates a subscription from an
         * application/lws+json request whose type is one advertised, whose topic is a non-empty
         * array of URIs, and, as a WebhookSubscription, an inbox URI. The subscriber must be able
         * to read every topic, or the request is refused. Its subscriber and the storage owner may
         * read and cancel it.
         */
        private void subscriptions(Request request, Response response, Callback callback, String path,
                                   String method, String subject, String client) throws Exception {
            boolean secured = authMode == AuthMode.SECURED;
            String id = path.substring(SUBSCRIPTIONS.length());
            if (id.isEmpty()) {
                if (method.equals("GET") || method.equals("HEAD")) {
                    if (secured && subject == null) {
                        challenge(request, response, callback, null);
                        return;
                    }
                    listSubscriptions(request, response, callback, subject, method.equals("GET"));
                    return;
                }
                if (!method.equals("POST")) {
                    methodNotAllowed(request, response, callback, "GET, HEAD, POST");
                    return;
                }
                if (secured && subject == null) {
                    challenge(request, response, callback, null);
                    return;
                }
                subscribe(request, response, callback, subject, client);
                return;
            }
            Subscription sub = subscriptions.get(id);
            boolean mine = sub != null && (!secured || (subject != null
                    && (subject.equals(sub.subscriber()) || subject.equals(storageOwner))));
            if (!mine) {
                // A subscription discloses its topics and inbox; to anyone else it does not exist.
                if (secured && subject == null) {
                    challenge(request, response, callback, null);
                } else {
                    status(request, response, callback, 404);
                }
                return;
            }
            switch (method) {
                case "GET", "HEAD" -> {
                    response.setStatus(200);
                    response.getHeaders().put(HttpHeader.CONTENT_TYPE, LWS_JSONLD);
                    send(response, callback, bytes(subscriptionDocument(request, sub)), method.equals("GET"));
                }
                case "DELETE" -> {
                    if (chose(Choice.CANCELLATIONS_TAKE_A_MOMENT)) {
                        java.util.concurrent.CompletableFuture.delayedExecutor(A_MOMENT.toMillis(),
                                java.util.concurrent.TimeUnit.MILLISECONDS).execute(() -> subscriptions.remove(id));
                        status(request, response, callback, 202);
                        return;
                    }
                    if (!broken(Defect.CANCELLED_SUBSCRIPTIONS_KEPT)) {
                        subscriptions.remove(id);
                    }
                    status(request, response, callback, 204);
                }
                default -> methodNotAllowed(request, response, callback, "GET, HEAD, DELETE");
            }
        }

        private void subscribe(Request request, Response response, Callback callback, String subject, String client)
                throws Exception {
            // "The request body MUST use the application/ld+json; profile="https://www.w3.org/ns/lws/v1"
            // media type [JSON-LD11] and conform to the LWS profile."
            String contentType = request.getHeaders().get("Content-Type");
            if (!jsonLdBody(contentType)) {
                status(request, response, callback, 415);
                return;
            }
            JsonNode body;
            try (InputStream in = Content.Source.asInputStream(request)) {
                body = mapper.readTree(in.readAllBytes());
            } catch (Exception e) {
                status(request, response, callback, 400);
                return;
            }
            // type and topic are REQUIRED, type one of the advertised subscription types, topic an
            // array of URIs; a WebhookSubscription also needs the inbox it delivers to.
            JsonNode topic = body == null ? null : body.path("topic");
            boolean unchecked = broken(Defect.SUBSCRIPTION_REQUESTS_UNCHECKED);
            if (body == null || !body.isObject() || !isUri(body.path("inbox"))
                    || (!unchecked && (!WEBHOOK.equals(body.path("type").asText(null)) || !topic.isArray() || topic.isEmpty()))) {
                status(request, response, callback, 400);
                return;
            }
            if (broken(Defect.EXPIRES_REFUSED) && body.has("expires")) {
                status(request, response, callback, 400);
                return;
            }
            List<String> topics = new ArrayList<>();
            for (JsonNode t : topic.isArray() ? topic : List.<JsonNode>of()) {
                if (!isUri(t)) {
                    status(request, response, callback, 400);
                    return;
                }
                topics.add(t.asText());
            }
            // "If a subscriber does not have the equivalent of read access to all resources
            // listed in the topic array, the server MUST reject the subscription request." The
            // broken twin forbids nothing, so it subscribes anyone to anything.
            if (authMode == AuthMode.SECURED && !broken(Defect.SUBSCRIBE_WITHOUT_READ_CHECK)) {
                for (String t : topics) {
                    String topicPath = pathOf(request, t);
                    Node node = topicPath == null ? null : store.get(topicPath);
                    if (node == null || !allowed("read", node, t, subject, client)) {
                        status(request, response, callback, 403);
                        return;
                    }
                }
            }
            if (chose(Choice.SUBSCRIPTIONS_OF_A_DAY_AT_MOST) && body.has("expires")
                    && !Instant.parse(body.path("expires").asText()).isBefore(Instant.now().plus(java.time.Duration.ofDays(1)))) {
                status(request, response, callback, 400);
                return;
            }
            if (chose(Choice.OWN_INBOX_REFUSED) && body.path("inbox").asText().startsWith(absolute(request, "/"))) {
                status(request, response, callback, 400);
                return;
            }
            if (chose(Choice.ONLY_THE_OWNER_SUBSCRIBES) && !java.util.Objects.equals(subject, storageOwner)) {
                status(request, response, callback, 403);
                return;
            }
            String id = UUID.randomUUID().toString();
            Subscription sub = new Subscription(id, subject, client, List.copyOf(topics), body.path("inbox").asText(),
                    body.path("expires").isTextual() ? body.path("expires").asText() : null);
            subscriptions.put(id, sub);
            response.setStatus(201);
            response.getHeaders().put(HttpHeader.LOCATION, absolute(request, SUBSCRIPTIONS + id));
            // "The response to a successful subscription creation request MUST use the
            // application/ld+json; profile="https://www.w3.org/ns/lws/v1" media type"
            response.getHeaders().put(HttpHeader.CONTENT_TYPE,
                    broken(Defect.SUBSCRIPTION_ANSWERED_AS_JSON) ? "application/json" : LWS_JSONLD);
            response.write(true, ByteBuffer.wrap(bytes(subscriptionDocument(request, sub))), callback);
        }

        /**
         * The webhook suite's subscription listing: the caller's active subscriptions (all of them
         * for the storage owner) as an LWS container whose members are the subscription URLs.
         */
        private void listSubscriptions(Request request, Response response, Callback callback, String subject,
                                       boolean withBody) {
            boolean owner = authMode != AuthMode.SECURED || (subject != null && subject.equals(storageOwner));
            ObjectNode root = mapper.createObjectNode();
            root.put("@context", LWS_CONTEXT);
            root.put("id", absolute(request, SUBSCRIPTIONS));
            root.put("type", "Container");
            ArrayNode items = root.putArray("items");
            subscriptions.values().stream()
                    .filter(s -> !broken(Defect.SUBSCRIPTIONS_UNLISTED))
                    .filter(s -> owner || (subject != null && subject.equals(s.subscriber())))
                    .map(Subscription::id).sorted()
                    .forEach(id -> {
                        ObjectNode item = items.addObject();
                        item.put("id", absolute(request, SUBSCRIPTIONS + id));
                        item.put("type", "DataResource");
                        item.putArray("representations").addObject().put("format", LWS_JSONLD);
                    });
            root.put("totalItems", items.size());
            response.setStatus(200);
            response.getHeaders().put(HttpHeader.CONTENT_TYPE, LWS_JSONLD);
            response.getHeaders().add("Link", "<" + LWS_NS + "Container>; rel=\"type\"");
            send(response, callback, bytes(root), withBody);
        }

        /** The subscription response: type and subscription are REQUIRED; topic and inbox echo the request. */
        private ObjectNode subscriptionDocument(Request request, Subscription sub) {
            ObjectNode doc = mapper.createObjectNode();
            doc.putArray("@context").add(LWS_CONTEXT);
            doc.put("type", broken(Defect.SUBSCRIPTION_MISTYPED) ? "Subscription" : WEBHOOK);
            doc.put("subscription", absolute(request, SUBSCRIPTIONS + sub.id()));
            ArrayNode topics = doc.putArray("topic");
            sub.topics().forEach(topics::add);
            doc.put("inbox", sub.inbox());
            if (sub.expires() != null) {
                doc.put("expires", sub.expires());
            }
            return doc;
        }

        private static boolean isUri(JsonNode v) {
            return v.isTextual() && v.asText().matches("^[A-Za-z][A-Za-z0-9+.-]*:.+");
        }

        /**
         * The access grant service or the access request service (section 11): an LWS
         * container of the grants or requests made through it. Only the storage owner may grant
         * access or read what was granted; any authenticated agent may ask for access, and may
         * read and withdraw its own requests.
         */
        private final class Registry {

            private final boolean grantsService;
            private final String base;
            private final ConcurrentMap<String, Record> records;
            private final String type;

            Registry(boolean grantsService) {
                this.grantsService = grantsService;
                this.base = grantsService ? GRANTS : REQUESTS;
                this.records = grantsService ? grants : requests;
                this.type = grantsService ? "AccessGrant" : "AccessRequest";
            }

            void handle(Request request, Response response, Callback callback, String path, String method,
                        String subject) throws Exception {
                String id = path.substring(base.length());
                boolean secured = authMode == AuthMode.SECURED;
                boolean owner = !secured || (subject != null && subject.equals(storageOwner));
                if (id.isEmpty()) {
                    switch (method) {
                        case "GET", "HEAD" -> {
                            if (!owner) {
                                deny(request, response, callback, subject);
                                return;
                            }
                            container(request, response, callback, method.equals("GET"));
                        }
                        case "POST" -> {
                            if (secured && (subject == null || (grantsService && !owner))) {
                                deny(request, response, callback, subject);
                                return;
                            }
                            create(request, response, callback, subject);
                        }
                        default -> methodNotAllowed(request, response, callback, "GET, HEAD, POST");
                    }
                    return;
                }
                Record record = records.get(id);
                if (record == null) {
                    if (secured && subject == null) {
                        challenge(request, response, callback, null);
                    } else {
                        status(request, response, callback, 404);
                    }
                    return;
                }
                boolean mine = owner || (subject != null && subject.equals(record.author()));
                if (!mine) {
                    deny(request, response, callback, subject);
                    return;
                }
                switch (method) {
                    case "GET", "HEAD" -> {
                        ObjectNode document = record.document();
                        if (broken(Defect.GRANT_READ_BACK_INCOMPLETE)) {
                            document = document.deepCopy();
                            document.remove("@context");
                            document.remove("storage");
                            document.remove("type");
                        }
                        if (chose(Choice.COLLECTIONS_OF_ONE_BARE)) {
                            document = document.deepCopy();
                            for (String name : List.of("action", "permission", "access", "type")) {
                                document.findParents(name).forEach(n -> bare(n, name));
                            }
                        }
                        response.setStatus(200);
                        response.getHeaders().put(HttpHeader.CONTENT_TYPE, LWS_JSONLD);
                        entityTag(response, record.etag());
                        response.getHeaders().add("Link", "<" + absolute(request, base) + ">; rel=\"up\"");
                        response.getHeaders().add("Link", storageLink(request));
                        send(response, callback, bytes(document), method.equals("GET"));
                    }
                    case "DELETE" -> {
                        if (!grantsService && broken(Defect.ACCESS_REQUESTS_NOT_CANCELLABLE)
                                || grantsService && chose(Choice.GRANTS_NOT_DELETABLE)) {
                            methodNotAllowed(request, response, callback, "GET, HEAD");
                            return;
                        }
                        records.remove(id);
                        if (grantsService && broken(Defect.SUBSCRIPTION_ENDED_ON_REVOCATION)) {
                            Set<String> covered = new java.util.HashSet<>();
                            record.policies().forEach(p -> {
                                covered.addAll(p.targets());
                                p.collections().forEach(c -> covered.add(c.sourceUri()));
                            });
                            subscriptions.values().removeIf(s -> s.topics().stream().anyMatch(covered::contains));
                        }
                        bump();
                        status(request, response, callback, 204);
                    }
                    default -> methodNotAllowed(request, response, callback, "GET, HEAD, DELETE");
                }
            }

            private void deny(Request request, Response response, Callback callback, String subject) {
                if (subject == null) {
                    challenge(request, response, callback, null);
                } else {
                    status(request, response, callback, 403);
                }
            }

            private void container(Request request, Response response, Callback callback, boolean withBody) {
                ObjectNode root = mapper.createObjectNode();
                root.put("@context", LWS_CONTEXT);
                root.put("id", absolute(request, base));
                boolean container = !broken(Defect.GRANT_SERVICE_NOT_A_CONTAINER);
                root.put("type", container ? "Container" : "Collection");
                ArrayNode items = root.putArray(container ? "items" : "member");
                records.keySet().stream().sorted().forEach(id -> {
                    ObjectNode item = items.addObject();
                    item.put("id", absolute(request, base + id));
                    item.put("type", "DataResource");
                    item.putArray("representations").addObject().put("format", LWS_JSONLD);
                });
                root.put("totalItems", items.size());
                response.setStatus(200);
                response.getHeaders().put(HttpHeader.CONTENT_TYPE, LWS_JSONLD);
                entityTag(response, grantsService ? grantsEtag : requestsEtag);
                if (container) {
                    response.getHeaders().add("Link", "<" + LWS_NS + "Container>; rel=\"type\"");
                }
                response.getHeaders().add("Link", storageLink(request));
                send(response, callback, bytes(root), withBody);
            }

            private void create(Request request, Response response, Callback callback, String subject)
                    throws Exception {
                JsonNode body;
                try (InputStream in = Content.Source.asInputStream(request)) {
                    body = mapper.readTree(in.readAllBytes());
                } catch (Exception e) {
                    status(request, response, callback, 400);
                    return;
                }
                if (body != null && body.isObject() && chose(Choice.INCOMPLETE_GRANTS_COMPLETED)) {
                    complete((ObjectNode) body, absolute(request, "/"), subject);
                }
                // The access data model: type, storage and access are REQUIRED, and an inbox,
                // when given, MUST be a URI. A document that breaks them is refused, since
                // storing it would serve a grant or request that does not conform.
                List<Policy> policies = body == null || !body.isObject() || !hasType(body.path("type"), type)
                        || !body.path("storage").isTextual()
                        || (body.has("inbox") && !isUri(body.path("inbox")))
                        ? null : chose(Choice.ACCESS_PROFILE_OF_ITS_OWN) ? null : policies(request, body.path("access"));
                if (policies == null || (broken(Defect.UNKNOWN_GRANT_PROPERTIES_REFUSED) && !java.util.Set.of(
                        "@context", "id", "type", "storage", "access", "inbox").containsAll(fieldNames(body)))
                        || broken(Defect.ACCESS_EXTENSIONS_REFUSED) && extended(body)) {
                    status(request, response, callback, 400);
                    return;
                }
                if (chose(Choice.GRANTS_REFUSED) && (grantsService || !java.util.Objects.equals(subject, storageOwner))) {
                    status(request, response, callback, 403);
                    return;
                }
                String id = UUID.randomUUID().toString();
                ObjectNode document = ((ObjectNode) body).deepCopy();
                document.put("id", absolute(request, base + id));
                records.put(id, new Record(id, document, grantsService ? policies : List.of(), subject, newEtag(),
                        chose(Choice.GRANTS_TAKE_A_WHILE) ? Instant.now().plus(A_WHILE)
                                : chose(Choice.GRANTS_TAKE_A_MOMENT) ? Instant.now().plus(A_MOMENT) : Instant.EPOCH));
                bump();
                // "When an inbox property is present on an access request or access grant, the server
                // SHOULD deliver notifications to that endpoint" (section 11.6).
                if (grantsService && body.path("inbox").isTextual() && !broken(Defect.GRANT_INBOX_IGNORED)) {
                    ObjectNode activity = mapper.createObjectNode();
                    activity.putArray("type").add("Create");
                    ObjectNode object = activity.putObject("object");
                    object.put("id", absolute(request, base + id));
                    object.putArray("type").add("AccessGrant");
                    deliver(request, body.path("inbox").asText(), activity, null);
                }
                response.setStatus(201);
                response.getHeaders().put(HttpHeader.LOCATION, absolute(request, base + id));
                callback.succeeded();
            }

            /** Writes the member {@code name} of {@code node} as its one element, if it is an array of one ({@link Choice#COLLECTIONS_OF_ONE_BARE}). */
            private static void bare(JsonNode node, String name) {
                if (node instanceof ObjectNode object && object.path(name).isArray() && object.path(name).size() == 1) {
                    object.set(name, object.path(name).get(0));
                }
            }

            /** Puts in what the sender left out and the storage can work out ({@link Choice#INCOMPLETE_GRANTS_COMPLETED}). */
            private void complete(ObjectNode body, String storage, String subject) {
                if (!body.has("type")) {
                    body.putArray("type").add(type);
                }
                if (!body.has("storage")) {
                    body.put("storage", storage);
                }
                if (body.has("inbox") && !isUri(body.path("inbox"))) {
                    body.remove("inbox");
                }
                for (JsonNode policy : body.path("access")) {
                    if (policy.isObject() && !policy.has("type")) {
                        ((ObjectNode) policy).putArray("type").add(grantsService ? "Agreement" : "Request");
                    }
                    for (JsonNode permission : policy.path("permission")) {
                        if (grantsService && permission.isObject() && !permission.has("assigner")) {
                            ((ObjectNode) permission).put("assigner", subject);
                        }
                    }
                }
            }

            private void bump() {
                if (grantsService) {
                    grantsEtag = newEtag();
                } else {
                    requestsEtag = newEtag();
                }
            }

            /**
             * The permissions of the ODRL policies in {@code access}, or null when they are malformed
             * (LWS ODRL Access Profile sections 4 to 10): each policy's type includes Agreement in a
             * grant and Request in a request, its profile is this profile, and its permission is a
             * non-empty collection; each permission has known actions, an assignee, an assigner in a
             * grant, and a target of URIs and asset collections of this storage's containers.
             */
            private List<Policy> policies(Request request, JsonNode access) {
                if (!access.isArray() || access.isEmpty()) {
                    return null;
                }
                List<Policy> out = new ArrayList<>();
                for (JsonNode p : access) {
                    if (!hasType(p.path("type"), grantsService ? "Agreement" : "Request")
                            || !ODRL_PROFILE.equals(p.path("profile").asText(null))
                            || (chose(Choice.POLICIES_WITHOUT_UID_REFUSED) && !isUri(p.path("uid")))
                            || !p.path("permission").isArray() || p.path("permission").isEmpty()) {
                        return null;
                    }
                    for (JsonNode perm : p.path("permission")) {
                        Policy permission = permission(request, perm);
                        if (permission == null) {
                            return null;
                        }
                        out.add(permission);
                    }
                }
                return out;
            }

            private Policy permission(Request request, JsonNode perm) {
                if (!perm.isObject()) {
                    return null;
                }
                List<Constraint> constraints = constraints(perm.path("constraint"), LEFT_OPERANDS);
                if (constraints == null) {
                    return null;
                }
                Set<String> actions = new LinkedHashSet<>();
                for (JsonNode a : perm.path("action").isArray() ? perm.path("action") : List.of(perm.path("action"))) {
                    if (!ACTIONS.contains(a.asText())) {
                        return null;
                    }
                    actions.add(a.asText());
                }
                String assignee = perm.path("assignee").asText("");
                // "In an access grant, this property is REQUIRED on every permission" (section 7).
                if (grantsService && !perm.path("assigner").isTextual()) {
                    return null;
                }
                JsonNode target = perm.path("target");
                Set<String> targets = new LinkedHashSet<>();
                List<AssetCollection> collections = new ArrayList<>();
                for (JsonNode t : target.isArray() ? target : List.of(target)) {
                    if (t.isTextual() && isUri(t)) {
                        targets.add(t.asText());
                    } else if (t.isObject() && hasType(t.path("type"), "AssetCollection") && t.path("source").isTextual()) {
                        String source = t.path("source").asText();
                        String path = pathOf(request, source);
                        List<Constraint> refinements = constraints(t.path("refinement"), REFINEMENT_OPERANDS);
                        if (path == null || refinements == null) {
                            return null;
                        }
                        collections.add(new AssetCollection(path, source, refinements));
                    } else {
                        return null;
                    }
                }
                if (actions.isEmpty() || (assignee.isEmpty() && !broken(Defect.GRANT_ASSIGNEE_NOT_REQUIRED)) || (targets.isEmpty() && collections.isEmpty())) {
                    return null;
                }
                return new Policy(Set.copyOf(actions), assignee, Set.copyOf(targets), List.copyOf(collections),
                        constraints);
            }

            /**
             * The constraint (or refinement) objects of a permission (or asset collection), or null
             * when they are malformed: each MUST have a leftOperand, an operator and a rightOperand,
             * and a leftOperand this profile does not define there is refused rather than silently
             * ignored.
             */
            private List<Constraint> constraints(JsonNode constraint, Set<String> leftOperands) {
                if (constraint.isMissingNode()) {
                    return List.of();
                }
                if (!constraint.isArray()) {
                    return null;
                }
                List<Constraint> out = new ArrayList<>();
                for (JsonNode c : constraint) {
                    String left = c.path("leftOperand").asText("");
                    String op = c.path("operator").asText("");
                    if (!leftOperands.contains(left) || !OPERATORS.contains(op) || !c.has("rightOperand")
                            || (left.equals("purpose") && broken(Defect.PURPOSE_CONSTRAINTS_REFUSED))
                            || (op.equals("isAnyOf") && chose(Choice.IS_ANY_OF_REFUSED))) {
                        return null;
                    }
                    if (chose(Choice.CLOSED_WINDOWS_REFUSED) && left.equals("dateTime") && op.startsWith("lt")
                            && Instant.parse(c.path("rightOperand").path("@value").asText()).isBefore(Instant.now())) {
                        return null;
                    }
                    out.add(new Constraint(left, op, c.get("rightOperand")));
                }
                return out;
            }

            /**
             * Whether an access document uses an extension the draft allows (Defect#ACCESS_EXTENSIONS_REFUSED):
             * a @context entry beside the LWS context and the profile's, or a type value beside the
             * required one, on the document or a policy.
             */
            private boolean extended(JsonNode body) {
                JsonNode context = body.path("@context");
                if (context.isObject()) {
                    return true;
                }
                for (JsonNode c : context.isArray() ? context : List.of(context)) {
                    if (!c.isTextual() || !(c.asText().equals(LWS_CONTEXT) || c.asText().equals(ODRL_CONTEXT))) {
                        return true;
                    }
                }
                if (body.path("type").isArray() && body.path("type").size() > 1) {
                    return true;
                }
                for (JsonNode p : body.path("access")) {
                    if (p.path("type").isArray() && p.path("type").size() > 1) {
                        return true;
                    }
                }
                return false;
            }

            private Set<String> fieldNames(JsonNode body) {
                Set<String> names = new LinkedHashSet<>();
                body.fieldNames().forEachRemaining(names::add);
                return names;
            }

            private boolean hasType(JsonNode type, String wanted) {
                for (JsonNode t : type.isArray() ? type : List.of(type)) {
                    if (t.asText().equals(wanted) || t.asText().equals(LWS_NS + wanted)) {
                        return true;
                    }
                }
                return false;
            }
        }
    }
}

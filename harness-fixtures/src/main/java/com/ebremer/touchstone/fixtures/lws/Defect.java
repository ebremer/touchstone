package com.ebremer.touchstone.fixtures.lws;

/**
 * A way to break the reference storage on purpose, so that the server self-test can show the
 * definitions catch it (DESIGN.md section 8, D-0017, D-0117).
 *
 * <p>Each defect is behaviour the drafts forbid, unlike a {@link RefLwsServer.Fault}, which is
 * behaviour a server may legally show. A storage {@linkplain RefLwsServer#inject injected} with one
 * is a broken twin: everything else about it is the compliant reference. The self-test runs, against
 * each twin, the definitions written to catch its defect, and expects every one of them to fail; it
 * also checks that every server definition is caught by some twin, so a test that could only ever
 * pass is noticed.
 *
 * <p>The comment on each constant names what the storage does wrong, not which tests notice.
 */
public enum Defect {

    // ---- conditional requests ----

    /** {@code If-None-Match} is ignored: a matching entity tag never yields 304. */
    IGNORES_IF_NONE_MATCH,
    /** Any {@code If-None-Match} yields 304, whether or not the entity tag still matches. */
    NOT_MODIFIED_FOR_ANY_TAG,
    /** {@code If-Modified-Since} is ignored: an unchanged resource never yields 304 for a date. */
    IGNORES_IF_MODIFIED_SINCE,
    /** {@code If-Unmodified-Since} is ignored: a resource changed since the date never yields 412. */
    IGNORES_IF_UNMODIFIED_SINCE,
    /** {@code If-Match} on a data resource or container is ignored: a stale entity tag never yields 412. */
    IGNORES_IF_MATCH,
    /** {@code If-Match} on a PATCH of a data resource is ignored, though PUT and DELETE honour it. */
    PATCH_IGNORES_IF_MATCH,
    /** A write honours If-Match alone: an {@code If-Unmodified-Since} or {@code If-None-Match} never yields 412. */
    WRITES_IGNORE_DATE_AND_NONE_MATCH,
    /** Replacing or patching a data resource leaves its entity tag as it was. */
    ETAG_UNCHANGED_BY_UPDATE,
    /** Deleting a member leaves its container's entity tag as it was. */
    CONTAINER_ETAG_UNCHANGED_BY_DELETE,

    // ---- containers ----

    /** A container's GET and HEAD carry no {@code ETag}. */
    CONTAINER_WITHOUT_ETAG,
    /** A 201 omits the server-managed {@code rel="up"} and {@code rel="linkset"} links. */
    CREATE_WITHOUT_SERVER_LINKS,
    /** A 201 omits {@code rel="type"}. */
    CREATE_WITHOUT_TYPE_LINK,
    /** The {@code Link} headers of a create are accepted, and the new resource's linkset has none of them. */
    CREATE_LINKS_NOT_KEPT,
    /** A PUT with {@code Prefer: set-linkset} says that it applied the preference, and changes the content alone. */
    COMBINED_UPDATE_CONTENT_ONLY,
    /** A PUT with {@code Prefer: set-linkset} adds its links to the linkset and leaves the client's earlier ones there. */
    COMBINED_UPDATE_ADDS_LINKS,
    /** A PUT without {@code Prefer: set-linkset} adds the links of its {@code Link} headers to the linkset. */
    CONTENT_UPDATE_ADDS_LINKS,
    /** A PUT without {@code Prefer: set-linkset} takes the client's links out of the linkset. */
    CONTENT_UPDATE_CLEARS_LINKS,
    /** A PATCH of the content without {@code Prefer: set-linkset} adds the links of its {@code Link} headers to the linkset. */
    CONTENT_PATCH_ADDS_LINKS,
    /** A PATCH of the content without {@code Prefer: set-linkset} takes the client's links out of the linkset. */
    CONTENT_PATCH_CLEARS_LINKS,
    /** A created resource exists but its container's listing never names it. */
    CREATED_NOT_LISTED,
    /** A deleted member still counts in its container's {@code totalItems}. */
    TOTAL_ITEMS_COUNTS_DELETED,
    /** A listing calls a contained container a DataResource. */
    LISTING_MISTYPES_CONTAINERS,
    /** A listing gives a data resource member no {@code representations}. */
    LISTING_WITHOUT_REPRESENTATIONS,
    /** A listing describes a member's JSON-LD representation, beside the stored one, without its size. */
    EXTRA_REPRESENTATIONS_UNSIZED,
    /** A listing describes a member's JSON-LD representation that a GET asking for JSON-LD does not get. */
    LISTS_UNSERVED_REPRESENTATION,
    /** A listing gives a member's declared types as bare names, not the URIs they were declared with. */
    LISTING_EXTRA_TYPES_NOT_URIS,
    /** A listing keeps describing a member in the media type it was created with after a PUT in another. */
    LISTING_KEEPS_FIRST_FORMAT,
    /** A read whose Prefer header names {@code lws#PreferLinkRelations} is refused with 400, not answered. */
    PREFER_LINK_RELATIONS_REFUSED,
    /** A container served as JSON-LD in the LWS profile says {@code application/ld+json} without the profile. */
    CONTAINER_PROFILE_DROPPED,
    /** Neither a container's representations nor the storage description carry {@code Vary: Accept}. */
    NO_VARY_ACCEPT,
    /** A Turtle data resource that is served also as JSON-LD carries no {@code Vary: Accept}. */
    CONVERTED_DATA_WITHOUT_VARY,
    /** Only the first media range of an {@code Accept} is considered: one the container cannot serve yields 406. */
    ACCEPT_WEIGHTS_IGNORED,
    /** HEAD responses carry no {@code Link} headers. */
    HEAD_WITHOUT_LINKS,
    /** A deleted resource stays in its container's listing. */
    DELETED_STILL_LISTED,
    /** A non-empty container is deleted without {@code Depth: infinity}, members and all. */
    DELETES_NON_EMPTY_CONTAINERS,
    /** A recursive DELETE removes the container and leaves what it held in place. */
    RECURSIVE_DELETE_ORPHANS_MEMBERS,
    /** A recursive DELETE checks the agent may delete the container only, not what it holds. */
    RECURSIVE_DELETE_UNCHECKED,
    /** A recursive DELETE removes what the agent may delete and then refuses the rest: it half-succeeds. */
    RECURSIVE_DELETE_PARTIAL,
    /** Every resource's {@code rel="up"} names the storage root, whatever container holds it. */
    UP_LINK_NAMES_STORAGE_ROOT,
    /** A container's JSON-LD names no {@code @context}. */
    LISTING_WITHOUT_CONTEXT,
    /** A container's Turtle leaves out {@code totalItems}, so it is not the RDF of its JSON-LD. */
    TURTLE_LISTING_INCOMPLETE,

    // ---- data resources ----

    /** A data resource is served as {@code application/octet-stream}, whatever it was stored as. */
    CONTENT_TYPE_LOST,
    /** A POST of bytes a container already holds answers with the existing resource instead of a new one. */
    SAME_BODY_SAME_RESOURCE,
    /** A {@code rel="linkset"} the client sends on create replaces the server's own. */
    CLIENT_LINKSET_LINK_HONOURED,
    /** {@code Range} is ignored: the whole representation is answered with 200. */
    RANGES_IGNORED,
    /** A data resource advertises no {@code Accept-Ranges}. */
    NO_ACCEPT_RANGES,
    /** A PUT answers 204 and changes nothing. */
    PUT_IGNORED,
    /** A JSON Patch on a JSON data resource is refused with 415. */
    JSON_PATCH_REFUSED,
    /** A JSON Patch applies operation by operation, keeping those before the one that fails. */
    PATCH_NOT_ATOMIC,
    /** A POST to a data resource is refused with 405 but no {@code Allow}. */
    METHOD_NOT_ALLOWED_WITHOUT_ALLOW,
    /** An error answers in plain text, not RFC 9457 problem details. */
    ERRORS_WITHOUT_PROBLEM_DETAILS,

    // ---- discovery ----

    /** A data resource's GET and HEAD carry no {@code rel="https://www.w3.org/ns/lws#storage"}. */
    STORAGE_LINK_MISSING_ON_DATA_RESOURCES,
    /** The storage description's {@code @context} names the LWS context only, not CID's first. */
    DESCRIPTION_WITHOUT_CID_CONTEXT,
    /** Without an {@code Accept}, the storage URI answers {@code application/json}. */
    DESCRIPTION_DEFAULTS_TO_JSON,
    /**
     * The storage description is served only as {@code application/lws+cid}, its media type before the
     * 23 November 2026 draft, and a request for {@code application/cid} alone gets the root container,
     * the {@code Accept} disregarded (RFC 9110 section 12.5.1), as lwsd 0.0.7 does (D-0125).
     */
    DESCRIPTION_ONLY_AS_LWS_CID,
    /** The storage root says it is a Storage, not a Container. */
    STORAGE_ROOT_NOT_A_CONTAINER,
    /** The storage description's service ids are bare fragments, not URIs. */
    DESCRIPTION_IDS_NOT_URIS,
    /** The StorageRoot service has no {@code conformsTo}, as before the 18 December 2026 draft. */
    STORAGE_ROOT_WITHOUT_CONFORMS_TO,
    /** The StorageRoot service's {@code conformsTo} names the core by the dated URI of a Working Draft, not its latest version's. */
    STORAGE_ROOT_NAMES_DATED_DRAFT,
    /** The NotificationService's {@code conformsTo} is the suite's URI as a string, not a set. */
    SERVICE_CONFORMS_TO_NOT_A_SET,
    /** The MoveResource capability's {@code conformsTo} holds a bare name, not a URI. */
    CAPABILITY_CONFORMS_TO_NOT_URIS,
    /** The type index and type search services have no {@code conformsTo}; the others keep theirs. */
    INDEX_SERVICES_WITHOUT_CONFORMS_TO,

    // ---- linksets ----

    /** A linkset is served as {@code application/json}. */
    LINKSET_SERVED_AS_JSON,
    /** A linkset, served as application/linkset or application/linkset+json as asked, carries no {@code Vary: Accept}. */
    LINKSET_WITHOUT_VARY,
    /** An unconditional linkset PATCH is refused with 412, not the 428 a server that requires a condition uses. */
    UNCONDITIONAL_LINKSET_PATCH_412,
    /** {@code If-Match} on a linkset is ignored. */
    LINKSET_IGNORES_IF_MATCH,
    /** A deleted resource's linkset is still served. */
    LINKSET_OUTLIVES_RESOURCE,
    /** A linkset is served only once its resource has been read, not as soon as it is created. */
    LINKSET_CREATED_LAZILY,
    /** An up link patched to a URI that is no container is kept, and served as a second {@code rel="up"}. */
    UP_LINK_FORGEABLE,
    /** A patch that leaves something other than a linkset document is stored as it is. */
    LINKSET_PATCH_UNCHECKED,
    /** A patch that leaves out the server's links is accepted, and the resource loses its up and type links. */
    SERVER_LINKS_DROPPED_BY_PATCH,
    /** A linkset patch answers 204 and changes nothing. */
    LINKSET_PATCH_DISCARDED,
    /** A patch may change a resource's {@code rel="type"}, a link the client may not modify. */
    TYPE_LINK_WRITABLE,
    /** A linkset carries no linkset, describedby or storage link: the read-only links are missing. */
    READ_ONLY_LINKS_MISSING,
    /** A patch may change or remove the linkset, describedby and storage links, which the client may not modify. */
    READ_ONLY_LINKS_WRITABLE,
    /** The storage root's linkset carries an up link. */
    ROOT_LINKSET_HAS_UP,
    /** The resource's own link context object is served without its anchor member. */
    LINKSET_CONTEXT_WITHOUT_ANCHOR,
    /** A resource's responses carry neither its describedby link nor the links a client stored in its linkset. */
    LINKSET_LINKS_NOT_IN_HEADERS,

    // ---- auxiliary description resources ----

    /** The describedby link names a description resource that is never served. */
    DESCRIPTION_RESOURCE_UNSERVED,
    /** A deleted resource's description resource is still served. */
    DESCRIPTION_OUTLIVES_RESOURCE,
    /** The storage description describes an ExposedMetadata capability whose properties is a string, not a set of IRIs. */
    EXPOSED_METADATA_MALFORMED,

    // ---- moving ----

    /** The MoveResource capability's appliesTo is a string and its preservesIdentifier a string. */
    MOVE_CAPABILITY_MALFORMED,
    /** A patch of the up link answers 204 and moves nothing. */
    MOVE_IGNORED,
    /** A move leaves the entity tags of both containers as they were. */
    MOVE_KEEPS_CONTAINER_ETAGS,
    /** A move leaves the totalItems of both containers as they were: the container left still counts the resource, the container joined does not. */
    MOVE_LEAVES_TOTALS,
    /** A moved resource loses the links its client gave it. */
    MOVE_DROPS_LINKS,
    /** A move to something that is no container, or away from every container, answers 204 and does nothing. */
    MOVE_ACCEPTS_ANY_DESTINATION,
    /** A moved container arrives empty: what it held is dropped. */
    MOVE_CONTAINER_LOSES_MEMBERS,
    /** A container can be moved into itself or into a container it holds. */
    MOVE_ALLOWS_CYCLES,
    /** Containers move although the MoveResource capability leaves them out. */
    CONTAINER_MOVES_WITHOUT_CAPABILITY,
    /** Resources move although the storage describes no MoveResource capability. */
    MOVES_WITHOUT_CAPABILITY,
    /** A move is not announced to subscribers. */
    MOVE_NOT_ANNOUNCED,
    /** A Move names the container joined as its origin and the container left as its target. */
    MOVE_NAMES_CONTAINERS_REVERSED,
    /** Moving a container checks the agent may delete the container only, not what it holds. */
    MOVE_CHECKS_ONLY_THE_CONTAINER,
    /** A container move the agent may not make for part of the subtree moves the container and leaves that part behind. */
    MOVE_APPLIED_PARTIALLY,
    /** A storage that gives moved resources new identifiers answers the move with 204, as one that keeps them would. */
    RENAMING_MOVE_ANSWERS_204,
    /** A storage that gives moved resources new identifiers answers 404 at the old ones. */
    OLD_IDENTIFIERS_FORGOTTEN,
    /** That storage redirects a moved resource's old identifier, but answers 404 at its linkset's old one. */
    OLD_LINKSETS_FORGOTTEN,
    /** A storage's 301 at a moved resource's old identifier is given to anyone, whoever may read the resource. */
    REDIRECTS_DISCLOSED,

    // ---- pagination ----

    /** The first page of a listing links to a previous page. */
    FIRST_PAGE_LINKS_BACK,
    /** Every page of a listing holds the first page's members. */
    PAGES_REPEAT_THE_FIRST,
    /** The last page of a listing links to a next page. */
    LAST_PAGE_LINKS_ON,
    /** {@code totalItems} counts the members on the page, not in the container. */
    TOTAL_ITEMS_PER_PAGE,

    // ---- notifications ----

    /** The NotificationService names no subscription types. */
    NOTIFICATION_SERVICE_WITHOUT_TYPES,
    /** The NotificationService's {@code conformsTo} names the core specification, not the webhook suite it offers. */
    NOTIFICATION_SERVICE_OMITS_SUITE,
    /** A subscription is answered as {@code application/json}. */
    SUBSCRIPTION_ANSWERED_AS_JSON,
    /** A subscription request without a type or topic, or of a type not advertised, is accepted. */
    SUBSCRIPTION_REQUESTS_UNCHECKED,
    /** A subscription is accepted whether or not the subscriber may read its topics. */
    SUBSCRIBE_WITHOUT_READ_CHECK,
    /** A Create is never announced. */
    CREATES_NOT_ANNOUNCED,
    /** An Update is never announced. */
    UPDATES_NOT_ANNOUNCED,
    /** A Delete is never announced. */
    DELETES_NOT_ANNOUNCED,
    /** Every delivered activity names the agent that caused it. */
    ACTOR_DISCLOSED,
    /** A Notification envelope names no storage. */
    ENVELOPE_WITHOUT_STORAGE,
    /** The activities of a batched notification carry no id and no published time. */
    BATCHED_ACTIVITIES_MALFORMED,
    /** A container topic covers its members but nothing inside its subcontainers. */
    TOPICS_SHALLOW,
    /** A data resource topic covers every resource in the same container. */
    TOPICS_COVER_SIBLINGS,
    /** A grant with an inbox is never announced there. */
    GRANT_INBOX_IGNORED,
    /** Revoking a grant ends every subscription whose topic names a resource the grant covered, though its subscriber still reads the others. */
    SUBSCRIPTION_ENDED_ON_REVOCATION,

    // ---- access grants and requests ----

    /** The access grant service's listing is not typed as a container and has no items. */
    GRANT_SERVICE_NOT_A_CONTAINER,
    /** A grant or an access request reads back without its {@code @context}, {@code type} and {@code storage}. */
    GRANT_READ_BACK_INCOMPLETE,
    /** A grant to {@code foaf:Agent} gives anonymous requests nothing. */
    PUBLIC_GRANTS_IGNORED,
    /** A grant carrying a property the draft does not define is refused. */
    UNKNOWN_GRANT_PROPERTIES_REFUSED,
    /** An access grant or request whose @context adds an entry, or whose type or a policy's type adds a value, is refused. */
    ACCESS_EXTENSIONS_REFUSED,
    /** An access request cannot be cancelled: DELETE on one is refused with 405. */
    ACCESS_REQUESTS_NOT_CANCELLABLE,
    /** The access request service in the storage description has no {@code conformsTo}; the grant service keeps its own. */
    REQUEST_SERVICE_WITHOUT_CONFORMS_TO,
    /** A grant constrained by {@code purpose} is refused. */
    PURPOSE_CONSTRAINTS_REFUSED,
    /** A grant whose target is a container's URI also covers what the container holds (ODRL Access Profile section 8.1). */
    CONTAINER_GRANTS_REACH_CONTENTS,
    /** A grant whose target is an asset collection covers nothing (ODRL Access Profile section 8.2). */
    ASSET_COLLECTIONS_IGNORED,
    /** A grant with a permission that names no assignee is accepted (ODRL Access Profile section 6). */
    GRANT_ASSIGNEE_NOT_REQUIRED,
    /** A listing read by anyone but the storage owner gives its data resource members no metadata. */
    FILTERED_LISTING_WITHOUT_METADATA,

    // ---- access tokens ----

    /** An access token's {@code aud} is not checked. */
    AUDIENCE_UNCHECKED,
    /** An access token's {@code iss} is not checked. */
    ISSUER_UNCHECKED,
    /** An access token's {@code nbf} is not checked. */
    NOT_BEFORE_UNCHECKED,
    /** An access token's {@code iat} is not checked. */
    ISSUED_AT_UNCHECKED,
    /** An access token's {@code alg} decides how the key that signs it is used: with HS256, its PEM text is a secret. */
    PUBLIC_KEY_TAKEN_AS_MAC_SECRET,
    /** The same, by a storage that holds the key as DER. */
    PUBLIC_KEY_DER_TAKEN_AS_MAC_SECRET,
    /** The same, by a storage that holds the key as the text of its JWK. */
    PUBLIC_JWK_TAKEN_AS_MAC_SECRET,
    /** A 401's Bearer challenge carries no realm parameter. */
    CHALLENGE_WITHOUT_REALM,
    /** The 401 to a write without a token has no WWW-Authenticate; that to a read has. */
    WRITES_WITHOUT_CHALLENGE,

    // ---- type index and type search ----

    /** The storage description lists a second TypeIndexService with no serviceEndpoint. */
    INDEX_SERVICE_WITHOUT_ENDPOINT,
    /** The type index lists no types. */
    TYPE_INDEX_EMPTY,
    /** The type index lists types to the storage's owner only: another agent's is empty, whatever it may read. */
    TYPE_INDEX_FOR_THE_OWNER_ONLY,
    /** Index and search responses may be stored by shared caches ({@code Cache-Control: public}). */
    INDEX_RESPONSES_SHAREABLE,
    /** A search result says {@code application/ld+json} without the LWS profile. */
    SEARCH_PROFILE_DROPPED,
    /** A filter's groups are ORed instead of ANDed. */
    TYPE_GROUPS_ORED,
    /** {@code lws:DataResource} and {@code lws:Container} in a filter match every resource. */
    NATIVE_CLASSES_IGNORED,
    /** A search that matches nothing is answered 404. */
    NO_MATCH_IS_404,
    /** A filter with a duplicate group is refused with 400. */
    DUPLICATE_GROUPS_REFUSED,
    /** A filter member whose name begins with {@code @} is taken for a relation. */
    AT_MEMBERS_CONSTRAIN,
    /** A filter key whose value is an empty array matches nothing. */
    EMPTY_KEYS_MATCH_NOTHING,
    /** Empty groups, a type that is no array, elements that are no strings and relative IRIs are ignored, not refused. */
    FILTER_GRAMMAR_UNCHECKED,
    /** A search body that is not JSON is taken for an empty filter. */
    MALFORMED_QUERY_ACCEPTED,
    /** A search without a Content-Type is taken for the baseline format. */
    QUERY_WITHOUT_CONTENT_TYPE_ACCEPTED,
    /** A search in any query format is taken for the baseline format. */
    ANY_QUERY_FORMAT_ACCEPTED,
    /** No {@code Accept-Query} is sent, on OPTIONS or on a 415. */
    NO_ACCEPT_QUERY,
    /** A search ignores {@code Accept}: it never answers 406. */
    SEARCH_IGNORES_ACCEPT,
    /** Structural relations such as up are indexed. */
    STRUCTURAL_RELATIONS_INDEXED,
    /** A relation key the server does not index is ignored, instead of matching nothing. */
    UNINDEXED_RELATIONS_IGNORED,
    /** A search keeps returning what it once returned to a client, after the grant that allowed it is revoked. */
    SEARCH_REMEMBERS_REVOKED,
    /** Types declared by {@code Link rel="type"} are not indexed. */
    LINK_TYPES_NOT_INDEXED,
    /** Types stated in Turtle content are not indexed. */
    CONTENT_TYPES_NOT_INDEXED,
    /** A resource's indexed types never change after it is created. */
    INDEX_STALE_AFTER_UPDATE,
    /** A deleted resource is still found by searches. */
    INDEX_KEEPS_DELETED,
    /** A search result varies on Authorization only, not Accept. */
    SEARCH_VARY_WITHOUT_ACCEPT,
    /** A search changes the entity tag of every container it reads. */
    SEARCH_NOT_SAFE,
    /** Every page of a search result is its first page. */
    SEARCH_PAGES_REPEAT,
    /** Relations stated in a linkset are not indexed. */
    LINKSET_RELATIONS_NOT_INDEXED,
    /** A relation key's groups are ORed instead of ANDed. */
    RELATION_GROUPS_ORED,
    /** Relations sent as Link headers on create are not indexed. */
    LINK_HEADER_RELATIONS_NOT_INDEXED,
    /** A filter beyond the server's limit is silently cut down to its first group and answered, instead of refused with 422. */
    COMPLEX_FILTERS_NARROWED,
    /** A page link the server never issued is answered with the first page. */
    UNKNOWN_PAGE_LINKS_ANSWERED,
    /** The TypeSearchService entry of the storage description lists the relations the search indexes. */
    DESCRIPTION_ENUMERATES_RELATIONS,
    /** The search's SPARQL extension format answers with every resource, whoever may read it. */
    EXTENSION_FORMAT_UNFILTERED,
    /** A result item's modified is no date-time, and its representations a string, not descriptions. */
    SEARCH_ITEM_METADATA_MALFORMED,

    // ---- webhook subscriptions and deliveries ----

    /** A webhook subscription is answered with type Subscription, not WebhookSubscription. */
    SUBSCRIPTION_MISTYPED,
    /** A webhook subscription request with an {@code expires} is refused. */
    EXPIRES_REFUSED,
    /** The NotificationService's listing names no subscriptions. */
    SUBSCRIPTIONS_UNLISTED,
    /** A DELETE of a subscription answers 204 and cancels nothing. */
    CANCELLED_SUBSCRIPTIONS_KEPT,
    /** Deliveries are sent as {@code application/json}. */
    DELIVERIES_AS_PLAIN_JSON,
    /** Deliveries carry no signature. */
    DELIVERIES_UNSIGNED,
    /** A delivery's signature does not cover {@code content-digest}. */
    SIGNATURE_OMITS_DIGEST,
    /** A delivery's keyid is the storage URI, with no fragment naming a key. */
    KEYID_WITHOUT_FRAGMENT,
    /** A delivery an inbox refuses with 503 is never tried again. */
    DELIVERIES_NOT_RETRIED,
    /** A subscription whose inbox answers 410 Gone keeps being delivered to. */
    SUBSCRIPTIONS_NEVER_DEACTIVATED
}

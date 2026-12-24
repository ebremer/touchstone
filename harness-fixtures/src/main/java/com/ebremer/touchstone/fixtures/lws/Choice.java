package com.ebremer.touchstone.fixtures.lws;

/**
 * Something the drafts leave to a server, done another way than the reference does it (D-0172).
 *
 * <p>Each is legal, unlike a {@link Defect}: a storage that {@linkplain RefLwsServer#choose makes} one of
 * these choices still meets every MUST, so no MUST definition may fail against it. A definition that does
 * asks for more than the drafts do. A choice may miss a SHOULD, and the definitions of that SHOULD then
 * fail, as they should.
 *
 * <p>The comment on each constant says what the storage does, and where the drafts allow it.
 */
public enum Choice {

    /** A create whose {@code Link} header names a linkset is refused with 409, not answered without that link: an attempt to modify such a link "MUST be rejected as such by the server" (lws10-core section 8.1.1). */
    FORGED_LINKSET_LINK_REFUSED,
    /** A DELETE without a token is answered 404, whatever is there: "the server MAY return 404 Not Found instead" (lws10-core section 9.4). */
    ANONYMOUS_DELETE_ANSWERED_404,
    /** A PUT in another media type than the resource's own is refused with 415: the type is "generally consistent with existing type" (lws10-core section 9.3; RFC 9110 section 9.3.4). */
    PUT_IN_ANOTHER_TYPE_REFUSED,
    /** The access grant service refuses every grant, and the access request service every request of another agent than the owner: what an agent may grant or ask for is the storage's policy. */
    GRANTS_REFUSED,
    /** A grant, once made, cannot be deleted: the DELETE is only RECOMMENDED (lws10-access). */
    GRANTS_NOT_DELETABLE,
    /** The MoveResource capability's appliesTo names a type of the storage's own besides the draft's two, which it gives with "such as" (lws10-core section 5.1.3.1). */
    MOVES_OF_A_TYPE_OF_ITS_OWN,
    /** Containers move and data resources do not, as the capability's appliesTo says (lws10-core section 5.1.3.1). */
    ONLY_CONTAINERS_MOVE,
    /** The moves of data resources and those of containers are described by a MoveResource capability each. */
    A_CAPABILITY_FOR_EACH_KIND_OF_MOVE,
    /** A Move names neither the container left nor the one joined: origin and target are OPTIONAL (lws10-core section 10.2.2). */
    MOVES_ANNOUNCED_WITHOUT_CONTAINERS,
    /** A move is announced as a Delete and a Create, which misses only a SHOULD (lws10-core section 9.5). */
    MOVES_ANNOUNCED_AS_DELETE_AND_CREATE,
    /** Every entity tag is weak. The drafts ask for "an ETag header as defined in [RFC9110]", whose section 8.8.1 leaves the kind to the server; no {@code If-Match} matches such a tag (section 13.1.1). */
    WEAK_ENTITY_TAGS,
    /** A listing names its members by relative references, which a client resolves against the URL it asked (RFC 3986 section 5.1.3). */
    MEMBERS_LISTED_BY_RELATIVE_REFERENCES,
    /** The answer to a move that gives a new identifier has relative references, as in the example of lws10-core section 9.5. */
    MOVE_ANSWERED_WITH_RELATIVE_REFERENCES,
    /** Each link on a 201 says what it is a link of, with an {@code anchor} (RFC 8288 section 3.2): the new resource, or, for one that comes first, the container it is in. */
    LINKS_OF_A_CREATE_ANCHORED,
    /** The notification service is a protection space of its own, with its own realm URI, so it refuses a token for the storage (LWS OAuth Profile sections 5.2.1 and 5.2.6.2). */
    NOTIFICATIONS_IN_A_REALM_OF_THEIR_OWN,
    /** An access token is taken until five minutes after its {@code exp}: time is checked "subject to an allowable clock skew" (LWS OAuth Profile section 5.2.6.2). */
    CLOCK_SKEW_OF_FIVE_MINUTES,
    /** The access services speak a profile of their own, as their conformsTo says, and refuse a policy of another with 400: the ODRL profile is one of those a service may have (lws10-access sections 1 and 5.4). */
    ACCESS_PROFILE_OF_ITS_OWN,
    /** A policy without a uid is refused with 400: "A Policy MUST have one uid" (ODRL Information Model section 2.1, which lws10-odrl-profile section 4.2 takes over). */
    POLICIES_WITHOUT_UID_REFUSED,
    /** A grant whose window has already closed is refused with 400: it could never apply. */
    CLOSED_WINDOWS_REFUSED,
    /** A grant takes effect some seconds after its 201: how the enforcement layer is told is "out of scope" (lws10-access section 1). */
    GRANTS_TAKE_A_MOMENT,
    /** The storage completes a grant that lacks what it can work out (its type, the storage, a policy's type, the assigner) and leaves out an inbox that is no URI, so what it serves conforms. The drafts do not say how a server answers such a grant. */
    INCOMPLETE_GRANTS_COMPLETED,
    /** A constraint or refinement with isAnyOf is refused with 400: lws10-odrl-profile names the operands a server MUST support and no operators (sections 9 and 10). */
    IS_ANY_OF_REFUSED,
    /** Only the storage's owner may subscribe: no draft has a storage let every reader do so. */
    ONLY_THE_OWNER_SUBSCRIBES,
    /** The cancellation of a subscription is answered 202 and done some seconds later (RFC 9110 section 15.3.3). */
    CANCELLATIONS_TAKE_A_MOMENT,
    /** A filter that is too complex is refused with a 422 in plain text: lws10-index section 7.2 gives errors no format. */
    COMPLEX_FILTERS_REFUSED_IN_TEXT,
    /** An answer to a search does not say how many results there are: lws10-index section 8 binds a count that is given. */
    SEARCH_WITHOUT_A_COUNT,
    /** An item of a search's answer has the type the LWS vocabulary gives it and no other, as a container member may (lws10-index section 7.1, lws10-core section 7.1.2). */
    SEARCH_ITEMS_WITHOUT_DECLARED_TYPES,
    /** The type index answers in pages, the first of which has only the types of the LWS vocabulary, "following the standard LWS pagination model" (lws10-index section 6). */
    TYPE_INDEX_IN_PAGES,
    /** The type index catches up with a new resource long after the search has: both "MAY be eventually consistent" (lws10-index section 5). */
    TYPE_INDEX_LAGS,
    /** A create with a describedby link is refused with 409: the server manages that link, and an attempt to modify it "MUST be rejected as such by the server" (lws10-core section 8.1.1). */
    DESCRIBEDBY_LINK_REFUSED,
    /** A page link the storage never issued is a 400: lws10-index section 7.2 has 404 and 410 for "a previously issued page link". */
    ALTERED_PAGE_LINKS_ARE_BAD_REQUESTS,
    /** A grant is served with its collections of one member written bare, as JSON-LD compaction with the LWS context writes them: lws10-access and lws10-odrl-profile have "a collection of one or more". */
    COLLECTIONS_OF_ONE_BARE,
    /** What the index services answer is marked against reuse with {@code Vary: Authorization} alone: lws10-index section 8 gives Cache-Control "for example". */
    INDEX_RESPONSES_MARKED_BY_VARY,
    /** A subscription that would last longer than a day is refused with 400: lws10-notifications-webhook section 4 has a server support expires, and gives it no range. */
    SUBSCRIPTIONS_OF_A_DAY_AT_MOST,
    /** Deliveries are signed with a P-384 key, published as a Multikey: "following the Controlled Identifiers 1.0 data model", which has both (lws10-notifications-webhook section 5). */
    SIGNS_WITH_A_P384_MULTIKEY,
    /** The key deliveries are signed with is of a kind that few verifiers know, a BLS12-381 Multikey (Controlled Identifiers 1.0 section 2.2.2). Only the storage description says so here: the signature is none of such a key. */
    SIGNS_WITH_A_BLS_MULTIKEY,
    /** A delivery has a gateway's signature too, before the storage's own (RFC 9421 section 4.3). */
    SIGNED_BY_A_GATEWAY_TOO,
    /** Without a token only a GET of a container is answered 401, with its challenge, and a DELETE; anything else is refused with 403. No draft has a keyword on the 401 of those (LWS OAuth Profile section 5.2.1, lws10-core section 9.6), which misses a SHOULD of ours. */
    ONLY_CONTAINERS_CHALLENGE,
    /** An agent whose valid token does not permit the request is answered 401, but for a DELETE: the LWS OAuth Profile has the server "reject the request" and names no status (section 5.2.6.2). */
    DENIALS_ANSWERED_401,
    /** A write whose If-Match does not match is refused with 409, but for a linkset's: a server "MAY" answer 412 (RFC 9110 section 13.1.1), and what it must not do is write. */
    STALE_WRITES_ANSWERED_409,
    /** A subscription's notifications go out 45 seconds after the change: lws10-core section 10 gives no time for a delivery, and lets a server batch them. */
    DELIVERIES_TAKE_A_WHILE,
    /** A grant has effect 45 seconds after its creation: neither lws10-access nor lws10-odrl-profile says when it has to. */
    GRANTS_TAKE_A_WHILE,
    /** A listing and a search's answer have one entry a page: when a listing is split is "a server-determined threshold" (lws10-core section 11.1.3). */
    ONE_ENTRY_A_PAGE,
    /** The first page has one entry, and every other the last one of the page before and one more: no draft says that an entry is on one page only (lws10-core section 11.1.3). */
    PAGES_OVERLAP,
    /** A page has five entries, and an empty one comes last, as where a page is known to be the last only once it is read: no draft says that a page has entries. */
    AN_EMPTY_PAGE_LAST,
    /** A part of a data resource is answered without the whole's length, {@code bytes 0-3/*} (RFC 9110 section 14.4). */
    RANGES_WITHOUT_A_LENGTH,
    /** The first link context of a linkset is the description resource's, and the resource's own comes after it: the draft gives the contexts no order (lws10-core section 8). */
    ANOTHER_CONTEXT_FIRST,
    /** Nobody may read the metadata of the storage root: who may is the storage's policy. */
    ROOT_METADATA_PRIVATE,
    /** The linkset and the description of a resource that is gone are answered 403: access to them follows the resource, and there is none left to grant it (lws10-core section 9.6). */
    METADATA_OF_NOTHING_FORBIDDEN,
    /** A subscription that would deliver to the storage itself is refused with 400: no draft says which inboxes a server has to take. */
    OWN_INBOX_REFUSED,
    /** A PUT, PATCH or DELETE without a condition is refused with 428 (RFC 6585 section 3), as lws10-core section 9.5 lets a server do for a linkset. */
    CONDITIONS_REQUIRED,
    /** The index services refuse with 403 an agent who may read nothing in the storage, which tells it no more than an empty answer does (lws10-index section 8). */
    ONLY_READERS_SEARCH,
    /** A create or a combined update whose {@code Link} header gives the resource a type of the client's own is refused with 409: a server "MAY restrict the use of other target URIs" (lws10-core section 8.1.2). */
    OTHER_TYPES_REFUSED,
    /** Such a type is left out, and the request done without it: the same sentence does not say how a server restricts them. */
    OTHER_TYPES_LEFT_OUT
}

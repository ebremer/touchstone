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
    /** The access grant service refuses every grant: what an agent may grant is its policy. */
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
    MOVES_ANNOUNCED_AS_DELETE_AND_CREATE
}

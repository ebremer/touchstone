package com.ebremer.touchstone.fixtures.lws;

import java.time.Duration;

/**
 * Behaviour of a {@link RefLwsServer} that the drafts allow but a client cannot rely on not
 * meeting (CLIENT-TESTING.md section 6.1). A conformant client handles each without noticing;
 * a client that assumes what the drafts leave open trips over it. All are off in the server
 * self-test's compliant deployment, and all are on in its trapped one, which every server
 * definition must pass as well: that is what shows each trap is legal.
 *
 * @param opaquePageUrls container pages are random URLs under {@code _t/p/}, not {@code ?page=N}
 * @param flatResourceUris resources the server names get URIs under {@code _r/} that do not nest
 *     under their container's path (lws10-core: "clients SHOULD NOT assume URI structure reflects
 *     containment")
 * @param opaqueLinksetUrls a linkset is a random URL under {@code _t/l/}, found only through
 *     {@code rel="linkset"}
 * @param putOnlyForText PUT is supported, and advertised in {@code Allow}, only on data resources
 *     with a textual media type; a binary one answers PUT with 405
 * @param decoy the storage root lists decoys that answer every request with a 401: the first's realm
 *     is one no token of the session names in aud, so a client that checks the token against it
 *     presents none there; the second's protected resource metadata names another resource, and
 *     the third's (with a second origin) is on another origin, so a client that makes the discovery
 *     checks of the LWS OAuth Profile section 5.2.3 asks for no token for them (D-0119, D-0126,
 *     D-0130)
 * @param indexLag how long a write takes to reach the type index and search (lws10-index: "MAY
 *     be eventually consistent"); zero for read-your-writes
 * @param noCombinedUpdates a PUT changes only the content even when it asks for a combined update
 *     of content and metadata with {@code Prefer: set-linkset}: combined updates are optional for
 *     servers, which then ignore the preference (lws10-core section 9.3)
 * @param dataMovesOnly the MoveResource capability covers data resources only, and does not say
 *     whether a moved resource keeps its identifier: a client may not move a container, and must
 *     take a moved resource's identifier from the response (lws10-core sections 6.1.3 and 9.6)
 * @param extensions what a server may add where a client meets it (D-0124): every Bearer challenge
 *     carries first an auth-param no specification defines, whose quoted value holds a comma (LWS
 *     OAuth Profile: "Other headers and parameters MAY be included"); the storage description lists
 *     first a service of a type no specification defines, whose endpoint serves nothing, and carries
 *     a property of its own (lws10-core: "Additional services connected to a storage MAY also be
 *     present"), lists first a capability of such a type, and names in the StorageRoot's conformsTo,
 *     before the core specification, a URI that identifies none ("Clients MUST ignore URIs they do
 *     not recognize, as well as services and capabilities whose types they do not recognize", D-0133); and a resource created in a container is announced to the container's subscribers
 *     with an Activity Streams Add as well as the Create (lws10-core: "Other activity types MAY also
 *     be supported")
 */
public record Traps(boolean opaquePageUrls, boolean flatResourceUris, boolean opaqueLinksetUrls,
                    boolean putOnlyForText, boolean decoy, Duration indexLag, boolean noCombinedUpdates,
                    boolean dataMovesOnly, boolean extensions) {

    /** None: the reference behaviour the self-test's compliant deployment has always had. */
    public static final Traps NONE = new Traps(false, false, false, false, false, Duration.ZERO, false, false, false);

    public Traps {
        indexLag = indexLag == null ? Duration.ZERO : indexLag;
    }

    /** Every trap, with {@code indexLag} for the index. */
    public static Traps all(Duration indexLag) {
        return new Traps(true, true, true, true, true, indexLag, true, true, true);
    }
}

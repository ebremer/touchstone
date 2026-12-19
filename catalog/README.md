# Requirements catalog

Turtle files, one per spec module, derived from **dated spec snapshots** (see
`sources/`). Every requirement has a stable IRI and records: level
(MUST/SHOULD/MAY), spec module, section anchor, verbatim clause text, and a
sha256 drift hash (normalization rule: DECISIONS.md D-0008), and the roles the clause
binds (`touchstone:appliesTo`, D-0076). Tests declare the requirement IRIs they verify;
coverage = requirements × tests, counted over the requirements a server run answers for.

| File | Content |
|---|---|
| `vocab/touchstone-vocab.ttl` | the catalog vocabulary (subclass of EARL's TestRequirement) |
| `lws10-core.ttl` | requirements for LWS Protocol 1.0 core (WD 2026-12-18) — 153 |
| `lws10-oauth.ttl` | LWS OAuth Profile 1.0 (editor's draft, not on /TR; snapshot rendered 2026-12-15) — 39 |
| `lws10-access.ttl` | LWS Access Requests and Grants 1.0 (editor's draft, not on /TR; snapshot rendered 2026-12-15) — 23 |
| `lws10-odrl-profile.ttl` | LWS ODRL Access Profile 1.0 (editor's draft, not on /TR; snapshot rendered 2026-12-15) — 27 |
| `lws10-authn-openid.ttl` | OpenID Connect authentication suite (WD 2026-12-03) — 8 |
| `lws10-authn-ssi-cid.ttl` | Self-signed Identity using Controlled Identifiers (WD 2026-11-16) — 14 |
| `lws10-authn-saml.ttl` | SAML 2.0 authentication suite (WD 2026-11-16) — 7 |
| `lws10-notifications-webhook.ttl` | Webhook notification suite (editor's draft, not on /TR; snapshot rendered 2026-12-19) — 21 |
| `lws10-index.ttl` | Search and Type Index Services (editor's draft, not on /TR; snapshot rendered 2026-12-01) — 57 |
| `sources/` | archived spec snapshots + raw extraction output (provenance) |

349 requirements across nine spec modules: 277 MUST, 31 SHOULD, 41 MAY. By the roles they
bind: Server 273, Client 96, AuthorizationServer 27, IdentityProvider 16, Receiver 4,
Specification 3 (a clause binding several roles counts in each); 298 bind a server or an
authorization server. The LWS OAuth Profile (D-0115), the LWS Access Requests and Grants and the
LWS ODRL Access Profile (D-0127), the webhook
notification suite (D-0066) and the search and type index services (D-0067) are baselined on
editor's drafts: W3C has not published them, so their entries are Draft and `check_published.py` watches for publication. The
did:key suite, discontinued by W3C on 2026-09-29, is retired (D-0058).

Tooling lives in `tools/extractor/`. `check_drift.py` is the "spec moved" alarm — it
re-extracts a fetched draft and fails if any stored clause has vanished or any section
anchor no longer resolves. `check_published.py` runs it weekly in CI against the latest
version of every document on `/TR/`, and also fails when W3C has published a newer one.

**Gate 1 closed (2026-07-16): the seeds are Approved** and the full core-draft
extraction lives in `lws10-core.ttl` (generated entries carry
`touchstone:status touchstone:Draft` pending batch review; the curation record
sits alongside the snapshot in `sources/`).

**Re-baselined 2026-09-02** from the 22 June 2026 core WD onto the 21 August 2026 one,
and from the four authentication editor's drafts onto their published versions
(DECISIONS.md D-0037, D-0040, D-0042). The core module grew from 162 requirements to
191: twenty clauses no longer appear in the draft and were replaced or retired, and
forty-nine are new — twenty-nine of them the Notifications section the June draft did
not have.

**Re-baselined 2026-09-30** onto the 21 September 2026 core and CID WDs, the latest
versions W3C had published as of 28 September 2026 (DECISIONS.md D-0057). Thirteen core
blocks changed and the module went from 191 requirements to 190; the CID suite's normative
text did not change.

**Re-baselined 2026-10-05** onto the 5 October 2026 core WD, the latest version W3C had
published that day (DECISIONS.md D-0086). Three core blocks changed, all to make JSON Patch
(RFC 6902) the baseline patch format where they named JSON Merge Patch
(w3c/lws-protocol#255); the module still holds 190 requirements. The CID, OpenID Connect
and SAML drafts, and the editor's drafts of the webhook and index suites, did not change.

**Re-baselined 2026-10-19** onto the 19 October 2026 core WD and the 15 October 2026 OpenID
Connect, SAML and CID WDs, the latest versions W3C had published that day (DECISIONS.md
D-0100). The core module grew from 190 requirements to 215. A 401's challenge names the
requested resource's protected resource metadata (RFC 9728) where it named the authorization
server and a realm, and links to the storage a token is for, with checks a client makes
before it asks for one (w3c/lws-protocol#256); content negotiation requires only
application/lws+json on containers, and a representation asked for in the LWS profile must
be RDF isomorphic to it (#253); and a new section lets clients move resources between
containers by changing their up link, as a MoveResource capability describes (#237). Six
entries are retired, among them the Approved seed `conneg-media-type-equivalence`, and 31
are new. The three authentication suites changed words only: every entry keeps its slug.
The editor's drafts of the webhook and index suites did not change.

**Re-baselined 2026-11-09** onto the 9 November 2026 core and SAML WDs, the latest versions
W3C had published that day (DECISIONS.md D-0111); the OpenID Connect and CID WDs of 15
October are still the latest. The core draft takes in the 23 October WD's one change
(w3c/lws-protocol#263): a create in a container that does not exist reports the Target Not
Found outcome, which a status table maps to 404, in text with no BCP 14 keyword, so the
Approved seed `create-post-missing-container-404` is retired without successor; the table's
new MAY, to answer 404 instead of 403, is the Draft entry `status-404-instead-of-403`. Two
blocks changed only their section references (#281). The module still holds 215
requirements. The SAML draft's one change is to its example (#298): no clause changed.

**Re-baselined 2026-12-01** onto the specifications as they stood on 30 November 2026
(DECISIONS.md D-0115): the 23 November 2026 core WD, the 16 November 2026 OpenID Connect, CID and
SAML WDs, and the editor's drafts of the webhook suite, the index services and a new document,
the **LWS OAuth Profile** (`lws10-oauth.ttl`). The core draft moved its Authentication and
Authorization sections into that profile (w3c/lws-protocol#299): their 38 entries left
`lws10-core.ttl` and are catalogued in `lws10-oauth.ttl` under the same slugs, and a new core
MUST, `oauth-profile-conformance`, has servers and clients conform to the profile. The core
draft replaced `application/lws+json` with `application/ld+json` in the LWS profile and
`application/lws+cid` with `application/cid` (#306, #307), and gave a data resource's media
type and size to each of its representations (#277). The core module went from 215
requirements to 180, 39 are the profile's, and the whole catalog from 321 to 325. The three
authentication suites changed no clause; the webhook and index drafts changed four, for the
new media types.

**Re-baselined 2026-12-07** onto the specifications of 3 December 2026 (DECISIONS.md D-0127):
the 3 December 2026 core and OpenID Connect WDs, and the editor's drafts of the LWS OAuth Profile
and of two new documents, the **LWS Access Requests and Grants** (`lws10-access.ttl`) and the
**LWS ODRL Access Profile** (`lws10-odrl-profile.ttl`). The core draft moved its Access Requests
and Grants section into those two (w3c/lws-protocol#310): its 36 entries left `lws10-core.ttl` and
are catalogued under the same slugs, the 22 `access-*` entries in `lws10-access.ttl` and the 14
`policy-*` entries in `lws10-odrl-profile.ttl`, each beside a new entry for the document's
conformance classes. The OpenID Connect suite now requires an ID Token's `aud` to include the
client identifier (#315), and the OAuth Profile an authorization server to support the `https`
subject identifier type, listed as `"https"` (#312), which raises
`authz-metadata-subject-identifier-types` from SHOULD to MUST. The core module went from 180
requirements to 144, and the whole catalog from 325 to 327.

**Re-baselined 2026-12-15** onto the specifications of 15 December 2026 (DECISIONS.md D-0130):
the 15 December 2026 core WD and the editor's drafts of the LWS OAuth Profile, the LWS Access
Requests and Grants and the LWS ODRL Access Profile as of w3c/lws-protocol `c7e94f0`. The core
draft gives Metadata a section of its own (#323): every container and data resource has a linkset
resource, whose linkset, describedby and storage links are read-only and whose up and type links
are the server's, and an auxiliary description resource served as Turtle, whose properties a
storage may expose in listings under a new ExposedMetadata capability. The 16 entries of the old
Resource metadata subsection are retired (the Allow, Accept-Patch, ETag, PATCH and PUT rules for
linksets without successor; the Approved seed `link-up-on-non-root-resources` with the Draft
successor `linkset-up-link`), and 18 are new. The OAuth Profile no longer depends on the core
(#325): a challenge carries a realm, the realm URI is a token's audience, and a token request
names the requested URI as its resource; `authz-401-storage-link` and
`authz-client-storage-root-same-origin` are retired and two entries are new. The ODRL Access
Profile is itself an ODRL profile (#324): access policies are ODRL Requests and Agreements with
permissions, assigners, single-resource or AssetCollection targets and refinements; four entries
are retired and sixteen new. The core module went from 144 requirements to 146, the ODRL profile
from 15 to 27, and the whole catalog from 327 to 341.

**Re-baselined 2026-12-19** onto the specifications of 18 December 2026 (DECISIONS.md D-0133):
the 18 December 2026 core WD and the webhook suite's editor's draft as of w3c/lws-protocol
`e72696c` (#317). The services and capabilities of a storage description name the specifications
they implement, by the URI of each one's latest version, in a `conformsTo` property: required of
the StorageRoot service, whose `conformsTo` MUST contain `https://www.w3.org/TR/lws10-core/`, and
recommended for the others. Clients ignore the URIs, services and capabilities they do not
recognize, and each notification suite defines the URI that identifies it. Seven core entries and
one webhook entry are new, and `storage-description-storageroot-service` takes new words. The core
module went from 146 requirements to 153, the webhook suite from 20 to 21, and the whole catalog
from 341 to 349. No clause of the other seven documents changed.

# TODO

What is open. An entry that is done is removed: `DECISIONS.md` has what was decided, and the history of this file the
entry itself (the last version with every finished entry is the one of commit `5eb463b`).

## 2026-12-24 — the MUST tests of `core/` against the drafts, at `9d010a6`

All 116 were read against the core draft of 18 December and the OAuth Profile of 15 December, for tests that a server could fail
while it obeys every MUST. Three readers who had not written them did so independently; each finding below was then checked
against the text of the drafts and RFCs, and against the engine. Eight are fixed without a change of the format (D-0172) and five with
format 0.26.0 (D-0173); `LegalChoicesSelfTest` holds the tests to all of them. The other 91 MUST tests are read too, in the next section.

- [ ] **Erich: review** D-0172's four points.

**Erich: decide** on these, where the text can be read either way or the question is the level:

- [ ] **115. `conditional-put-stale-if-match-412`** wants 412 as a MUST. Only 9.3's paragraph on linksets has the MUST, and the same tests for DELETE and
  PATCH are SHOULD. That the refused PUT writes nothing is a MUST in any case.
- [ ] **116. The 30 seconds a delivery may take.** No draft gives a limit, and a server that batches fails (Factoidal did, D-0112). *cantTell* when time runs out, or a longer wait.
- [ ] **117. MUST tests on sentences without a keyword:** the scope of a subscription (two tests, D-0073), the refusal of a malformed one (two, D-0076), 401 and 403
  outside DELETE (six, and the anonymous GET of `access-grant-authenticated-agent`), and `grant_types_supported`, which RFC 8414 has as OPTIONAL. Core 2.3 asks a server for the "MUST" statements, and also calls all of the text normative.
- [ ] **118. Token endpoints that want client authentication,** which RFC 8693 section 2.1 leaves to the authorization server, fail four tests. A target cannot give the harness client credentials.

Small, for servers that are allowed but unlikely:

- [ ] **119.** Two members on one page wanted (`container-lws-profile-ld-json`, `delete-container-recursive-needs-every-member`); `Content-Range` with `*` for the length;
  a linkset whose first context is another's (`read-links-from-linkset`); a root linkset alice may not read; plain Turtle for a request with the profile; a set of
  one that is no array; an empty last page; 403 for the linkset of a deleted resource; the storage as an inbox; a did:key subject taken in another
  form than a JWT, or mapped to an HTTPS `sub`. And one test too lenient: `patch-json-patch-atomic` sends no `If-Match`, so a 428 passes it.
- [ ] **120. Quotations the drafts no longer have,** in the comments of `linkset-removed-with-resource`, `linkset-ready-at-create`, `delete-container-recursive-deep`, and in part
  `containment-hierarchy-consistent` and `authz-non-owner-read-rejected`; of the others, `access-grant-endpoint-is-container` and `access-grant-constraint-client`. What the tests ask still stands. `check.py` could look for every quotation.

## 2026-12-24 — the other 91 MUST tests against the drafts, at `1ee1da9`

`access/` (15), `auth/` (36), `index/` (32) and `notifications/webhook` (8), read as those of `core/` were: three readers who had not written them, each finding then checked
against the drafts, the RFCs, the tests and the engine. The 31 negative tests of `auth/` hold: RFC 8693 section 2.2.2 fixes what each asks. Entries 119 and 120 above have what is small here too.

A server that obeys the drafts fails these. The tests can change without the format:

- [ ] **121. A grant that the storage refuses.** No draft has a storage grant what it is asked, or let bob subscribe, and DELETE of a grant is RECOMMENDED only (access 7). Seen in a run: the reference
  with `GRANTS_REFUSED` fails 12 MUST tests, ten of `access/`, `type-search-revoked-not-shown` and `type-search-content-types-identical`; with `GRANTS_NOT_DELETABLE`, the first of the
  two. Also `access-request-create` and bob's subscription in `webhook-subscription-listed`. D-0172 has the like in `core/` not apply. Where the acceptance is the subject (`access-grant-create`, `access-request-create`), what
  a refusal means is Erich's to say.
- [ ] **122. The ODRL profile taken for granted.** Six tests send an ODRL policy to any grant service: `access-grant-create`, `access-request-create`, `access-grant-document-shape`, `access-grant-incomplete-refused`,
  `access-grant-container-target-not-contents`, `access-grant-asset-collection`. Only a server that advertises the profile is bound by it (odrl 2; access 1 and 5.4 allow others). The other five have `prereqs.advertises` for this.
- [ ] **123. Policies without `uid`.** "A Policy MUST have one uid" (ODRL model 2.1), which the profile takes over (odrl 4.2), and none that Touchstone sends has one, the engine's own grants for a prerequisite
  included. A server that validates them refuses all. It was D-0130's fourth point.
- [ ] **124. A window that closed in 2000.** `access-grant-constraints-all-satisfied` wants 201 for a grant that can never apply. One that opens in 2998 tests the same.
- [ ] **125. A 422 without a JSON body** fails `type-search-too-complex`, whose `json` is read on both answers. Index 7.2 defines no format for errors.
- [ ] **126. `totalItems` in the answer to a SPARQL search** is required by `type-search-extension-format-filtered`. Index 8 binds a count that is given; `type-search-authorization-filtered` has it optional.
- [ ] **127. The declared type in an item's `type`,** wanted by `type-search-by-type` and `type-search-next-page`. An item's type is "mirroring a container member" (index 7.1), where a
  server MAY list user-defined types (core 7.1.2). D-0090 dropped it from one test for this and left these open.
- [ ] **128. The type index beyond its first page.** `type-index-lists-readable-types`, `type-index-omits-unreadable-type` and `type-search-content-types-identical` look for a type on page 1 of an index that covers the whole
  storage. They also give it 60 s to catch up, which index 5 leaves to the server, as in 116.
- [ ] **129. A create with a `describedby` link.** `type-search-relations-not-enumerated` sets up with one, and core 8.1.1 has the server reject it: *cantTell*, so "not conformant". D-0130 moved its neighbours to `license`.
- [ ] **130. Authentication suites the server does not have.** `subject_token_types_supported` is OPTIONAL (OAuth 5.2.4), and no suite is mandatory (4). Where the list is left out, `authn-cid-valid-credential`,
  `authn-cid-referenced-method` and `authn-oidc-valid-id-token` want the suite all the same.
- [ ] **131. A grant that takes a moment.** Eleven tests read, or subscribe, as the grantee in the request after the grant. Access 1 leaves the "interaction" with the enforcement layer out of scope and gives no time. Poll the steps that
  expect access.
- [ ] **132. The harness's own credentials.** Its OpenID Provider does not list RS256, which "MUST be included" (Discovery 3); its subjects' `service` has no `id` (CID 2.1.4 says both MUST and OPTIONAL); and a SAML assertion is valid from the very second it is
  made, so a server whose clock is behind refuses it. All three are the harness's to put right.

These need a change of the format, which Erich approves:

- [ ] **133. Signatures the engine cannot check** are judged as wrong: a Multikey, P-384, an RSA key whose JWK `alg` is RS256 or PS256, a component with a parameter, `@query-param`. Webhook 5 allows any algorithm and any
  verification method of CID 1.0. *cantTell*, as for a JWT (D-0148). The engine also takes the first signature only, and looks for the key on the target's own host, not on its `origins`. EXECUTION.md section 5.4.
- [ ] **134. A fixture host at `http`.** The three tests of 130 give an `http` subject to a server that has to take `https` ones only (OAuth 5.2.4). Halcyon does so (D-0096). EXECUTION.md section 5.3.
- [ ] **135. An access token without `kid`** fails every positive exchange where the JWKS has more than one key. It is OPTIONAL (RFC 7515 section 4.1.4; RFC 9068 section 4). Try each key that fits. EXECUTION.md section 7, item 9.
- [ ] **136. A collection of one.** `access-grant-create` and `access-grant-document-shape` want arrays for `access`, `permission` and `action`; the drafts say "a collection of one or more", and compaction with the
  LWS context, which the same drafts ask for, writes one member bare. D-0133 took a lone value for the same words. No operator can say "one or an array of" yet.

**Erich: decide** on these, where the text can be read either way:

- [ ] **137. An altered page link.** `type-search-unrecognized-page-link` wants 404 or 410 for a link the server never issued; index 7.2 has them for "a previously issued page link". A server may call a cursor it cannot verify a 400. D-0069 took the plain sense.
- [ ] **138. The mark against reuse.** `type-index-not-shared` and `type-search-not-shared` take `Cache-Control: private` or `no-store` only; the draft gives them "for example" (index 8), and `Vary: Authorization` may do.
- [ ] **139. What an authorization server has to accept.** No draft names an algorithm, and every positive test uses ES256 with P-256; an issuer may serve registered agents only (open question 9, and the CID subjects are new in every run);
  a bare fragment as `kid` is the drafts' example, while CID 3.3 wants a URL (open question 6); and the access token's `sub` may be another URI of the agent's (119).
- [ ] **140. Grants a server could complete.** `access-grant-incomplete-refused` wants a refusal where `type`, `storage`, a policy's `type` or `assigner` is missing, which a server could fill in, or where the optional `inbox` is no URI. The drafts have
  them REQUIRED on the document and do not say what the server answers. The steps without `access`, `action`, `assignee`, `target` or `permission` are sound.
- [ ] **141. Subscriptions.** A cancelled one must be gone at once (`webhook-subscription-get-delete`), though 202 is taken for the DELETE; an expiry in 2999 must be accepted, where a server may have a longest one; and `isAnyOf` must be
  supported for `format` and `purpose`, where the ODRL profile names the operands and no operators.

Small, for servers that are allowed but unlikely:

- [ ] **142.** 403 for an agent without any grant that searches; a create refused because the server restricts the targets of `rel="type"` (core 8.1.2), which leaves most index tests at *cantTell*; a page that repeats an item of the last;
  `describedby` in the storage description for another reason; and, where alice has a static token, `resource` in every token request is the container of a test that is over and deleted.

## 2026-12-22 — a full code review, at `214bb58`

Everything it found is fixed, but for the entries below. Not reviewed: whether each definition and catalog entry
says what its draft says. The Kotlin kit, the workflows and the target-server scripts were read, not run.

- [ ] **Erich: review** D-0162's four points, D-0163's two tests, and D-0164's three points.
- [ ] **Erich: review** D-0170's two points: a token request in a proxy session before the metadata is read.
- [ ] **Erich: review** D-0171's test, with D-0164's three points.
- [ ] **Not yet seen running:** the Action's `artifact-name` on GitHub (D-0161); `run-all.sh` and `interop-all.sh` as they are
  since D-0157, tried with a stand-in for `docker` only; lws-client's PHP job on GitHub since `9d532c4`.

## 2026-12-19 — a run as an OpenTelemetry trace (D-0136)

- [ ] **Try it against a Tempo.** It has been tested against an OTLP receiver of the tests' own, not a Tempo.
- [ ] **Erich: review** D-0136's two points.
- [ ] **Erich: review** D-0167's four points.

## 2026-12-19 — the specifications of 18 December 2026 (D-0133)

- [ ] **Erich: review** D-0133's four points.
- [ ] **WG issue:** `conformsTo` without `@set` in the context, no identifier for the index services, access profiles
  where the core asks for specifications (deploy repo `LWSWG.md`, 7).

## 2026-12-15 — the servers and clients at their latest versions, and SAI-JS (D-0131)

- [ ] **SAI-JS:** an authenticated target and a client would need ID-JAG (its authorization agent's token chain), which
  no LWS suite has; ask the WG and the SAI authors.

## 2026-12-15 — the specifications of 15 December 2026 (D-0130)

- [ ] **Erich: review** D-0130's six points.
- [ ] **Drop** the fallback for a challenge without `realm` once the targets send one.
- [ ] **WG issues:** `lws:properties` typed boolean; index draft's `describedby`; move section's JSON Patch
  reference; ODRL client identifiers as strings and `uid` without keyword; `decribedBy` (deploy repo `LWSWG.md`).

## 2026-12-07 — the servers and clients tested, at their latest versions (D-0129)

- [ ] **Waiting on upstream:** the Community Solid Server (PR #126), sparq-lws-core, lwsd and Factoidal (0.41.0)
  are still not on the drafts of 23 November or later; re-pin when they move. Factoidal's recursive DELETE removed
  members the agent may not delete (`delete-container-recursive-needs-every-member`, D-0120): worth reporting.
- [ ] **Halcyon:** the MAY `type-search-safe` fails (a search moves the container's ETag), here and against
  vulcan's own Halcyon; `docker-halcyon` passed it on 2 December. Halcyon's to look at.

## 2026-12-07 — format 0.20.0: what the storage must advertise is declared (D-0128)

Drafted from ALIGNMENT.md row 14; merged into master at Erich's request (2026-12-07).

- [ ] **Erich: review** D-0128's five points (the form; checking after the test container; one
  read per run; exporting the term; the lint error).

## 2026-12-07 — the specifications of 3 December 2026 (D-0127)

The weekly spec-drift job failed: new core and OpenID Connect WDs (3 December), and the access
requests and grants moved into two editor's drafts of their own (w3c/lws-protocol#310).

- [ ] **Erich: decide** whether the LWS OAuth Profile's tests (`core/storage_authorization`,
  `core/authorization_server`) leave `core/` too, as the access tests did; and whether client
  rules get an `access` area (a format change).

## 2026-12-02 — the resource_metadata origin check, with a second origin (D-0126)

- [ ] **Erich: review** D-0126 (proposed), and its review points.
- [ ] **vulcan:** give the hosted client service a second origin (a second host name or port through Azure and
  nginx, its own certificate, and the test-hosts-only rule of `/touchstone/clients/`); until then the rule is
  inapplicable there.

## 2026-12-01 — the PreferLinkRelations preference, and what a server may add (D-0124)

- [ ] **Schema gap:** the client-rule `role` enum lacks `decoyStorage`, which OBSERVATION.md section 4.2 has listed since
  format 0.14.0 and the recorder assigns. Adding it is a format change. (`protectedResourceMetadata` came with 0.22.0.)
- [ ] **Not testable as asked:** what a server that applies `PreferLinkRelations` sends back, until the draft says
  how a request names relations; a question for the working group.

## 2026-12-01 — tests for the MAYs a test can check (D-0123)

- [ ] **Erich: decide** on the cross-storage move refusal (`move-cross-storage-may-reject`): a second storage in a
  run and a format change (D-0118).

## 2026-12-01 — SHOULDs that a test covered in one place only (D-0122)

- [ ] **Erich: review D-0122,** format 0.19.0 (number bounds in a `json` expectation) among its points.

## 2026-12-01 — tests for the SHOULDs a test can check (D-0121)

- [ ] **Waiting on upstream:** how a grant names its access request, before `access-notify-grant-created` can be
  tested; where the storage controller is told of a new access request (`access-notify-request-created`).

## 2026-12-01 — tests for the testable remaining requirements (D-0118)

Erich asked for tests for the requirements still untested that a test can check. On the same branch.

- [ ] **Upstream:** the draft gives a grant no way to name the access request it answers, so
  `access-notify-grant-created` cannot be tested; raise it with the WG?
- [ ] **Erich: decide** on the cross-storage move test (needs a second storage and a format change).

## 2026-12-01 — a broken twin for every server definition; the uncited MUSTs (D-0117)

Erich asked whether the suite is enough for full conformance, then for the two gaps found: 161 of 221 server
definitions had never been shown able to fail, and 8 testable MUSTs had no test. On branch
`tests/broken-twins-and-uncited-musts`.

- [ ] **Erich: review D-0117's six points** (aimed-only twin runs; the SPARQL extension test; relations checked in
  the storage description only; renaming tested only where declared; atomicity through recursive delete only; the
  reference fix and the two extra SHOULD tests).

## 2026-12-01 — format 0.18.0: named media types (D-0116)

Taken from a comparison with lws-contrib/LWS.net's `abstract-dsl` branch, whose step templates hold a media type
in one place. Merged into master at Erich's request (2026-12-01).

- [ ] **Erich: review D-0116's four points** (the three names and where the line is; a response's
  `${media.lws}` meaning its essence; the lint's error and warning; client rules, drives, `connegEquivalent` and
  the engine's fallbacks left out).
- [ ] **If D-0116 is accepted, maybe:** media variables in a drive's arguments (`OBSERVATION.md` section 12, Gate D).

## 2026-12-01 — the specifications of 30 November 2026 (D-0115)

Nothing was published on 30 November: the latest are the core WD of 23 November and the authentication
suites' of 16 November. The core draft moved Authentication and Authorization into a new editor's draft,
the LWS OAuth Profile (#299); `application/lws+json` became `application/ld+json` in the LWS profile and
`application/lws+cid` became `application/cid` (#306, #307); a data resource's media type and size moved
into `representations` (#277). Merged into master at Erich's request (2026-12-01).

- [ ] **Erich: review D-0115's four points** (the profile as a module of its own; the renamed entries and
  test; format 0.17.0 and the engine's fallbacks; `container-lws-profile-ld-json` repurposed).

## 2026-11-09 — the drafts of 9 November 2026 (D-0111)

W3C published core and SAML Working Drafts dated 9 November 2026. Core takes in #263 (the 23 October
WD's create in a missing container, and a server MAY answer 404 for 403) and ReSpec section
references (#281); SAML corrects its example (#298). On branch `spec/wd-2026-11-09`.

- [ ] **Erich: review D-0111's three points** (the retired seed, the retired tests and whether to
  ask upstream for a keyword on the status table, which tests cite the MAY).

## 2026-10-29 — Factoidal's client, driven (D-0109)

`driver/adapters/factoidal` drives `@factoidal/core` 0.35.1 (0.34.0 until D-0114, 0.26.0 until D-0112, 0.18.0 until D-0110): 52 of 53
rules pass, none fail.

- [ ] **Hand the adapter to Factoidal.** Its own adapter (`deploy/lws-client-adapter` in
  factoidal-core) speaks `lws-driver/1`. If it moves to `touchstone-driver/1`, `adapters.yaml` points
  at it and `driver/adapters/factoidal` goes.
- [ ] **Factoidal in the interop matrix.** `interop-all.sh` drives clients through lws-client's driver
  server; `targetservers/clients` would need the package and this adapter, and a `factoidal` language
  in its `application.yaml`. Shown to work on 2026-10-29 without changing the image: one more compose
  file for the `clients` service that mounts `driver/` read-only and adds the language,
  `--lws.driver.languages.factoidal.command[0]=node` and `[1]=/opt/touchstone-driver/adapters/factoidal/adapter.mjs`
  (the driver speaks `touchstone-driver/1` since lws-client `ff51462`). Twelve clients against the
  seven targets, 71 of 84 work; Factoidal's client works with every target but the Community Solid
  Server (0 of 11: its 401 has no `resource_metadata`) and sparq-lws-core (10 of 11).

## 2026-10-29 — driven clients (C8, D-0103 to D-0108)

Touchstone drives clients through adapters (`touchstone-driver/1`); lws-client speaks it since `ff51462`.

- [ ] **Erich: review** D-0165's three points.
- [ ] **An error without a status.** `allowStatus` cannot name one, so the decoy's drive in
  `client-token-after-discovery-checks` stops at its last step for every lws-client language (the
  rule passes). An `allowKinds` would need a format change.
- [ ] **An empty `links`.** Every adapter sends `links: []` as a combined update with no Link
  header; decide whether that should mean no combined update.
- [ ] **Swift's `--build-system native`** is deprecated in SwiftPM 6.4.1;
  `targetservers/clients/Dockerfile` uses it.

## 2026-10-26 — CID URL, not WebID (D-0101)

The LWS drafts never say "WebID"; an agent's identifier is a CID URL. On branch `cid-url-names`.

- [ ] **Erich: review D-0101's three points,** format 0.15.0 among them.
- [ ] **Retire the aliases** once the targets and Action users have moved: drop `webid` from the
  schema, the variables, the target properties and `TOUCHSTONE_WEBID_*` in a later format.

## 2026-10-19 — the drafts of 19 October 2026 (D-0100)

W3C published the core WD of 19 October 2026 and the OpenID Connect, SAML and CID WDs of 15
October. The core draft replaces `as_uri` and `realm` with RFC 9728 protected resource metadata,
requires only `application/lws+json` of a container (and RDF isomorphism in the LWS profile), and
lets clients move resources between containers. On branch `spec/wd-2026-10-19`.

- [ ] **Erich: review D-0100's five points** (the seed's successor left Draft, the fallback and
  the breaking format change, the retired test, the readings in the new tests, the decoy).

## 2026-10-08 — what five server runs showed (D-0089 to D-0093)

On branch `server-run-fixes`. Each item fixes a place where Touchstone marked correct behaviour
down, or gave a result that depended on the run.

- [ ] **Erich: review format 0.13.0** (`run.id`, waiting out 429 and 503, `pages`) and the new
  test `type-search-content-types-identical` (status Proposed).
- [ ] **Erich: review D-0166's three points,** format 0.24.0 among them.

## 2026-10-07 — the gaps in client coverage (D-0087)

Of the 79 requirements that bind a client or a receiver, the client rules cited 58. On branch
`clients/coverage-gaps`, they cite 64, and COVERAGE.md section 4 gives a reason for each of the
other 15.

- [ ] **Erich: review format 0.12.0**, the one new `credentialSource` value
  `samlIdentityProvider`. It extends the frozen schema.
- [ ] **Erich: review the SAML identity provider's design:** no endpoint, assertions handed out by
  the session API, and harness-core's `SamlAssertions` made public through `issue()`.
- [ ] **Erich: review the readings** behind the two core rules (which relations are server-managed;
  why the combined update needs a task) and the reasons in `NOT_JUDGED`.
- [ ] **Later, if wanted:** judge that a saml2 subject token is base64url, as RFC 8693 defines the
  type, which needs a catalog entry first; an informational rule on the shape of the index's `type`
  key, which the plan counted a permission.

## 2026-10-05 — JSON Patch replaces JSON Merge Patch (D-0086)

W3C published `https://www.w3.org/TR/2026/WD-lws10-core-20261005/` on 5 October 2026. Its one
normative change (w3c/lws-protocol#255) makes JSON Patch (RFC 6902) the patch format every
server must support and advertise, on data resources and linksets, where the 21 September
draft named JSON Merge Patch. The other documents did not change.

- [ ] **Erich: review the two seeds' successors.** D-0086 left them Draft because the
  obligation changed (another format), as D-0057 did for `conditional-requests-supported`.
  Promoting either to Approved is moving it above the generated marker.

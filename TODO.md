# TODO

What is open. An entry that is done is removed: `DECISIONS.md` has what was decided, and the history of this file the
entry itself (the last version with every finished entry is the one of commit `5eb463b`).

## The specifications' own errors

They are in `FEEDBACK.md`, for the working group; a test is to ask no more than the text does.

- [ ] **Erich: decide** whether and how to post it. The deploy repo's `LWSWG.md` has longer write-ups of seven of the entries.

## 2026-12-24 — the MUST tests of `core/` against the drafts, at `9d010a6`

All 116 were read against the core draft of 18 December and the OAuth Profile of 15 December, for tests that a server could fail
while it obeys every MUST. Three readers who had not written them did so independently; each finding below was then checked
against the text of the drafts and RFCs, and against the engine. Eight are fixed without a change of the format (D-0172) and five with
format 0.26.0 (D-0173); `LegalChoicesSelfTest` holds the tests to all of them. The other 91 MUST tests are read too, in the next section.


Approved by Erich (2026-12-24), and drafted as format 0.28.0:

- [ ] **116. The 30 seconds a delivery may take.** No draft gives a limit, and a server that batches fails (Factoidal did, D-0112). *cantTell* when time runs out, or a longer wait.
- [ ] **118. Token endpoints that want client authentication,** which RFC 8693 section 2.1 leaves to the authorization server, fail four tests. A target cannot give the harness client credentials.

Small, for servers that are allowed but unlikely:

- [ ] **119.** Two members on one page wanted (`container-lws-profile-ld-json`, `delete-container-recursive-needs-every-member`); `Content-Range` with `*` for the length;
  a linkset whose first context is another's (`read-links-from-linkset`); a root linkset alice may not read; plain Turtle for a request with the profile; a set of
  one that is no array; an empty last page; 403 for the linkset of a deleted resource; the storage as an inbox; a did:key subject taken in another
  form than a JWT, or mapped to an HTTPS `sub`. And one test too lenient: `patch-json-patch-atomic` sends no `If-Match`, so a 428 passes it.

## 2026-12-24 — the other 91 MUST tests against the drafts, at `1ee1da9`

`access/` (15), `auth/` (36), `index/` (32) and `notifications/webhook` (8), read as those of `core/` were. The 31 negative tests of `auth/` hold: RFC 8693 section 2.2.2 fixes what each asks. The findings that
needed no change of the format are fixed, and five questions decided (D-0174); the others are in format 0.27.0 (D-0175). Entry 119 above has what is small here too.


Small, for servers that are allowed but unlikely:

- [ ] **142.** 403 for an agent without any grant that searches; a create refused because the server restricts the targets of `rel="type"` (core 8.1.2), which leaves most index tests at *cantTell*; a page that repeats an item of the last;
  and, where alice has a static token, `resource` in every token request is the container of a test that is over and deleted.

## 2026-12-22 — a full code review, at `214bb58`

Everything it found is fixed, but for the entries below. Not reviewed: whether each definition and catalog entry
says what its draft says. The Kotlin kit, the workflows and the target-server scripts were read, not run.

- [ ] **Not yet seen running:** the Action's `artifact-name` on GitHub (D-0161); `run-all.sh` and `interop-all.sh` as they are
  since D-0157, tried with a stand-in for `docker` only; lws-client's PHP job on GitHub since `9d532c4`.

## 2026-12-19 — a run as an OpenTelemetry trace (D-0136)

- [ ] **Try it against a Tempo.** It has been tested against an OTLP receiver of the tests' own, not a Tempo.

## 2026-12-15 — the servers and clients at their latest versions, and SAI-JS (D-0131)

- [ ] **SAI-JS:** an authenticated target and a client would need ID-JAG (its authorization agent's token chain), which
  no LWS suite has; ask the WG and the SAI authors.

## 2026-12-15 — the specifications of 15 December 2026 (D-0130)

- [ ] **Drop** the fallback for a challenge without `realm` once the targets send one.

## 2026-12-07 — the servers and clients tested, at their latest versions (D-0129)

- [ ] **Waiting on upstream:** the Community Solid Server (PR #126), sparq-lws-core, lwsd and Factoidal (0.41.0)
  are still not on the drafts of 23 November or later; re-pin when they move. Factoidal's recursive DELETE removed
  members the agent may not delete (`delete-container-recursive-needs-every-member`, D-0120): worth reporting.
- [ ] **Halcyon:** the MAY `type-search-safe` fails (a search moves the container's ETag), here and against
  vulcan's own Halcyon; `docker-halcyon` passed it on 2 December. Halcyon's to look at.

## 2026-12-07 — the specifications of 3 December 2026 (D-0127)

The weekly spec-drift job failed: new core and OpenID Connect WDs (3 December), and the access
requests and grants moved into two editor's drafts of their own (w3c/lws-protocol#310).

- [ ] **An `access` area** for client rules, approved by Erich (2026-12-24): in format 0.28.0.

## 2026-12-02 — the resource_metadata origin check, with a second origin (D-0126)

- [ ] **vulcan:** give the hosted client service a second origin (a second host name or port through Azure and
  nginx, its own certificate, and the test-hosts-only rule of `/touchstone/clients/`); until then the rule is
  inapplicable there.

## 2026-12-01 — the PreferLinkRelations preference, and what a server may add (D-0124)

- [ ] **Schema gap:** the client-rule `role` enum lacks `decoyStorage`, which OBSERVATION.md section 4.2 has listed since
  format 0.14.0 and the recorder assigns. Adding it is a format change. (`protectedResourceMetadata` came with 0.22.0.)
- [ ] **Not testable as asked:** what a server that applies `PreferLinkRelations` sends back, until the draft says
  how a request names relations (`FEEDBACK.md` 20).

## 2026-12-01 — tests for the SHOULDs a test can check (D-0121)

- [ ] **Waiting on upstream:** how a grant names its access request, before `access-notify-grant-created` can be
  tested; where the storage controller is told of a new access request (`access-notify-request-created`). `FEEDBACK.md` 21.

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

- [ ] **Swift's `--build-system native`** is deprecated in SwiftPM 6.4.1;
  `targetservers/clients/Dockerfile` uses it.

## 2026-10-26 — CID URL, not WebID (D-0101)

The LWS drafts never say "WebID"; an agent's identifier is a CID URL. On branch `cid-url-names`.

- [ ] **Retire the aliases** once the targets and Action users have moved: drop `webid` from the
  schema, the variables, the target properties and `TOUCHSTONE_WEBID_*` in a later format.

## 2026-10-07 — the gaps in client coverage (D-0087)

Of the 79 requirements that bind a client or a receiver, the client rules cited 58. On branch
`clients/coverage-gaps`, they cite 64, and COVERAGE.md section 4 gives a reason for each of the
other 15.

- [ ] **Later, if wanted:** judge that a saml2 subject token is base64url, as RFC 8693 defines the
  type, which needs a catalog entry first; an informational rule on the shape of the index's `type`
  key, which the plan counted a permission.


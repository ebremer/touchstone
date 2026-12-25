# TODO

What is open. An entry that is done is removed: `DECISIONS.md` has what was decided, and the history of this file the
entry itself (the last version with every finished entry is the one of commit `5eb463b`).

## The specifications' own errors

They are in `FEEDBACK.md`, for the working group; a test is to ask no more than the text does.

- [ ] **Erich: decide** whether and how to post it. The deploy repo's `LWSWG.md` has longer write-ups of seven of the entries.

## 2026-12-24 — the servers and clients at their latest versions (D-0182)

- [ ] **lws-drupal on Drupal 12.** Its `composer.json` and modules ask for `^11.3`; its commands, and the image's `entrypoint.sh`, are Drush's, and Drush 15
  leaves commands to Drupal's `dr`. First lws-drupal, then the image.
- [ ] **lws-drupal answers some writes with 500 on Drupal 11.5, and loses some it reports as done** (D-0184). Drupal's database cache hides a deadlock,
  so lws-drupal does not run the operation again. Fixed on its branch `fix/deadlocks-in-the-database-cache`: to merge, to pin here, and to put on vulcan;
  and to report to Drupal if Erich wants that. Until then a run of lws-drupal may fail tests at random.
- [ ] **Erich: decide** whether Halcyon in Rust (`ebremer/Halcyon`), which vulcan runs, becomes a target. Its repository is not public, so the image could
  not be built by others.

## 2026-12-22 — a full code review, at `214bb58`

Everything it found is fixed, but for the entries below. Not reviewed: whether each definition and catalog entry
says what its draft says. The Kotlin kit, the workflows and the target-server scripts were read, not run.

- [ ] **Not yet seen running:** the Action's `artifact-name` on GitHub (D-0161); `run-all.sh` and `interop-all.sh`
  leaving out a server that does not build, start or answer and going on with the others (D-0157), tried with a stand-in for `docker` only; lws-client's PHP job on GitHub since `9d532c4`.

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
- [ ] **Halcyon:** the MAY `type-search-safe` failed (a search moved the container's ETag), here and against
  vulcan's own Halcyon. Here it passed on 19 December and twice on 24 December; vulcan's has not been tried again.

## 2026-12-02 — the resource_metadata origin check, with a second origin (D-0126)

- [ ] **vulcan:** give the hosted client service a second origin (a second host name or port through Azure and
  nginx, its own certificate, and the test-hosts-only rule of `/touchstone/clients/`); until then the rule is
  inapplicable there.

## 2026-12-01 — the PreferLinkRelations preference, and what a server may add (D-0124)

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


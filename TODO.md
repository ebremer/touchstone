# TODO — prioritized

Output of a full code + spec-conformance review, **2026-09-02**, against
**"Linked Web Storage Protocol 1.0", W3C Working Draft 21 August 2026**
(`https://www.w3.org/TR/2026/WD-lws10-core-20260821/`) and the four authentication
suites now published on `/TR/` (3 and 21 August 2026).

The repo's catalog baseline was the **22 June 2026** WD (D-0002); the spec moved on
21 August. Everything in P1 followed from that; P0 and P2 are defects independent of it.
**Every priority is done** (DECISIONS.md D-0038 to D-0046). What remains open is the
notification suite, deferred on purpose (D-0041).
The `check_drift.py` output quoted below is the state that prompted the work. Re-run
against the 21 August draft, it reports no drift; against the 21 September draft it
reports 14 changed clauses (next section).

How the spec findings were derived (reproducible):

```sh
curl -sSL -o /tmp/WD-lws10-core-20260821.html https://www.w3.org/TR/2026/WD-lws10-core-20260821/
cd tools/extractor
python check_drift.py --spec /tmp/WD-lws10-core-20260821.html ../../catalog/lws10-core.ttl
#   catalog entries checked: 162; spec normative blocks: 192
#   info: 50 uncatalogued normative block(s)
#   DRIFT: 20 catalog clause(s) no longer present in the spec
```

---

## 2026-12-22 — a full code review, at `214bb58`

Reviewed: the six Java modules, the definitions' tooling, the kits and adapters, the workflows, the target-server
scripts and the docs. Not reviewed: whether each definition and catalog entry says what its draft says. The Kotlin
kit, the workflows and the target-server scripts were read, not run. None of these items was already open here or
decided in `DECISIONS.md`. Each item was reproduced on loopback, with a stub or a scratch instance, unless it says
*(read)*, which means found by reading the code only. What is ticked is fixed; the rest is open.

All six modules' tests pass at this commit, as do the ten checks of `tools/definitions/check.py`, and
`check_published.py` finds all nine catalogs current. Paths are shortened: `core/`, `fixtures/`, `clients/`,
`driver/`, `cli/` and `mcp/` are the modules' main packages.

### First: what can hurt a server or a user

- [x] **Clean-up deletes whatever the server names, with alice's token.** `core/engine/RunSession.java:225` takes any
  `Location` as the run root or a test container, and the end of the run sends it `DELETE` with `Depth: infinity`: a
  server under `/data/` that answered `Location: /` was sent `DELETE /`, twice. `deleteMembers` (702) follows a
  listing's ids anywhere: another origin was sent `HEAD` and `DELETE` with alice's bearer token, and a resource
  outside the run root was sent `DELETE`. Fix: refuse a `Location` or member that is on another origin, or that is the
  parent, an ancestor or the registered URL; send credentials only to the target's origin. *(Read)*: the same goes for
  `cleanup: true` (`TestExecution.java:218`, `291`) and for the `rel="next"` pages `Paging` follows. → **Done** 2026-12-22
  (D-0139), those included. Still possible: a `Location` that names an existing resource beside the run root.
- [x] **One client session can take down the client-session service.** JSON Patch `copy`
  (`fixtures/lws/JsonPatch.java:66`) can double a document with each operation, and `clients/ClientLab.java:546`
  checks the storage limit before the patch, counting only the request's own bytes. A 782-byte patch made a 29.9 MB
  resource under the 16 MiB limit; with ten more operations, a JVM with a 1 GB heap collected garbage until it was
  killed. All sessions share that JVM. Fix: limit the result's size inside `JsonPatch.apply`, and check the limit on
  the result. The deployment answers only Erich's hosts (D-0098), but the service is open by default for whoever else
  runs it. → **Done** 2026-12-22 (D-0140).
- [x] **A session can also outgrow its limits slowly.** `RefLwsServer.usage()` (881) leaves out linksets, description
  resources and *(read)* subscriptions: 30 MB of linksets were kept under the 16 MiB limit. `POST …/tokens/{name}` has
  no rate limit and its tokens are never dropped (`clients/Session.java:79`): 300 of 300 were minted without a 429.
  Fix: count them all; put the session API behind the rate limit; drop expired tokens. → **Done** 2026-12-22 (D-0140);
  the redirects that moves leave are counted too, and the page URLs of a deleted container dropped.
- [x] **Credentials reach the client session's traffic log**, though the start page says they never do. A token
  request that is not labelled `application/x-www-form-urlencoded` is logged raw (`ClientLab.java:1188`; `fetch` with
  a string body sends `text/plain`). A session token in an unlisted query name or header (`?token=`, `X-Auth-Token`)
  is logged raw, and reaches the results, the EARL and the JUnit (1360). In a proxy session, a token request sent
  before the metadata is read is taken for a create in a container (`clients/ProxySession.java:394`), and the real
  server's access token is logged. Fix: redact any token the session knows wherever it appears, any body sent to a
  token or sign-in endpoint, and everything under the proxy's issuer. → **Done** 2026-12-22 (D-0141). Still open: such a
  token request is judged as a create in a container, since the role is inferred as before.
- [x] **A web page can drive the MCP server.** The HTTP endpoint checks neither `Origin` nor `Host`, so DNS rebinding
  reaches it on loopback: with both set to `evil.example`, `initialize` and `start_run` worked
  (`mcp/config/HarnessConfig.java`). D-0046 decided the loopback bind only. Fix: allowed hosts and origins, with the
  MCP SDK's transport security validator. → **Done** 2026-12-22 (D-0142).
- [x] **A run id can leave the runs directory.** `get_report` with `runId: "../outside"` returned a report file from
  outside `runs/` (`core/report/RunDirs.java:112`). Only the bundle's fixed file names can be read. Fix: accept only a
  run id's form, and check that the path stays inside. → **Done** 2026-12-22: an id is compared with the names in the
  runs directory and never made part of a path, so bundles with older names stay readable. The EARL resource
  (`mcp/mcp/McpResources.java`) had the same hole a second time.

### Verdicts that are wrong, or lost

- [x] **One response can lose a whole run.** A quoted `WWW-Authenticate` parameter of about 2,000 characters overflows
  the stack (`core/engine/Challenges.java:29`), and `TestExecution.java:85` catches only `RuntimeException`, so the
  run ends with no report. Fix: possessive quantifiers, and any `Throwable` in a test makes that test cantTell. →
  **Done** 2026-12-22 (`Challenges`, `TestExecution`; the reference client had the same pattern): a quoted value is
  read without the stack, any error in a test ends that test alone, as cantTell, and the answer that caused it is in
  its record. `HostileResponsesTest`.
- [x] **A response body that stalls hangs the run for good.** The timeout in `core/engine/Http.java:98` ends at the
  headers: with a 2 s timeout, a server that sent one byte of body still held the run after 25 s. The body has no size
  limit either (111). `EXECUTION.md` 4.2 gives every request a timeout. Fix: a deadline and a limit for the whole
  exchange. → **Done** 2026-12-22 (D-0143; `Http`): the timeout runs to the last byte, and a body is read up to 16 MiB
  (target property `maxBody`). `HostileResponsesTest`.
- [x] **RDF comparisons can use another test's base.** `core/engine/JsonLdGraphs.java:54` shares one `JsonLdOptions`,
  on which Jena sets the base for each parse. With 8 threads, 4,867 of 32,000 parses resolved relative IRIs against
  another document's base: a false MUST failure, now and then. Fix: new options for each parse. → **Done** 2026-12-22
  as described (`JsonLdGraphs`). `HostileResponsesTest` parses 4,000 documents on 8 threads.
- [x] **A 429 or 503 on the storage description makes tests inapplicable, and the target conformant.**
  `RunSession.java:425` reads anything but 200 as "advertises nothing", and keeps it for the run. `EXECUTION.md` 4.5
  says cantTell; 4.3 says "not 200". Fix both, with a decision. → **Done** 2026-12-22 (D-0144; `RunSession`): cantTell
  once waiting has not helped, and any other answer than 200 still advertises nothing. `AdvertisesTest`.
- [x] **References are resolved by RFC 2396, not RFC 3986.** With `java.net.URI`, `?page=2` against `/search` gives
  `/?page=2`, and an empty reference gives the directory; a link with `anchor=""` is dropped. A server that pages with
  `<?page=2>; rel="next"` is misjudged. `LinkValues.java:91`, `Evaluator.java:108`, `RunSession.java:225`, `526`,
  `702`, `Paging.java:115`, `TestExecution.java:218`; the reference, its client and `clients/` have the same pattern
  *(read)*. Fix: one RFC 3986 resolver, such as Jena's IRIx. → **Done** 2026-12-22 (D-0148; `References` in the engine
  and the client service, `Refs` in the reference): RFC 3986 section 5.2, against the examples of section 5.4.
  `ReferencesTest`, `RefsTest`.
- [x] **A server that signs with EdDSA fails.** `core/engine/Jwts.java:110` takes any key that is not EC for RSA, so a
  valid Ed25519 signature is "not verified". `resignWithUnknownKey` (94) throws for ES384 and EdDSA tokens, which ends
  as cantTell, and so as non-conformant. → **Done** 2026-12-22 (D-0148; `Jwts`): EdDSA, ES384 and ES512 are verified,
  and a token can be signed again with an unknown key of each; an algorithm the engine cannot verify, such as ES256K,
  is cantTell. `EnginePartsTest`.
- [x] **A malformed `Location` is "the engine failed", without its trace** (`Evaluator.java:108`), where it should
  fail the step that received it. → **Done** 2026-12-22 (D-0148; `Evaluator`, EXECUTION.md 7.3): the step fails, with
  its exchange. So does a paged listing whose `next` link is no URL. `HostileResponsesTest`.
- [x] **JSON with text after it passes as JSON.** `{"a":1} <html>` parses, and so do duplicate members
  (`core/engine/Templates.java:27`); `EXECUTION.md` 7.8 says a body that does not parse fails. The driver reads its
  adapters' lines the same way *(read)*. Fix: `FAIL_ON_TRAILING_TOKENS`, strict duplicate detection. → **Done**
  2026-12-22 (D-0146; `Templates`, `AdapterConnection`, EXECUTION.md 7.8, PROTOCOL.md 2). `HostileResponsesTest`,
  `AdapterConnectionTest`.
- [x] **`ifMatch: current` after a 429 or 503 sends no `If-Match`** *(read)*: `core/engine/Requests.java:113` ignores
  the status of its `HEAD`. It should be cantTell. → **Done** 2026-12-22 (D-0148; `Requests`, EXECUTION.md 6):
  cantTell. `HostileResponsesTest`.
- [x] **A correct client with two requests in flight fails a MUST rule.** Every token request clears all the 401s
  before it (`clients/Recorder.java:185`), so after 401(a), 401(b), token(a), 401(c), token(b),
  `client-token-after-discovery-checks` fails. The code does what `OBSERVATION.md` 4.10 says, so the contract changes
  too: remove only the URL that the token request names. → **Done** 2026-12-22 (D-0145; `Recorder`, OBSERVATION.md
  4.10): a token request answers one 401 of the URL it names and leaves the others. `RecorderTest`.
- [x] **A URL that `java.net.URI` refuses goes unrecorded.** A query with `{`, `|` or `%zz` gets a 500 and no log
  entry, so nothing judges it (`ClientLab.java:1313`, `1353`, `Recorder.java:233`); a create has already been done by
  then *(read)*. Fix: parse tolerantly, and always record the exchange. → **Done** 2026-12-22 (`Recorder.parse`): a
  character that may not be in a URL is read percent-encoded, the log keeps the URL as it was sent, and an answer the
  ledger cannot read is still recorded. `ClientLabTest`, `ProxyRulesSelfTest`.
- [x] **An adapter that cannot verify notifications passes the four forgery MUST rules.** `driver/Inbox.java:116`
  answers 401 for any error, `internal` and `unsupported` included. `PROTOCOL.md` 5.2 gives 401 to a notification that
  did not verify. Fix: only `verification` is a refusal; anything else stops the drive. → **Done** 2026-12-22 (D-0147;
  `Inbox`, `DriveSession`, PROTOCOL.md 5.2): only a `verification` error is answered 401; after any other the delivery
  gets no answer and the drive is noted as stopped. `DriverSelfTest`.
- [x] **A client that only takes a bearer token loses every drive after the first `tokenExpired` task**, which expires
  the session's one token (`driver/DriveSession.java:277`). Fix: a new token and `configure` before each drive. →
  **Done** 2026-12-22 (D-0148; `DriveSession`, OBSERVATION.md 12). `DriverSelfTest`.
- [x] **`"etag": null` from an adapter is bound as a value** (`driver/DriveRunner.java:120`), so the PUT goes out
  without `If-Match` and the client fails `client-put-conditional`. `PROTOCOL.md` 4 says null means absent. → **Done**
  2026-12-22 (`DriveRunner`): the capture selects nothing, and the drive stops there. `DriverSelfTest`.
- [x] **`touchstone drive` exits 0 when nothing was tested**: with a misspelt `--rule`, or an adapter whose
  `configure` fails (`cli/DriveCommand.java:112`). `docs/cli.md` says 2 is "no verdict". → **Done** 2026-12-22
  (D-0148; `DriveCommand`, `Driver.Report.nothingTested`, docs/cli.md): exit 2, with the reason. `DriveCommandTest`.
- [x] **A mistyped directory counts as empty** *(read)*. `coverage --definitions typo` reports 0 covered and exits 0
  (`cli/CoverageCommand.java:64`), which `CoverageCommandTest` relies on; `run --catalog typo` skips the requirement
  check (`cli/RunCommand.java:125`). Fix: exit 2. → **Done** 2026-12-22 (D-0148; `RunCommand`, `CoverageCommand`):
  exit 2, and so for a catalog directory that holds no requirement. `RunCommandTest`, `CoverageCommandTest`.
- [x] **In a proxy session `lostCreateResponse` is spent on a POST the server refused** (`ProxySession.java:291`).
  `OBSERVATION.md` 6.2 says a POST that creates. → **Done** 2026-12-22 (D-0148; `ProxySession`, OBSERVATION.md 11): it
  waits for a POST the server answers with 201. `ProxyRulesSelfTest`.

### Reports and redaction

- [x] **Response headers are redacted by name only.** A JWT in a `WWW-Authenticate` description, or `?access_token=`
  in a `Location`, stays in the trace (`core/results/Redaction.java:59`; DESIGN.md 7.2). Fix: scrub the values as
  bodies are scrubbed. → **Done** 2026-12-22 (`Redaction`): the values of headers, of the checks on them, and of the
  reasons that quote them are scrubbed for credential parameters and JWTs, and so is a JWT in the request URL. Two
  more in the same place: a quote inside a credential member no longer ends its redaction, and a body made to be slow
  to redact is not. Not caught: an opaque token in a header, outside a named parameter. `RedactionTest`.
- [x] **A binary body makes `junit.xml` invalid.** `core/report/JUnitXmlReport.java:77` keeps characters XML forbids.
  The client service's JUnit uses the same code. → **Done** 2026-12-22 (D-0149; `JUnitXmlReport`): a character XML 1.0
  cannot write becomes U+FFFD, in the client service's JUnit too. Half a surrogate pair, which `"\ud800"` in a
  server's JSON is, stopped `junit.xml`, `report.html` and `report.md`, and no longer does. `ReportsTest`.
- [x] **A DEL character (U+007F) in a body stops the PDF**, and with it the run's exit: `core/report/PdfReport.java`
  `wa()` keeps it, PDFBox refuses it, and `Reports.writeAll` throws. The CLI then exits 2 for a finished run, and the
  MCP server drops the run's result *(both read)*. Fix: drop it, and let no single report format fail the others. →
  **Done** 2026-12-22 (D-0149; `PdfReport`, `Reports`, `RunCommand`, `RunStore`): it is drawn as a space, and each
  report is written on its own. A run keeps its verdict and its exit code, and says which report is missing.
  `ReportsTest`, `RunStoreTest`.
- [x] **A registry that does not parse prints its secrets.** The YAML parser quotes the line, so an unclosed quote on
  a `token.alice` line puts the token in the MCP tool's error, and *(read)* in the CLI's stderr and the adapter
  registry's (`core/exec/TargetRegistry.java:47`). Fix: report only the file, line and column. → **Done** 2026-12-22
  (`RegistryFile`, for both registries): the error names the file and the place, and neither the line nor the
  exception that quotes it. `TargetRegistryTest`, `AdapterRegistryTest`.
- [x] **`touchstone drive` loses its results to half a surrogate pair** *(read)*, which `"\ud800"` in a client's JSON is:
  `Files.writeString` refuses it (`cli/DriveCommand.java:129`), as it did for a run's reports. Fix: write the bytes.
  → **Done** 2026-12-22: `results.json` is written as `run.json` is, which escapes it again. `DriveCommandTest`.

### The MCP server

- [x] **A failed run is "still running", with no reason.** `RunJob.error()` has no reader: `get_run` says FAILED and
  not why, and `get_failures` says to poll until COMPLETE, for ever (`mcp/tool/RunTools.java:262`). → **Done**
  2026-12-22 (D-0149; `RunJob`, `RunTools`): `get_run` has a `problem`, and the tools that need results say that the
  run failed, and why. An `Error` ends a job too, which left it running for ever. `RunStoreTest`.
- [x] **A catalog or definitions directory that is not there counts as empty here too** (`mcp/config/Catalog.java`,
  `mcp/definitions/TestDefinitions.java`): the server starts, and runs without checking the requirement IRIs. The CLI
  refuses since D-0148; the MCP server documents an unset one, so tell unset from mistyped. → **Done** 2026-12-22
  (D-0150): one that is set must be there and hold something, and definitions need a catalog.
  `StartupDirectoriesTest`.
- [x] **`run_one` and `get_trace` leave out the test's reason**, so an inapplicable test comes back with no steps and
  no explanation (`mcp/dto/Dtos.java`, `TraceDto`). → **Done** 2026-12-22: `reason` in both. `RunStoreTest`.
- [x] **Stopping the server abandons its runs.** On SIGTERM the run root stays on the target and no report is written
  (`HarnessConfig.java:33`). Fix: signal the runs, and wait a bounded time for their clean-up. → **Done** 2026-12-22
  (D-0149; `RunStop`, `Engine`, `RunStore`): the runs end early, delete what they created and write their reports, and
  the server waits up to 20 s for them; `run_one` too. `RunStopTest`, `RunStoreTest`, `TouchstoneMcpStdioTest`.
- [x] **Server text without the untrusted label** *(read)*: `get_failures`, `get_report` and the `report://` resources
  carry values the server sent, and only the trace tools say so (DESIGN.md 7.3). → **Done** 2026-12-22 (D-0151): each
  says so. `RunStoreTest`, `TouchstoneMcpEndToEndTest`.
- [x] **Runs are never evicted, limited or cancellable** *(read)*: `RunStore.jobs` keeps every trace, and any number
  of runs can start at once. → **Done** 2026-12-22 (D-0151; `RunStore`, `cancel_run`): four at once, the latest twenty
  in memory. `RunStoreTest`.
- [x] **A connected client holds the HTTP server's exit for 30 s**: the event stream it keeps open counts as an active request
  (`spring.lifecycle.timeout-per-shutdown-phase`). Runs no longer wait for it (D-0149). Fix: end the streams first.
  → **Done** 2026-12-23 (D-0161): `StopWithClientsTest`.
- [x] **Small ones:** a large `page` overflows `get_failures` (`RunTools.java:156`); stopping a client during its
  drive job ends in a `NullPointerException` (`mcp/driver/DrivenSessions.java:207`), and nothing stops two jobs from
  using one `DriveSession` at once *(read)*. → **Done** 2026-12-22 (D-0151; `DriveSession`, `DrivenSessions`): the
  drive ends as `STOPPED`, and a session drives one rule at a time. `DriverToolsTest`.

### The driver and the client-session service

- [x] **Set-up that fails leaks a process.** If the inbox port is taken or `discover_storage` breaks, the verifier
  adapter and the inbox stay up (`DriveSession.java:93`), and the MCP server is long-lived. → **Done**
  2026-12-22 (D-0153): `setUpThatFailsStopsWhatItStarted`.
- [x] **An adapter that stops reading blocks the driver for good:** writing to its stdin has no timeout
  (`driver/protocol/AdapterConnection.java:83`). → **Done** 2026-12-22 (D-0153): the operation's timeout covers
  it, and closing does not wait for it.
- [x] **`driver check` passes an adapter that ignores `shutdown`** *(read)*: it closes stdin before it waits
  (`driver/AdapterChecker.java:140`). → **Done** 2026-12-23 (D-0160): `AdapterCheckerTest`.
- [x] **CORS preflights skip the rate limit** and are recorded, so anyone with a session's public id can push its real
  traffic out of the log (`ClientLab.java:510`). → **Done** 2026-12-22 (D-0153): a limit of their own, and a tenth of the
  log at most for them and for refused requests, which were recorded without a limit too.
- [x] **Deliveries:** an inbox answer over 64 KiB counts as no answer, where the documentation says it is cut
  (`clients/Outbound.java:110`); Jetty keeps one destination for each inbox host for the life of the service.
  → **Done** 2026-12-23 (D-0161): `OutboundTest`.
- [x] **The session page** *(read)* offers "Start task" for the third decoy's rule on a service with no second origin,
  which the API refuses with 409, and has no text for the `extensions` trap (`static/session.js`). → **Done**
  2026-12-23 (D-0161): `SessionPageTest`.
- [x] **The driver's tests write everything at DEBUG.** `harness-driver` has no `logback-test.xml`: 800,000 lines and
  297 MB when half done, and the same three twins take 75 s, against 34 s at WARN. All 61 twins pass in under a minute
  in 8 processes. Fix: add the file, and run the twins in parallel. → **Done** 2026-12-22: `DriverSelfTest` drives its
  twins side by side, and all of it takes 66 s.

### The reference server and its authorization server

The oracle must not do what the drafts forbid, since no definition is tried against a better one.

- [x] **A client's `Link` headers never reach the linkset.** After a create with `rel="license"`, neither the linkset
  nor the `GET` has the link. A PUT with `Prefer: set-linkset` answers `Preference-Applied: set-linkset` and changes
  neither the linkset nor its ETag (`fixtures/lws/RefLwsServer.java:2720`, `2803`). Core 9.3 says the server MUST
  replace it. `RefLwsServerTest` checks only the header. → **Done** 2026-12-22 (D-0151; `LinkField`, `RefLwsServer`).
  `RefLwsServerTest`, `LinkFieldTest`.
- [x] **A definition that reads the linkset** after a create with a `Link` header, and after a combined update: nothing
  tests that a server keeps those links. Its verdicts are for Erich to review (D-0069 has two servers keep them only when
  asked to with `Prefer`). → **Done** 2026-12-23 (D-0162), proposed: `core/linksets#linkset-from-create-links` (SHOULD)
  and `#linkset-replaced-by-combined-update` (MUST).
- [ ] **Erich: review** D-0162's four points, D-0163's two tests, and D-0164's three points.
- [x] **A definition that a PUT with `Link` headers and no `Prefer` leaves the linkset as it is:** "with no default impact
  on the associated linkset resource" (core 9.3), a MUST that no test checks (D-0162). → **Done**
  2026-12-23 (D-0164), proposed: `core/linksets#linkset-unchanged-by-content-update`.
- [ ] **Later, if wanted:** the same for a PATCH of the content with `Link` headers and no `Prefer` (D-0164).
- [x] **Conditional writes are not atomic.** Of four PUTs at once with the same `If-Match`, more than one succeeded in
  213 of 300 rounds; concurrent PATCHes that all answered 204 lost members in 199 of 200; a create in a container
  being deleted can leave an orphan. Fix: check and change under one lock. → **Done** 2026-12-22 (D-0151), reads too.
  `RefLwsServerTest`: four PUTs at once, and PATCHes, and a create in a container being deleted.
- [x] **A Turtle literal of a few thousand characters makes its resource and the container's listing answer 500**:
  `TURTLE_STATEMENT` (327) overflows the stack. Fix: possessive quantifiers. → **Done** 2026-12-22, a long list of types too.
- [x] **An IRI `java.net.URI` refuses, in a `Link` or in Turtle, gives 500 after the change is half made** (3682,
  3709): the resource exists but is not listed. → **Done** 2026-12-22 (D-0152): it is passed over.
- [x] **PATCH turns any resource into `application/json`** (2946), `application/ld+json` included, and patches a
  `text/plain` body that starts with a number. → **Done** 2026-12-22 (D-0152).
- [x] **Validators:** a member's change does not renew its container's `Last-Modified`, nor a child container's the
  grandparent's ETag, so a changed listing gets 304; the storage description and the root's listing share one strong
  ETag; a later page's own ETag gets 200, and page 1's gets 304 (1555–1650, 2862). → **Done** 2026-12-22 (D-0152),
  and each media type of a listing has an ETag of its own.
- [x] **Definitions for two MUSTs of the OpenID suite** that no test covers: an ID Token whose subject's document has
  another `id` (the CID suite has `authn-cid-document-id-mismatch`), and one whose `aud` leaves out the client. The
  reference server refuses both since D-0154. New tests, so their verdicts are for Erich to review. → **Done**
  2026-12-23 (D-0162), proposed: `auth/oidc/manifest#authn-oidc-document-id-mismatch` and
  `#authn-oidc-audience-excludes-client`.
- [x] **RFC 9110 on reads and writes:** `HEAD` with `Range` gives 206, an unknown range unit 416, a stale `If-Range`
  206; an `If-Match` list never matches, nor does an `If-None-Match` list or weak tag on `GET` (1557, 1622, 2824). →
  **Done** 2026-12-23 (D-0159): `RefLwsServerRequestsTest`, as the next three.
- [x] **OpenID Connect:** a token is issued though the subject's document has another `id`, and though `aud` leaves
  out the client, both MUSTs of the suite (`fixtures/as/SubjectTokens.java:275`). The CID suite has
  `authn-cid-document-id-mismatch`; consider its OpenID counterpart. → **Done** 2026-12-22 (D-0154), in the
  reference server; the definitions have an item of their own, above.
- [x] **Tokens accepted too easily:** access tokens with `typ: JWT` or none, where RFC 9068 asks for `at+jwt`
  (`fixtures/lws/TokenValidator.java:70`); an Ed25519 credential whose header says RS256, and a P-256 `did:key`
  without its `z` (`SubjectTokens.java:135`); *(read)* a SAML assertion with no `Recipient`, or whose confirmation has
  expired (409). → **Done** 2026-12-22 (D-0154): `SubjectTokensTest`, `SecuredRefLwsServerTest`.
- [x] **A malformed token request gets an HTML 500**, such as `sub: did:key:` or `%zz` in the form
  (`fixtures/as/RefAuthorizationServer.java:393`). RFC 6749 asks for a JSON error. → **Done** 2026-12-22 (D-0154).
- [x] **The renaming deployment:** moved A→B→A, the linkset is 404; moved A→B→C, the first name is 404, not 301 (2590,
  2644). → **Done** 2026-12-23 (D-0159).
- [x] **Headers too large to send:** a 900 KB link accepted into a linkset makes every `GET` of its resource 500, and
  so does a 6.6 KB type filter in the search (3280, 3996). Since D-0151 a create's `Link` header can do it too, with
  several hundred short relative links. → **Done** 2026-12-23 (D-0159): 507 for the links, 422 for the filter.
- [x] **The reference client:** `read` corrupts binary bodies, which pass through a UTF-8 string
  (`fixtures/client/RefHttp.java:601`); *(read)* `verify_notification` always reports no activities
  (`RefAdapter.java:663`), and `RefInbox` accepts a signature that does not cover `content-digest`. → **Done**
  2026-12-22 (D-0158): `RefAdapterTest`.
- [x] **Small ones:** an unquoted `rel=type` on a create makes a data resource, not a container (2677); `Allow` is the
  same for every resource (1261), so a text resource offers the PATCH it answers with 415; *(read)* a recursive
  `DELETE` announces only the top container (3013). → **Done** 2026-12-23 (D-0159).
- [x] **Dead code** *(read)*: `SelfIssuedVerifier`, `SelfIssuedCredentials` and `IdentityDocumentHost` are used only
  by `SelfIssuedNegativeMatrixTest`, which therefore tests nothing that runs; `FixtureServers` is empty. Point the
  matrix at `SubjectTokens`. → **Done** 2026-12-23 (D-0159).

### Starter kits and adapters

- [x] **The Java and Rust kits let the client's prints onto stdout**, which breaks the adapter; D-0107 says every
  runner routes them to stderr. Java: `System.setOut(System.err)`, as Kotlin does. Go and C++ cover only part: a Go
  package's own `log.New(os.Stdout, …)` and C++'s `printf` still reach it. → **Done** 2026-12-22 (D-0156), Go and C++
  included: `driver/kit-tests/`. What is still not caught is in the decision.
- [x] **A client's failure can end the adapter:** an `Error` in Java, a `CancelledError` in Python, a floating
  rejected promise in JavaScript. `PROTOCOL.md` 3 says the adapter reports it and keeps running. → **Done** 2026-12-22
  (D-0156).
- [x] **On Node 24 and later the JavaScript kit splits a request at a raw U+2028**, because `readline` does
  (`kits/js/adapter-runner.mjs:29`), and the adapter is broken. The kit's CI uses Node 22, where it does not happen;
  Factoidal's job uses 24. Fix: split on `\n` by hand. → **Done** 2026-12-22 (D-0156), and CI runs the kit on both.
- [x] **An invalid error `kind`, or `http` without a valid status, breaks the adapter** in seven kits, and the status
  in Rust; JavaScript and Python check them. Reproduced with `http` and status 0, as for a request that got no
  response, in all but Kotlin *(read)*; an unknown `kind` *(read)*. Fix: send `internal`. → **Done** 2026-12-22
  (D-0156), in every kit.
- [x] **The Go kit panics on a nil `*Error`**, which a successful operation can return: `kits/go/runner.go:232` guards
  against it, then calls `err.Error()`. **The C# kit ends on a result it cannot serialize**, such as NaN. → **Done**
  2026-12-22 (D-0156), and Kotlin, which wrote a bare NaN.
- [x] **`check_kits.py` cannot see a missing operation:** it looks for a substring, so `read` is found in
  `read_linkset`. With `read`, `update` and `patch` taken out of the JavaScript kit, it reported none of them. →
  **Done** 2026-12-22: each of the 778 declarations, taken out alone, is reported.
- [x] **Factoidal's adapter:** access documents with `permission` (D-0130) are answered `invalidArguments`, not
  `unsupported`; a malformed 200 is reported as `http` 200, not `protocol`; a linkset that is not JSON breaks the
  schema. Its README still says 57 rules passed, and that it writes policies. → **Done** 2026-12-23 (D-0160): 40 of
  60 pass, as before the change; the client has to follow the drafts for the rest. `tools/driver/check_adapter.py`.
- [x] **The SAI adapter:** any failure that is not a fetch failure becomes `authentication`; a body that times out
  becomes `internal`; a service without a `serviceEndpoint` breaks the schema. **CI does not check it**, though
  `driver-kits.yml` says each adapter is checked. → **Done** 2026-12-23 (D-0160), in CI too.
- [x] **Small ones:** JavaScript and Python delete nulls inside documents, not only absent members; Python waits for
  the client's threads after `shutdown`; five kits report the client's own invalid-argument exceptions as
  `invalidArguments`; eight kits cannot send `problem`; the Java README does not say to change `mainClass` *(read)*. →
  **Done** 2026-12-23 (D-0160), all five: `driver/kit-tests/`.

### CI, distribution and tools

- [x] **The weekly drift job does not report a new MUST in an editor's draft.** `check_drift.py` prints it as
  information and exits 0, and `check_published.py:140` drops that output, for the OAuth, access, ODRL, index and
  webhook drafts. Fix: fail, or at least print, when there are new normative blocks. → **Done** 2026-12-22
  (D-0155): it fails, and also on a requirement added to a paragraph the catalog knows.
- [x] **`run-all.sh` and `interop-all.sh` can exit 1, "not conformant", when a target could not be run** *(read)*,
  stop before the later targets, and leave the servers running. Fix: a trap that exits 2 and tears down. → **Done**
  2026-12-22 (D-0157), and the later targets are tested. Tried with a stand-in for `docker`, not with the servers.
- [x] **The Action's artifact has a fixed name** *(read)*, so a matrix, or using the Action twice in a workflow, fails
  on the second upload (`action.yml:153`). Fix: an `artifact-name` input. → **Done** 2026-12-23 (D-0161); not tried
  on GitHub.
- [x] **`COVERAGE.md`'s client table is one short:** `gen_coverage.py:285` has no column for `untried`, so the MUST
  row says 81 and its columns add up to 80. → **Done** 2026-12-22 (D-0158).
- [x] **Small ones** *(read)*: no workflow sets `permissions`; `driver-kits.yml` does not run when the root `pom.xml`
  changes; `clause_hash.py --check` runs nowhere (it passes); no enforcer rule keeps Spring out of `harness-core`;
  `run-all.sh` leaves `local.env`, with its database password, readable by others. → **Done** 2026-12-22 (D-0157,
  D-0158), all five.
- [x] **Engine, small ones** *(read)*: two runs at once of a target with `ReachableFixtures` want the same port; a
  registry with an id twice keeps the last silently; a `timeout` that is not a number gives a bare
  `NumberFormatException`; the lint counts a `capture` inside `some`, `every` or `none` as bound, which the engine
  never binds (no definition has one). An interrupted run no longer waits for its remaining tests (D-0149). → **Done**
  2026-12-23 (D-0161), all four: `RunStoreTest`, `TargetRegistryTest`, `HostileResponsesTest`, `MediaTypesTest`.
- [x] **Ctrl-C leaves a `touchstone run` on its target** *(read)*: the CLI has no shutdown hook, so the run root stays and
  no report is written, as was so for the MCP server. Fix: request the run's `RunStop` and wait, as `RunStore` does.
  → **Done** 2026-12-22 (D-0150; `ExitGuard`): the run ends early, cleans up and writes its reports.
  `RunCommandTest`.
- [x] **Tests for D-0150 and for `drive`'s results:** a `touchstone run` told to exit with SIGTERM, as `TouchstoneMcpStdioTest`
  does it for the server; a catalog that is set and not there, definitions without a catalog, and neither set; half a
  surrogate pair in a client's answer. → **Done** 2026-12-22: `RunCommandTest`,
  `StartupDirectoriesTest`, `DriveCommandTest`.
- [x] **Run every suite, and write the tests for D-0151,** before its branch is merged. None was run on D-0150 or D-0151,
  which were only compiled. To write: `cancel_run`, a fifth run, a twenty-first finished one, the reason of an inapplicable
  test and the labels; a client stopped during its drive, and a second drive in its session; a `Link` header in the
  linkset after a create and after a combined PUT; four PUTs at once with one `If-Match`, and PATCHes at once. → **Done** 2026-12-22: every suite passes.

### Docs that disagree with the code

- [x] **Counts:** `definitions/README.md:42` says 220 definitions (273); `docs/mcp-client-development.md:30` 58 client
  rules (60); `README.md:59` 6 spec modules (9 catalogs); `tools/definitions/README.md:25` 55 negative controls (71);
  `harness-clients/README.md` eleven tasks and 25 inapplicable rules (12 and 26); `targetservers/README.md:188` 77
  combinations. → **Done** 2026-12-22, and some more: the retired manifests without a successor (3, not 2), the target
  servers (8, not 7), the rules without a task, and the drafts `docs/index.md` and `docs/getting-started.md` name.
- [x] **Versions and lists:** `docs/mcp.md:170` says format 0.19.0 (0.22.0). The `access` module is missing from
  `action.yml:25`, `docs/cli.md:46`, `docs/mcp.md:101` and `docs/distribution.md:72`. `README.md:60` and
  `CLIENT-TESTING.md:960` name Factoidal's adapter only. → **Done** 2026-12-22, `docs/writing-tests.md` and three more
  pages included.
- [x] **`--trust-forwarded-for`:** the README, `docs/testing-a-client.md:335` and `ClientLabMain` ask only that the
  proxy *sets* `X-Forwarded-For`. It must replace it (D-0084), or anyone can dodge the limit per address. → **Done**
  2026-12-22: all three say that it must replace it, and why.

## 2026-12-19 — a run as an OpenTelemetry trace (D-0136)

- [x] `touchstone run --otlp-endpoint`: a run as one trace over OTLP, for Grafana Tempo and the like
  ([docs/traces.md](docs/traces.md)). → **Done (D-0136)**.
- [ ] **Try it against a Tempo.** It has been tested against an OTLP receiver of the tests' own, not a Tempo.
- [ ] **Erich: review** D-0136's two points.
- [x] **Traces of client sessions,** `touchstone drive` and the MCP server's runs. → **Done (D-0167)**.
- [ ] **Erich: review** D-0167's four points.
- [x] **The GitHub Action** did not pass `OTEL_*` to the harness, and **`OTEL_EXPORTER_OTLP_PROTOCOL=grpc`** in the
  environment stopped a traced run with a message that did not say why. → **Done (D-0138)**.

## 2026-12-19 — the specifications of 18 December 2026 (D-0133)

- [x] Re-baseline on the core WD of 18 December 2026 and the webhook editor's draft at w3c/lws-protocol `e72696c`
  (#317, `conformsTo`): 349 requirements, 273 server tests, 60 client rules, format 0.22.0. → **Done (D-0133)** on
  branch `catalog/drafts-2026-12-18`.
- [ ] **Erich: review** D-0133's four points.
- [x] **Merge** `catalog/drafts-2026-12-18` into master. → **Done** 2026-12-19.
- [x] **Deploy** to vulcan and ebremer.com. → **Done** 2026-12-19: master `71b6432` on both.
- [x] **Re-run** the target servers and the clients. → **Done (D-0137)** 2026-12-19: Halcyon, lws-server and lws-drupal
  conformant on the new drafts; the other five fail `discovery-storage-root-conforms-to`; pages 776, 777 and 778.
- [x] **Deploy** D-0137's pins to vulcan's target servers. → **Done** 2026-12-19: halcyon, lws-server, lws-drupal and
  sparq-lws, in both sets; the SBU hellion's lws-client driver is at `c84506d` too.
- [ ] **WG issue:** `conformsTo` without `@set` in the context, no identifier for the index services, access profiles
  where the core asks for specifications (deploy repo `LWSWG.md`, 7).

## 2026-12-15 — the servers and clients at their latest versions, and SAI-JS (D-0131)

- [x] Every pin at its upstream's latest (Halcyon 95c28c1, lws-server 87aca07, lws-drupal 85b1695, lws-client e95b8da,
  sparq 9e28048, Factoidal 0.42.0); the SAI-JS data server, anonymous only; local runs, clients and interop.
  → **Done (D-0131)**, merged into master 2026-12-15.
- [x] **Pins:** lws-client `2d477e9` (the Swift 6.4 fix) in `clients/Dockerfile` and `lws-drupal/Dockerfile` once it is
  pushed. → **Done** 2026-12-15, after the push.
- [x] **Publish** the three pages. → **Done** 2026-12-15: /lws/conformance revision 770, /lws/conformance/clients 771,
  /lws/interop 772.
- [x] **SAI-JS's client** in the harness, the clients page and interop. → **Done (D-0132)**: `driver/adapters/sai`,
  1/0/58 (sign-in needs an ID-JAG), interop 34 of 104, pages 773/774/775.
- [ ] **SAI-JS:** an authenticated target and a client would need ID-JAG (its authorization agent's token chain), which
  no LWS suite has; ask the WG and the SAI authors.
- [x] **Deploy** the harness (D-0130) and these targets to vulcan and ebremer.com. → **Done** 2026-12-15: master
  `8428e29` on both; vulcan's router, halcyon, lws-server, lws-drupal, sparq-lws and the new sai rebuilt (vulcan has no
  clients image: its interop set is driven from ebremer.com through the SBU hellion's lws-client driver, still `1e3cf56`);
  `docker-sai` run on vulcan 63/12/3/191, as the local one.

## 2026-12-15 — the specifications of 15 December 2026 (D-0130)

- [x] Re-baseline on the core WD of 15 December 2026 and the editor's drafts at w3c/lws-protocol `c7e94f0`
  (#323 metadata, #325 the realm, #324 ODRL policies): 341 requirements, 269 server tests, 59 client rules,
  format 0.21.0. → **Done (D-0130)** on branch `catalog/drafts-2026-12-15`, not merged.
- [ ] **Erich: review** D-0130's six points.
- [x] **Merge** `catalog/drafts-2026-12-15` into master (and delete it with `-odrl` and `-clients`). → **Done** 2026-12-15.
- [x] **Deploy** to vulcan and ebremer.com, and re-run the target servers and the clients: every target should
  now fail the realm, read-only-link, description-resource and access tests until it follows the new drafts.
  → **Done** 2026-12-15 (D-0131), and again on the drafts of 18 December (D-0137).
- [ ] **Drop** the fallback for a challenge without `realm` once the targets send one.
- [ ] **WG issues:** `lws:properties` typed boolean; index draft's `describedby`; move section's JSON Patch
  reference; ODRL client identifiers as strings and `uid` without keyword; `decribedBy` (deploy repo `LWSWG.md`).

## 2026-12-07 — the servers and clients tested, at their latest versions (D-0129)

- [x] **Re-pin** every target and client to its newest version, rebuild, run them all and the interop matrix.
  → **Done (D-0129):** Halcyon, lws-server and lws-drupal on the drafts of 3 December, all three conformant;
  lws-client `1e3cf56` works with all three in every language.
- [ ] **Waiting on upstream:** the Community Solid Server (PR #126), sparq-lws-core, lwsd and Factoidal (0.41.0)
  are still not on the drafts of 23 November or later; re-pin when they move. Factoidal's recursive DELETE removed
  members the agent may not delete (`delete-container-recursive-needs-every-member`, D-0120): worth reporting.
- [ ] **Halcyon:** the MAY `type-search-safe` fails (a search moves the container's ETag), here and against
  vulcan's own Halcyon; `docker-halcyon` passed it on 2 December. Halcyon's to look at.
- [x] **Deploy** the new pins to vulcan's target servers. → **Done (2026-12-07):** both sets, from `20a2fba`.
- [x] **Deploy** master to vulcan and ebremer.com (still `c98ff68`), then run the `docker-*` targets there.
  → **Done (2026-12-07):** `f301485` on both; the six runs as the local ones (D-0129).

---

## 2026-12-07 — format 0.20.0: what the storage must advertise is declared (D-0128)

Drafted from ALIGNMENT.md row 14; merged into master at Erich's request (2026-12-07).

- [x] **Format and engine:** `prereqs.advertises`; schema 0-20-0; authoring rule 16 and its lint;
  99 steps in 96 tests converted. → **Done (D-0128),** merged.
- [x] **Runs:** CSS, sparq-lws, lwsd before and after; only CSS changes (12 cantTell →
  inapplicable). → **Done (D-0128).**
- [ ] **Erich: review** D-0128's five points (the form; checking after the test container; one
  read per run; exporting the term; the lint error).

---

## 2026-12-07 — the specifications of 3 December 2026 (D-0127)

The weekly spec-drift job failed: new core and OpenID Connect WDs (3 December), and the access
requests and grants moved into two editor's drafts of their own (w3c/lws-protocol#310).

- [x] **Re-baseline** the catalog: core 180 → 144, new `lws10-access.ttl` (23) and
  `lws10-odrl-profile.ttl` (15), OpenID Connect's `id-token-aud-claim` (MUST include the client),
  the OAuth Profile's `authz-metadata-subject-identifier-types` (SHOULD → MUST); 327 in all.
  → **Done (D-0127),** merged into master 2026-12-07.
- [x] **Definitions:** every moved requirement and citation re-pointed; new MUST test
  `authz-metadata-subject-identifier-types-include-https` and its broken twin; 262 server tests.
  → **Done (D-0127).**
- [x] **Erich: review** D-0127's four points. → **Decided:** follow the WG; the first three kept,
  and the access tests moved out of `core/` into `access/` and `access/odrl/`.
- [ ] **Erich: decide** whether the LWS OAuth Profile's tests (`core/storage_authorization`,
  `core/authorization_server`) leave `core/` too, as the access tests did; and whether client
  rules get an `access` area (a format change).
- [x] **Target servers:** run them when convenient; only the new test can change a verdict
  (a server listing `"https:"` now fails it). → **Done (D-0129):** all seven pass it.

---

## 2026-12-02 — the resource_metadata origin check, with a second origin (D-0126)

- [x] **A second origin for client sessions** (`--second-origin`, `--second-port`): a third decoy whose 401 names
  protected resource metadata there; rule `client-token-after-metadata-origin-check` (MUST,
  `authz-client-resource-metadata-same-origin`), its twin, and `inapplicableBecause: origin` where a service has
  none. 59 client rules; client rules cite 68 of 87 client and receiver requirements. → **Done (D-0126),** locally.
- [ ] **Erich: review** D-0126 (proposed), and its review points.
- [ ] **vulcan:** give the hosted client service a second origin (a second host name or port through Azure and
  nginx, its own certificate, and the test-hosts-only rule of `/touchstone/clients/`); until then the rule is
  inapplicable there.
- [x] **Rerun** lws-client and Factoidal against it, locally: all twelve pass the new rule. → **Done (D-0126).**
- [x] **Republish** the clients page with the new rule. → **Done** 2026-12-02: revision 752, from a local service with
  a second origin (all twelve pass it); D-0126 merged into master the same day.

---

## 2026-12-01 — the PreferLinkRelations preference, and what a server may add (D-0124)

- [x] **Server test** `prefer-link-relations-tolerated` (MAY): a GET or HEAD carrying the preference, in LDP's
  syntax, is answered with the content. Twin `PREFER_LINK_RELATIONS_REFUSED`; 261 server tests, 166 twins.
  → **Done (D-0124).**
- [x] **Trap** `extensions`: an extra challenge parameter, an extra first service and property in the storage
  description, and an Activity Streams `Add` beside each `Create`. **Client rules**
  `client-challenge-extra-params-tolerated`, `client-services-found-by-type` and
  `client-inbox-acknowledges-unlisted-activity` (MAY), each with a twin; 58 client rules, 59 client twins.
  → **Done (D-0124).**
- [ ] **Schema gap:** the client-rule `role` enum lacks `decoyStorage`, which OBSERVATION.md section 4.2 has listed since
  format 0.14.0 and the recorder assigns. Adding it is a format change. (`protectedResourceMetadata` came with 0.22.0.)
- [ ] **Not testable as asked:** what a server that applies `PreferLinkRelations` sends back, until the draft says
  how a request names relations; a question for the working group.

---

## 2026-12-01 — tests for the MAYs a test can check (D-0123)

- [x] **Four MAY tests:** an unconditional linkset PATCH applied or refused with 428; an extended grant accepted;
  extra listed types as URIs; a listed JSON-LD representation served. The reference lists declared types. 260
  server tests, 165 twins. → **Done (D-0123).**
- [x] **Possible with more work:** `Prefer` with `lws#PreferLinkRelations` (the reference would support it first);
  clients that cope with what a server MAY add (extra challenge parameters, unknown activity types, extra services),
  which needs client-session traps and rules. → **Done (D-0124),** the first as a tolerance test only.
- [ ] **Erich: decide** on the cross-storage move refusal (`move-cross-storage-may-reject`): a second storage in a
  run and a format change (D-0118).

---

## 2026-12-01 — SHOULDs that a test covered in one place only (D-0122)

- [x] **Client rule** `client-cid-credential-asymmetric` (SHOULD): a self-issued credential is not signed with an
  HMAC. Twin `CID_SYMMETRIC`; 55 client rules. → **Done (D-0122).**
- [x] **Server test** `data-resource-conneg-vary` (SHOULD): a Turtle data resource also served as JSON-LD says
  `Vary: Accept` on both. The reference serves simple Turtle as JSON-LD; twin `CONVERTED_DATA_WITHOUT_VARY`.
  → **Done (D-0122).**
- [x] **Server test** `discovery-storage-description-vary` (SHOULD): a storage URI that also answers as JSON-LD
  says `Vary: Accept` on that and on its `application/cid` response. → **Done (D-0122).**
- [x] **Server tests** `error-problem-details-405`, `-409`, `-412`, `-415`, `-416`, `-401`, `-403`, `-406` (SHOULD):
  problem details beyond the 404. The reference's 405s now carry them. → **Done (D-0122).**
- [x] **Server test** `move-old-linkset-redirects` (SHOULD): where a move changed the linkset's URL, the old one
  answers 301. Twin `OLD_LINKSETS_FORGOTTEN`. → **Done (D-0122).**
- [x] **Server test** `move-linkset-redirect-access-controlled` (SHOULD): that 301 is not given to agents who may
  not read the resource. → **Done (D-0122).**
- [x] **Server test** `conditional-patch-stale-if-match-412` (SHOULD): a JSON Patch with a stale tag gets 412. Twin
  `PATCH_IGNORES_IF_MATCH`. → **Done (D-0122).**
- [x] **Server test** `conditional-delete-container-if-match-412` (SHOULD): the same for a container's DELETE.
  → **Done (D-0122).**
- [x] **Server tests** `conditional-put-if-unmodified-since-412`, `conditional-put-if-none-match-412`,
  `linkset-conneg-vary`, `contained-representations-sized` (SHOULD), with the reference grown to support them:
  write preconditions beyond If-Match, linksets as application/linkset, listings describing the JSON-LD.
  256 server tests, 161 twins. → **Done (D-0122).**
- [x] **Not a SHOULD, but untested:** no server test presents a credential signed with HS256, keyed with the
  identity's public key (the algorithm-confusion attack the ssi-cid signature MUST rules out). Needs the engine
  to mint one. → **Done** 2026-12-23 (D-0163), format 0.23.0, approved by Erich: `auth/cid/manifest#authn-cid-hmac-public-key`
  and `#authn-cid-didkey-hmac-public-key`.
- [x] **The same as an ID Token,** with the provider's key. → **Done** 2026-12-23 (D-0168): `auth/oidc/manifest#authn-oidc-hmac-public-key`.
- [x] **The same as alice's access token** at the storage, with the key its authorization server publishes; and the key in other
  encodings, DER and a JWK's text. → **Done** 2026-12-23 (D-0169), format 0.25.0: `core/storage_authorization#authz-token-hmac-public-key-rejected`,
  and further steps in the three tests above.
- [x] **Erich: review** D-0169's four points, format 0.25.0 among them. → **Approved** as drafted, 2026-12-24.

---

## 2026-12-01 — tests for the SHOULDs a test can check (D-0121)

- [x] **Seven SHOULD tests:** cancelling an access request, `conformsTo` on the access services, declaring and
  keeping identifiers on a move, totalItems after a move, a subscription that survives a partial revocation, and
  short-lived access tokens; a twin for each. Two citations fixed. 238 server tests. → **Done (D-0121).**
- [x] **Gate D, if wanted:** a numeric comparison in the format would let `authz-access-token-short-lived` check
  `exp` − `iat` instead of `expires_in`. → **Done as format 0.19.0 (D-0122), proposed: Erich to review.**
- [ ] **Waiting on upstream:** how a grant names its access request, before `access-notify-grant-created` can be
  tested; where the storage controller is told of a new access request (`access-notify-request-created`).
- [x] **A flaky self-test:** four times on 1 December a write in `DefinitionsSelfTest` ended cantTell with
  "HTTP/1.1 header parser received no bytes". Not the idle timeout D-0121 guessed: the reference answered some
  requests (401, 405, 412, 415) before reading their bodies, Jetty closed those connections after the response, and
  the JDK client sent its next POST, PUT or PATCH into the close. The reference now reads every body first, and the
  self-test prints each cantTell's reason. → **Done (D-0122).**

---

## 2026-12-01 — the servers and clients tested, at their latest versions (D-0120)

- [x] **Re-pin** every target and client to its newest version, rebuild, run them all and the interop matrix.
  → **Done (D-0120):** Halcyon, lws-server and lws-drupal conformant on the 30 November drafts; lws-client works
  with all three in every language.
- [x] **Waiting on upstream** (→ the entry of 2026-12-07, D-0129, which repeats it): the Community Solid Server (PR #126), sparq-lws-core, lwsd and Factoidal are not on
  the drafts of 23 and 30 November yet; re-pin when they move. Factoidal's recursive DELETE removes members the
  agent may not delete (`delete-container-recursive-needs-every-member`): worth reporting. Factoidal 0.41.0
  (2026-12-02) is not either: its server, client and interop results are 0.40.0's.
- [x] **Deploy:** vulcan and ebremer.com still run master `aeeff3c` and the old target pins; nothing was deployed.
  → **Done:** master `97af2b2` on both on 2026-12-01 (vulcan's target servers at its pins), `7d3cc2e` and `c98ff68` on
  2026-12-02.

---

## 2026-12-01 — tests for the testable remaining requirements (D-0118)

Erich asked for tests for the requirements still untested that a test can check. On the same branch.

- [x] **Definitions:** `notification-batched-activities-well-formed` and `type-search-result-item-metadata`
  (both MAY); 231 server tests; coverage 256 of 276. → **Done (D-0118).**
- [x] **Reference:** batched notifications (off by default, a compliant deployment of their own); search result
  items carry modified and representations. Two more twins, 148. → **Done (D-0118).**
- [ ] **Upstream:** the draft gives a grant no way to name the access request it answers, so
  `access-notify-grant-created` cannot be tested; raise it with the WG?
- [ ] **Erich: decide** on the cross-storage move test (needs a second storage and a format change). The client
  check of the resource_metadata URL's origin (needs a second origin) → **Done (D-0126),** at the user's request.
- [x] **The metadata check in client sessions** (`authz-client-prm-resource-matches`): a second decoy.
  → **Done (D-0119).** Rerun lws-client and Factoidal against it.

---

## 2026-12-01 — a broken twin for every server definition; the uncited MUSTs (D-0117)

Erich asked whether the suite is enough for full conformance, then for the two gaps found: 161 of 221 server
definitions had never been shown able to fail, and 8 testable MUSTs had no test. On branch
`tests/broken-twins-and-uncited-musts`.

- [x] **Broken twins:** `Defect` (138) and `RefAuthorizationServer.Defect` (7); `BrokenTwinsSelfTest`, 146 twins,
  every server definition aimed at by one. → **Done (D-0117).**
- [x] **Definitions:** 8 new (6 MUST, 2 SHOULD), `containment-no-cycles` cited; 229 server tests; coverage 254 of
  276. → **Done (D-0117).**
- [x] **Reference:** all-or-nothing recursive DELETE (a bug), renaming moves with 301s, configurable paging, a
  one-shape SPARQL extension. → **Done (D-0117).**
- [ ] **Erich: review D-0117's six points** (aimed-only twin runs; the SPARQL extension test; relations checked in
  the storage description only; renaming tested only where declared; atomicity through recursive delete only; the
  reference fix and the two extra SHOULD tests).
- [x] **Target servers:** rerun them; the new definitions have not met a real server yet. → **Done:** all seven on
  2026-12-01 and again on 2026-12-02, with the live deployments.

---

## 2026-12-01 — format 0.18.0: named media types (D-0116)

Taken from a comparison with lws-contrib/LWS.net's `abstract-dsl` branch, whose step templates hold a media type
in one place. Merged into master at Erich's request (2026-12-01).

- [x] **Format:** `${media.lws}`, `${media.storageDescription}`, `${media.typeQuery}`; `accept`, `contentType` and
  `rdfIsomorphicWith` are templates; schema `0-18-0`; lint rule 15. → **Done (D-0116).**
- [x] **Definitions:** 351 lines name the three instead of writing them out. → **Done (D-0116).**
- [ ] **Erich: review D-0116's four points** (the three names and where the line is; a response's
  `${media.lws}` meaning its essence; the lint's error and warning; client rules, drives, `connegEquivalent` and
  the engine's fallbacks left out).
- [ ] **If accepted, maybe:** media variables in a drive's arguments (`OBSERVATION.md` section 12, Gate D).

---

## 2026-12-01 — the specifications of 30 November 2026 (D-0115)

Nothing was published on 30 November: the latest are the core WD of 23 November and the authentication
suites' of 16 November. The core draft moved Authentication and Authorization into a new editor's draft,
the LWS OAuth Profile (#299); `application/lws+json` became `application/ld+json` in the LWS profile and
`application/lws+cid` became `application/cid` (#306, #307); a data resource's media type and size moved
into `representations` (#277). Merged into master at Erich's request (2026-12-01).

- [x] **Re-baseline** the catalog: core 215 → 180 requirements, the new `lws10-oauth.ttl` 39 (38 moved
  entries and the profile's conformance classes), authentication suites and editor's drafts re-snapshotted;
  325 in all. → **Done (D-0115).**
- [x] **Definitions:** every citation and requirement on the new documents, the new media types,
  representations, the profile parameter checked where a test is about it; format 0.17.0; 221 server tests
  (one new, `contained-resource-format-after-replace`). → **Done (D-0115).**
- [x] **Reference deployment, reference client, client-session proxy and engine** on the new media types,
  with the old ones accepted or asked for at a lower weight. → **Done (D-0115).**
- [ ] **Erich: review D-0115's four points** (the profile as a module of its own; the renamed entries and
  test; format 0.17.0 and the engine's fallbacks; `container-lws-profile-ld-json` repurposed).
- [x] **Target servers and lws-client:** none speaks the 23 November drafts yet (lws+json, lws+cid, flat
  format/size), so their runs will fail the media-type and representation tests until they move. Update
  lws-server, lws-drupal, Halcyon and lws-client (Erich's), then re-pin `targetservers/`. → **Done** 2026-12-19
  (D-0137): all four follow the drafts of 18 December.
- [x] **Deployment:** the Touchstone instances (vulcan, ebremer.com) run D-0114's `3890870`; redeploy once
  D-0115 is merged. → **Done:** both run master `aeeff3c` (2026-12-01). The target servers were not rerun.

---

## 2026-11-09 — the drafts of 9 November 2026 (D-0111)

W3C published core and SAML Working Drafts dated 9 November 2026. Core takes in #263 (the 23 October
WD's create in a missing container, and a server MAY answer 404 for 403) and ReSpec section
references (#281); SAML corrects its example (#298). On branch `spec/wd-2026-11-09`.

- [x] **Re-baseline** the core and SAML catalogs onto the 9 November WDs: core still 215
  requirements, one Approved seed retired, one new MAY. → **Done (D-0111).**
- [x] **Definitions:** every citation on the new drafts; the two missing-container tests retired;
  the non-owner tests cite the new MAY. 219 server tests. → **Done (D-0111).**
- [ ] **Erich: review D-0111's three points** (the retired seed, the retired tests and whether to
  ask upstream for a keyword on the status table, which tests cite the MAY).
- [x] **Deployment:** the Touchstone instances (vulcan, ebremer.com) and `targetservers/` still run
  the 19 October definitions; redeploy once D-0111 is merged.
  → **Done:** both instances run master `14f315e` (2026-11-09). `targetservers/` did not change, so
  the target servers were not rebuilt.

---

## 2026-10-29 — the core draft of 23 October 2026

W3C published a core Working Draft dated 23 October 2026. Its one change is w3c/lws-protocol
PR #263: a create in a container that does not exist is answered from a status table (404 Target
Not Found, 403 Not Permitted, 401 Unknown Requester; a server MAY answer 404 instead of 403), where
the 19 October draft said the server "MUST return a 404 error status unless another status code is
more appropriate". A note adds that creating several container levels in one request is undefined.

- [x] **Re-baseline the core catalog onto the 23 October WD.** `create-post-missing-container-404`
  still quotes the removed clause. Replace it from the new table, and check the test that cites it
  (`definitions/lws10/core/data_resources.yamlld`) against the new statuses.
  → **Done with the 9 November WD (D-0111):** the seed and both missing-container tests are retired,
  since the table carries no keyword; the table's MAY (404 for 403) is a new entry.

---

## 2026-10-29 — Factoidal's client, driven (D-0109)

`driver/adapters/factoidal` drives `@factoidal/core` 0.35.1 (0.34.0 until D-0114, 0.26.0 until D-0112, 0.18.0 until D-0110): 52 of 53
rules pass, none fail.

- [x] **Factoidal's next release.** Its main branch, past 0.18.0, takes `subscribe`'s endpoint
  (`endpoint`), a write's whole `If-None-Match` (`ifNoneMatchTags`) and access documents with several
  policies (`policies`). Move to it when it is published: `package.json`, `package-lock.json`, and
  those three places in `adapter.mjs` (its README says which). Bump `targetservers/factoidal` too.
  → **Done (D-0110): 0.26.0, 52 of 53 rules, none failed.**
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

---

## 2026-10-29 — driven clients (C8, D-0103 to D-0108)

Touchstone drives clients through adapters (`touchstone-driver/1`); lws-client speaks it since `ff51462`.

- [x] **Redeploy the client-session service.** The deployed one refused a session marked
  `driven`, so `touchstone drive` against it failed until it ran this version.
  → **Done: the deployed client-session service runs this version.**
- [x] **Unknown arguments.** PROTOCOL.md section 8 says an adapter answers an argument it does not
  know `unsupported`; lws-client's adapters and the starter kits ignore it, and `touchstone driver
  check` does not test it. Harmless while both drivers check arguments against the schema; it
  matters as `/1` grows. → **Done** 2026-12-23 (D-0165) for the ten kits, the adapters in `driver/adapters/`
  and the reference adapter; `touchstone driver check` tests it.
- [x] **lws-client's adapters** still ignore an argument they do not know, so `touchstone driver check` now fails them
  on that one check (tried with the JavaScript one). Drives are not affected. Fix the eleven in that repository, and
  take over section 6 of `driver/PROTOCOL.md` in its copy. → **Done** 2026-12-23, lws-client `923c4e5`: all eleven pass.
- [ ] **Erich: review** D-0165's three points.
- [ ] **An error without a status.** `allowStatus` cannot name one, so the decoy's drive in
  `client-token-after-discovery-checks` stops at its last step for every lws-client language (the
  rule passes). An `allowKinds` would need a format change.
- [ ] **An empty `links`.** Every adapter sends `links: []` as a combined update with no Link
  header; decide whether that should mean no combined update.
- [ ] **Swift's `--build-system native`** is deprecated in SwiftPM 6.4.1;
  `targetservers/clients/Dockerfile` uses it.
- [x] **lws-client's PHP CI** fails on PHP 8.3 and later, before and after the port: its PHPUnit
  configuration sets `zend.assertions` at run time; set it with `setup-php`'s `ini-values` instead.
  → **Done** 2026-12-23, lws-client `9d532c4`, with `composer test` setting it, so that it also passes outside CI with a
  production `php.ini`. PHPUnit 12, which 8.3 and later get, counts the refused setting as a warning. PHPStan 2.4.1
  failed on 8.2 as well, on two redundant checks. The job's steps pass on 8.2 to 8.5 on this computer; not yet on GitHub.

---

## 2026-10-26 — CID URL, not WebID (D-0101)

The LWS drafts never say "WebID"; an agent's identifier is a CID URL. On branch `cid-url-names`.

- [x] **Format 0.15.0:** `cidUrl` for an identity's template, `${identity.<name>.cidUrl}`,
  `${self.cidUrl}`, `cidUrl.<name>` and `TOUCHSTONE_CID_URL_<NAME>`, with every `webid` name kept
  as an alias; the definitions, client sessions, docs, Action and target servers use the new
  names. → **Done (D-0101), awaiting review.**
- [ ] **Retire the aliases** once the targets and Action users have moved: drop `webid` from the
  schema, the variables, the target properties and `TOUCHSTONE_WEBID_*` in a later format.

---

## 2026-10-19 — the drafts of 19 October 2026 (D-0100)

W3C published the core WD of 19 October 2026 and the OpenID Connect, SAML and CID WDs of 15
October. The core draft replaces `as_uri` and `realm` with RFC 9728 protected resource metadata,
requires only `application/lws+json` of a container (and RDF isomorphism in the LWS profile), and
lets clients move resources between containers. On branch `spec/wd-2026-10-19`.

- [x] **Re-baseline the catalog** onto the four new WDs: core 190 → 215 requirements; the suites
  changed words only. → **Done (D-0100).**
- [x] **Format 0.14.0:** `${as.resource}` and `${as.uri}` from the RFC 9728 challenge (with a
  fallback to the old one), `sameOrigin`, `rdfIsomorphicWith`, `discoveryValid`; the WG's built
  LWS context bundled. → **Done (D-0100).**
- [x] **Tests:** protected resource metadata, the storage link on a 401 (now MUST), content
  negotiation and the LWS profile, twelve move tests; the multiple-audiences test retired. The
  reference deployment, the reference client, client sessions and the decoy follow the draft.
  → **Done (D-0100).**
- [ ] **Erich: review D-0100's five points** (the seed's successor left Draft, the fallback and
  the breaking format change, the retired test, the readings in the new tests, the decoy).
- [x] **Deployment:** the deployed client-session service's front proxy must forward
  `/.well-known/oauth-protected-resource/touchstone/clients/` to the service, as it
  forwards `/.well-known/lws-configuration/touchstone/clients/`, before sessions of this version
  can hand out tokens there. → **Done.**
- [x] **Target servers:** the Community Solid Server follows the draft since PR #126's `6d7e9df` (D-0112: 160/0/59,
  conformant; it answered with `as_uri` and `realm` until then). Every target sends the RFC 9728 challenge.
  sparq-lws-core (`main`, `8fde60b`, v0.1.8) failed two metadata tests (the metadata its 401 named was the
  storage's, never the resource's that was asked for) and two move tests (an `up` change accepted without
  `MoveResource`), and D-0113's test. → **Done (D-0114):** `c5d9b03` passes them all (206/0/14), so every
  target is conformant.
- [x] **Later, if wanted:** a reference variant that does not preserve identifiers, so that
  `move-new-identifier-response` (200, the new anchor, `Content-Location`, 301 at the old URI) can
  be tested and validated. → **Done** 2026-12-01 (D-0117), and marked here only on 2026-12-23:
  `moveCapability(containers, false)`, three tests, and a self-test that runs every definition against it.

---

## 2026-10-08 — what five server runs showed (D-0089 to D-0093)

On branch `server-run-fixes`. Each item fixes a place where Touchstone marked correct behaviour
down, or gave a result that depended on the run.

- [x] **`type-search-reflects-update` asks for a combined update** (`Prefer: set-linkset`), and is
  inapplicable without one. → **Done (D-0089).**
- [x] **Content-type requirements cited by tests that can show them**, and a MUST test,
  `type-search-content-types-identical`. → **Done (D-0090).**
- [x] **Per-run URLs for documents minted per run**, through `${run.id}`; format 0.13.0. →
  **Done (D-0091).**
- [x] **A 429 or 503 is waited out as its `Retry-After` asks**, and cantTell, not failed, when it
  is not. → **Done (D-0092).**
- [x] **`type-search-and-or` reads every page** of its searches, through a step's new `pages`. →
  **Done (D-0093).**
- [ ] **Erich: review format 0.13.0** (`run.id`, waiting out 429 and 503, `pages`) and the new
  test `type-search-content-types-identical` (status Proposed).
- [x] **Later, if wanted:** pin the harness OpenID Provider's key in the target configuration, for
  a verifier that does not re-fetch a JWKS on an unfamiliar `kid` (D-0091). → **Done** 2026-12-23
  (D-0166), proposed: the target property `oidc.opKey`, format 0.24.0.
- [ ] **Erich: review D-0166's three points,** format 0.24.0 among them.

---

## 2026-10-07 — the gaps in client coverage (D-0087)

Of the 79 requirements that bind a client or a receiver, the client rules cited 58. On branch
`clients/coverage-gaps`, they cite 64, and COVERAGE.md section 4 gives a reason for each of the
other 15.

- [x] **Credit what the rules already judged:** `keyid-url-with-fragment` and
  `storage-description-id-matches` (receiver halves), `linkset-put-405-if-unsupported` (client
  half). → **Done (D-0087).**
- [x] **Rules for two core client halves:** `client-create-no-server-managed-links` and
  `client-combined-update-prefer-set-linkset`, with twins. → **Done (D-0087).**
- [x] **A SAML 2.0 identity provider in each session**, its assertions from the session API, and
  `client-saml-token-type-saml2`. → **Done (D-0087).**
- [x] **Say why the rest is not judged**, from `NOT_JUDGED` in `gen_coverage.py`. → **Done (D-0087).**
- [ ] **Erich: review format 0.12.0**, the one new `credentialSource` value
  `samlIdentityProvider`. It extends the frozen schema.
- [ ] **Erich: review the SAML identity provider's design:** no endpoint, assertions handed out by
  the session API, and harness-core's `SamlAssertions` made public through `issue()`.
- [ ] **Erich: review the readings** behind the two core rules (which relations are server-managed;
  why the combined update needs a task) and the reasons in `NOT_JUDGED`.
- [ ] **Later, if wanted:** judge that a saml2 subject token is base64url, as RFC 8693 defines the
  type, which needs a catalog entry first; an informational rule on the shape of the index's `type`
  key, which the plan counted a permission.

---

## 2026-10-05 — JSON Patch replaces JSON Merge Patch (D-0086)

W3C published `https://www.w3.org/TR/2026/WD-lws10-core-20261005/` on 5 October 2026. Its one
normative change (w3c/lws-protocol#255) makes JSON Patch (RFC 6902) the patch format every
server must support and advertise, on data resources and linksets, where the 21 September
draft named JSON Merge Patch. The other documents did not change.

- [x] **Re-baseline the core catalog onto the 5 October WD.** Three blocks changed; two were
  Approved seeds and now have Draft successors (`patch-json-patch-baseline`,
  `linkset-accept-patch-json-patch`); `linkset-patch-merge-patch` became
  `linkset-patch-json-patch`. → **Done (D-0086).**
- [x] **Move the definitions and the reference deployment to JSON Patch.** The data-resource and
  linkset PATCH tests, the four index tests that add `describedby` through a linkset, the
  reference server, the reference client and its unadvertised-format twin. A new test,
  `patch-json-patch-atomic`, checks that a patch whose `test` fails changes nothing.
  → **Done (D-0086).**
- [ ] **Erich: review the two seeds' successors.** D-0086 left them Draft because the
  obligation changed (another format), as D-0057 did for `conditional-requests-supported`.
  Promoting either to Approved is moving it above the generated marker.

---

## 2026-09-23 — the spec moved again; YAML-LD definitions (D-0047)

`check_drift.py` against `https://www.w3.org/TR/2026/WD-lws10-core-20260921/` reports 14
changed clauses. Four change what `manifests/` asserts (details in D-0047):
- 428 on an unconditional PUT is no longer required;
- conditional requests went from MUST to SHOULD;
- the parent-ETag MUST on delete is gone;
- the new-ETag SHOULD after PUT is gone.

The CID suite has a 21 September WD with no normative drift.

- [x] **Review and freeze the definitions format 0.2.0** (0.1.0 merged with lws-test-suite's
  design, D-0051). This covers `definitions/lws10/context.jsonld`, `vocab.yamlld`,
  `schema/definitions.schema.json` and `EXECUTION.md`. It is a gate, like Gate 2. It
  includes the three defaults D-0051 chose:
  - the adapter fallback for grants;
  - the short form as pure shorthand;
  - rejecting example hosts.
  → **Done (D-0053).** Frozen on 2026-09-23 with all three defaults accepted.
- [x] **Generate the YAML-LD engine from `definitions/EXECUTION.md`.** It needs:
  - a YAML 1.2 Core Schema parser;
  - templates and derived variables;
  - RFC 8288 and RFC 9110 challenge parsing;
  - identities, and the fixture host for did:key, CID, OIDC and SAML.
  → **Done (D-0054).** `harness-core` runs all 101 definitions; every front end uses it.
- [x] **Teach `RefLwsServer` what the new definitions exercise,** so the self-test loop covers
  them: token exchange with did:key, access grants, the lws#storage link on 401.
  → **Done (D-0054).** With the new `RefAuthorizationServer`, the reference deployment passes
  100 of 101 definitions (the notification test is inapplicable), and its broken twins fail
  exactly the tests that exist to catch them.
- [x] **CI: the six definition checks.** See `definitions/README.md`, "Validating".
  → **Done (D-0052).** `tools/definitions/check.py` runs them, and the export trial, in the
  CI job `definitions`, against a pinned lws-test-suite checkout.
- [x] **CI: a scheduled `check_drift.py` against the live `/TR/` URLs.** The 21 September drift
  went unnoticed because CI only runs `mvnw verify`.
  → **Done (D-0057).** `.github/workflows/spec-drift.yml` runs
  `tools/extractor/check_published.py` weekly: it fails on a newer dated version on `/TR/`
  as well as on clause drift.
- [x] **Re-baseline the core catalog onto WD-lws10-core-20260921 and the CID catalog onto its
  21 September WD.** This rewrites Approved entries, so it waits for review (as D-0037).
  → **Done (D-0057)**, at Erich's request to make Touchstone current as of 28 September
  2026. Three Approved seeds kept Approved status (same obligation), two were retired and
  their successors are Draft; flagged for review in D-0057.
- [x] **Decide the did:key suite's fate.** W3C published it as a Discontinued Draft on
  29 September 2026, subsumed by the CID suite. Its catalog (12 MUST) and definitions
  (`auth/did_key`) still follow the 3 August WD, and the definitions schema accepts only
  `WD-` source URLs (D-0057).
  → **Done (D-0058).** Retired: Erich's direction is compliance with the spec, not its
  history. The catalog and snapshot are gone; the eight tests run under the CID suite with
  a did:key subject (format 0.3.0).
- [x] **Until the engine replaces them, stop `manifests/` failing conforming servers:**
  - retire `core/put-unconditional-428`;
  - move the positive 304 checks (`conditional-get-304`, and the 304 step of
    `etag-on-head-and-container-listing`) out of MUST.
  → **Done (D-0055).** The engine replaced them, and `manifests/` is retired. The
  definitions have no 428 test, and test the positive 304 at SHOULD.

## 2026-09-23 — found while writing the documentation site

Every command in `docs/` was run before it was documented. The commands below did not
behave as the code or its comments claim. The first three are fixed (D-0048), and the
site's workarounds for them are gone.

- [x] **The MCP `stdio` profile starts no MCP server.** `application-stdio.yml` set
  `spring.ai.mcp.server.protocol: STDIO`. That is not a Spring AI 2.0 `ServerProtocol` (the
  values are `SSE`, `STREAMABLE` and `STATELESS`), so `McpServerAutoConfiguration`'s
  `NonStatelessServerCondition` failed. The process started, found no transport to serve,
  and exited without answering `initialize`.
  → **Fixed.** The line is gone, so the profile inherits `STREAMABLE`; with no web server,
  stdio is the only transport. `TouchstoneMcpStdioTest` runs the profile as a separate
  process, and checks that the first line on stdout is the reply to `initialize` and that
  a tool call works. It failed before the fix.
- [x] **`SecuredRefScenarioMain`'s documented launch command runs the wrong class.**
  `exec:java -Dexec.mainClass=…SecuredRefScenarioMain` started `RefLwsServerMain`, because
  the POM's `<mainClass>` overrode the user property. The file argument was then parsed as
  a port, and the command failed with a `NumberFormatException`.
  → **Fixed.** `exec.mainClass` is now a POM property, which `-D` overrides. The Javadoc
  command was verified: it writes `targets-secured.yaml`, and `auth-oidc` passes 9/9
  against it. Plain `exec:java` still starts the reference server.
- [x] **Exit code 1 also means "the harness could not run".** An invalid manifest
  (`InvalidManifestException`), an unreachable target, or a refused run-root creation
  (`ProvisioningException`) escaped `RunCommand`, and picocli exited 1. That is the code for
  a non-conformant server, so the GitHub Action blamed the server for a misconfigured
  workflow, which D-0046 set out to prevent. `diff` with an unreadable run also exited 1.
  → **Fixed.** Exit code 2 now means "no verdict" everywhere:
  - `run` catches both exceptions and prints the reason and its causes on one line each,
    without a stack trace.
  - `diff` does the same for an unreadable run, and `coverage` for an invalid manifest.
  - Every command declares `exitCodeOnExecutionException = 2`, so an exception nothing
    anticipated cannot exit with the code for a verdict.
  - `--help` lists each command's exit codes, and the Action's message covers the new
    cases.

  Five CLI tests cover the change, and each failed before it.
- [x] **Three verdicts.**
  - The reports count a failed or errored test as non-conformant only if it cites a MUST.
  - `touchstone run` exits 1 on any failure.
  - MCP `get_run` counts MUST failures and failures with unclassified requirements.

  So a SHOULD-only failure gives a CONFORMANT report and exit code 1. Decide whether the
  exit code should follow the report, perhaps behind a flag. *Docs:* `docs/reports.md`,
  "How the verdict relates to exit codes and the MCP server".
  → **Done (D-0054).** Frozen format 0.2.0 settles it: each test has one level, and
  EXECUTION.md section 9's verdict (no MUST test failed or ended cantTell) is the report's,
  the exit code's and `get_run`'s alike.
- [x] **A failed assertion followed by a failed bind is recorded as `ERROR`.** For example,
  a create that answers `200` with no `Location` was reported as `earl:cantTell`, not
  `earl:failed`, because `Executor` checked the step's error before its assertions.
  → **Fixed (D-0049).** A failed assertion now decides, and the bind error stays on the
  record after it. `Results.describe` and MCP `get_failures` lead with the assertion too.
  `StepOutcomeTest` covers both cases: a failed assertion with a failed bind is `FAILED`,
  and a bind error after every assertion held is still `ERROR`. The core suite against a
  secured server with no identity now reports 24 `FAILED`, where it reported 3 `FAILED`
  and 21 `ERROR`.
- [x] **MCP tools carry no annotations.** Every tool advertised the protocol defaults:
  `readOnlyHint: false`, `destructiveHint: true`, `openWorldHint: true`. That included the
  read-only `coverage`, `list_requirements` and `get_report`, so clients might ask for
  approval on each call.
  → **Fixed (D-0049).** The nine query tools are read-only, idempotent and closed-world.
  `start_run` and `run_one` are explicitly not read-only, destructive and open-world. The
  end-to-end test checks all eleven over MCP.
- [x] `tools/extractor/README.md` named the retired `WD-lws10-core-20260622.clauses.json`.
  → **Fixed.** It now gives the naming pattern and points to `catalog/sources/README.md`.
- [x] `docs/ci/example-conformance-workflow.yml` used the action at `@main`. The default
  branch is `master`, so a server repository that copied it could not resolve the action.
  Fixed.

---

## P0 — broken now; fix before anything else

**Done 2026-09-02 (D-0038).** `./mvnw -B clean verify` is green on Windows across all five
modules (106 tests), and `touchstone run --target ref --module core` exits **0** with the
full seven-file bundle under `runs/2026-09-03T013153Z-b9e22538/`.

- [x] **`Reports.writeAll` throws on Windows and the whole run bundle is lost.**
      `RunDirs.dirName` stamps the directory with an XSD `dateTime`
      (`2026-09-03T01:02:53Z-6ae2104a`); `:` is illegal in a Windows filename, so
      `runsDir.resolve(...)` throws `InvalidPathException` at
      `harness-core/.../report/Reports.java:29` — **before** the `try`, so nothing is
      written: no `earl.ttl`, no `report.md`, no `run.json`. picocli turns the escaped
      exception into **exit 1**, so a *fully conformant* run reports non-conformance.
      Reproduced on this machine: 21/21 core tests passed, exit 1, zero artifacts.
      D-0032 predicted the incompatibility but not that it destroys the evidence and
      inverts the verdict.
      *Fix:* make `RunDirs.stamp` filesystem-safe (`2026-09-03T010253Z` — still ISO 8601
      basic, still lexically chronological; `RunDirs.stamp` is the single change point the
      javadoc already names), keep `RunDirs.locate` matching both spellings, and add a
      `RunDirsTest` case that runs on every platform. Record as a decision amending D-0032.
      *Files:* `harness-core/.../report/RunDirs.java:52`, `Reports.java:29`.
      → **Fixed.** Stamp is now ISO 8601 basic (`2026-08-21T193247Z`); `RunDirs.resolve`
      falls back to the bare run id if a filesystem ever rejects a name, so this class can
      no longer cost a run its evidence; `RunDirsTest` (9 cases) is platform-independent
      and asserts the whole bundle is written.

- [x] **`harness-cli` is red on this branch.** `RunCommandTest.coreSuitePasses…:43` fails
      for the reason above, so `./mvnw -B verify` does not pass today. CI (ubuntu) is green
      because the bug is Windows-only — which is exactly why it survived.
      → **Green**, on Windows and unchanged on Linux.

- [x] **A manifest cites a requirement IRI that does not exist, and nothing checks.**
      `…/req/lws10-core/authz-token-validation-verification` is referenced by five
      `auth-oidc` manifests; the catalog entry is `authz-token-validation-checklist`.
      Consequences: EARL emits a `touchstone:verifies` triple pointing at nothing (this is
      the artifact intended for W3C implementation reports); coverage never counts those
      five; and `RunTools.strongestLevel` (`harness-mcp/.../RunTools.java:251`) silently
      returns `UNCLASSIFIED` for an uncatalogued IRI, so a MUST failure can stop counting
      toward `conformant`.
      *Fix:* correct the five manifests, then make a dangling IRI a **hard load-time
      failure** — validate `manifest.requirements ⊆ catalog` in `ManifestLoader`/`Harness`
      (or a build-time test), the same way the schema is enforced. This must land before
      P1: the re-baseline will invalidate more IRIs (see below), and today they would fail
      silently.
      *Files:* `manifests/auth-oidc/{alg-none-401,expired-token-401,unknown-key-401,wrong-audience-401,wrong-issuer-401}.yaml`.
      → **Fixed.** The five manifests now cite `authz-token-validation-checklist`, and
      `RequirementRefs` makes an unresolvable IRI refuse the run: `touchstone run` exits
      **2** (a configuration error, not a non-conformant server) and the MCP `start_run` /
      `run_one` tools decline it. `coverage` warns rather than failing, since it is a report
      and not a gate. `RequirementRefsTest` checks the shipped catalog against the shipped
      manifests on every build, so the next typo fails in CI rather than in an EARL file.
      Coverage rose 36 → 38 of 203: the corrected IRI now counts.

---

## P1 — conform to the 21 August 2026 draft

**Done 2026-09-02 (D-0040, D-0041, D-0042)**, except where an item says otherwise below.
The catalog is baselined on WD-lws10-core-20260821 and on the four published authentication
suites: 232 requirements, `clause_hash.py --check` clean, `check_drift.py` reporting no drift
and no dead anchor. `clean verify` is green across five modules; the core suite is 23
manifests, all passing against the reference server.

Two things are deliberately **not** done and are recorded as such: notification manifests and
fixture support (D-0041), and the `link:<rel>` bind extractor that would let a discovery test
follow the advertised storage URI instead of the registered one — still blocked on the frozen
schema, and now blocking six requirements rather than one (see P2).

One judgement is flagged for review rather than assumed settled: the Gate-1 seed
`container-representation-conneg` was replaced by `conneg-media-type-equivalence`, which
**carries the Approved status over** because only the wording of the obligation changed
(D-0040). Demoting it to Draft instead is a one-line change.

### 1. Re-baseline the core catalog

- [x] Archive `catalog/sources/WD-lws10-core-20260821.html` + `.clauses.json` beside the
      June snapshot, update the `catalog/lws10-core.ttl` header and every
      `touchstone:sourceDraft` to the new dated URL, re-run `clause_hash.py --update`.
- [x] **20 catalogued clauses no longer appear in the spec.** Deprecate or replace each.
      Two are editorial (`conformance-client-class`: "A LWS Client" → "An LWS Client";
      `access-endpoints-jsonld-payloads`: cross-reference renumbered 10.4.1 → 11.4.1) —
      re-hash and move on. The other 18 are substantive and listed under items 2–5.
- [x] **50 normative blocks are uncatalogued**, 29 of them the new §10 Notifications
      (item 6). Non-notification additions worth entries: the `StorageRoot` service
      requirement, `application/lws+cid` (×3 blocks), Media Type Equivalence (×2), and the
      two BCP 14 / client-conformance-class blocks (skip per D-0014's rule).
- [x] **5 requirements point at section anchors that 404 in the new draft**
      (`#content-negotiation` ×4, `#normative-json-ld-context` ×1). `report.md`'s
      per-requirement spec links are its stated reason for existing (D-0032) — a dead
      anchor turns "this MUST failed" back into something the reader cannot act on.
- [x] Add an anchor-liveness check to `check_drift.py` (every `touchstone:section` fragment
      must exist as an `id=` in the fetched draft). Two-line addition; it would have caught
      this class on the first re-fetch.

### 2. Storage description: rel, media type, context, services

The single largest behavioral change, and the harness has **no coverage of it at all**
today (no manifest, no `RefLwsServer` implementation).

- [x] `rel="https://www.w3.org/ns/lws#storageDescription"` → **`rel="https://www.w3.org/ns/lws#storage"`**,
      and the link target changed from *the storage description resource's URI* to **the
      canonical URI of the storage**. `storageDescription` occurs 0 times in the new draft.
      Affects `storage-description-link-header`, `link-storage-description-on-responses`,
      `create-401-storage-description-link`, and
      `harness-core/.../exec/LinkHeadersTest.java:23`.
- [x] Storage description media type `application/lws+json` → **`application/lws+cid`** (a
      specialization of a W3C Controlled Identifier document), and its `@context` **MUST be
      an array starting with `https://www.w3.org/ns/cid/v1` then
      `https://www.w3.org/ns/lws/v1`**. Affects `storage-description-lws-json`,
      `storage-description-representation`, `lws-media-type-required`.
- [x] `id` MUST now be **the canonical URI of the storage** (and the canonical URL of the
      CID document) — `storage-description-id-required`.
- [x] New MUST: the `service` set **MUST contain a `StorageRoot` service** whose
      `serviceEndpoint` is the storage root container. Replaces the old
      `StorageDescription`-service clause (`storage-description-self-describing`).
- [x] Write the first `core/` manifests for discovery, and teach `RefLwsServer` to serve a
      storage description. Without a fixture the self-test loop cannot prove these tests
      distinguish anything.

### 3. Bundle `cid/v1`; the LWS context lost its in-spec source

- [x] **`JsonLdContexts.BUNDLED` holds only `lws/v1`**
      (`harness-core/.../assertions/JsonLdContexts.java:38`). The moment a storage
      description is parsed, its `@context` array names `https://www.w3.org/ns/cid/v1` and
      the offline loader raises a hard `LOADING_REMOTE_CONTEXT_FAILED` — by design
      (D-0026), so the fix is to bundle it. `https://www.w3.org/ns/cid/v1` **resolves
      today** (200, `application/ld+json`, 3248 bytes), so copy it verbatim and record the
      sha256 the way `lws-v1.jsonld` is recorded.
- [x] **`https://www.w3.org/ns/lws/v1` is still a 404** (re-checked 2026-09-02), and §13 of
      the new draft no longer carries the context inline — it is now only a URL plus
      "TODO: include the JSON-LD context digest once the context document is finalized"
      (w3c/lws-protocol#216). The bundled `lws-v1.jsonld` therefore has **no normative
      source in the current draft**; it is a copy of a superseded one. Note this in the file
      header and in DECISIONS as an amendment to D-0026, and keep watching #216. Good
      candidate for WG feedback.
- [x] `Graphs.langFor` (`…/assertions/Graphs.java:65`) throws "no RDF reader for media type"
      on **`application/lws+cid`**; add it (and `application/linkset+json`, which §9.1 makes
      a MUST) before writing the tests that need them.

### 4. `mediaType` → `format` in contained resource descriptions

- [x] The spec renamed it; `mediaType` occurs 0 times in the new draft. Three places: the
      catalogued clause (`contained-mediatype-for-dataresources`), the bundled context
      (`touchstone/context/lws-v1.jsonld` maps `mediaType` → `as:mediaType` and defines no
      `format` term — so a conforming server's `format` is **silently dropped during JSON-LD
      expansion** and any graph assertion on it sees nothing), and `RefLwsServer.java:568`.
- [x] Add a manifest asserting `format` is present for `DataResource` members. There is no
      test for this property in either spelling today.

### 5. Content negotiation moved and was rewritten; `Vary: Accept` is new

- [x] The four §"Content Negotiation" clauses are replaced by **one** clause in §12.1.1
      Media Type Equivalence: "Servers MUST honor a request for any of these media types and
      MUST set the Content-Type…". `manifests/core/container-conneg.yaml` cites **five
      requirement IRIs, all five of which die in the re-baseline** — it is the manifest most
      exposed to item 1, and the reason the P0 dangling-IRI check must land first.
- [x] New SHOULD: container responses **SHOULD carry `Vary: Accept`**. Untested;
      `RefLwsServer` does not send it.
- [x] `container-model-pagination-jsonld` lost its normative content — "Containers MUST
      support pagination… Representations MUST use JSON-LD with a specific frame and
      normative context" became a pointer to §8.1 and §12. The pagination MUSTs still live
      in §12.1.2 and are catalogued there; retire the container-model entry rather than
      re-hashing it.

### 6. Notifications — a whole new normative section, zero coverage

- [x] §10 adds **29 normative blocks** (plus 3 in Security/Privacy Considerations).
      DESIGN.md §5.4 filed notifications under "future modules, drafts pending"; they are now
      in the core draft, so the core module is incomplete without them. Shape:
      - discovery: a storage that supports notifications MUST advertise a
        `NotificationService` in its storage description, with `serviceEndpoint` and a
        `subscriptionType` array;
      - subscription: authenticated POST to that endpoint, request/response bodies
        `application/lws+json`, required `type` + `topic` fields, response carries `type` +
        `subscription` URL;
      - **authorization (the security-relevant MUSTs):** a server MUST reject a subscription
        whose `topic` includes anything the subscriber cannot read, MUST NOT deliver a
        notification for a resource unreadable at event time, and MUST stop delivering when
        access is revoked;
      - envelope/activity data model: `type: "Notification"`, `storage`, `activity`,
        Activity Streams 2.0 activity objects, required activity types, optional batching.
- [x] **Subscriptions (D-0061):** five definitions for creating a WebhookSubscription, its
      required fields and the subscribe-time authorization MUST; `RefLwsServer` offers the service.
- [x] **Delivery (D-0065, format 0.4.0):** a polled step and a per-test inbox on the fixture host;
      seven definitions for the data model, the three activity types, delivery-time and revocation
      authorization (with a broken twin that leaks), actor omission and grant-inbox notification.

### 7. Authentication suites are published; realign

- [x] All four suites now have dated `/TR/` versions (`lws10-authn-openid`, `-saml`,
      `-ssi-did-key` on 3 Aug 2026; `-ssi-cid` on 21 Aug 2026). D-0010's premise
      ("unofficial-proposal editor's drafts, no dated /TR/") is obsolete. Point
      `touchstone:section` / `sourceDraft` at `https://www.w3.org/TR/lws10-authn-*/#…`, as
      the core module already does.
- [x] **Re-extract `clauseText` from the rendered `/TR/` HTML.** The auth catalogs were
      extracted from unrendered ReSpec *source*, so stored clause text contains raw macros —
      e.g. `…controlled identifier document [[!CID-1.0]] with an id value…` where the
      published spec reads `[CID-1.0]`. That text is what `get_requirement`, the
      `requirement://` resource and every report matrix show a reader, and it makes
      `check_drift.py` report **6 false drifts** against the authoritative document (2 openid,
      1 saml, 2 ssi-cid, 1 ssi-did-key). Against the editor's drafts all four catalogs are
      clean, so this is a source-of-truth choice, not decay.
- [x] Also new: a `lws10-vocab` Group Note ("Linked Web Storage Vocabulary", 14 July 2026)
      that the repo does not reference. It defines the `https://www.w3.org/ns/lws#` terms the
      harness asserts on (`#storage`, `#Container`, `#PreferLinkRelations`). Worth pinning as
      a source even though it carries no BCP 14 clauses.
- [x] The suites' only other change since the July snapshots is prose added to the
      informative Security/Privacy Considerations sections — no normative movement. Refresh
      the snapshots so the next drift check is clean.

### 8. `Slug` is gone from the specification

- [x] `Slug` occurs **0 times** in the 21 August draft (6 times in the June one). The clause
      `create-slug-honored-if-no-conflict` is retired outright, and the sentence was removed
      from `create-server-managed-metadata-protected` and `uri-independent-of-hierarchy`
      ("client hints (e.g., the Slug header)" → "client hints").
- [x] The harness sends `Slug` in 13 core manifests and in `Containers.create`
      (`harness-core/.../exec/Containers.java:23`), and `RefLwsServer` honours it. Nothing
      *breaks* — every manifest binds `header:Location` rather than assuming the name — but
      the harness should stop asserting a mechanism the spec dropped. Decide: keep sending it
      as a tolerated hint (and say so), or remove it and accept opaque server-assigned names
      (which also makes run roots unrecognisable in D-0027's "left behind" warning).

---

## P2 — harness correctness and fidelity

**Done 2026-09-02 (D-0044, D-0045).** `clean verify` green across five modules, 120 tests;
the core suite is 24 manifests. Jetty resolves at one version everywhere; the trace scrub
reaches bodies and query strings; the manifest schema is `1-1-0` and the `link:<rel>`
extractor is reachable, so the Approved MUST D-0035 left uncovered now has a test.

- [x] **The `jetty.version` pin has no effect.** `<jetty.version>12.1.11</jetty.version>` is
      declared, but the effective POM resolves Jetty **12.1.8** in
      `harness-core`/`-fixtures`/`-cli` and **12.1.10** in `harness-mcp`
      (`Server: Jetty(12.1.8)` on the reference server; `dependency:tree` confirms both).
      Cause: `jena-bom` is imported **before** `jetty-bom` (`pom.xml:62` vs `:69`), and
      `org.apache.jena:jena:6.1.0` — jena-bom's parent, whose management an import carries —
      pins `jetty-bom` at 12.1.8. First import wins, so the later import is inert. The repo
      already hit this exact leak for logback and fixed it with an explicit pin
      (`pom.xml:131`); Jetty was missed. *Fix:* import `jetty-bom` first (or pin the Jetty
      artifacts explicitly), and add an enforcer/`dependency:tree` assertion so a pin that
      stops being effective fails the build instead of looking authoritative.
- [x] **CI never runs on the default branch.** `.github/workflows/ci.yml:5` triggers
      `push: branches: [main]`; the repository's default branch is **`master`**
      (`origin/HEAD -> origin/master`). Pull requests do run. D-0007's "green CI on main"
      acceptance is therefore still unmet for pushes. One-word fix.
- [x] **Conneg equivalence is weaker than the clause it tests.** The spec says the response
      body is *the same JSON-LD document* and only `Content-Type` varies;
      `AssertionEngine.conneg` (`:283`) asserts **graph isomorphism**, which a server can
      satisfy while returning a differently serialized body. Either assert byte identity (and
      say so in the manifest) or record why isomorphism is the deliberate weakening.
- [x] **Redaction covers headers only.** `Redaction.redactHeaders` strips six header names;
      request/response **bodies are truncated but never scanned**, and URLs are not scanned at
      all. The core spec's §5.2.3 token exchange puts a `subject_token` in a request body and
      an `access_token` in a response body — so the moment the authorization module grows a
      test, live credentials land in `run.json`, `report.html` and every MCP `get_trace`.
      DESIGN.md §7.2 says strip before anything leaves the harness. *Fix:* redact well-known
      credential-bearing JSON/form keys and `?access_token=`-style query parameters; extend
      `SENSITIVE` with `authentication-info`, `proxy-authenticate`, `dpop-nonce`, `api-key`.
      *File:* `harness-core/.../results/Redaction.java:17`.
- [x] **`link:<rel>` bind extractor is implemented but unreachable.** `Executor.bind:210`
      resolves a Link relation (`LinkHeaders`, RFC 8288, unit-tested), but the frozen manifest
      schema pins `bind` to `^(header:…|status|body)$`
      (`docs/manifest-schema/manifest.schema.json:73` and the resource copy). So the Approved
      MUST `linkset-accept-patch-advertised` stays uncovered and the code is dead. **Gate 2
      hard stop** (CLAUDE.md rule 4): widening the pattern is a schema revision — it needs a
      version bump to `…/manifest/1-1-0` and a decision entry. Raise it; the alternative
      (hard-coding a `.meta` path convention) tests one server, not the spec.
- [x] **Header `equals` inspects only the first value** while `matches` and `contains` inspect
      any (`AssertionEngine.java:82`). For a legally repeated field like `Link` that is the
      same trap D-0036 fixed for `matches`, one spelling later.
- [x] **An uncatalogued requirement IRI silently downgrades a verdict.**
      `RunTools.strongestLevel:251` returns `UNCLASSIFIED` when `catalog.find` misses, and
      `mustFailures` counts only `MUST` — so a typo'd IRI can make a failing MUST invisible to
      `get_run`'s `conformant` flag. Covered operationally by the P0 load-time check; also
      make the fallback loud (log, or treat unknown as MUST).
- [x] **`RefLwsServer` emits an inline `@context`, so the self-test loop cannot see context
      bugs.** It writes `{"@vocab": "https://www.w3.org/ns/lws#", …}` (`RefLwsServer.java:550`)
      while the spec's own example — and every real server — sends
      `"@context": "https://www.w3.org/ns/lws/v1"`. Term mappings differ
      (`totalItems`/`size`/`modified` resolve to `as:`/`schema:` under the real context, to
      `lws:` under `@vocab`), so the reference server and a live SUT produce **different graphs
      from identical data**. This is precisely the blind spot D-0026 describes, still open six
      phases on; now that the offline loader exists, the fixture can emit the IRI. Doing so is
      also the only way item 4's `format` mapping gets exercised.
      → **Fixed as part of P1** (D-0040): the reference server names its context by IRI, so the
      self-test loop exercises the offline loader on every run.

---

## P3 — hygiene, dependencies, docs

**Done 2026-09-02 (D-0046).** Dependencies refreshed (Boot 4.1.1, Logback 1.6.3, Jena 6.2.0
and eight patch bumps); the Action no longer interpolates a caller's input into the script
that writes the SSRF boundary, and it tells a misconfigured workflow apart from a
non-conformant server; the image runs as a non-root user, verified end to end at 24/24
through a host-owned bind mount; the MCP server binds loopback.

- [x] **Dependency drift** (checked against `repo1.maven.org` `maven-metadata.xml`,
      2026-09-02; stable releases only):
      Jena 6.1.0 → **6.2.0** · Spring Boot 4.0.7 → **4.1.1** · Spring AI 2.0.0 → **2.0.1** ·
      Logback 1.5.38 → **1.6.3** · BouncyCastle 1.85 → **1.85.2** · Jetty 12.1.11 →
      **12.1.12** (see the P2 pin bug first) · Jackson 2.22.1 → **2.22.2** · JUnit 6.1.2 →
      **6.1.3** · FreeMarker 2.3.34 → **2.3.35** · networknt json-schema-validator 3.0.6 →
      **3.0.7** · oauth2-oidc-sdk 11.38.1 → **11.38.2**. Unchanged: Nimbus JOSE+JWT 10.9.1,
      picocli 4.7.7, PDFBox 3.0.8, SLF4J 2.0.18, AssertJ 3.27.7 (4.0 still milestones),
      Titanium 1.7.0 (2.0 still milestones). Take the patch bumps freely; Boot 4.1 and
      Logback 1.6 are minor-line moves and deserve their own commit.
- [x] **Composite action interpolates an input straight into a shell heredoc.**
      `.github/actions/lws-conformance/action.yml` writes `baseUrl: ${{ inputs.target-url }}`
      into `targets.yaml` inside an unquoted heredoc in a `run:` block — GitHub's documented
      script-injection shape. Pass it via `env:` and reference `$TARGET_URL`. `targets.yaml`
      is the SSRF boundary (§7.1); it should not be writable by string interpolation.
- [x] The action also treats **any** non-zero CLI exit as non-conformance, including the CLI's
      exit **2** for configuration errors (unknown target, missing registry). A misconfigured
      workflow reports a failing server. Distinguish them.
- [x] **MCP server ships with no authentication and Boot's default all-interfaces bind.**
      DESIGN.md §7.5 asks for a Spring Security OAuth2 resource server *if hosted*; nothing in
      `application.yml` or the docs says which posture is intended. At minimum document
      "loopback only unless fronted", or bind `server.address: 127.0.0.1` by default. This
      process can fire hostile traffic at pre-registered targets.
- [x] **Dockerfile runs as root** — no `USER`. Add a non-root user to the runtime stage.
- [x] **Docs drift:** `manifests/README.md` says core has **12 tests** (there are **21**) and
      lists `auth-saml`/`auth-cid`/`auth-didkey` directories that do not exist;
      `catalog/README.md` still describes the core module as *WD 2026-06-22* and the auth
      suites as *editor's drafts*; `README.md` carries the module table **twice**
      ("## Modules" and "## Layout") with different wording.
      → **Fixed in P1**: counts, baselines and the duplicated table.
- [x] **Record the changed premise in `DECISIONS.md`** — D-0002 pinned the June WD as the
      baseline and CLAUDE.md rule 2 makes a moved premise a dated entry. → D-0037, extended by
      D-0040 to D-0042 as the P1 items landed.

---

## Verified healthy — no action

- Security invariants hold: targets resolve from `targets.yaml` by id only (CLI and MCP); no
  credential has ever been committed; `runs/` is git-ignored; MCP trace tools carry the
  untrusted-input label DESIGN.md §7.3 asks for.
- The Tomcat ban works: `harness-mcp`'s tree carries only `tomcat-embed-el` (the EL jar D-0011
  carved out), and the enforcer fails the build on regression.
- `harness-core` is Spring-free; CLI and MCP are genuinely thin over `Harness`/`Reports`.
- The offline JSON-LD document loader refuses every unbundled context IRI, as designed.
- The four auth catalogs show **zero drift** against their editor's drafts.
- The two schema copies (`docs/` and the classpath resource) are identical, and
  `SchemaSyncTest` keeps them so.

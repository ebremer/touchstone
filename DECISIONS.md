# DECISIONS.md — deviations and clarifications vs DESIGN.md

Per the brief: decisions in DESIGN.md are settled; anything that changed on contact
with reality is recorded here, dated, with rationale. When the spec and the brief
disagree, the spec wins.

Gate status:
- **Gate 1: CLOSED — Erich approved the 15 seed requirements on 2026-07-16; mass extraction authorized (D-0013).**
- **Gate 2: CLOSED — manifest JSON Schema v1 frozen on 2026-07-16 (D-0013).**
- **Gate C: CLOSED — Erich approved the client rule format on 2026-10-05; format 0.8.0 frozen (D-0079).**
- **Gate D: CLOSED — Erich approved the driver protocol `touchstone-driver/1` and format 0.16.0's `drive` on 2026-10-29 (D-0104).**

## 2026-07-16

### D-0001 — Maven/package coordinates: `com.ebremer.touchstone`
The brief is silent on coordinates; §10 flags the Touchstone name collision (HL7/AEGIS)
for *public* publication only. Chosen: groupId + package root `com.ebremer.touchstone`
(owner's domain), artifactIds = module directory names, version `0.1.0-SNAPSHOT`.
The display name stays in one constant (`Touchstone.NAME`) per §3. Catalog/vocab IRIs
stay under `https://example.org/touchstone/` until a permanent namespace is chosen —
they are relocatable by design (one `@prefix` per file).

### D-0002 — Spec baseline is the 22 June 2026 Working Draft (not the March FPWD)
DESIGN.md §2 cites the FPWD (March 2026). The live TR is a newer WD:
**"Linked Web Storage Protocol 1.0", W3C Working Draft 22 June 2026**,
this-version <https://www.w3.org/TR/2026/WD-lws10-core-20260622/>.
The catalog derives from this dated snapshot (archived under `catalog/sources/`);
section anchors are recorded against <https://www.w3.org/TR/lws10-core/>. The
undated editor's draft at w3c.github.io is a ReSpec *source* page (client-side
rendered), unusable for direct extraction; it is reserved for drift checks.
Extraction stats from the snapshot: **163 rfc2119-marked normative blocks**
(operations 47, access-requests-and-grants 36, authorization 25, lws-media-type 14,
discovery 12, logical-resource-organization 9, authentication 8, containers 7, other 5).

### D-0003 — Dependency pins verified 2026-07-16 against repo1.maven.org
search.maven.org's solrsearch API served stale data (it claimed Spring AI 1.1.x did
not exist, JUnit latest = a May-2025 milestone). Pins were therefore taken from
authoritative `maven-metadata.xml` on repo1.maven.org (and build.shibboleth.net for
OpenSAML):

| Artifact | Pin | Note |
|---|---|---|
| Apache Jena (jena-bom) | 6.1.0 | current major; 5.x ended at 5.6.0 |
| Titanium JSON-LD | 1.7.0 | 2.0 still milestones |
| Jackson (jackson-bom) | 2.22.1 | |
| JUnit (junit-bom) | 6.1.2 | see D-0005 |
| AssertJ | 3.27.7 | 4.0 still milestones |
| Awaitility | 4.3.0 | |
| picocli | 4.7.7 | |
| Jetty (jetty-bom) | 12.1.11 | brief's "Jetty 12"; 12.1 is the stable line |
| Nimbus JOSE+JWT | 10.9.1 | |
| Nimbus OAuth2/OIDC SDK | 11.38.1 | |
| BouncyCastle (bcprov-jdk18on) | 1.85 | |
| SLF4J | 2.0.18 | 2.1 still alpha |
| Logback | 1.5.38 | |
| FreeMarker | 2.3.34 | |
| Spring Boot | 4.0.7 | see D-0004 |
| Spring AI | 2.0.0 | see D-0004 |
| maven-compiler / surefire / shade / enforcer | 3.15.0 / 3.5.6 / 3.6.2 / 3.6.3 | latest stable (4.x/3.6 lines are pre-release) |
| Maven wrapper | 3.3.4, distribution Maven 3.9.16 | matches local install |

### D-0004 — Spring stack: Spring AI 2.0.0 GA + Spring Boot 4.0.7 (brief said "latest 1.1.x GA")
Brief §4 pinned "latest Spring AI 1.1.x GA" because "Spring AI 2.0 is in milestones
… schedule the 2.0 bump, don't build on milestones." That premise is obsolete as of
today: **Spring AI 2.0.0 is GA** (1.1.x line ended at 1.1.8), the current reference
docs cover 2.0, and the Boot 3.x generation it would tie us to is at the end of its
OSS window. harness-mcp is a Phase 5 deliverable — no MCP code exists yet — so
building greenfield on the GA 2.0 line *is* the brief's scheduled bump, minus a
pointless migration. Verified against the 2.0 docs: starter
`spring-ai-starter-mcp-server-webmvc` (servlet stack, required for the Jetty swap),
`spring.ai.mcp.server.protocol=STREAMABLE` / `type=SYNC`, `@McpTool`/`@McpToolParam`
annotations — i.e. §6's configuration baseline remains valid as written.
**Flagged at the Gate-1 review for veto; reverting to 1.1.8 + Boot 3.5.x is a
two-property change in the root POM today.**

### D-0005 — JUnit Jupiter 6.1.2 (brief said "JUnit 5")
JUnit 6 is the same Jupiter programming model the brief's §5 design relies on
(`@TestFactory`/`DynamicTest`, `org.junit.jupiter` packages, JUnit XML), with the
5.13.x line now feature-frozen. Greenfield code sees no difference except staying
on the maintained line. **Flagged at the Gate-1 review for veto.**

### D-0006 — The LWS WG has an active test-suite effort (align, don't fork)
§10 asked to check — it exists:
- w3c/lws-protocol **#102 "LWS Test Suite"** (2026-03-17): NLnet-grant-funded effort,
  ODI involvement, plan is to *update the Karate-based Solid CTH*.
- w3c/lws-protocol **PR #145** (2026-04-27): strawman `lws10-test-suite/` with a
  JSON-LD manifest — `ValidationTest`, `traits`, `status`, `source` (spec section
  anchor), `prereqs`, declarative `request`/`response` pairs. Reviewer concerns:
  needs multi-step scenarios; readability.

Alignment taken now: Touchstone manifests reference requirements via spec section
anchors (same idiom as their `source`), EARL stays the report format, and our
declarative request/expect shape is a superset of the strawman (multi-step, graph
isomorphism, SHACL — exactly the gap their reviewers flagged), so a JSON-LD export
in their vocabulary is a mechanical transform (candidate Phase 3 deliverable).
The §2 no-Karate decision stands. **Contribution posture (join #102 vs parallel
effort) is Erich's call — raised at the Gate-1 review.**

### D-0007 — Phase 0 acceptance "green CI on main": local-green, remote pending
No GitHub remote exists yet. The workflow (`.github/workflows/ci.yml`) is committed
and its exact commands run green locally (`./mvnw -B -ntp verify` + CLI smoke test).
Literal green CI on GitHub requires Erich to create the remote and push.

### D-0008 — clauseHash normalization rule
`clauseHash = "sha256-" + lowercase-hex(sha256(utf8(text)))` where `text` is the
clause sentence(s) exactly as stored in `touchstone:clauseText`, normalized as:
Unicode NFC → every whitespace run collapsed to a single space → trimmed.
Implemented in `tools/extractor/` (the drift-check foundation for Phase 1).

### D-0009 — Deferred pins (recorded now, wired when their phase arrives)
- **WireMock**: 4.x is still beta (4.0.0-beta.38); if used at all (optional per §4),
  pin the stable 3.x line at Phase 4.
- **Testcontainers 2.0.5** and **networknt json-schema-validator 3.0.6** are new
  majors relative to the design era — re-verify API shape at first use (Phase 2).
- **OpenSAML 5.2.3** — v5 artifacts are `opensaml-*-api`/`-impl` on
  `build.shibboleth.net/maven/releases` (NOT Maven Central); harness-fixtures needs
  that repository added at Phase 6.
- **GitHub Actions**: checkout@v7, setup-java@v5 (latest majors as of today).

### D-0013 — Gate review outcomes (Erich, 2026-07-16)
All four decisions taken as recommended: **Gate 1 approved** (seed status flips to
Approved; mass extraction proceeds), **Gate 2 frozen** (schema `$id`
`https://example.org/touchstone/schema/manifest/1-0-0` is fixed; changes bump the
version with a decision entry), **version pins D-0004/D-0005/D-0011 all kept**, and
**WG posture: build independently, stay format-aligned** with w3c/lws-protocol#102
(EARL, spec-anchor requirement links, exportable manifests; no outreach for now).
GitHub remote still pending (D-0007).

### D-0022 — Distribution: build-from-source Docker image + composite GitHub Action
The Phase 6 gate ("a third-party repo adds one workflow file and gets a conformance report")
is delivered by a multi-stage `Dockerfile` (build the CLI with the Maven wrapper on
`eclipse-temurin:21-jdk`, ship on `eclipse-temurin:21-jre` with the shaded jar + catalog +
manifests) and a composite action `.github/actions/lws-conformance` that builds the image,
runs the harness against a target URL, uploads the EARL/HTML/JUnit/JSON report, and fails
the job on non-conformance. A consumer copies one workflow file
(`docs/ci/example-conformance-workflow.yml`). Notes:
- The image build uses `-pl harness-cli -am -Dmaven.test.skip=true` — `maven.test.skip`
  (not `skipTests`) so the CLI's fixtures-dependent test sources aren't compiled in the
  cut-down reactor. All four module POMs are copied so the aggregator parses; only
  core+cli sources are.
- **Verified end-to-end locally**: `docker build` then the container running `--module core`
  against a host-side reference server via `host.docker.internal` produced the report
  (12→13 passed). Docker Desktop's Linux engine must be running for the local build.
- The Action generates the target registry (`sut → target-url`); tools still take an id
  only (§7.1). Base images and `actions/*` pinned per §10 (checkout@v7, setup-java@v5,
  upload-artifact@v4, temurin 21).

### D-0023 — did:key + CID suites: real Ed25519 self-issued-credential fixtures + negative matrix
did:key and CID are both **self-signed JWT** credentials (`sub = iss = client_id`, one URI;
`alg ≠ none`; `exp` in the future; signature verified against a key derived from the
identifier). Built for real over BouncyCastle (§4's hand-roll guidance): `DidKey` (Ed25519
keygen + the multibase-`z`/multicodec-`ed25519-pub` did:key encoding and decode),
`SelfIssuedJwt` (hand-built EdDSA compact JWS — avoids needing a JOSE Ed25519/Tink
provider — plus an `alg=none` variant), `SelfIssuedCredentials` (valid + one-fault-each
broken), `IdentityDocumentHost` (serves CID documents the verifier dereferences), and
`SelfIssuedVerifier` (validates per suite; did:key key from the identifier, CID key from
the dereferenced document selected by `kid`). `SelfIssuedNegativeMatrixTest` asserts a
valid credential verifies and each broken variant (alg-none, bad signature, expired,
mismatched claims, wrong audience) is rejected — for both suites, with genuine crypto.
The credential→token-exchange→storage wiring is the §5.3 provisioning seam (already proven
for access tokens in Phase 4); the suite-specific substance is credential validation, which
this tests directly.

### D-0024 — SAML suite: catalog now, OpenSAML fixture deferred as a documented seam
The SAML catalog module is complete (`catalog/lws10-authn-saml.ttl`, 7 clauses). The
fixture is deferred: unlike did:key/CID (JWT, reusing existing machinery), SAML needs
OpenSAML 5 — a large dependency from `build.shibboleth.net` (NOT Maven Central, D-0009) plus
XML-DSig assertion building/validation. Per §2's "harvest, don't over-build" and to avoid a
shallow fake of XML/SAML, it is a recorded seam: add the Shibboleth repository + OpenSAML,
then a `SamlAssertions` fixture mirroring `AccessTokens`/`SelfIssuedCredentials` (valid +
broken: unsigned, wrong audience, bad signature, expired conditions) and a negative-matrix
test. The catalog and the abstract-identity model already accommodate it.

### D-0025 — Harvest: core manifests are the ported corpus; method documented
The twelve original `core/` manifests are LWS-adapted ports of Solid-0.11-descended
scenarios (the corpus is `solid-contrib/specification-tests`). `docs/harvest.md` records
the Karate→manifest mapping and what is deliberately not ported (PUT-creates-intermediate,
WAC/ACP, SPARQL-Update PATCH — Solid-specific or in still-draft LWS modules).
`core/post-to-non-container-405.yaml` is one concrete, attributed port.

### D-0019 — `-parameters` compiler flag is required (Spring AI derives tool arg names by reflection)
Spring AI's `@McpTool` uses reflected method parameter names as the JSON-schema property
names for tool arguments (`@McpToolParam` has no `name()` member). Without javac
`-parameters`, every argument becomes `arg0`, `arg1`, … and clients calling with real
names fail input validation. We don't inherit `spring-boot-starter-parent` (BOM import
only), so the flag is set explicitly in the root POM's `maven-compiler-plugin` config —
applied to all modules (harmless elsewhere; picocli benefits too). Symptom when missing:
`required property 'arg0' not found`.

### D-0020 — MCP progress: get_run polling is the reliable watch; notifications are best-effort
DESIGN §6 wants `start_run` to return a run_id immediately *and* emit progress
notifications. With streamable HTTP, a tool call that returns immediately closes its
response stream, so notifications the async job sends afterward may not route back to a
detached client. Resolution: `start_run` emits an initial progress notification
**synchronously** (while the request stream is live — this one reliably reaches the
client) and the async per-test notifications follow best-effort; the **guaranteed**
progress mechanism is polling `get_run` (which reports completed/total and live counts —
that is literally what the §6 tool is for). The end-to-end test asserts both: get_run
watched to COMPLETE (hard) and a progress notification received with the caller's token.
MCP endpoint is the streamable default `/mcp`.

### D-0021 — Run orchestration + report bundling extracted to harness-core (Harness, Reports)
Per §3 ("if adding the MCP layer requires touching the executor, the layering is wrong"),
the run loop (provision → parallel virtual-thread execution → collect) and the report
bundle writer moved out of the CLI into `core.exec.Harness` and `core.report.Reports`, so
CLI and MCP are thin over identical orchestration. `RunResult` gained `targetBaseUrl` and
`startedAt`; `Requirement` gained `clauseText` (get_requirement / the requirement resource
need the verbatim clause). The MCP target registry stays the file-based `TargetRegistry`
referenced by a configured path (`touchstone.targets`); tools accept only a target *id*,
never a URL — the §7.1 SSRF boundary holds whether the registry is inline `@ConfigurationProperties`
or a path to the same file the CLI uses.

### D-0017 — Phase 4 shape: harness owns the AS; negative matrix proven via the self-test loop
The brief's §4/§5.4 negative matrix (expired / wrong-audience / bad-signature / rotated
key …) is fundamentally about the **access tokens the storage validates** — RFC 9068
JWTs the storage checks against the authorization server's `jwks_uri` (core WD
authorization §, clauses `authz-token-validation-*`, `authz-401-www-authenticate-challenge`,
`authz-jwt-signature-jwks-rotation`, `authz-invalid-token-401-error-param`). So the harness
owns an **OIDC issuer / authorization server fixture** (Nimbus): it publishes discovery +
JWKS over ephemeral Jetty and mints valid *and* deliberately broken tokens. This is why
fixtures are library-level fakes, not Keycloak (§5.4) — a real IdP will not mint corrupted
credentials on demand.
- **RefLwsServer gains three auth modes** (`AuthMode`): `OPEN` (no auth — the Phase 2/3
  core suite still runs against it unchanged), `SECURED` (validates Bearer tokens against
  the AS jwks_uri; 401 + conforming WWW-Authenticate challenge on missing/invalid, 403 on
  a valid non-owner, owner policy = the identity that created the run root), and `BROKEN`
  (auth theater: never challenges, never forbids — the deliberately broken twin).
- **Acceptance is the self-test loop** (§8): the `auth-oidc` manifests assert the *correct*
  secured behavior, so they PASS against `SECURED` and the negative ones FAIL against
  `BROKEN` — exactly "negative tests demonstrably distinguish a compliant reference from a
  deliberately broken stub." Both directions are asserted in
  `OidcNegativeMatrixTest`.
- **CLI auth targets** use the existing `env` provisioning adapter with pre-issued static
  tokens (`token.<identity>` properties) — fine for a third-party SUT the operator has real
  tokens for. Generating *broken* variants requires the harness to hold the AS signing keys
  (i.e. to BE the AS), which is only true for the bundled reference scenario; wiring a
  harness-owned AS that an external SUT already trusts is provisioning-adapter territory
  (§5.3, out of spec scope, a documented seam), not faked here.
- **Coverage vs §5.4 list**: expired, not-yet-valid, wrong-audience, wrong-issuer,
  bad-signature (foreign key), unknown-key (kid not in JWKS), `alg=none`, missing-subject,
  and **key-rotated-mid-session** (the AS retires the signing key; a previously valid token
  stops validating) are all covered. **Replayed proof (DPoP) is deferred**: the current
  OIDC editor's draft defines no sender-constrained/DPoP binding (D-0010), so there is no
  proof to replay yet; the seam stays for when the suite adds one.

### D-0018 — auth-oidc catalog module from the OIDC editor's draft
`catalog/lws10-authn-openid.ttl`: 8 MUST-level clauses hand-curated from the
`lws10-authn-openid` editor's draft (snapshot `catalog/sources/ED-lws10-authn-openid.html`;
an "unofficial proposal" ED with no dated /TR/, per D-0010, so `sourceDraft` points at the
editor's-draft URL). These are the ID-Token-as-subject-token rules (`sub`/`iss`/`azp`/`aud`
claim mapping, `alg≠none`, CID dereferencing, token-type URI). The *storage-side* negative
matrix references the already-catalogued **core** authorization requirements; auth-oidc
manifests cite both modules' IRIs.

### D-0016 — json-schema-validator: 3.0.6, consumed only through its string API
D-0009 flagged the new major for re-verification at first use; the verification had
two rounds. networknt 3.x moved to the Jackson 3 generation (`tools.jackson.*` types
in its node-based API), so the first instinct was to pin the Jackson-2-era 1.5.x line
— but that downgrade broke harness-mcp: **the MCP Java SDK itself requires networknt
3.x** (`NoClassDefFoundError: com.networknt.schema.dialect.Dialects` in
`McpSyncServer`), and harness-mcp inevitably has both the SDK and harness-core on one
classpath. Resolution: pin **3.0.6** everywhere and have the manifest loader use only
the string-based API (`SchemaRegistry.getSchema(InputStream)`,
`Schema.validate(json, InputFormat.JSON)` → `List<Error>`), so validation parses
internally with the library's own Jackson 3 while all Touchstone code stays on
Jackson 2 (`com.fasterxml`) — the two Jackson generations coexist by design
(different package namespaces).

### D-0015 — Phase 2 reference target: built-in `RefLwsServer` fixture (not CSS)
§8 suggested Community Solid Server as a stand-in "until LWS implementations exist —
confirm current best option online." Confirmed 2026-07-16: the WG's Implementations.md
is still an unmerged PR (404 on main) and no public LWS server implementation is
identifiable; CSS remains a Solid Protocol implementation with no LWS support, so it
would fail the WD-specific assertions our manifests make (`items` listings,
`application/lws+json`, `Link rel="up"`, 428 on unconditional PUT). Decision: the
Phase 2 reference target is an **in-memory reference LWS server in harness-fixtures**
(embedded Jetty, WD happy-path semantics, no auth) — deterministic, Docker-free in CI,
and it is the compliant half of the compliant-vs-broken stub pair Phase 4 requires
anyway. CSS/Testcontainers stays on the roadmap for Solid-compat scenario harvesting.
Two fidelity notes: (1) **https://www.w3.org/ns/lws/v1 — the WD's normative JSON-LD
context — is itself a 404 as of today**; the ref server therefore emits an equivalent
inline `@context` so JSON-LD parsing works offline; swap to the published context (with
a cached local document loader) once W3C serves it. Candidate WG feedback item.
(2) The ref server implements the subset our manifests exercise (no linkset resources,
no range requests yet); it grows with the suite.

### D-0014 — Mass-extraction conventions (Phase 1)
- **Granularity:** one Requirement per normative spec block (the draft's own
  paragraph/list-item granularity as extracted); finer splitting happens later only
  where a test needs it.
- **Skipped:** exactly one block — the BCP 14 boilerplate sentence (§2.3), which is
  definitional, not a conformance clause.
- **Level rule:** strongest BCP 14 keyword in the block (MUST-family > SHOULD-family
  > MAY); the exact keywords stay visible in clauseText.
- **Status:** generated entries are `touchstone:Draft` pending batch review; only the
  15 Gate-1 seeds are `Approved`. clauseText is the full block text (seeds may be
  trimmed to the normative sentences).
- **Drift detection is containment-based** (a stored clauseText must appear inside
  some re-extracted block after normalization), so trimmed seeds and repeated
  fragment clauses ("This property is REQUIRED.") behave correctly; identical
  fragments share hashes by design.
- **The curation file** (`catalog/sources/*.curation.json`) is the human-review
  record. `emit_candidates.py` refuses unaccounted blocks, duplicate slugs, and
  literal-unsafe text, and regenerates idempotently from a marker line.

### D-0011 — Tomcat ban carve-out: `tomcat-embed-el`
Boot 4's `spring-boot-starter-jetty` itself ships `org.apache.tomcat.embed:tomcat-embed-el`
— the Jakarta Expression Language implementation, not a servlet container (Jetty bundles
no EL). The enforcer `bannedDependencies` rule (stronger than §4's one-off
`dependency:tree | grep -i tomcat` — it fails every build on regression) bans all Tomcat
coordinates *except* exactly that jar, and a boot smoke test asserts the embedded server
is a `JettyWebServer` instance. `dependency:tree` confirms tomcat-embed-el is the only
Tomcat-groupId artifact on harness-mcp's classpath.

### D-0012 — Core-draft clause drift vs the brief's §2 "known testable clauses"
Checked over the full WD-20260622 extraction:
- *"Last-Modified MUST be generated on GET/HEAD"* — **gone**. The WD mandates **ETags on
  all GET/HEAD responses** plus conditional requests (304). Successor seeds:
  `etag-on-get-head-conditional-304`, `get-data-resource-content-range-etag`.
- *"PATCH insertion formulae MUST NOT contain blank nodes"* — **gone**. The PATCH baseline
  is **JSON Merge Patch** (`application/merge-patch+json`); no RDF-patch format exists in
  the core WD.
- *"Failed credential validation MUST return 401 + WWW-Authenticate"* — **survives,
  strengthened**, in the authorization/token sections: any 401 MUST carry a conforming
  WWW-Authenticate challenge; failed validation MUST yield 401 with an error parameter
  (`invalid_token`, …). Not in the seed set (seeds are Operations/Containers per §11.3);
  queued for mass extraction.
- Broader model shift: **no `ldp:` vocabulary anywhere in the WD.** Containment surfaces
  as the container representation (`items`, `totalItems`) plus `Link rel="up"` /
  `rel="linkset"` headers; container-representation conneg baseline is
  `application/lws+json` / `application/ld+json` / `application/json` (Turtle is only MAY).
  Consequence: the brief's §5.2 example (an `ldp#contains` graph assertion) is re-expressed
  against the WD model in the manifest-schema example, and the manifest schema gains a
  first-class JSON-pointer assertion block alongside the graph/SHACL assertions (JSON-LD
  is still RDF; both views stay supported).

### D-0010 — Auth-suite drafts are early "unofficial proposal" editor's drafts
The four suites live in-repo as `lws10-authn-{openid,saml,ssi-cid,ssi-did-key}`
(brief's module names auth-oidc/-saml/-cid/-didkey map 1:1). The OIDC draft is thin:
claim-mapping clauses (`sub`/`iss`/`azp`/`aud`, "MUST NOT use 'none'"), no
401/WWW-Authenticate text — that clause lives in core §4 Authentication. No impact
on phase order; auth catalogs will be extracted per-suite at Phase 4+.

## 2026-08-19

### D-0026 — JSON-LD contexts ship with the harness; the parser never dereferences one
First run against a third-party SUT (Halcyon at `vulcan.bmi.stonybrook.edu/alpha/`) failed
`core/container-conneg` and `core/container-containment-after-post` with Jena's
`Unexpected response code [404]`. Cause: a real server sends the context by IRI —
`"@context": "https://www.w3.org/ns/lws/v1"`, which core WD §12.1.1 *requires* container
representations to include — and **W3C has not published that document** (404 today;
`lws10-core/jsonld-context.md` still carries the open TODO of w3c/lws-protocol#216 to add
its digest "once the context document is finalized"). Titanium tried to fetch it mid-parse
and failed. `RefLwsServer` emits an **inline** `@context` object, so the self-test loop
never exercised the remote-IRI path and the gap stayed invisible for six phases.

This was not a cosmetic failure: both tests carried their requirement IRIs into `earl.ttl`,
so the harness recorded the SUT as failing six MUSTs (all five `conneg-*` plus
`containment-create-atomic-items`) that it demonstrably satisfies — a false non-conformance
claim in the artifact intended for W3C implementation reports.

**Decision:** `harness-core` bundles the context documents it understands and
`Graphs` routes every parse (response bodies, isomorphism fixtures, SHACL shapes) through
an offline Titanium `DocumentLoader` (`JsonLdContexts`). A context IRI that is not bundled
is a hard, explicit failure — never a network fetch. Rationale, in order of weight:
- the context IRI comes out of the **SUT's response body**, and SUT responses are untrusted
  input (DESIGN.md §7.3): a dereferencing parser lets any target steer harness requests and
  redefine the term mappings a verdict is computed from;
- a conformance verdict must not depend on third-party infrastructure being reachable;
- the core draft says so itself: "Production systems are advised not to fetch remote JSON-LD
  context documents at runtime. Bundling or caching contexts locally ... prevents context
  manipulation attacks."

`touchstone/context/lws-v1.jsonld` is copied **verbatim** from the pinned baseline draft
(WD-lws10-core-20260622 §12.1.1 "Normative JSON-LD Context", the block introduced by "The
context is defined as follows"), so the mapping the harness computes triples from is the
one the spec normatively defines, not a reconstruction. sha256 of the bundled file:
`364cc0859fe6e161a2d6c43401dc39718402b9120ac0c88383d33aae3aa78336`.

**Follow-ups:** when W3C publishes `https://www.w3.org/ns/lws/v1`, re-copy it and check it
against the digest table that #216 will fill in; extend `BUNDLED` deliberately (one entry
per context the suite must understand) rather than reopening network access. Verified: the
same run went from 6/13 to 8/13 with no change to any manifest.

### D-0027 — run-root cleanup sends `If-Match` and reports failure
`RunContext.close()` sent an unconditional `DELETE`. A target may require conditional
writes — Halcyon answers an unconditional DELETE with `428 Precondition Required` — so
cleanup failed on every run and, because the failure was swallowed by design ("cleanup is
advisory"), left a `touchstone-run-*` container behind on the SUT with nothing said about
it. Cleanup now HEADs the run root for its current ETag (re-read at close time: the listing
changes as tests create resources, so the validator captured at creation is stale) and
sends it as `If-Match`, keeping `Depth: infinity`. When the target issues no ETag the DELETE
stays unconditional, so servers like `RefLwsServer` are unaffected.

Cleanup stays advisory — it is still never thrown — but it is no longer silent: a
non-2xx status or an exception logs a warning naming the run root that was left behind.
**Known limitation:** recursive delete is a MAY in the WD
(`delete-non-empty-container-409-depth`), so a target that does not implement
`Depth: infinity` will answer 409 and the run root will persist. That is now visible in the
log instead of invisible; a client-side recursive sweep is the fix if a real target needs it.

### D-0028 — the target may supply a default identity for manifests that declare none
The core manifests declare no `as:` — correctly, since the operations they test are not about
authentication — and the loader turned that absence into the literal identity `anonymous`. So
the whole core suite was unauthenticated by construction and could only run against a
world-readable storage. The moment a real SUT (vulcan `/alpha/`) restricted access to named
identities, all 13 core tests would have failed on 401 with no way to configure otherwise.

`ManifestLoader` now records an absent `as:` as **null** ("undeclared") instead of collapsing
it to `anonymous`, and `Executor.identityFor` resolves in order: the step's `as`, then the
manifest's `as`, then the target's `defaultIdentity` property, then `anonymous`. The
distinction between *undeclared* and *explicitly `anonymous`* is the point: an explicit
`as: anonymous` still wins over the target default, so
`auth-oidc/anonymous-request-401-challenge` keeps testing what its name says even when the
target authenticates everything else.

This is target configuration, not a manifest change — the manifests stay spec-shaped and
portable, and the same suite runs against an open reference server and a locked-down third
party. The manifest schema is unchanged in validation terms; only the `as` annotation was
reworded (its `default: "anonymous"` was an annotation, never a constraint), so Gate 2's
freeze is intact.

### D-0029 — an MCP progress token is `string | number`, so the parameter is `Object`
`start_run` was unusable from Claude Code: every call failed with
`argument type mismatch` before a line of the method ran, while all ten other tools
worked. It was the only tool declaring `@McpProgressToken String progressToken`.

The MCP schema types a progress token as `string | number`, and the SDK agrees at both
ends — `CallToolRequest.progressToken()` returns `Object`, and `ProgressNotification`'s
first component is `Object`. Spring AI 2.0.0 binds the annotated parameter by passing
that `Object` **straight through with no conversion** (verified in
`AbstractMcpToolMethodCallback.buildMethodArguments`). A client that sends a numeric
token — Claude Code does — therefore handed an `Integer` to a `String` parameter and
`Method.invoke` threw. Declaring the parameter `Object` is not a widening for
convenience; it is the type the protocol and the SDK both specify. It also round-trips
the token unchanged, which is what lets a client correlate notifications: a token echoed
back as `"3"` when it was sent as `3` matches nothing.

`progressSink` takes `Object` for the same reason. String tokens are unaffected.

### D-0030 — provisioning uses the target's `defaultIdentity` too
D-0028 taught the **executor** to run undeclared-`as` steps as the target's
`defaultIdentity`, so the suite could face a locked-down SUT. Provisioning kept its own
hardcoded `anonymous` fallback, and the two disagreed.

The result was a target that looked configured and still could not start. Every step
would have authenticated correctly, but the run root they all live under was still
requested anonymously, so `Containers.create` got 401 and the run died at provisioning
with **0 of 13 tests executed** — the same total failure D-0028 set out to prevent, one
layer down. `provisioner` now falls back to `defaultIdentity` before `anonymous`. It
stays a separate property because the two can legitimately differ: a suite may want the
run root owned by one agent and the tests driven by another.

`targets.yaml` names a `defaultIdentity` per target. The credential is never stored in
that file: it is checked in, and the file is the SSRF/abuse boundary. It comes from the
environment as `TOUCHSTONE_TOKEN_<IDENTITY>` and, for an LWS-OIDC target, must be the
**ID Token** (not the access token) from the OpenID Provider the identity's WebID names in
its controlled identifier document, with `sub` equal to that WebID — the chain the resource
server dereferences to decide whether to trust the issuer. Which OP, which OAuth client and
which grant are deployment facts and stay in the operator's environment; note only that a
realm's default client may refuse the direct-access grant, so the client is a thing to
configure, not to assume.

**Known limitation:** that is a static bearer token, per DESIGN.md §5.3's CTH-style
minimum, and Keycloak's default ID Token lifetime is 5 minutes. A core run takes ~60s, so
one token covers a run, but an operator must mint a fresh one per session. Teaching the
adapter to obtain and refresh tokens from a configured OP (client-credentials or password
grant, secret from the environment) is the durable fix and is not yet done.

### D-0031 — a `sub` with a leading whitespace character refuses every credential
With the identity configured, a correctly minted ID Token still got
`401 the access token is not valid` from the SUT on both GET and POST.

The token's `sub` carried a **leading space** before the WebID — one character, invisible
in an OP's admin console and easily carried in on a paste. An LWS-OIDC verifier tests
whether the subject starts with `http://` or `https://` before claiming the credential;
a subject failing that is declined as "not an LWS-OIDC credential", so the chain moves on
rather than reporting it malformed. Where no other verifier stands behind it, the chain
ends empty and answers `invalid_token`. Nothing anywhere names the space, which is what
made it expensive: the OP issues a token correct in every visible respect and every
resource server refuses it.

The origin was the OP-side protocol mapper returning its configured user attribute
verbatim. Fixed upstream (trim before it becomes the claim; blank-after-trim treated as
unset), and correctable without a redeploy by fixing the attribute value itself.

The lesson for this harness: an authentication failure that reports only `invalid_token`
is worth inspecting the credential's own claims for, byte by byte, before assuming the
target's authorization is at fault.

### D-0032 — run bundles are stamped, and the report ships as JSON and PDF too
`runs/` was a list of hashes. A run id sorts arbitrarily because it is one, so a season of
runs told you nothing about when any of them happened and finding the latest meant opening
them. A bundle is now `runs/<xsd-dateTime>-<runId>/`, e.g.
`2026-08-21T19:50:07Z-bda9ae4f`: the run's own `startedAt`, truncated to the second, in UTC,
so lexical order is chronological order. The id stays, and stays last, because it is what
everything else addresses a run by.

`RunDirs.locate` resolves an id to its directory and is what `RunStore.loadPersisted` and the
`report://{runId}/earl` MCP resource now use. It tries the bare id first, so the seven
bundles written before this change are still found — verified after a restart, by loading
`b8910c47` from disk. Nothing is renamed; old runs keep their old names.

**The colons are deliberate.** An XSD `dateTime` has them and Windows filenames cannot, so
this format is portable to POSIX and to WSL's drvfs (tested) but not to a native Windows
host. `RunDirs.stamp` is the single place to change if that day comes — dropping the colons
gives `2026-08-21T193247Z`, still ISO 8601 and still correctly ordered.

The bundle gains `report.json`, `report.md` and `report.pdf` beside `report.html`. All four
render `HtmlReport.model`, the map that already decided what the run found, so they cannot
drift into disagreeing about whether a run conformed — there is one computation of
conformance, not four. `report.json` is deliberately not `run.json`: that file is the evidence (every
step, every redacted exchange, ~80 KB) while this one is the finding (totals, per-level
coverage, the 203-row requirement matrix with verdicts, the tests), which is what a
dashboard or a CI gate actually reads.

PDF is drawn with **PDFBox 3.0.8**, not rendered from the HTML. The maintained HTML-to-PDF
renderers want XHTML and `report.ftl` is HTML5; `com.openhtmltopdf` is dormant at 1.0.10 and
the only newer build is a third-party fork. Drawing from the model needs no parser, adds one
Apache dependency instead of two, and cannot disagree with the other two formats. Text is
filtered to what CP1252 can encode — the Standard 14 fonts are WinAnsi and PDFBox throws on
a character with no glyph, so one em dash in one catalog summary would otherwise have taken
down the whole report.

`report.md` is for where a conformance result is actually read — a pull request, an issue, a
wiki, a terminal. It keeps the one thing the PDF cannot: every requirement in the matrix is a
link to its section of the specification, which is what turns "this MUST failed" into
something a reader can act on without going to look the clause up. Cell content is escaped,
since a pipe or a newline in a catalog summary would otherwise end the cell and break the
table.

Verified end to end: a 13/13 run against a live SUT produced a 5-page PDF whose text carries
the verdict banner, the totals, all 13 tests and the matrix; a `report.json` with 203
requirement rows; and a `report.md` whose 203 matrix rows are all spec links, with no
malformed rows.

**A build trap worth knowing.** `mvn install` alone did not repackage `harness-mcp` after an
earlier `verify` had aborted mid-reactor: the fat jar kept an embedded `harness-core` from
two builds previously, so a freshly written reporter silently did not run. The symptom was
`report.pdf` present and `report.md` absent — impossible from the source, which writes md
first. `mvn clean install` fixed it. Check the artifact, not the source, when a change seems
not to have taken.

### D-0033 — no deployment specifics in files that ship with the harness
D-0030 and D-0031 had grown a particular deployment into the repository: an OpenID
Provider's URL, an operator's WebID, the OAuth client that happened to allow the
direct-access grant. `targets.yaml` carried the same in its comments. None of it is secret —
every one of those URLs answers an unauthenticated GET — but the harness is distributed as a
Docker image and a GitHub Action for third parties to run against their own servers, and a
file that ships with it should describe the mechanism, not one person's Keycloak.

Both are now written generically: a target names a `defaultIdentity`, the credential comes
from `TOUCHSTONE_TOKEN_<IDENTITY>` in the operator's environment, and for an LWS-OIDC target
it must be an ID Token whose `sub` is the WebID that nominates the issuing OP. Which OP,
which client, which grant are deployment facts and stay in the environment.

The `vulcan` target entry itself stays: a pre-registered target is what `targets.yaml` is
for, and the SSRF boundary depends on ids resolving to URLs here rather than being passed in.

Credentials were never committed — checked across all three repositories, in tracked content,
in full history and in commit messages. `runs/` is git-ignored, so no run bundle has ever
been committed either.

### D-0034 — get_report, and markdown is the default
The report bundle has six renderings and the MCP surface exposed one of them, as the
`report://{runId}/earl` resource. An agent that wanted to read what a run found had to
reconstruct it from `get_run` and `get_failures`.

`get_report(runId, format)` returns one rendering: `markdown` by default, or `json`, `html`,
`earl`, `junit`, `pdf`. Common aliases are accepted (`md`, `ttl`, `turtle`, `xml`) rather than
rejected, and an unknown format is refused by naming the ones that exist.

Markdown is the default because it is the one an agent can actually read: 25 KB against
JSON's 107 KB and HTML's 80 KB for the same run, and every requirement in its matrix carries
a link to its clause. The tool description says so, so a caller asking for `json` is choosing
to spend four times the tokens rather than discovering it afterwards. Nothing is truncated —
half a JSON report is not a JSON report — so the size warning is the honest control.

`pdf` returns its path and size with `content` null. An agent cannot read a PDF as text and
base64 of one would spend thousands of tokens to say nothing; the path is what lets it hand
the file to something that can open it.

Resolution goes through `RunStore.reportDir`, which owns the runs directory, rather than
injecting the properties into the tool layer.

### D-0035 — coverage for the three Approved MUSTs that had none, and what blocked the third
Of the 15 Approved requirements (Gate 1), 12 had tests and three did not. The other 129
uncovered MUSTs are `status: Draft` from the mass extraction and are waiting on batch review,
so they are not a test backlog yet — they are a review backlog. These three were the whole of
the actionable work.

Two are now covered and both pass against the reference server and a live SUT:

- `core/patch-merge-patch-baseline` — a merge patch that replaces one member, adds another and
  removes a third with null, which is the part of RFC 7386 a server can get wrong while
  looking correct.
- `core/contained-resource-type-values` — each container in the test holds exactly one member,
  so the assertion names a determinate item instead of depending on listing order.

**The third is blocked at Gate 2 and is not committed.** `linkset-accept-patch-advertised`
needs the linkset's URI, and LWS says a linkset is found through `rel="linkset"` (RFC 9264),
not at any particular path. Binding that relation needs a `link:<rel>` bind extractor, and the
frozen manifest schema pins bind to `^(header:…|status|body)$`. Widening it is a schema change
and CLAUDE.md rule 4 makes that a hard stop. The engine half is implemented and unit-tested
(`LinkHeaders`, RFC 8288: separate fields or one comma-separated field, quoted parameters,
relation lists, case-insensitivity, relative resolution) and the manifest is drafted; both
wait on approval to widen the pattern. The alternative — hard-coding `{resource}.meta` —
would test one server's convention rather than the specification, so it was not taken.

**The reference server grew PATCH.** Its javadoc says outright that unimplemented areas "grow
with the suite", and a test for an Approved MUST that the reference implementation answers 405
would have made the self-test loop unrunnable. It now implements JSON Merge Patch on data
resources. `If-Match` is honoured when sent but not demanded: the spec requires the conditional
for PUT and for a linkset PUT/PATCH and is silent for a data resource, and a fixture that
invented the requirement would fail a conforming server.

**`matches` now applies to non-value nodes.** It required `isValueNode()`, so an assertion
could only test one shape of "X, or an array containing X" — the phrasing the spec uses for a
contained resource's `type` — and would have called a server conforming in the other way
non-conforming. A non-value node is matched against its JSON text; value nodes keep `asText()`,
so nothing that passed before changes.

Per DESIGN.md §7.4 this lands on a branch for review rather than on master.

### D-0036 — six tests for the negative half of already-covered requirements
Coverage counted a requirement as covered when any test referenced it, and the tests referenced
happy paths. Six MUSTs were covered in that sense and still could not fail a broken server.

The sharpest was concurrency. Two tests existed — correct entity tag succeeds, absent entity tag
is 428 — and **no manifest asserted 412 at all**. A server implementing "no If-Match → 428, else
write" passes both and loses every concurrent update, which is precisely the failure the
mechanism exists to prevent. `conditional-if-match-mismatch-412` sends a tag that has gone stale
and then reads the resource back, because a 412 that wrote anyway is worse than no check.

The others follow the same shape: a conditional GET was tested only where it returns 304, so a
server answering 304 to everything passed while starving its clients; ETags were checked on GET
of a data resource, though the clause says "all GET/HEAD responses" and names container listings;
`rel="linkset"` sat in the creation clause beside `rel="up"` with only the latter asserted;
range requests are an unqualified MUST that nothing exercised; and a parent's ETag was never
checked after a deletion, the one case where a surviving tag actively harms — every cache holding
it is told a stale listing is current.

All six map to requirements already Approved, so none needed the Draft batch review.

**The reference server grew what the tests require**, as with PATCH before: single-range requests
(`bytes=a-b`, `bytes=a-`, suffix `bytes=-n`, 416 when unsatisfiable) and a derived per-resource
linkset. The linkset is *served*, not merely advertised — a relation pointing at a 404 is worse
than none, because a client cannot distinguish "no metadata" from "metadata I failed to reach".

**A harness inconsistency surfaced and is fixed.** A header assertion's `contains` tested every
value of the field while `matches` tested only the first. `Link` is legally repeated (RFC 8288),
so a response carrying `rel="up"`, `rel="type"` and `rel="linkset"` as three fields answered a
regex for the third by examining only the first — reporting no match while printing the matching
text in `actual`, which is the worst way to be wrong. `matches` now tests any value, as `contains`
always did.

All 21 core manifests pass against the reference server and against a live SUT. As expected they
found no defect: their value is that the suite can no longer certify a server that gets these
wrong, which until now it could.

## 2026-09-02

### D-0037 — the spec baseline moved: WD 21 August 2026 supersedes the 22 June snapshot
D-0002 pinned the catalog to "Linked Web Storage Protocol 1.0", W3C Working Draft
**22 June 2026**. The live `/TR/lws10-core/` is now the **21 August 2026** WD
(`https://www.w3.org/TR/2026/WD-lws10-core-20260821/`), and all four authentication suites
have dated `/TR/` versions too (3 August, and 21 August for ssi-cid) — so D-0010's
"unofficial-proposal editor's drafts with no dated /TR/" is obsolete as well.

`tools/extractor/check_drift.py` against the new draft: **192 normative blocks** (was 163),
**20 catalogued clauses gone**, **50 uncatalogued**. This is the "spec moved" alarm firing
exactly as DESIGN.md §8 intended; it is recorded here rather than acted on silently.

What changed that the harness asserts on, in order of weight:
- **§10 Notifications is new** — 29 normative blocks (discovery via a `NotificationService`
  in the storage description, a subscription protocol, envelope/Activity Streams data model,
  and three authorization MUSTs about not delivering what a subscriber may not read). The
  brief filed notifications under "future modules"; they are core now.
- **Storage description** — `rel="…lws#storageDescription"` became `rel="…lws#storage"` and
  now points at the *canonical storage URI*; the media type became `application/lws+cid`
  (a CID document specialization) with a two-entry `@context` array starting
  `https://www.w3.org/ns/cid/v1`; a `StorageRoot` service is required.
- **`mediaType` → `format`** on contained resource descriptions. The bundled context defines
  no `format` term, so a conforming server's value is dropped during expansion.
- **Content Negotiation** (four clauses) collapsed into one **Media Type Equivalence** clause
  in §12.1.1, plus a new `Vary: Accept` SHOULD. `core/container-conneg` cites five requirement
  IRIs, all five of which the re-baseline retires.
- **`Slug` is gone** from the draft entirely (0 occurrences; 6 in the June one).
- **§13 no longer carries the normative JSON-LD context inline** — only the (still-404) URL
  and the open digest TODO of w3c/lws-protocol#216. The verbatim copy D-0026 bundled now has
  no source in the current draft.

**Nothing has been re-extracted or re-curated yet.** Re-baselining rewrites `Approved`
Gate-1 entries, so it waits on Erich (CLAUDE.md rule 4). The full itemized plan, with the
independent code defects the same review turned up, is in `TODO.md`; this entry records the
changed premise so the next session does not read `catalog/lws10-core.ttl` as current.

### D-0038 — the run bundle's name is filesystem-safe, and a name can never cost a run its evidence
D-0032 named run bundles `<xsd-dateTime>-<runId>` and recorded the colons as deliberate:
"portable to POSIX and to WSL's drvfs (tested) but not to a native Windows host …
`RunDirs.stamp` is the single place to change if that day comes." The cost of that day was
underestimated. `Path.resolve` throws `InvalidPathException` **before** `Reports.writeAll`
enters its `try`, so on Windows a run wrote **nothing** — no `earl.ttl`, no `report.md`, no
`run.json` — and picocli turned the escaping exception into exit 1. A run of 21 core tests
that passed all 21 reported itself non-conformant and left no evidence of anything. CI is
Linux, so nothing caught it; the repository's own development host is Windows.

Two changes, and the second matters more than the first:
- The stamp is ISO 8601 **basic** form, `2026-08-21T193247Z` — exactly the fallback D-0032
  nominated. Fixed width, so lexical order is still chronological order; the date keeps its
  hyphens because the name is meant to be read. It is not an XSD `dateTime` any more, and
  nothing consumed it as one: `RunDirs.locate` finds a bundle by matching `-<runId>`, so the
  bundles already written with colons are still found and nothing is renamed.
- `RunDirs.resolve` catches `InvalidPathException` and falls back to the bare run id. A
  naming preference must never again be able to destroy a run's results — the bundle is the
  only durable record a run produces, and degrading to a worse name beats producing nothing.

`RunDirsTest` covers the stamp's character set, truncation and UTC, lexical ordering, both
fallbacks, `locate` against stamped and pre-stamp bundles, and that `writeAll` produces all
seven files — all platform-independently, so this cannot return on one person's machine.
Verified end to end on Windows: `clean verify` green across five modules (106 tests), and
`touchstone run --target ref --module core` exits 0 with a complete bundle at
`runs/2026-09-03T013153Z-b9e22538/`.

### D-0039 — a run refuses to start when a declared requirement is not in the catalog
Five `auth-oidc` manifests declared
`…/req/lws10-core/authz-token-validation-verification`. No such requirement exists; the
catalog entry is `authz-token-validation-checklist`. Nothing anywhere checked, and the
failure was silent in three places at once: `earl.ttl` — the artifact intended for W3C
implementation reports — carried a `touchstone:verifies` triple pointing at a requirement
that does not exist; the coverage matrix never counted those five tests; and
`RunTools.strongestLevel` degrades an uncatalogued IRI to `UNCLASSIFIED`, so a failing MUST
can stop deciding conformance. A misspelling silently downgrades a verdict.

The IRIs are fixed, and `core.catalog.RequirementRefs` now resolves every manifest's
declared requirements against the loaded catalog **before** a run starts:
- `touchstone run` prints each offending (manifest, IRI) pair and exits **2** — the code for
  a misconfigured harness, not 1 for a non-conformant server, because the target was never
  asked anything;
- the MCP `start_run` and `run_one` tools decline with the same message;
- `coverage` warns instead of failing: it is a report, not a gate;
- an **empty** catalog yields no findings, since "no catalog configured" is a different
  condition from "this IRI is not in the catalog" and must not masquerade as one.

`RequirementRefsTest` checks the shipped manifests against the shipped catalog on every
build, so the next typo fails in CI rather than in a conformance report. Coverage moved
36 → 38 of 203 as a result: the corrected IRI now counts. This lands before the D-0037
re-baseline deliberately — retiring catalog entries will invalidate more manifest IRIs
(all five cited by `core/container-conneg` among them), and today those would have gone
unnoticed.

### D-0040 — the core catalog is re-baselined on WD-lws10-core-20260821
D-0037 recorded that the spec had moved and left the work for Erich, who authorised it.
The catalog now derives from the 21 August 2026 Working Draft:
`catalog/sources/WD-lws10-core-20260821.{html,clauses.json,curation.json}`. It holds
**191 requirements** (was 162): 147 MUST, 22 SHOULD, 22 MAY.

**How entries were carried across.** Each existing entry's stored `clauseText` was matched
into the new extraction by containment — the same criterion `check_drift.py` uses, so an
entry survives exactly when the drift alarm says it does. 142 of 162 matched one-to-one and
kept their slug, hash and section; 20 did not. Of those 20, six kept their slug with the
draft's new words (`conformance-client-class`, `storage-description-id-required`,
`storage-description-link-header`, `uri-independent-of-hierarchy`,
`create-server-managed-metadata-protected`, `access-endpoints-jsonld-payloads` — two of them
purely editorial: "A LWS Client" became "An LWS Client", and a cross-reference renumbered
from 10.4.1 to 11.4.1); thirteen were replaced by successors under new slugs; and one,
`create-slug-honored-if-no-conflict`, has no successor because Slug is gone. 49 clauses are
new, 29 of them the Notifications section (D-0041).

Retired entries are **removed, not marked**. The catalog states what the current draft
requires; keeping a clause the spec no longer contains would inflate the coverage
denominator and let a test claim to verify something nobody requires. Provenance lives in
the archived snapshot and in git.

**One Approved seed was affected.** `container-representation-conneg` (Gate 1, 2026-07-16)
stated content negotiation from the Operations section; the 21 August draft moved it into
12.1.1 Media Type Equivalence and restated it — same three media types, same body, the
Content-Type echoing the request. It is replaced by a hand-written seed
`conneg-media-type-equivalence` that **carries the Approved status over**, on the reasoning
that the obligation was reviewed and approved and only its wording changed. That is a
judgement about an approved item and is flagged for Erich: demoting it to Draft instead is a
one-line change. The other fourteen seeds matched unchanged.

**What this changed outside the catalog.**
- `core/container-conneg` cited five requirement IRIs, all five retired. It now cites the
  single successor, plus the new `Vary: Accept` SHOULD and the container media-type clause.
  The D-0039 gate is what made this visible rather than silent.
- Two manifests are new: `core/storage-description-discovery` (seven requirements: the
  `lws#storage` relation on GET and HEAD, the storage URI answering `application/lws+cid`,
  and the description's `@context` array, `id`, `Storage` type and `StorageRoot` service) and
  `core/contained-resource-format` (`format`, which replaced `mediaType`).
- `Graphs.langFor` learned `application/lws+cid` and `application/linkset+json`; without the
  first, every storage-description assertion would have failed as "no RDF reader".
- `RefLwsServer` grew what those tests require: a storage description at the storage URI with
  `application/lws+cid` as its default representation, the `lws#storage` link on every
  response, `format` in place of `mediaType`, and `Vary: Accept` on container responses.
- **The reference server now names its context by IRI** rather than inlining one. That was
  the six-phase blind spot of D-0026: with an inline context the self-test loop never
  exercised the path a real response takes. It does now, through the offline loader.
- A `${target.baseUrl}` template variable was added, so a discovery test has a URI that is
  the storage rather than a container inside it. This is not a schema change — `template` is
  an unconstrained string and the variable list was always annotation — but both schema
  copies document it.
- `check_drift.py` now also fails when a `touchstone:section` anchor no longer resolves to an
  id in the draft. Five entries pointed at `#content-negotiation` and
  `#normative-json-ld-context`, which the new draft does not have; a report's spec links are
  the part a reader is meant to follow, so a dead one is a silent regression.

**The JSON-LD context is now orphaned, and `format` is not testable as a graph.** Section 13
of the 21 August draft no longer carries the context inline — it gives the URL, still a 404,
and the unfilled digest of w3c/lws-protocol#216 — so there is nothing newer to copy than the
22 June block D-0026 bundled. That copy defines `mediaType`, not `format`, so a conforming
server's `format` expands to nothing. The obvious repair, adding the term ourselves, is
exactly what D-0026 refused: a verdict must not be computed from a mapping nobody published.
Checked before deciding: the **Linked Web Storage Vocabulary** Group Note
(<https://www.w3.org/TR/2026/NOTE-lws10-vocab-20260714/>, 14 July 2026) also defines
`mediaType` (as `as:mediaType`) and lists it in the `lws/v1` term list, with a
`StorageDescription` class and a `storageDescription` property — i.e. the vocabulary is one
draft behind the protocol on precisely the terms that changed. So no published artefact
defines `format`, `storage` or `StorageRoot` yet. `core/contained-resource-format` therefore
asserts through JSON pointers, which read the response as it was sent, and
`JsonLdContextsTest` pins the absence so it stays a decision rather than a surprise. Good WG
feedback item, alongside #216.

**`https://www.w3.org/ns/cid/v1` is now bundled too.** A storage description's `@context`
must be an array starting with it, and unlike the LWS context it resolves (200,
`application/ld+json`, 3248 bytes, sha256
`ea216ecc1cb02cd39b693dba2250141e270ba0bf95890be107dd9a9e8e43de85`). Without it the offline
loader — correctly — refuses every storage description.

**Slug.** The 21 August draft contains the word nowhere (the June draft had six occurrences);
what remains is "servers ... MAY incorporate client hints". Manifests are specification
documents, so all nineteen stopped sending it. `Containers.create` still sends one, because a
run root an operator can recognise in their own storage is worth having and a server is free
to ignore an unknown header — provisioning is operations, not conformance. Nothing has ever
depended on it: created URIs are read from `Location`.

Verified: `clause_hash.py --check` passes on all 191; `check_drift.py` reports no drift and
no dead anchor; `clean verify` is green across five modules; the 23-manifest core suite
passes against the reference server.

### D-0041 — Notifications: catalogued now, the fixture is a documented seam
Section 10 of the 21 August draft is new and normative: 29 clauses, plus three more in the
Security and Privacy Considerations. All are catalogued (`notification-*`, `subscription-*`,
`notificationservice-*`, and the two considerations entries), so coverage counts them and
`list_requirements` and the report matrix show them.

No manifests and no reference-server support, for the reason D-0024 gave for SAML: a test the
reference implementation cannot exercise proves nothing. Notifications need a subscription
endpoint, a stored subscription, and a delivery transport before a test could distinguish a
conforming server from one that answers 404 — and the interesting clauses are not the shapes
but the three authorization MUSTs: a server must reject a subscription whose `topic` includes
anything the subscriber cannot read, must never deliver a notification for a resource
unreadable at event time, and must stop delivering when access is revoked. Those deserve a
negative matrix built the way the OIDC one was (D-0017), not a happy-path shape check.

Discovery is the one part that is nearly free — a `NotificationService` in the storage
description — but notifications are a MAY, so the manifest would be capability-gated and
would skip against the reference server, which is the same thing as untested.

The seam is small and named: `RefLwsServer` already serves a storage description to advertise
the service in, and the subscription protocol is ordinary authenticated POST with an
`application/lws+json` body.

### D-0042 — the authentication suites move onto their published documents
D-0010 recorded the four suites as "unofficial proposal" editor's drafts with no dated `/TR/`
snapshot. All four now have one: openid, saml and ssi-did-key as W3C Working Drafts of
3 August 2026, ssi-cid of 21 August 2026. `touchstone:section` points at the latest-version
`/TR/lws10-authn-*/` URL and `sourceDraft` at the dated one — the same split the core module
uses — and the snapshots in `catalog/sources/` are the published documents.

**Clause text is re-taken from the rendered document.** The July extraction read the ReSpec
*source* page, so stored text carried unrendered macros: `…controlled identifier document
[[!CID-1.0]] with an id value…` where the specification says `[CID-1.0]`. That text is what
`get_requirement`, the `requirement://` resource and every report matrix put in front of a
reader, and it made `check_drift.py` report six false drifts against the authoritative
document while reporting none against the source page. Every clause matched after expanding
the macros, so nothing normative changed — the suites' only movement since July is added
prose in the informative Security and Privacy Considerations sections. All 41 hashes were
recomputed.

`catalog/sources/` now keeps exactly one snapshot per module, the draft that module is
baselined on; the superseded June core snapshot and the four editor's drafts were removed
rather than left alongside, since two snapshots would make it ambiguous which one a hash came
from. Git holds them.

### D-0043 — the key-rotation test grepped a JWKS for a two-character key id
`OidcIssuerTest.rotationReplacesThePublishedKey` asserted `doesNotContain(beforeKid)`
against the raw JWKS document. Key ids in this fixture are `k1` and `k2`; an RSA modulus
is around 340 characters of base64url, so the literal pair `k1` turns up inside an
unrelated key's `n` value about one run in twelve. It surfaced on the merge to master and
had nothing to do with the merge: the fixture had simply generated a modulus containing
`k1`, and the test read that as "the retired key is still published".

The mirror direction was worse and silent: `contains(afterKid)` would have passed on a
JWKS that published no such key at all, as long as those two characters appeared anywhere
in it. A test that can pass for the wrong reason is not evidence of anything.

The assertion now parses the JWKS and compares key ids — `containsExactly(afterKid)`,
which also says the thing the test is named for: rotation *replaces* the key rather than
appending to it. Run ten times in a row before committing.

### D-0044 — the Jetty pin now governs, and the build fails if it stops
`<jetty.version>12.1.11</jetty.version>` had no effect anywhere. `harness-core`,
`-fixtures` and `-cli` resolved **12.1.8**; `harness-mcp` resolved **12.1.10**. An imported
BOM carries the dependencyManagement it inherits, and `org.apache.jena:jena` — jena-bom's
parent — imports `jetty-bom` at 12.1.8. Maven resolves imports first-declared-first, and
jena-bom was declared above jetty-bom, so the property read like a decision while Jena made
the real one. The same leak had already been found once, for `logback-core`, and pinned
around with an explicit entry; Jetty was missed.

Three changes:
- `jetty-bom` is imported **first** in the root POM.
- `harness-mcp` imports `jetty-bom` and `jetty-ee11-bom` ahead of `spring-boot-dependencies`.
  A child's own dependencyManagement is consulted before the parent's, so the root import
  does not reach that module, and Boot 4.0.7 would otherwise decide it (12.1.10). `jetty-bom`
  alone was not enough: the servlet and websocket layers Boot's Jetty starter pulls live
  under `org.eclipse.jetty.ee11` and need their own BOM. Jetty releases the two in lockstep,
  so 12.1.11 core over a 12.1.10 servlet layer is a combination nobody upstream tests.
- An enforcer `bannedDependencies` rule bans `org.eclipse.jetty*:*:(,${jetty.version})`
  transitively, so a future BOM winning the argument fails the build instead of the pin going
  quietly stale. It earned its keep immediately: it is what caught the ee11 half.

`dependency:tree` now reports a single Jetty version, 12.1.11, in every module.

**CI never ran on the default branch.** `.github/workflows/ci.yml` triggered on
`push: branches: [main]`; the default branch is `master`. Pull requests ran, pushes did not,
so D-0007's "green CI on main" acceptance was never actually being met on the branch it
names. One word.

**Two assertion-engine corrections.**
- Conneg equivalence asserted graph **isomorphism**, which is weaker than the clause: "the
  response body is the same JSON-LD document ... and only the Content-Type response header
  varies". A server free to re-serialize per media type passed. It now compares the bytes,
  and when they differ it reports whether the graphs still match, because "re-serialized" and
  "different content" are different defects and a report should say which one it found. It
  also asserts the Content-Type echoes the requested type on each variant, which the clause
  requires and which the assertion was already fetching the evidence for.
- A header `equals` tested only the field's **first** value while `contains` and `matches`
  tested any. D-0036 fixed that disagreement for `matches`; this was the third spelling, and
  for a legally repeated field like `Link` it decides the verdict. All three now agree.

**Redaction reaches bodies and URLs.** `Redaction` stripped six header names and nothing
else, which held only because no test yet exercised a flow carrying a credential elsewhere.
Core 5.2.3 token exchange puts a `subject_token` in a request body and an `access_token` in
the response, and OAuth has always permitted a token in a query string; any of those would
have landed verbatim in `run.json`, `report.html` and every MCP `get_trace`. The scrub is
name-based over the well-known credential parameter names, applied to JSON members, form
fields and query parameters, and the header list gained `dpop-nonce`, `api-key`,
`authentication-info` and `proxy-authenticate`. It cannot catch a credential under a name
nobody standardised, so it is a floor rather than a guarantee — which is the other reason
bodies stay truncated. `RedactionTest` covers the token-exchange request and response shapes
and asserts that a `WWW-Authenticate` challenge, which is the evidence a 401 test exists to
capture, is *not* redacted.

**An unclassifiable failure no longer reads as conformant.** `RunTools.strongestLevel`
returned `UNCLASSIFIED` for a requirement the catalog does not hold, and `mustFailures`
counted only `MUST`, so a run against an unconfigured catalog could report every failure and
still say `conformant: true`. D-0039 makes a dangling IRI stop the run, so the remaining path
here is a missing catalog — which now logs, and whose failures count. Failing safe is the
only defensible direction: a missing catalog must not look like a passing server.

### D-0045 — manifest schema 1-1-0: a test may follow a link relation
Gate 2 froze the manifest schema at `$id …/manifest/1-0-0` with the rule that a change bumps
the version and is recorded (D-0013). This is that bump: `$id` is now
`…/manifest/1-1-0` and `bind` accepts `link:<rel>` beside `header:<Name>`, `status` and
`body`. `schemaVersion` stays `1` — the addition is backward compatible and every manifest
written against 1-0-0 validates unchanged.

The engine half has existed since D-0035: `LinkHeaders` implements RFC 8288 (separate or
comma-joined fields, quoted parameters, relation lists, case-insensitivity, relative
resolution) and `Executor.bind` has resolved `link:` all along. Only the schema forbade it,
so the code was unreachable and the tests that needed it could not be written. D-0035
recorded one Approved MUST blocked on this; by the 21 August re-baseline it was six, because
storage-description discovery has the same shape — LWS says a linkset is found through
`rel="linkset"` and a storage through `rel="…lws#storage"`, at no particular path. A test that
guesses a URI tests one server's convention; a test that follows the relation tests the
specification.

Two tests follow from it:
- `core/linkset-discovery-and-patch-advertisement` finally covers
  `linkset-accept-patch-advertised`, the Approved MUST D-0035 had to leave uncovered, along
  with the standalone-linkset, media-type and `Allow` clauses. A client that cannot learn
  the linkset takes PATCH, or in which format, has to guess and handle the 405 or 415 it gets
  wrong. The reference server grew the `Allow` header the clause requires.
- `core/storage-description-discovery` now fetches the URI the server **advertises** rather
  than the one the target was registered as, and checks the two agree. The gap that manifest
  documented is closed.

**A stray backslash proved the schema needed a guard.** The first edit wrote `link:\S+`,
where JSON requires `link:\\S+`; the schema stopped parsing, and because `ManifestLoader`
compiles it in a static initialiser the whole class failed to initialise and every test that
loads a manifest died with `ExceptionInInitializerError`, saying nothing about the cause.
`SchemaSyncTest` compared the two copies for equality but never asked whether either was
valid JSON — two identical broken files passed. It now parses the schema, checks the `$id` is
the version claimed, and exercises the `bind` pattern against real extractor strings.

### D-0046 — dependency refresh, and the distribution hardened for people who are not us
P3 of the 2026-09-02 review. Four unrelated things, all about the harness as something a
third party runs rather than as something we run here.

**Dependencies**, re-verified against `repo1.maven.org` metadata on 2026-09-02 and taken in
two steps so a break would name itself. Patch and minor bumps first: Jena 6.1.0 → 6.2.0,
Jetty 12.1.11 → 12.1.12, Jackson 2.22.1 → 2.22.2, JUnit 6.1.2 → 6.1.3, FreeMarker
2.3.34 → 2.3.35, networknt json-schema-validator 3.0.6 → 3.0.7, oauth2-oidc-sdk
11.38.1 → 11.38.2, BouncyCastle 1.85 → 1.85.2, Spring AI 2.0.0 → 2.0.1. Then the two
minor-line moves, each verified on its own: Logback 1.5.38 → **1.6.3** and Spring Boot
4.0.7 → **4.1.1**. Unchanged, and still correct: Nimbus JOSE+JWT 10.9.1, picocli 4.7.7,
PDFBox 3.0.8, SLF4J 2.0.18 (2.1 is alpha), AssertJ 3.27.7 and Titanium 1.7.0 (both have
only milestones above them). D-0044's enforcer rule was checked afterwards: one Jetty,
12.1.12, in every module, and `tomcat-embed-el` still the only Tomcat-groupId jar.

**The Action interpolated a caller's input into the script that writes the SSRF boundary.**
`targets.yaml` is what makes a target addressable at all (DESIGN.md 7.1), and it was written
by a heredoc with `${{ inputs.target-url }}` expanded into it — GitHub's documented
script-injection shape, where a newline in the input appends further target entries or shell.
Inputs now reach the step through `env:`, the heredoc is gone in favour of `printf`, and the
URL is checked to be an absolute http(s) URL with no whitespace or quotes before it is
written.

**The Action reported a misconfigured workflow as a non-conformant server.** It failed the
job on any non-zero exit, and the CLI already used 2 for "the harness cannot run" — unknown
target, missing registry, and since D-0039 a manifest naming a requirement the catalog does
not hold. A server implementer reading that saw their server blamed for their own workflow.
Exit 2 now fails the job with a message saying which of the two it is, and the exit-code
table is in `docs/distribution.md`.

**The image no longer runs as root.** It needs read access to its own jar, catalog and
manifests, and nothing else. The wrinkle is the bind mount: a fixed uid inside the container
cannot write a workspace owned by the runner, so a non-root image alone would have broken the
Phase 6 acceptance path. The image therefore ships a non-root default *and* the Action runs it
with `--user "$(id -u):$(id -g)"`, which is also what the documented `docker run` example now
does. `WORKDIR` deliberately stays `/opt/touchstone`, because the CLI's `--catalog` and
`--manifests` defaults are relative and resolve against it.

Verified end to end, not merely built: the image runs as uid 10001 by default, `coverage`
works under an arbitrary `--user 1001:1001`, and a containerised `run` against a host-side
reference server through `host.docker.internal` scored 24/24, exit 0, writing all seven report
files into a host-owned bind mount owned afterwards by the invoking user.

**The MCP server binds loopback by default.** Spring Boot's default is every interface, and
this process drives pre-registered targets with deliberately malformed traffic behind an
unauthenticated tool surface that can start runs. DESIGN.md 7.5 asks for a Spring Security
OAuth2 resource server *if* the endpoint is hosted; until that exists, `server.address:
127.0.0.1` is the honest default, and an operator who means to expose it sets the address
explicitly and fronts it with something that authenticates. The stdio profile is unaffected —
it starts no web server at all.

## 2026-09-23

### D-0047 — YAML-LD definitions mirror lws-test-suite, extend it, and flow back as JSON-LD
The premise of D-0006 and D-0013 changed. D-0006 recorded lws-test-suite as w3c/lws-protocol
PR #145's strawman, and D-0013 chose "build independently, stay format-aligned". The LWS test
group now means to make that suite authoritative, standardized on JSON-LD test manifests.
Erich's direction: Touchstone authors its tests in YAML-LD, mirrors lws-test-suite and goes
further, and will later convert to JSON-LD and contribute them. It does not contribute yet. The
engine for the new format is to be generated from the definitions.

**What landed** is `definitions/`, with an `lws10/` tree laid out like lws-test-suite's so that
export is file-for-file:
- 101 tests: 84 MUST, 15 SHOULD, 2 MAY;
- a JSON-LD context proposed as the successor to lws-test-suite's, and a touchstone-only
  context (catalog links, traceability) that export drops;
- an RDFS vocabulary for every `lwst:` term, and an identity registry;
- a JSON Schema at proposal `0-1-0`;
- `EXECUTION.md`, the contract the generated engine must meet.

All 27 lws-test-suite tests have a counterpart, and 32 of the 33 `manifests/` are superseded;
`definitions/COVERAGE.md` maps both. They follow the W3C YAML-LD draft: YAML 1.2 Core Schema,
which rules out SnakeYAML 1.x and jackson-dataformat-yaml for the engine. They are also written
so that a YAML 1.1 reading is identical.

**Against lws-test-suite, the counterparts correct:**
- DELETE expects 204, the draft's MUST;
- PUT accepts 200 or 204;
- `rel="…lws#storage"` and `application/lws+cid` for discovery;
- the did:key suite's `jwt` token type;
- discovered URLs in place of `.meta`, `Slug`-derived Locations, `/alice/description` and
  `/token`;
- identities in place of credentials embedded in tests.

**Against `manifests/`, they fix what the 2026-09-23 review found:**
- *SHOULD checks decided conformance.* A SHOULD or MAY check inside a MUST test did so, because
  `HtmlReport` fails every requirement a failing test cites. This affected `Vary` in
  container-conneg, `Accept-Ranges`/416 in the range test, and recursive delete (a MAY) in the
  409 test. Each is now its own test at its own level.
- *Order-dependent assertions.* Listing items were asserted at `/items/0`, the storage
  description required StorageRoot at `/service/0`, and the challenge regex required `as_uri`
  before `realm`. Matching is now by content, and challenges are parsed per RFC 9110.
- *Nominal OIDC coverage.* The storage-side token tests cited `lws10-authn-openid` ID-token
  clauses while sending RFC 9068 access tokens, so the "2 of 8" OIDC coverage was nominal. They
  now cite the core clauses only; the OIDC suite has its own authorization-server tests.
- *Unused variants.* `notYetValid()` and `missingSubject()` existed in `AccessTokens` but no test
  used them, whatever D-0017 said. Definitions now exist for not-yet-valid, iat-in-future and
  multiple-audience tokens.

**The spec moved again.** The core WD of 21 September 2026 supersedes the 21 August baseline.
`check_drift.py` reports 14 changed clauses, most of them editorial. The substantive changes:
- the 428-on-unconditional-PUT MUST is gone ("Clients SHOULD use conditional requests");
- conditional-request support dropped from MUST to SHOULD;
- the MUST that a container's ETag change after a member is deleted is gone;
- the SHOULD for a new ETag after a PUT is gone.

`manifests/core/put-unconditional-428` therefore fails conforming servers; the definitions retire
it. The CID suite also has a 21 September WD, with no normative drift. The catalog is **not**
re-baselined here: that rewrites Approved entries, so it waits for review, as in D-0037. The
definitions cite none of the seven affected entries.

**What did not change.** `manifests/`, schema `1-1-0` and `touchstone run` are untouched.
Superseding `manifests/` is proposed, not decided; it follows once a generated engine runs
`definitions/` green against the reference server.

**Gate.** Format 0.1.0 (context, vocabulary, schema, EXECUTION.md) is Proposed. Freezing it is a
review gate, the analogue of Gate 2 (D-0013), and engine generation should start from the frozen
format. This lands on the branch `feat/yaml-ld-definitions` rather than master (DESIGN.md 7.4, as
in D-0035).

### D-0048 — exit code 2 means "no verdict", the stdio profile answers, and `-Dexec.mainClass` chooses the launcher
Writing the documentation site meant running every command before documenting it. That
turned up three defects the build does not catch.

**The CLI exited 1 when it had no verdict.** D-0046 split the exit codes: 1 for a
non-conformant server, 2 for a misconfigured harness. The split covered the checks
`RunCommand` makes itself: registry, target, module and catalog. It did not cover what
escapes as an exception:
- a manifest the schema rejects (`InvalidManifestException`);
- a target that is unreachable, or that refuses to create the run root
  (`ProvisioningException`);
- in `diff`, a run record that cannot be read.

picocli exits 1 for an escaped exception, so each of these reported a broken workflow as a
non-conformant server. That is the confusion D-0046 set out to end, and it includes the
commonest real misconfiguration: no identity with write access, so the run root gets a 401.

`TouchstoneCli.HARNESS_ERROR` now states the contract in one place. Exit code 1 is a verdict:
a non-conformant run, or a diff with regressions. Exit code 2 is no verdict.
- `run` catches the two exceptions and prints the reason and its causes, without a stack
  trace.
- `diff` does the same for an unreadable run, and `coverage` for an invalid manifest.
- Every command declares `exitCodeOnExecutionException = 2`. An exception nobody
  anticipated, such as a catalog that does not parse, therefore cannot exit with the
  verdict's code. It keeps its stack trace, since it is a bug.
- `--help` lists each command's exit codes, and the Action's error message covers the new
  cases.

Five tests cover it: an invalid manifest, an unreachable target, a secured target refusing
the run root, an unreadable run, and an unparseable catalog. Each exits 2, and each exited 1
before.

This widens what 2 means for an external server. A server that is down, or that cannot create
a container, now yields "no verdict" rather than "non-conformant". That is the accurate
reading: no test ran, and no report exists to support a verdict.

**The stdio profile started no MCP server.** `application-stdio.yml` set
`spring.ai.mcp.server.protocol: STDIO`. Spring AI 2.0's `ServerProtocol` has only `SSE`,
`STREAMABLE` and `STATELESS`, and `McpServerAutoConfiguration` requires one of the first
two, so it matched nothing. The process started, logged that it had, found no transport to
serve, and exited. Nothing tested the profile.

The line is gone, so the protocol is the `STREAMABLE` inherited from `application.yml`. With
no web server, stdio is the only transport. `TouchstoneMcpStdioTest` runs the profile as a
separate process, as a client would. It requires the first line on stdout to be the reply to
`initialize`, which also guards the rule that nothing else may write there, and then calls a
tool. It failed before the fix.

**`-Dexec.mainClass` could not choose a launcher.** `harness-fixtures/pom.xml` set the exec
plugin's `<mainClass>` directly, and configuration in the POM beats a user property. So
`SecuredRefScenarioMain`'s own documented command started `RefLwsServerMain`, which parsed
the file argument as a port. The main class is now the `exec.mainClass` property, which `-D`
overrides. Verified both ways:
- the documented command writes `targets-secured.yaml`, and `auth-oidc` passes 9/9 against
  it;
- plain `exec:java -Dexec.args=4711` still starts the reference server.

`docs/` drops the workarounds it carried for the last two, and its exit-code tables describe
the new contract. The other findings from the same pass remain open in TODO.md.

### D-0049 — a failed assertion decides a test's outcome, and the MCP tools say what they touch
Two more findings from the documentation pass (D-0048).

**A failed assertion now outranks the error it causes.** A step can fail an assertion and
then fail to bind a value, and the second failure usually follows from the first: a create
refused with 401 has no `Location` to capture. `Executor` checked the step's error first,
so such a test was an `ERROR`. EARL recorded that as `cantTell` ("the harness could not
tell"), for a server that had answered, and answered wrongly. Against a secured server with
no identity configured, the core suite reported 21 of its 24 tests that way.

The failed assertion is the finding, so it now decides: `FAILED`, `earl:failed`. The bind
error stays on the step's record, and `Results.describe` and MCP `get_failures` now lead with
the assertion that decided. `ERROR` keeps its meaning for everything else, including a bind
error after every assertion in the step held. In that case the server met what the step
asked of it, and the harness cannot go on. A manifest that depends on a value the
specification requires should assert it (`Location: { present: true }`), so its absence
fails the test.

This changes per-test outcomes, not the conformance verdict. `FAILED` and `ERROR` count the
same way against conformance, in the reports, the exit code and `get_run`, so no run
changes between conformant and not. What changes is what the record says about the server:
`failed` rather than `cantTell` in EARL, a failure rather than an error in the JUnit XML,
and the counts in the summary. `definitions/EXECUTION.md` states the same rule for the
engine to come. `StepOutcomeTest` covers both halves.

**The MCP tools declare their hints.** Spring AI emits every tool's annotations, and with
none set, each tool advertised the protocol's worst case: not read-only, destructive,
open-world. Clients that honour the hints would ask before `coverage` or `get_report`. The
nine tools that read only the catalog, the manifests and recorded runs are now read-only,
idempotent and closed-world. `start_run` and `run_one` send deliberately malformed traffic
to a target, and create and delete resources on it, so they keep the cautious values, now
set explicitly: not read-only, destructive, not idempotent, open-world. The end-to-end test
checks all eleven as a client sees them.

### D-0050 — `mvnw` is executable in git, so CI and the Action's image build can run it
`mvnw` has been committed as mode `100644` since the Phase 0 scaffold (c3695dd). A Windows
checkout never notices. A Linux one does: `./mvnw` exits 126, "Permission denied".

**CI has never passed on GitHub.** D-0044 found that CI never ran on pushes to master. Once
it did, all three runs failed at "Build and verify", the `./mvnw -B -ntp verify` step. The
acceptance that D-0007 recorded as "local-green, remote pending" was never met remotely.

**The GitHub Action could not build its image either.** An Ubuntu runner's checkout keeps
the `644` mode, and `COPY` preserves it, so `RUN ./mvnw ... package` is refused. The step
before it hides the first refusal behind `|| true`. D-0046's end-to-end check was real but
ran on Windows, where Docker Desktop marks every file in the build context executable. A
`docker build` fed a `git archive` tarball keeps git's modes, which reproduces the runner
exactly: before this change it failed with `./mvnw: Permission denied`.

The fix is the mode bit and nothing else. With it, both checks were verified on Linux:
- the build: a clean `git archive` of merged master, on `eclipse-temurin:21-jdk`, ran
  `./mvnw -B -ntp verify` green with all 129 tests, plus the CLI smoke test;
- the Action's image: built from the same kind of tarball, then `--version` run in it.

No other tracked file has a shebang. The Python tools run as `python <script>`.

### D-0051 — definitions format 0.2.0 merges lws-test-suite's design (proposed)
Erich asked for a single YAML-LD design that combines Touchstone's format with
lws-test-suite's. 0.2.0 is that merge. It is proposed, not frozen, and lives on a branch
until the freeze review (DESIGN.md 7.4, as in D-0047).

**Taken from lws-test-suite:**
- **One request, one response.** A test that is one exchange carries `request` and
  `response` directly. This is pure shorthand for a single step.
- **Declared prerequisites.** `prereqs.hierarchy` with `authorization`: the state a test
  needs is declared and the engine establishes it, so a test's steps are only the exchanges
  it examines.
- **Its challenge terms.** `wwwAuthenticate`, `asUri` and `realm` replace `scheme` and two
  entries of `params`.

**Corrected in what was taken:**
- **Resources are named, not placed.** A prerequisite is `container: notes` or
  `dataResource: list`, bound to the URI the server assigns (WD section 9.2). Fixed paths
  are gone.
- **Access uses the draft's model.** The four actions are those of section 11.3.2, not the
  Solid modes `write`, `append` and `control`. Assignees are identities: `anonymous` means
  `foaf:Agent`. `Role-Authenticated` has no representation in the draft, since section
  11.3.3 requires a URI.
- **Challenge values are expectations.** Values such as `https://authorization.example`
  can never match a live server.

**Three defaults were chosen, because the decision was delegated.** Each is open at the
freeze review.
1. Access the storage's grant service cannot set up goes through the provisioning adapter.
   If neither can, the test is inapplicable.
2. The short form is pure shorthand.
3. Literal values are allowed, but the lint rejects RFC 2606 and RFC 6761 example hosts in
   executable values.

**Prerequisite failures are setup failures, not findings.** A failed create is *cantTell*,
and a grant the target cannot make is *inapplicable* (EXECUTION.md section 4.3). A test
whose traits include `Post` therefore keeps its create as a step, because there creation is
the finding.

**The migration was mechanical and proven.**
- **Scope:** 30 tests took the short form, 25 declare prerequisites, and 13 use the
  challenge shorthand.
- **Equivalence:** every test, desugared back into 0.1.0 steps under the 0.2.0 rules, equals
  its master text. The exception is `getContainer-public-read`, rewritten by hand to declare
  a public container as lws-test-suite's `getContainer` does.
- **Checks:** all six pass, with 16 documents and 5,933 triples. 20 schema negative controls
  are rejected, and the new lint rules fired on injected violations. COVERAGE.md regenerates
  unchanged, and the JSON-LD export trial is identical for 16 of 16 documents.

`definitions/COMPARISON.md` argues the merged design's superiority from measurements of
lws-test-suite's files at b8cb134. `docs/definitions.md` summarises it.

### D-0052 — the definitions checks live in tools/definitions and run in CI
The six checks of `definitions/README.md` and the JSON-LD export trial had run only from a
working directory outside the repository. So had the generators for `vocab.yamlld` and
`COVERAGE.md`. A generated file whose generator is not in the repository cannot be
maintained, and "CI should run" was a promise, not a fact.

**What moved.** They now live in `tools/definitions/`:
- the scripts: `validate_ld.js`, `portable_yaml.py`, `validate_schema.js`,
  `lint_definitions.py`, `gen_vocab.py`, `gen_coverage.py` and `export_dryrun.js`;
- a single entry point, `check.py`, and `fetch_anchors.py`.

The scripts find everything relative to the repository, and write intermediate output to a
git-ignored `build/`. Each generator has a `--check` mode, so CI fails when a generated file
is stale. The one-time scripts stayed out: the 0.2.0 migration, its equivalence proof, and
the generator that first wrote the authentication suites. D-0051 records their results.

**Anchors are data with a regenerator.** The lint checks every `source` anchor against the
section and heading ids of its dated snapshot, recorded in `anchors.json`.
`fetch_anchors.py` rebuilds that file from w3.org for every snapshot the definitions cite.
Snapshots are immutable, so it is refreshed only when a new one is cited.

**lws-test-suite is pinned.** The `mirrors` check and `COVERAGE.md` read that repository's
files. The CI job `definitions` therefore checks it out at
b8cb134fd2a4d18e8f4272532cf3715c95180dba, the commit `definitions/COMPARISON.md` was measured
on, and moving the pin means re-measuring. Its authentication manifests sit behind links a
checkout may not create, so the scripts fall back to their physical path. Locally, a
sibling checkout is found automatically; without one, the lint skips `mirrors` and says so.

**Versions**, checked against the registries on 2026-09-23:
- Node: `ajv` 8.20.0, `ajv-formats` 3.0.1, `jsonld` 9.0.0 and `yaml` 2.9.1, with a
  `package-lock.json`;
- Python: PyYAML 6.0.3 and rdflib 7.6.0;
- CI: Node 24 (the current LTS), Python 3.12, and `setup-node@v7` and `setup-python@v7`.

**`jsonld` 9 needed one change.** Its canonicalizer, `rdf-canonize` 5, caps deep comparisons
at n^maxWorkFactor, with a default of 1, as a guard against hostile input. The export trial
exceeded the cap on documents with repeated step structures. These are the repository's
own files, so the trial passes `maxWorkFactor: 2`. A negative control confirmed the trial
still reports a corrupted export, and reports only that document.

### D-0053 — definitions format 0.2.0 is frozen, with the three defaults accepted
Erich reviewed format 0.2.0 and asked for the three remaining steps, in this order:
freeze the format, build the engine that runs it, and retire `manifests/`. This entry is
the first. `definitions/README.md` said the engine should start from the frozen format,
so the freeze lands before any engine code.

**What is frozen:** `definitions/lws10/context.jsonld`, `vocab.yamlld`,
`schema/definitions.schema.json` (`$id` `…/definitions/0-2-0`) and `EXECUTION.md`. A
later change to any of them bumps the schema `$id` and needs its own entry. Test content
is not format: adding, correcting or retiring a definition needs neither, and every test
stays `status: Proposed`.

**The three defaults D-0051 left open are accepted as written:**
1. Access that the storage's grant service cannot set up goes through the target's
   provisioning adapter. When neither can set it up, the test is inapplicable
   (EXECUTION.md section 4.3).
2. The short form is pure shorthand for a test of one step (section 4.2).
3. Literal values are allowed, and the lint rejects RFC 2606 and RFC 6761 example hosts
   in executable values (section 2.5).

This closes the review gate D-0047 opened, the analogue of Gate 2 (D-0013).

### D-0054 — the YAML-LD engine runs the definitions, against a reference deployment of the 21 September draft
The second of the three steps (D-0053). `harness-core` now has an engine that implements
`definitions/EXECUTION.md` (format 0.2.0), and the CLI, the MCP server, the Docker image, the
GitHub Action and the self-test loop all run the definitions through it. The manifest executor
is gone (D-0055).

**The engine** follows the contract section by section:
- *Loading (section 2):* YAML 1.2 Core Schema with snakeyaml-engine 3.1.1 (Maven Central,
  checked 2026-09-23), refusing extra documents, duplicate keys, tags, anchors and tabs; the
  JSON Schema (a bundled copy, kept identical to `definitions/schema/` by a test); JSON-LD
  expansion with only the repository's two contexts, in safe mode through Titanium's
  undefined-terms policy; and the lint of section 2.5, plus 6.2's rule that a step setting
  Authorization itself runs as anonymous. The schema `$id` must be `…/0-2-0`.
- *Running (sections 3, 4, 6, 7, 10):* templates and derived variables, prerequisites and
  grants, the RFC 8288 and RFC 9110 parsers (strict: an unquoted URI is not a token, so it is
  not an auth-param), the expectations in the contract's order, cleanup bottom-up when
  recursive delete is refused.
- *Identities (section 5):* harness-issued access tokens (`as.signingKey`), tokens exchanged
  for a configured did:key (`didkey.jwk.<name>`), static tokens, open targets; every fault; the
  did:key, CID, OpenID Connect and SAML subject credentials; and a fixture host on the JDK's
  HTTP server, serving only the identity documents and the two OpenID Providers.

**Where the contract leaves a choice, the engine makes this one:**
1. Minting alice's token to create the run root needs `as.issuer` and `as.realm` before any
   test container exists, so provisioning probes the base URL for the challenge. Either way
   the values are derived once per run.
2. Tests run 16 at a time (`parallelism`). With all 101 in flight, the reference server's
   accept queue refused connections, and the run reported them as cantTell.
3. `service.<Type>` also matches a type given as the full LWS IRI.
4. Checks nested in `some`, `every` and `none` capture nothing: which element's value a
   capture would take is not something a definition can rely on.

**One verdict.** TODO's "Three verdicts" item is settled by the frozen format: each test has
one level, and section 9's verdict (no MUST test failed or ended cantTell) is the report's,
the exit code's and `get_run`'s alike. A run whose only failures are SHOULD or MAY tests now
exits 0, not 1. Outcomes are EARL's names (`passed`, `failed`, `cantTell`, `inapplicable`);
run records with the old `ERROR` and `SKIPPED`, and `manifestId`, still load.

**The reference deployment** (`harness-fixtures`):
- `RefAuthorizationServer` replaces `OidcIssuer`. It serves RFC 8414 metadata and a JWKS, and
  exchanges subject tokens (RFC 8693) after validating each the way its suite says: the
  did:key key decoded from the identifier (P-256, or Ed25519 through the existing fixtures),
  the CID key found by `kid` in the dereferenced document, the ID Token's provider found in the
  subject's document, and the SAML signature, audience and validity. This code is written
  apart from the engine's, so a shared bug cannot cancel out. Its broken twin exchanges
  anything.
- `RefLwsServer` follows WD-20260921: no 428 on an unconditional PUT; linksets stored with
  their own ETag, merge-patchable, 405 on PUT, removed with their resource; access grants and
  access requests as containers, and authorization by ownership or grant; member `size` and
  `modified`; the storage link on a 401; access tokens refused when they name two audiences
  or were issued in the future.
- `ReferenceScenario` wires them up and says how the harness is configured for them.
  `DefinitionsSelfTest` runs every definition four ways: secured (100 passed, and the
  notification test inapplicable), open (exactly the tests that need Authentication
  inapplicable), a broken authorization server (the 19 credential tests and the
  unknown-resource test fail, and nothing else), and a broken storage (its 14 access-control
  tests fail). The whole loop takes about three seconds.
- Notifications stay unimplemented (D-0041), so the reference advertises no notification
  service, and the test that checks one is inapplicable against it. A reference that
  advertised a service it does not provide would lie to that test.

**SAML without OpenSAML.** DESIGN.md section 4 pinned OpenSAML 5 for SAML, and D-0024 deferred
it because it comes from `build.shibboleth.net`, not Maven Central. The harness only has to
build, sign and alter assertions, and the reference only to verify one, so both use the JDK's
own XML Signature API (JSR 105): enveloped signature, exclusive canonicalisation,
RSA-SHA256, secure validation, and a check that the signature references the assertion
itself. The unused `opensaml.version` pin is removed.

**Dependencies.** snakeyaml-engine 3.1.1 is new; `nimbus-jose-jwt` (already pinned) is now also
a `harness-core` dependency; `jena-shacl` leaves `harness-core`, since the format has no SHACL
assertions (D-0055).

**Found while verifying, and fixed:**
- *Credentials in run.json.* A token-exchange test checks the access token it was issued,
  and the checked value went into the expectation's `actual`: 18 live tokens in one run.json.
  Expectation values are now redacted as traces are (DESIGN.md 7.2): a check on a credential
  member records that it held, and any JWT is blanked by its shape.
- *A registry that does not parse* ended in a stack trace; it is now one line and exit 2.
- *A stale shaded jar.* An incremental build re-shaded the previous fat jar and kept its old
  classes. CI builds clean; the docs say `clean install`.

**What changed for people who run it:** `run --module` defaults to `all` and takes a module, a
manifest or a test; `--manifests` is now `--definitions`; the `defaultIdentity` and
`provisioner` properties are gone, since alice does both, so the `vulcan` target's token now
comes from `TOUCHSTONE_TOKEN_ALICE`; the Action's `module` defaults to `all`, it gains a
`capabilities` input, and it passes `TOUCHSTONE_TOKEN_ALICE`/`_BOB` and
`TOUCHSTONE_WEBID_ALICE`/`_BOB` through by name; the MCP tools take the same selectors.

### D-0055 — `manifests/` is retired
The third step (D-0053). With the engine in place (D-0054), the YAML test manifests are
removed: `manifests/`, the frozen schema 1-1-0 and its documentation (`docs/manifest-schema/`),
the manifest loader and executor, and the graph and SHACL assertion engine.

- **Nothing is lost.** 32 of the 33 manifests have a successor among the definitions
  (`definitions/COVERAGE.md`, table 2). The 33rd, `core/put-unconditional-428`, tested a MUST
  the 21 September draft removed, so it failed conforming servers and has no successor.
- **Their ids stay meaningful.** `supersedes` still names them, and
  `tools/definitions/retired-manifests.txt` keeps the list the lint and `COVERAGE.md` check
  against. The files are in git history at 76256e4.
- **Graph and SHACL assertions leave with the format that had them.** DESIGN.md section 5.2
  lists graph isomorphism and SHACL shapes among the assertions the executor must support.
  Format 0.2.0 has neither, deliberately: no published LWS JSON-LD context defines the terms
  they would test (definitions/README.md, open question 7), so JSON pointers read responses
  as sent. They come back as a new format version once the context is published. JSON-LD
  parsing remains for one purpose: saying whether negotiated representations that differ in
  bytes carry the same graph.
- **The gate moves.** Gate 2 (D-0013) froze the manifest schema before test #1. Its
  successor is D-0053, which froze format 0.2.0 before the engine.

### D-0056 — Touchstone is W3C LWS only: the Solid references are gone
Erich's direction: no Solid mentions; Touchstone is purely a W3C LWS harness.

- **DESIGN.md** no longer lists the Solid Protocol among its inputs, or the Solid test
  harness and test corpus as prior art. Its prior art is the LWS test group's own suite,
  which Touchstone mirrors (D-0047). The self-test loop is described as it is built:
  against a reference LWS server and its broken twins (D-0054), not a Solid server. The
  no-DSL decision stands as it was, without the Solid framing.
- **`docs/harvest.md`**, the page on porting Solid tests, is removed, so D-0025's method
  page no longer exists. The test that was ported that way,
  `core/data_resources#post-to-non-container-405`, stands on the LWS draft and RFC 9110,
  and its comment says only that.
- **Comparisons with lws-test-suite** say what its access modes are, not where they come
  from: `write`, `append` and `control` are not actions the LWS draft defines, which is the
  point (COMPARISON.md, `docs/definitions.md`, a negative-control label).

**Left as they are:** earlier entries of this log that mention Solid (D-0006, D-0015,
D-0025, D-0030, D-0051) record what was true when they were decided, and the copies of the
W3C drafts in `catalog/sources/` are verbatim: the core draft itself says it draws on the
Solid Protocol, and the catalog's clause hashes depend on the text as published. The frozen
format files never mentioned Solid, so format 0.2.0 is unchanged.

### D-0057 — the catalog follows the drafts published as of 28 September 2026, and CI now watches /TR/
Erich asked for Touchstone to be compliant with the specifications current as of
28 September 2026. On that date W3C's `/TR/` served:

| Document | Latest version on 28 September |
|---|---|
| LWS Protocol 1.0 | WD 21 September 2026 |
| Authentication suite: CID | WD 21 September 2026 |
| Authentication suites: OpenID Connect, SAML 2.0, did:key | WD 3 August 2026 |

The editor's drafts had no normative change after the 21 September snapshots: the later
w3c/lws-protocol commits (to 9b03b32, 28 September) touch the did:key snapshot, READMEs and
the wiki. `lws10-notifications-webhook` and `lws10-index` exist only as editor's drafts, and
the LWS Vocabulary on `/TR/` is still the 14 July Note draft, so none of them is a baseline.
`https://www.w3.org/ns/lws/v1` is still a 404 (D-0040). lws-test-suite has no commit after
the pinned b8cb134 (D-0052).

The definitions and the reference deployment already followed the 21 September draft
(D-0047, D-0054). The catalog did not, which is the TODO item this entry closes.

**The core catalog is re-baselined on WD-lws10-core-20260921.** It holds **190
requirements** (was 191): 144 MUST, 24 SHOULD, 22 MAY. The 178 normative blocks whose text
did not change keep their entries: they were aligned with the new extraction by position,
so repeated blocks such as "This property is OPTIONAL." map one-to-one. Of the 13 blocks
that changed:
- *Five keep their slug with the new words:* `authz-metadata-subject-token-types`,
  `read-container-etag-type-links`, `update-content-vs-metadata-prefer-set-linkset`,
  `status-204-410-deletions` and `notification-activity-types-supported`. Three of these
  changes are editorial: a curly apostrophe, a citation, and "LWS resource" becoming
  "Storage Resource" (w3c/lws-protocol#234). The subject-token-types clause was reworded
  around its OPTIONAL metadata member, and the container-ETag entry no longer says the tag
  changes on membership modifications.
- *Two are renamed for what they now require:* `linkset-concurrency-controls` becomes
  `linkset-etag-get-head` (the MUST is now an ETag on GET and HEAD of a linkset), and
  `linkset-if-match-412-428` becomes `linkset-precondition-failed-412` (If-Match is no
  longer required, and 428 is gone; a failed precondition still MUST yield 412).
- *One is new:* `authz-metadata-subject-identifier-types` (SHOULD, w3c/lws-protocol#227).
- *Three are Approved seeds:*
  - `get-data-resource-content-range-etag` and `head-parity-with-get` keep their slug and
    their **Approved** status. The first now says "as defined in [RFC9110]"; the second
    drops ETag from its illustrative list, and "the same headers as GET" is unchanged.
  - `delete-updates-parent-listing-etag` becomes `delete-removes-from-parent-listing`,
    **still Approved**: the draft deleted "its ETag MUST be updated to reflect the change"
    and kept the rest word for word, so what remains is a subset of what was approved.
- *Two retired seeds have Draft successors.* `etag-on-get-head-conditional-304` was a MUST;
  its successor `conditional-requests-supported` is a SHOULD without the ETag MUST.
  `put-unconditional-rejected-428` is gone; the paragraph that held it now says only
  "Clients SHOULD use conditional requests", catalogued as the Draft entry
  `put-clients-use-conditional-requests`. Both successors state a different obligation from
  the one Gate 1 approved, so neither inherits Approved.

Two entries are retired with no successor, because their clauses lost every BCP 14 keyword:
`update-success-new-etag` (the SHOULD for a new ETag after an update) and
`status-201-etag-link-headers` (the MUST for an ETag on a 201). As in D-0040, retired
entries are removed, not marked.

**The Approved judgements are flagged for Erich**, as D-0040's was. Carrying Approved over
three seeds follows D-0040's rule (the reviewed obligation survives, only its wording
changed or a part was deleted); demoting any of them to Draft is a one-line change.

**The CID catalog moves to WD-lws10-authn-ssi-cid-20260921.** Its normative blocks are
identical to the 21 August draft's; the new text is a note that the suite also serves DID
subjects, because DID documents extend controlled identifier documents
(w3c/lws-protocol#233). Only the snapshot, the header and the `sourceDraft` IRIs change.

**The definitions now cite what they waited for.** Four tests carried notes saying they
would cite their entries once the catalog was re-baselined. They now do:
`conditional-get-304` cites `conditional-requests-supported`, `linkset-conditional-412`
cites `linkset-precondition-failed-412`, `delete-updates-parent-strong-etag` adds
`delete-removes-from-parent-listing` (the tag check still rests on RFC 9110), and
`authz-metadata-subject-identifier-types` cites its new entry. `getLinkset`, which already
checked the linkset's ETag, adds `linkset-etag-get-head`. Coverage is 132 of 231 (was 127
of 232). No definition asserts a clause the draft removed.

**Tooling.**
- `emit_candidates.py` took the dated draft URL as a constant (the 21 August draft). It now
  derives it from the extraction's file name, and an entry's own `created` overrides the
  curation file's, so a re-baseline keeps the date of every entry it does not change.
- **A weekly CI job, `Spec drift`,** closes the other open TODO item. D-0047 found the
  21 September draft only because someone looked. `tools/extractor/check_published.py`
  reads each catalog's `this-version` header, fetches the document's latest version from
  `/TR/`, and fails when W3C serves a newer dated version (including a change of maturity)
  or when `check_drift.py` finds a changed clause or a dead anchor. It is stdlib-only
  Python, like the rest of the extractor.

**Open: did:key was discontinued on 29 September.** The WG merged the discontinuation on 18
September (w3c/lws-protocol#229) and W3C published
`https://www.w3.org/TR/2026/DISC-lws10-authn-ssi-did-key-20260929/` the day after the date
Erich set. It says the CID suite "subsumes this specification by specifying a generalization
of the mechanism", and that it is "inappropriate to cite this document as other than
abandoned work". As of 28 September the 3 August WD was current, so the did:key catalog
(12 MUST) and the `auth/did_key` definitions stay as they are. Consequences if they are
retired or rebased on the Discontinued Draft:
- the definitions schema accepts only `WD-` URLs in `specification` and `source`, so citing
  a `DISC-` document is a format change (D-0053);
- did:key subjects remain reachable through the CID suite, whose 21 September note covers
  DID URIs, and through the core `subject_identifier_types_supported` metadata.

Until that is decided, the new `Spec drift` job fails on did:key, and it should: it reports
exactly this.

Verified: `clause_hash.py --check` passes on all five catalogs; `check_drift.py` reports no
drift and no dead anchor against the 21 September core and CID snapshots;
`tools/definitions/check.py` passes 7 of 7; `./mvnw clean verify` is green across five
modules, including the four-way `DefinitionsSelfTest` against the reference deployment.

### D-0058 — the did:key suite is retired; a did:key subject is tested under the CID suite (format 0.3.0)
D-0057 left the did:key suite open: W3C published it as a Discontinued Draft on 29 September
2026 (`https://www.w3.org/TR/2026/DISC-lws10-authn-ssi-did-key-20260929/`), because the CID
suite "subsumes this specification by specifying a generalization of the mechanism".
Erich's direction: retire it, since Touchstone is about compliance with the specification,
not its history.

**What is gone.**
- `catalog/lws10-authn-ssi-did-key.ttl` (12 MUST) and its snapshot and extraction. The
  catalog holds **219 requirements** in four modules: 173 MUST, 24 SHOULD, 22 MAY.
- `definitions/lws10/auth/did_key/`, and the root manifest's `include` and
  `specification` entries for it. No definition cites the did:key suite.
- The `Spec drift` job no longer fails: every catalogued document is current.

**What stays, and why.** did:key *identifiers* are not retired with the suite. The 21
September CID suite says it serves DID subjects as well as HTTPS ones, because DID
documents extend controlled identifier documents (its section 1), and core's
`subject_identifier_types_supported` names `did:key` as an example. A did:key subject also
matters in practice: its DID document is derived from the identifier, so it needs no trust
set up in advance and nothing the server under test must reach. The core token-exchange
tests use it for that reason, and so do real targets through `didkey.jwk.<name>`.

So the eight did:key tests **moved into the CID suite** as `authn-cid-didkey-*` rather
than being deleted. They cite CID requirements and CID source anchors. The valid credential
now also cites `validation-dereference-sub-cid` and `validation-kid-verification-method`,
since the verifier resolves the DID and takes the key `kid` names. It no longer cites the
did:key-only rules "sub must be a did:key URI" and "extract the key from the identifier".
The CID suite gains the three negative checks it lacked (an audience without the
authorization server, no `exp`, no `iat`). The definitions still number 101, and
lws-test-suite's two did:key tests keep their counterparts, so all 27 of its tests stay
accounted for. Moving them breaks file-for-file export for those two tests: lws-test-suite
still files them under `auth/did_key`.

**What a did:key credential is now.** Under the did:key suite, the key came from the
identifier and the JWT carried no `kid`. Under the CID suite, the verifier "MUST use the
kid ... to identify a verification method from the subject's controlled identifier
document". The did:key method derives one verification method, `did:key:z…#z…`. The
`didkey` identity is therefore a CID-suite identity, and its header carries
`kid: ${self.kid}`, the identifier's multibase value.

**This is a format change, so format 0.3.0.** `EXECUTION.md` section 5.3 defined the
credential per suite and had a did:key bullet. D-0053 says any change to the frozen files
bumps the schema `$id`.
- *What changed:* section 5.3 now has a single CID bullet with two cases. An identity with a
  `webid` has an HTTPS subject whose document the harness hosts, as before. An identity with
  no `webid` has a did:key subject: the engine derives it, sets `self.kid` to the
  multibase value, and hosts nothing.
- *What did not:* the schema's rules, the context and the vocabulary. The `$id` is
  `…/0-3-0` in both schema copies, `Definitions.SCHEMA_ID` and `FORMAT_VERSION`. A 0.2.0
  identity naming the did:key suite no longer resolves, which is why this is a minor bump
  and not a patch.
- *Target configuration:* `didkey.jwk.<name>` is unchanged.

**The reference authorization server follows.** `SubjectTokens` validates a did:key
subject the CID way: the `kid` must name the derived verification method, either as
`did:key:z…#z…` or as its fragment, before the signature is checked with the key the
identifier encodes. `SelfIssuedVerifier.verifyDidKey` does the same, and the fixture
negative matrix gains a credential whose `kid` names another key.

**DESIGN.md is left as the brief.** It still lists `auth-didkey` among the modules, as it
still describes `manifests/` (D-0055). The spec wins, and this entry records the deviation.

Verified:
- `./mvnw clean verify` is green across five modules. The four-way `DefinitionsSelfTest`
  still shows each broken twin failing exactly its tests: 19 credential tests against the
  broken authorization server.
- `tools/definitions/check.py` passes 7 of 7, with 27/27 lws-test-suite tests mirrored.
- `check_published.py` exits 0.
- The secured reference deployment passes all 23 `auth` tests over HTTP, from the CLI.
- *Negative control:* with the `kid` removed from the `didkey` identity, the reference
  refuses the credential. Exactly the three tests that exchange a valid did:key credential
  fail: `authn-cid-didkey-valid-credential`, `authz-token-exchange-valid` and
  `authz-issued-token-accepted-by-storage`.

## 2026-10-01

### D-0059 — three tests from langsamu/LWS.net: date validators and the storage root container
langsamu/LWS.net (a .NET runner of the lws-test-suite data, at `80d7beb`) carries three checks this
suite lacked. They are rewritten as definitions, not copied:

- **`core/conditional_requests#conditional-get-if-modified-since-304`** (SHOULD) and
  **`#conditional-get-if-unmodified-since-412`** (SHOULD), from its `ConditionalRequestTests`.
  The draft names date-based validators next to entity tags ("including mechanisms such as
  entity tags (ETags) and date-based validators (like If-Modified-Since headers)",
  `req:conditional-requests-supported`), and every conditional test here used entity tags only.
  LWS.net builds "before" and "after" by clock arithmetic and a two-second sleep; a definition
  has no date arithmetic, so the server's own `Last-Modified` stands for "at" and the Unix epoch
  for "before". No entity-tag validator is sent alongside, so RFC 9110 section 13.2.2 cannot
  let one take precedence.
- **`core/discovery#discovery-storage-root-is-container`** (MUST), from its manifest entry
  `storage-root-is-container`. That entry GETs `/` anonymously with no `Accept` and expects
  `rel="type"` Container, which contradicts its own `storage-content-type-is-lws-cid` (the same
  request must answer with the description) and draws a 401 from any private storage; it passes
  only against a storage run with `lws.dev.open=true`. What it reaches for is
  `req:storage-description-storageroot-service`: "a StorageRoot service whose serviceEndpoint is
  the URI of the storage root container". `discovery-storage-description` checked that the
  service is declared; nothing followed it. The definition follows `${service.StorageRoot}` as
  alice with lws+json. Whether alice may read the root is the deployment's grant, not the
  draft's, so that is a precondition step: a target registered on a sub-container alice cannot
  climb out of is inapplicable, not failed.

LWS.net's third check, `RangeRequestsTests`, is already covered by the three range definitions,
and its added `storage-content-type-is-lws-cid` is `discovery-storage-description-default-media-type`.

**The reference server follows** (the authoring rule: a test nothing can pass proves nothing).
`RefLwsServer` had no `Last-Modified`; it now sends one on 200, 206 and 304, at one-second
precision, and evaluates `If-Unmodified-Since` (412) only without `If-Match` and
`If-Modified-Since` (304) only without `If-None-Match`, ignoring an invalid date and an
`If-Modified-Since` later than now (RFC 9110 sections 13.1.3, 13.1.4, 13.2.2).

**The Python lint** knew three service types for `${service.*}`; `StorageRoot` joins them. The
engine and the Java lint already resolved any type, as EXECUTION.md section 3 says.

No catalog change: both requirements were already in it. The counts pinned in
`DefinitionLoaderTest`, `RunCommandTest` and `TouchstoneMcpEndToEndTest` move from 101 to 104.
Drafted by an agent; per the authoring rules it waits on branch `lws-net-tests` for review.

### D-0060 — coverage: the access data model, constraints, containment, problem details, the LWS JSON-LD profile
Seven definitions for requirements no test cited (catalog coverage 120 → 143 of 219: core MUST 82 → 102, core SHOULD 8 → 11), in two groups.

**The access data model** (`core/access_grants`):
- `access-grant-document-shape` (MUST): a stored grant has an `@context` ordered set including the
  LWS context, `type`, `storage`, and an `access` collection whose every policy has a type including
  `AccessPolicy`, an `action` collection, an `assignee` and a `target` object with `type` and `value`.
- `access-grant-incomplete-refused` (MUST): ten defective grants are each refused with 4xx: no type,
  no storage, no access, an empty access, a policy with no type or without `AccessPolicy`, no action,
  no assignee, a target that is not an object, an inbox that is not a URI.
  *The draft says nothing of the response to such a document*: it makes the properties REQUIRED
  and constrains their values, and the access protocol only says what a successful POST returns.
  A server that accepted one would then serve a grant that does not conform, so refusing it is the
  only conforming outcome; that is the reading this test enforces. It proves the refusals took no
  effect (each would otherwise give bob read access, and after them bob has none) and were not
  vacuous (a complete grant then gives it).
- `access-grant-constraints-all-satisfied` (MUST): two `dateTime` constraints, one met and one not,
  refuse bob; both met, permit him. Gated by a precondition on the grant service's `conformsTo`
  naming `lws#AccessProfile`, because the leftOperand obligation is conditional: "a server
  advertising support for this profile MUST support the following leftOperand values".

**Elsewhere in core**:
- `discovery-storage-description-ids-are-uris` (MUST): optional service and capability ids are URIs
  (a scheme is required, so a bare fragment fails), and `capability`, when present, is an array.
- `containment-hierarchy-consistent` (MUST): two containers deep, each child's `up` names its
  container and each container lists the child, back to the test container. `containment-no-cycles`
  stays uncovered on purpose: the draft defines no operation that moves a resource, so a client
  cannot even attempt a cycle, and a test that could not fail would prove nothing.
- `container-ld-json-lws-profile` (SHOULD): `application/ld+json; profile="https://www.w3.org/ns/lws/v1"`
  yields the container representation. The Content-Type is not asserted: answering lws+json or
  the profiled ld+json both treat the types as equivalent. (Not `connegEquivalent`, whose
  Content-Type check would demand the profiled type back.)
- `error-problem-details` (SHOULD): a 404 for an absent resource is `application/problem+json`, a
  JSON object whose optional `status`, if present, is 404. No new trait: the trait vocabulary is
  part of the frozen format, and `Get, DataResource` describes the exchange.

**The reference server follows.** `RefLwsServer` refuses access documents missing `storage`, with a
policy type lacking `AccessPolicy`, a non-object target or a non-URI inbox; advertises `conformsTo`
`lws#AccessProfile` on both access services; and evaluates constraints, all of which must hold:
`dateTime` against the clock, `client` against the access token's `client_id`, `format` and `type`
against the resource. The draft does not say how a request states its purpose, so a `purpose`
constraint is accepted and never satisfied: fail closed. An unknown leftOperand or operator is
refused at creation. Error responses carry RFC 9457 problem details (never on HEAD).
`TokenValidator.claims` exposes the validated claims for the client.

Pinned counts move from 104 to 111 tests (110 passed, 1 inapplicable against the reference) and
`core/containers` from 14 to 16. `access-grant-incomplete-refused` and
`access-grant-constraints-all-satisfied` join the tests that must catch the broken storage, which
forbids nothing: each fails there at the step where bob, who should be refused, reads with 200. Drafted by an agent; waits on branch `coverage-access-and-misc`.

### D-0061 — coverage: subscriptions, and the access, conditional and linkset MAYs
Nine definitions for requirements no test cited (catalog coverage 143 → 161 of 219), and two
existing tests cite requirements they already exercised.

**Subscriptions** (`core/notifications`), the first notification tests beyond discovery (D-0041
deferred the whole section). They use `WebhookSubscription`, the one subscription type whose request
shape is known (the draft's own example: `type`, `topic`, `inbox`), and each opens with a
precondition that the storage advertises it, so a storage without it is inapplicable, not failed.
- `subscription-create` (MUST): an lws+json POST to the NotificationService with `type`, `topic`
  (the test container) and `inbox` succeeds (any 2xx) with an lws+json body whose `type` equals the
  request's and whose `subscription` is a string. The inbox is `${storage}`: a public HTTPS URL that
  a server's outbound-request guard accepts. The test cancels the subscription before cleanup deletes
  the container, so nothing is delivered. A final DELETE of the subscription URL tidies up and is not
  judged (any 2xx or 4xx), because the draft defines no cancel operation and format 0.3.0 can register
  only a `Location` for cleanup.
- `subscription-missing-type-refused`, `subscription-unadvertised-type-refused`,
  `subscription-missing-topic-refused` (MUST): each is refused with 4xx.
- `subscription-unreadable-topic-refused` (MUST, needs Authentication): bob may read one resource.
  A control step, as a precondition, shows he may subscribe to it. Without that control a server
  that refuses bob everything would pass vacuously. Topics adding, or naming only, alice's private
  test container are then refused with 4xx. Cites the security consideration as well.

**Batch 2**:
- `access-grant-extra-properties-accepted` (MAY): a grant carrying an IRI-named property the draft
  does not define, with neither `inbox` nor `constraint`, is created and gives bob read access.
- `conditional-delete-stale-if-match-412` (SHOULD): a DELETE whose If-Match went stale after a PUT is
  refused with 412, and the resource survives.
- `linkset-ready-at-create` (MUST): the linkset named on the 201 is served at once (atomicity of
  metadata with creation). `linkset-removed-with-resource` now also cites
  `linkset-server-managed-atomic`.
- `linkset-up-not-redirected` (MUST, ValidationTest): a merge patch claiming a different parent
  may be refused or accepted (servers MAY restrict links), but afterwards `rel="up"` still names
  the real container and not the forged one, since containment fixes it.
- `linkset-advertises-patch` now also cites `metadata-capability-advertising`, the umbrella clause
  of the two headers it checks.

**Not defined, on purpose**:
- `policy-target-optional`: a grant without a target has no defined meaning (the whole storage?
  nothing?), so refusing one is defensible and accepting one is a guess.
- `prefer-link-relations-filtering`: the draft gives the Prefer URI but no syntax for naming
  relations.
- `authz-challenge-extra-params` and `read-container-listing-authz-filtered`: permissions a server
  cannot fail.

**The reference server follows.** `RefLwsServer` advertises a NotificationService with
`subscriptionType: ["WebhookSubscription"]` and implements it:
- POST validates the request (415 unless lws+json, 400 for a missing or unadvertised type, a missing
  or empty topic, or a non-URI inbox), refuses with 403 any topic the subscriber cannot read, and
  answers 201 with `Location` and the subscription document.
- The subscriber or the owner may GET or DELETE a subscription; to anyone else it is a 404.
- Nothing is delivered.

The run's residue includes subscriptions. Against the reference all 120 tests pass, including
`notification-service-advertised`, which was inapplicable. Pinned counts move from 111 to 120. The
broken storage subscribes anyone to anything, so `subscription-unreadable-topic-refused` joins the
tests that must catch it. Drafted by an agent; waits on branch `tests/subscriptions-and-metadata`.

### D-0062 — coverage: the core authentication data model, and pagination
Nine definitions and new citations on existing tests (catalog coverage 161 → 174 of 219).

**The core authentication data model.** Core 7.1 makes `sub`, `iss` and `client_id` REQUIRED in
every authentication credential, and requires credentials to be signed.
- `authn-cid-didkey-missing-subject`, `-missing-issuer`, `-missing-client-id` (MUST, `auth/cid`):
  each presents the did:key credential without one of the three claims at the token endpoint and
  expects 400 `invalid_request`. The CID suite's sub = iss = client_id rule refuses them as well; the
  test proves the refusal, whichever rule produces it.
  *No new fault term.* The fault vocabulary is part of the frozen format (0.3.0), so the identities
  `didkey-missing-sub`, `didkey-missing-iss` and `didkey-missing-client-id` are standalone CID
  identities. Their claims are written out in full, minus the one missing claim. They sign with the
  run's did:key key, as `didkey` does.
- `authz-metadata-subject-token-types-are-uris` (MUST): every advertised subject token type is a
  URI, since "each authentication suite MUST be associated with a token type URI".
- Citations only, for clauses those tests already proved:
  - `authn-credential-signed` on the eight bad-signature, `alg: none` and unsigned tests of the
    three suites;
  - `authn-client-claim` on `authn-oidc-missing-azp`;
  - `authn-audience-restriction-recommended` on `authn-cid-didkey-audience-excludes-as`.

**Pagination** (`core/pagination`, a new module). The threshold is the server's, and format 0.3.0
can neither read a page size from the target nor create members in bulk. Each test therefore builds
a container with five members and reaches every page through links the server gave.
- When the first page carries `rel="next"`, the container really spans pages, and four tests apply:
  - `pagination-first-page` (MUST): `first` present, `prev` absent, and `id`/`type` describe the
    container;
  - `pagination-next-page` (MUST): the next page is 200, keeps `first`, describes the same container,
    and does not repeat page one's first member;
  - `pagination-last-page` (MUST, also needs the optional `last`): `first` present, `next` absent;
  - `pagination-totalitems-all-pages` (SHOULD): `totalItems` is 5 on the first and the next page.
- `pagination-single-page` (MUST): a server may present the whole container as one paginated page,
  with `rel="first"` and all five members. That page is first and last, so `next` and `prev` are
  both absent. The first draft of these tests treated `rel="first"` alone as "spans pages" and
  failed Halcyon, which marks every listing with `first`. That reading was wrong, so the gate is
  `next`.
- Not defined: `pagination-over-threshold` (needs the threshold) and `pagination-uris-opaque` (an
  obligation on clients).

**The reference server follows.** `RefLwsServer` pages container listings at four members:
`?page=N`, links `first`, `prev`, `next` and `last`, an entity tag per page, and `totalItems` for
the whole container. No other definition lists more than four members. Against the reference
128 of 129 pass; `pagination-single-page` is inapplicable there by construction. The broken
authorization server exchanges anything, so the three new credential tests join the auth negative
tests that must catch it (20 → 23). Pinned counts move from 120 to 129.

Against our deployments, Halcyon (fixed page size 100) passes `pagination-single-page`. lws-server
(page size 1000) lists the five members without pagination links, so pagination does not apply
to it. Drafted by an agent; waits on branch `tests/authn-and-pagination`.

### D-0063 — the Access Profile's leftOperands, each tested
D-0060 tested only `dateTime`. "A server advertising support for this profile MUST support the
following leftOperand values: client, format, type, purpose, dateTime." Four definitions in
`core/access_grants`, each gated on the grant service's `conformsTo` naming `lws#AccessProfile`:
- `access-grant-left-operands-accepted` (MUST): five grants, each constrained by one leftOperand
  with the operator the draft's example uses for it (client `eq`, format `isAnyOf`, type `eq`,
  purpose `isAnyOf`, dateTime `lteq`), are each created with 201. Refusing one is not supporting
  it. This is the only test for `purpose`: the draft does not say how a request states its
  purpose, so no definition can check that the constraint is enforced.
- `access-grant-constraint-format` (MUST): one grant on a text/plain and a text/csv resource,
  constrained to `isAnyOf [text/plain, application/json]`; bob reads the first, not the second.
- `access-grant-constraint-type` (MUST): one grant on a container and a data resource, constrained
  to `eq lws#DataResource`; bob reads the data resource, not the container.
- `access-grant-constraint-client` (MUST): a grant limited to a client identifier bob's client does
  not have lets him read nothing. An unconstrained grant then lets him read, so the refusal came
  from the constraint and not from bob. The positive half (his own client allowed) is not testable:
  a definition cannot know the client identifier in bob's token.

The reference server already evaluates all five (D-0060). The broken storage forbids nothing, so
the three enforcement tests join those that must catch it. Pinned counts move from 129 to 133.

Halcyon fails three of the four. Its grant service advertises the Access Profile but answers 422
to format, type and purpose constraints ("the enforceable constraints are client-eq and dateTime"):
a MUST failure, which these tests make visible. lws-server passes all four. Drafted by an agent;
waits on branch `tests/access-constraints`.

### D-0064 — deeper tests on requirements already cited
Five definitions that test further into requirements other tests already cite (catalog coverage
174 → 176 of 219):
- `delete-container-recursive-deep` (MAY, `core/containers`): a recursive DELETE of a tree two
  containers deep removes the inner container, the data resource and that resource's linkset, and
  the test container stops listing the tree. `delete-container-recursive` checks only one level.
- `container-conneg-weighted` (MUST, `core/containers`): `Accept: text/html;q=0.9,
  application/ld+json;q=0.5` gets 200 with Content-Type `application/ld+json`. ld+json is among the
  types requested, which the server "MUST honor", so 406 is wrong.
- `create-post-twice-distinct` (SHOULD, `core/data_resources`): the same body POSTed twice creates
  two resources at distinct URIs, and both are readable ("POST is not idempotent"). The draft
  defines no Slug header, so none is sent.
- `linkset-patch-stays-linkset` (MUST, `core/linksets`): a merge patch replacing the `linkset`
  array with a string may be refused or repaired, but the linkset afterwards is still an RFC 9264
  document.
- `subscription-after-revocation-refused` (MUST, `core/notifications`): bob, granted read, may
  subscribe; once alice revokes the grant, a new subscription is refused. Two preconditions keep
  failures attributed to the right test: the first subscription (otherwise the refusal proves
  nothing), and bob losing read access (`access-grant-revoke` owns that).

Considered and not defined:
- **Who may read access requests:** the draft has no normative rule, so a test would be opinion.
- **Concurrent creates:** format 0.3.0 runs a test's steps strictly in sequence.
- **HEAD parity for containers:** already `container-head-parity`.

Pinned counts move from 133 to 138, and `core/containers` from 16 to 18 (11 MUST). The reference
passes all five. The broken storage revokes nothing it never enforced, so
`subscription-after-revocation-refused` is inapplicable there, not failed. Halcyon and lws-server
pass all five. Drafted by an agent; waits on branch `tests/depth-batch2`.

### D-0065 — format 0.4.0: polling and a per-test inbox, for notification delivery
Notification delivery was the last large untested part of lws10-core: about 25 requirements, 16
of them MUSTs, including the two delivery-time authorization MUSTs D-0041 singled out. Two things
blocked it, and format 0.3.0 could not express either:
- a server delivers asynchronously, so a test must wait for something to arrive;
- the test needs a delivery target the server can reach and the harness can read.

The fixture host became reachable from our targets once the harness moved to ebremer.com, which
removed the practical obstacle; this decision removes the format one.

**Format 0.4.0** adds three things and changes nothing a 0.3.0 definition relies on, so every
existing definition is valid unchanged:
1. **`poll: {within, every}` on a step** (EXECUTION.md section 4.4).
   - The step is re-sent every `every` seconds until its expectations hold, or until `within`
     seconds (at most 120) have passed since the first attempt. Then the last attempt is judged
     as any step is.
   - Only the attempt that is judged leaves captures or cleanup registrations behind; the engine
     undoes a failed attempt's before retrying.
   - Polling can wait for something to appear but cannot prove it never will. A test that needs
     an absence polls for a later event that would have to follow it, then asserts the absence
     with `none`.
   - Considered and rejected: engine-side polling with no format change. It is behaviour another
     implementation of the format could not know about, and the contract would no longer say what
     a step does.
2. **`${test.inbox}`**, a per-test URL on the fixture host, defined only with ReachableFixtures.
3. **The inbox** (section 5.4): POSTs to an open inbox are recorded (202); GET returns them as
   JSON.
   - Each delivery is recorded with its method, its headers (credentials redacted), its body
     parsed as JSON, and `activities`, the body's `activity` normalized to an array. That last one
     spares tests from depending on whether a server batches, which the data model leaves to it.
   - Limits: only running tests' inboxes are open; 1 MiB per body; 100 deliveries per inbox. The
     record is discarded when the test ends.

Schema `$id` `…/0-4-0`, `Definitions.FORMAT_VERSION` 0.4.0. The context and vocabulary gain
`poll`, `within`, `every` and the class `lwst:Polling`.

**Seven definitions** (catalog coverage 176 → 196 of 219):
- `notification-delivered-create` (MUST, ReachableFixtures only): a Create in a subscribed container
  arrives, and its delivery has the full 10.2 data model: envelope `type`, `storage` (equal to the
  storage's URI), `activity`; activity `id`, `type` array, `object.id` and `object.type` array, and
  an RFC 3339 `published`.
- `notification-delivered-update` and `notification-delivered-delete` (MUST): the other two
  activity types a server MUST support.
- `notification-not-delivered-for-unreadable-resource` (MUST, NegativeTest): bob subscribes to a
  container he may read; alice creates a member he may not, then updates one he may. Once the
  Update arrives, nothing may ever have named the unreadable member. A precondition checks that bob
  cannot read the new member, since a server whose container grants reach members gives him it.
- `notification-stops-after-revocation` (MUST, NegativeTest): bob subscribes to two resources, each
  readable through its own grant. An Update to the first arrives; alice revokes that grant and
  deletes the resource, then updates the second. Once the second Update arrives, the Delete must not
  have been delivered. A server that ends the whole subscription instead (a SHOULD NOT) makes the
  test inapplicable rather than failed.
- `notification-actor-omitted` (SHOULD): delivered activities carry no `actor`.
- `access-grant-inbox-notified` (SHOULD, `core/access_grants`): a grant naming an inbox is
  announced there with a well-formed Notification.

Inbox reads go out as `anonymous`, so no storage credential is sent to the fixture host.

**The reference server follows.** `RefLwsServer` POSTs an lws+json Notification to each subscriber
whose topic covers a created, updated or deleted resource (a container topic covers what is inside
it), if the subscriber may read the resource at the event (before removal, for a Delete). It sends
no actor, and also announces a new grant at the grant's inbox. Delivery is one attempt, off the
request thread.

**A new broken twin, `BROKEN_NOTIFICATIONS`.** The two delivery-time authorization tests cannot
fail against the broken storage: it lets bob read everything, so their "bob cannot read it"
preconditions do not hold, and they end inapplicable. `RefLwsServer.startLeakingNotifications` is
the compliant storage with one defect, delivery without the read check. The self-test requires
exactly those two tests to fail against it.

Pinned counts move from 138 to 145; against the reference 144 pass and `pagination-single-page`
stays inapplicable.

**Against our deployments** (run from ebremer.com):
- **Halcyon** passes all seven.
- **lws-server** first failed the Update and revocation tests, which was the definitions' fault:
  their PUTs were unconditional, and lws-server answers those 428. The draft dropped that MUST, but
  "clients SHOULD use conditional requests", and every other definition's PUT already sent
  `ifMatch: current`; now these do too. With that, lws-server passes six.
  `notification-not-delivered-for-unreadable-resource` is inapplicable there by design: lws-server's
  read access on a container reaches its members.

Drafted by an agent; waits on branch `format-0.4.0-delivery`.

### D-0066 — the webhook notification suite: catalogued from an editor's draft, tested through the inbox (format 0.5.0)
`lws10-notifications-webhook` defines the one subscription type our servers implement, and how a
delivery is sent and signed. It is an editor's draft, "an unofficial proposal", which W3C has not
published (`/TR/lws10-notifications-webhook/` is 404 on 2026-10-02).

**The catalog** (`catalog/lws10-notifications-webhook.ttl`): 20 requirements, 14 MUST, 1 SHOULD,
5 MAY, all Draft. The catalog grows from 219 to 239.
- *Snapshot.* `catalog/sources/ED-lws10-notifications-webhook-20261002.html` is the editor's draft
  rendered by W3C's spec generator. That renderer expands the ReSpec macros as publication would,
  which D-0042 requires of catalog text. Its normative sentences are those of `w3c/lws-protocol`
  `4e9481c` (2026-09-21), checked against the local source.
- *Extraction.* `extract_clauses.py` found 20 blocks. The BCP 14 boilerplate is skipped, and the
  block that pairs the server's SHOULD sign with the inbox's MUST verify is split into two entries.
  Three entries are receiver or subscriber obligations, and no server test cites them except as
  context: `inbox-verifies-signature`, `receiver-verification-steps` and
  `per-subscription-inbox-urls`.
- *Drift.* The header names `editors-draft:` and `shortname:` instead of a `this-version`.
  `check_published.py` now reports such a catalog as moved the moment `/TR/<shortname>/` exists,
  and otherwise re-renders the editor's draft and runs `check_drift.py` against it.
- *Sources.* Definitions cite `https://w3c.github.io/lws-protocol/lws10-notifications-webhook/#…`.
  The schema's `source` and `specification` patterns admit that form, and `anchors.json` records
  its anchors from the snapshot.

**Format 0.5.0.** Two additions, neither changing anything a 0.4.0 definition relies on:
1. The inbox record (EXECUTION.md section 5.4) gains `contentDigest` and `signature`: what the
   fixture host finds in the delivery's Content-Digest (RFC 9530) and HTTP Message Signature
   (RFC 9421).
   - The signature fields: label, covered components, `created`, `keyid` and `alg`; whether the
     keyid's key is published and referenced from `authentication`; whether the description's
     `id` matches; and whether the signature verifies.
   - The signature base is rebuilt from `${test.inbox}` as the server was given it, not from the
     proxied request.
   - The fixture host fetches a storage description only from the target's own host, since a
     keyid is whatever the sender wrote (section 10).
   - It records facts and judges none, so tests assert on them with ordinary `json`
     expectations, and no new expectation type was needed.
   - Algorithms: `ecdsa-p256-sha256` (Halcyon), `ed25519` (lws-server), `rsa-pss-sha512` and
     `rsa-v1_5-sha256`.
2. The schema admits the editor's-draft URL form in `source` and `specification`.

They were first folded into 0.4.0, which D-0065 had frozen the same day and which had not been
pushed when this work began; it was pushed while the work was in progress, so the additions
became 0.5.0 before they left this machine: schema `$id` `…/0-5-0`, `FORMAT_VERSION` 0.5.0.

**Nine definitions** (`notifications/webhook/manifest`):
- `webhook-subscription-response`, `webhook-subscription-expires-supported`,
  `webhook-subscription-listed` and `webhook-subscription-get-delete` (MUST);
- `webhook-delivery-lws-json` (MUST);
- `webhook-delivery-signed` (SHOULD);
- `webhook-signature-components`, `webhook-signing-key-published` and
  `webhook-signature-verifies` (MUST). These three apply only to a signed delivery: signing is a
  SHOULD, and the MUSTs bind a server that signs.

**The reference server follows.**
- It signs every delivery with ES256 over the six required components, with `created` and
  `keyid` `<storage>#notify-key`, and publishes that key as a JsonWebKey verification method
  referenced from `authentication`.
- It lists a caller's subscriptions as an LWS container at the NotificationService endpoint, and
  accepts and echoes `expires`.
- It serves the `application/lws+cid` storage description anonymously when it is asked for
  explicitly, as a third-party receiver must be able to fetch it. Halcyon and lws-server already
  do. The root container's listing, and a request with no Accept, still meet the challenge.
- The BROKEN_NOTIFICATIONS twin also signs with a key it does not publish. The self-test requires
  exactly the two delivery-authorization tests and `webhook-signature-verifies` to fail against it.

Pinned counts move from 145 to 154.

**Against our deployments** (run from ebremer.com, 2026-10-02):
- **Halcyon** passes all nine.
- **lws-server** passed eight, and failed `webhook-signature-verifies` because no delivery
  arrived. Its log says why: "Dropping delivery … already 4 in flight to ebremer.com
  (`lws.webhook.max-in-flight-per-host`)".
  - Touchstone runs tests in parallel, and every inbox is on the one fixture host, so a fifth
    concurrent delivery to it is discarded, not queued.
  - The suite allows retries and deactivation (MAYs), and no clause promises delivery under
    load, so dropping is not itself a conformance failure.
  - But a test cannot tell a dropped delivery from a broken one, and lws-server's ed25519
    signatures verified in the other tests that received one.
  - Left for a decision, not worked around in the definitions: raise the limit on the test
    deployment, or have lws-server queue past the limit instead of dropping.

Drafted by an agent; waits on branch `webhook-suite`.

### D-0067 — the search and type index services: catalogued from an editor's draft (format 0.6.0)
`lws10-index` defines the Type Index Service (a GET listing the types in a storage) and the Type
Search Service (an HTTP QUERY, RFC 10008, whose body is an `application/lws-query+json` filter).
Like the webhook suite (D-0066) it is an editor's draft, "an unofficial proposal", that W3C has
not published. Both of our servers implement it.

**The catalog** (`catalog/lws10-index.ttl`): 57 requirements, 41 MUST, 5 SHOULD, 11 MAY, all
Draft. The catalog grows from 239 to 296.
- *Snapshot.* `catalog/sources/ED-lws10-index-20261002.html` is the editor's draft rendered by
  W3C's spec generator, as for the webhook suite. Its normative sentences are those of
  `w3c/lws-protocol` `3039b37` (2026-09-21), checked against the local source.
- *Extraction.* `extract_clauses.py` found 28 normative blocks besides the BCP 14 boilerplate.
  Most hold several obligations, so entries are sentences or clauses of a block, which
  `check_drift.py` matches by containment. The one OPTIONAL clause (the `type` key) is filed
  under MAY, as the webhook catalog files its OPTIONAL fields. Five entries are client
  obligations and no server test cites them.
- The GET section of the Type Index Service has no BCP 14 keyword, so the `TypeIndex` body
  shape is asserted only alongside cited requirements, never cited on its own.

**Format 0.6.0.** Two additions, neither changing anything a 0.5.0 definition relies on:
1. `QUERY` joins the request methods (EXECUTION.md section 6). It carries a body like POST and
   is safe, so it may be polled.
2. A data-resource prerequisite may carry `linkHeaders`, sent on the POST that creates it
   (section 4.3). The draft says servers SHOULD derive types from `Link rel="type"` and MAY
   derive them from content, so a test resource has to declare its types both ways to be
   typed on any server that does either.

**28 definitions** (`index/manifest`), each applying when the storage advertises the service
it uses:
- discovery: `index-services-advertised`;
- type index: `type-index-lists-readable-types`, `type-index-omits-unreadable-type`,
  `type-index-not-shared`;
- search semantics: `type-search-by-type`, `-and-or`, `-native-classes`, `-no-match`,
  `-duplicate-groups`, `-at-members-ignored`, `-empty-key-absent`, `-unindexed-relation`,
  `-structural-relation-not-indexed`;
- errors: empty group, type not an array, bad element, malformed JSON, relative IRI, missing
  Content-Type (400); unsupported format (415, and the SHOULD that it carries Accept-Query);
  `Accept` excluding lws+json (406); Accept-Query on OPTIONS (SHOULD);
- authorization: `type-search-authorization-filtered` (and `totalItems`),
  `type-search-revoked-not-shown`, `type-search-not-shared`;
- derivation: `type-search-type-from-link-header` (SHOULD), `type-search-type-from-content`
  (MAY).

Design points:
- Types are `${test.container}#Alpha` and the like: absolute IRIs unique to the test, so a
  search finds only the test's own resources and never needs to page.
- Membership "MAY be eventually consistent", so the first wait for a typed resource is
  polled, and it is a precondition. A server that derives no declared type (which the
  SHOULD and the MAY allow) makes the tests that need one inapplicable, not failed. The two
  derivation tests report which route a server lacks.
- Authorization filtering "MUST NOT" be eventually consistent, so the search after a
  revocation is not polled.
- Not tested: the 422 complexity limit (a server chooses its own), expired page links (a test
  cannot make one), and `Vary: Accept` (only binding on a server that negotiates).

**The reference server follows.** It advertises both services and derives types from
`Link rel="type"` and from `<> a <…>` statements in a Turtle body (that one form, not Turtle
at large). Both services are filtered by current authorization on every request, mark their
responses `private, no-store`, index no relations, and answer in one page. The search applies
every error rule above, refusing more than 32 groups with 422. Against BROKEN_STORAGE, which
forbids nothing, `type-index-omits-unreadable-type` and `type-search-authorization-filtered`
fail, as they should.

Pinned counts move from 154 to 182.

**Against our deployments** (run from ebremer.com, 2026-10-02):
- **lws-server** passes all 28.
- **Halcyon** passes the 14 that need no typed resource, and fails both derivation tests.
  Its 12 tests that need a typed resource are inapplicable, because Halcyon surfaces no type
  a client declares:
  - It does not read `Link rel="type"` on create (the SHOULD); it uses that link only to pick
    a container's interaction model.
  - Its metadata scanner gives a stored `text/turtle` document to Jena's RDF reader through a
    blob path with no extension, and Jena refuses it ("Failed to determine the RDF syntax
    (.lang or .base required)"). So types stated in content (the MAY) are never indexed
    either.

Drafted by an agent; waits on branch `index-suite`.

### D-0068 — the index suite, deeper: changes, negotiation, safety, paging
Five more definitions in `index/manifest`, citing requirements D-0067 catalogued:
- `type-search-reflects-update` and `type-search-reflects-delete` (SHOULD,
  `reflect-change-bounded`):
  - a resource of type Alpha is replaced by one of type Beta, declared by both Link and
    content; or it is deleted;
  - a search on the new type comes to find it, and one on the old type comes to omit it. Both
    are polled, since the clause allows a bounded delay.
- `type-search-vary-accept` (MUST, `vary-accept`):
  - it applies when the search answers `Accept: application/ld+json` in that format;
  - then both that response and the default one must list Accept (or `*`) in Vary.
- `type-search-safe` (MAY, `query-safe-idempotent`): the resource and its container keep their
  ETags across two identical searches, and both searches find the resource. The test is
  filed at MAY because that is the catalog level of the clause, whose only keyword is the MAY
  of repetition; the safety half is what is asserted.
- `type-search-next-page` (MUST):
  - five resources share type Alpha; when the result spans pages, the next page (by GET on
    the rel=next URI) is a ContainerPage of Alpha resources that does not repeat page one's
    first item;
  - it applies only when the page holds fewer than five, so it is inapplicable on both of our
    servers (100 a page) and runs against the reference server;
  - it cites the core `pagination-link-first`, since the index draft states the paging
    model without a keyword.

**The reference server follows.** Its search pages at `PAGE_SIZE` (4), with page links of
the form `?q=<base64url filter>&page=N`, dereferenced with GET and holding no state. It
answers `application/ld+json` to a client that asks for it and not for lws+json.

Not written: a cross-check that the type index and the search agree for one client. It
restates `type-index-lists-readable-types` and `type-search-authorization-filtered` without a
clause of its own.

**Against our deployments** (2026-10-02): Halcyon (`c6435d0`) and lws-server (`e65a4dc`) each
pass 32 of the 33 index tests, with `type-search-next-page` inapplicable.

Drafted by an agent; waits on branch `index-followups`.

### D-0069 — the index suite, round three: relations, complexity, page links, grammar
Five more definitions in `index/manifest`, plus one step on an existing one. They cite five
requirements no test cited before.

- **Relations:**
  - `type-search-relation-filter` (MAY, `relations-may-be-indexed`): an Alpha resource whose
    linkset gains `describedby` a shape, through a merge-patch of its linkset, is found by
    `{"type":[Alpha],"describedby":[shape]}`.
  - `type-search-relation-cnf` (MAY): two resources, describedby shape one and shape two;
    `[[one, two]]` finds both and `[one, two]` neither. It applies when describedby is indexed.
    It is filed at MAY because the draft states these semantics inside the MAY that lets a
    server index relations.
  - `type-search-relation-from-link-header` (SHOULD, `relation-sources-identical` with
    `types-from-link-headers`): once the linkset route works, a resource that declared the same
    describedby as a Link header when created should be found too. Relation targets "are
    derived by the server in the same way as types", and deriving types from a create's Link
    headers is a SHOULD.
  - The linkset is the primary route because both servers index relations from it. A first
    draft used Link headers on create and found neither server indexing them (see below).
- **Complexity:** `type-search-too-complex` (MUST, `too-complex-422` and
  `no-silent-narrowing`):
  - type `[Alpha]` followed by 99 types nothing bears must be refused with 422, or answered
    without the Alpha resource;
  - a server that dropped the groups past its limit would return the Alpha resource;
  - both servers cap a filter at 32 groups, so the 422 path runs.
- **Page links:** `type-search-unrecognized-page-link` (MUST, `expired-page-404-410`):
  - a test cannot make a link expire, so it alters a search's rel=first link and expects 404
    or 410;
  - an altered link is one the server "no longer recognizes" in the plainest sense, though it
    was never issued as such. The comment says so.
- **Grammar:** `type-search-bad-element-rejected` gains an object element, the shape an
  extension would take, and cites `grammar-not-extended`.

**The reference server follows.** Its search indexes descriptive relations from Link headers
on create and update, and from the resource's linkset, treated alike. Structural and protocol
relations (up, type, linkset, acl, the paging relations, storage) are never indexed. A
linkset target that is no URI matches nothing; this was found when a malformed draft
definition made it answer 500.

**Against our deployments** (2026-10-02): Halcyon (`c6435d0`) and lws-server (`e65a4dc`) each
pass 36 of the 38 index tests. Each fails `type-search-relation-from-link-header`, and
`type-search-next-page` is inapplicable. Both servers store a create's descriptive Link
headers in the linkset only when the request also says `Prefer: set-linkset`. That is a
deliberate design: lws-server's comment calls it the way a client replaces its whole metadata
document from headers. It records `rel="type"` regardless. So the failure reflects a reading
of the draft, not an accident. If the working group meant only `type` to come from Link
headers, this test should be withdrawn.

Drafted by an agent; waits on branch `index-round3`.

### D-0070 — format 0.7.0: a scripted inbox, for webhook retry and deactivation
The webhook suite's two remaining server MAYs, "Retry: On failure, the server MAY retry
delivery" and "Expiration: After repeated failures, the server MAY deactivate the
subscription", need an inbox that fails on purpose. Until now every inbox answered 202.

**Format 0.7.0.** One addition, changing nothing a 0.6.0 definition relies on:
- A PUT of `{"respond": [s1, s2, ...]}` to `${test.inbox}` scripts the deliveries that follow.
  The next is answered s1, then s2, and the last status answers every later delivery.
  Statuses are integers 200–599, at most 10; anything else is 400, and an inbox not open is
  404 (EXECUTION.md section 5.4).
- Each delivery record gains `status`, the status it was answered with.
- Tests send the PUT as `anonymous`, before they give the server the inbox. A server under test
  could PUT to the inbox it was given, but that only disturbs its own test.

**Two definitions** (`notifications/webhook/manifest`), both MAY:
- `webhook-delivery-retried`: the inbox answers 503 once and 202 after. One update to the
  subscribed resource must reach the inbox twice: answered 503, then 202.
- `webhook-subscription-deactivated`: the inbox answers 410 to everything, and the resource is
  updated five times. The subscription must come to be gone or inactive: 404 or 410 (a problem
  document saying so), or 200 with `"active": false`.
  - The suite does not say how deactivation shows, and our servers differ. Halcyon removes the
    subscription after five consecutive failures; lws-server keeps it with `"active": false`,
    at once on 410.
  - A first draft accepted only 404/410, and so failed lws-server for a deactivation it had
    made.
  - Five updates is Halcyon's threshold. A server with a higher one, lws-server's own default
    of 10 failures for statuses other than 410 for instance, would need more; 410 is what
    makes the test reach it.

**The reference server follows.**
- It retries a 5xx or an unreachable inbox up to three times, a second apart, re-signing each
  attempt.
- It deactivates a subscription at once on 410, or after five consecutive failed deliveries,
  by removing it.

**Against our deployments** (2026-10-02): Halcyon (`c6435d0`) and lws-server (`e65a4dc`) both
pass both tests, and all 11 webhook tests.

Drafted by an agent; waits on branch `webhook-retry`.

### D-0071 — a protected Content-Location for search results; 401 discoverability cited
One definition and two citations (catalog coverage 261 → 263 requirements cited):
- `type-search-content-location-protected` (MUST, `index`). RFC 10008 lets a QUERY response name
  a resource representing its results with Content-Location. lws10-index defines none, but "a
  server that nonetheless exposes one MUST subject it to the same authorization filtering on every
  access and MUST prevent its reuse across clients". alice searches for a type only her private
  resource has. If the response carries Content-Location (otherwise inapplicable), bob fetching it
  must not see her resource. He may be refused, answered empty, or given what he may read.
  *How bob's answer is read.* A refusal may carry any body, or none, so the step does not parse
  JSON (a non-JSON 404 would fail every `json` expectation). Instead `bodyMatches` requires the
  body to lack this test's container path segment, `type-search-content-location-protected/`.
  A precondition makes sure every one of alice's results contains that segment, so the check cannot
  pass vacuously on a server that ignores the container's Slug hint.
- `getContainer-private-unauthorized` now also cites `read-401-www-authenticate-discoverability`
  (SHOULD), whose "WWW-Authenticate ... parameters to guide clients without hardcoded URIs" are the
  `as_uri` and `realm` it already checks. `discovery-unauthorized-response-headers` cites it for the
  clause's "metadata links SHOULD be included", the storage link on a 401.

**The reference server follows.** Its Type Search now names its first page link as the
Content-Location of a QUERY response. That link is stateless, the filter encoded in it, and every
GET re-runs the filter for whoever asks, which is the same filtering on every access. The broken
storage filters nothing, so bob reads alice's resource there, and the new test joins those that
must catch it. Pinned counts move from 194 to 195.

**Not defined:**
- The access notifications: the draft does not say how a grant is associated with the access
  request whose inbox it names, nor where the storage controller's inbox is.
- Notification batching (a MAY a server cannot fail).

The README's "Not yet defined" no longer says the webhook suite is uncatalogued or problem details
undefined. Drafted by an agent; waits on branch `tests/small-batch`.

### D-0072 — webhook-subscription-listed lists bob's own subscriptions, and pages honestly
`webhook-subscription-listed` subscribed as alice, the storage owner, and expected the new
subscription on the first page of the listing. Two things broke it on a server that pages: an
owner's listing can hold every subscriber's subscriptions, and the listing "SHOULD support LWS
Paging". On the SBU lws-server, paging at 4 items, the listing held 19, most of them left behind by
earlier runs, and the test failed a server that was doing nothing wrong.

Now bob subscribes to a resource granted to him, and lists as bob, so the listing holds only his
own subscriptions. A definition cannot walk an unknown number of pages, so a precondition requires
bob's listing to fit on one page (no `rel="next"`). A listing that spans pages makes the test
inapplicable, not failed. It now needs Authentication as well as ReachableFixtures.

**Why subscriptions were left behind.** Every subscribing definition cancels its subscription in
its last step, and a step runs only if every earlier one passed. So a test that fails, or stops at
a precondition after subscribing, leaves its subscription, and so does a run that is killed. A
server need not end a subscription when its topic is deleted. Format 0.7.0 can register only a
`Location` header for cleanup, and neither suite requires a Location on a subscription response, so
the definitions cannot fix this themselves. Deployments sweep instead (the Touchstone runner for our
targets now cancels leftover subscriptions whose topics lie under its container). A format that
could register any captured URL for cleanup would fix it at the source; noted for a later version.

### D-0073 — subscription scope, and filtered listings
Three definitions, the last ones the specification as it stands supports without a format change,
a server change or a working-group answer (catalog coverage 263 → 264 requirements cited).

**Subscription scope** (`core/notifications`). Core 10.3.2: "A subscription to a container is
recursive: the subscriber receives notifications for the container itself and for all resources
transitively contained in that container. A subscription to a data resource applies only to that
individual resource." Every delivery test so far changed the very resource or container it
subscribed to, so neither half was tested.
- `notification-delivered-in-subcontainer` (MUST): subscribe to the test container, create a data
  resource in a subcontainer, and a Create naming it arrives.
- `notification-scope-data-resource-only` (MUST): subscribe to one data resource, update a sibling,
  then update the subscribed one. Polling waits for the subscribed resource's Update; by then a
  sibling delivery would have arrived too, and none may name the sibling.

*No catalog entry for the scope paragraph.* It states the rule without an RFC 2119 keyword, so the
extractor did not catalogue it. The delivery-time authorization MUST leans on it ("all resources
within the scope of a subscription, including resources in subcontainers"). The tests quote it,
cite its section as their source, and cite the delivery requirements they exercise. They do not
invent a requirement the catalog does not hold.

**Filtered listings** (`core/access_grants`):
- `container-listing-filtered-metadata` (MAY): bob may read a container and one of its data
  resources, not the other. His listing shows the one he may read with its type and format, and
  every member it shows has an id and a type. Leaving out the other member is the MAY, and listing it
  is allowed too. "Listings must include core metadata for each member" is lower-case, so it binds
  the shape of what is shown, not whether the hidden member appears. In `core/access_grants`, not
  `core/containers`, because it is about what a grant lets bob see.

The reference server passes all three; no broken twin models a scope defect. Pinned counts move
from 195 to 198. Drafted by an agent; waits on branch `tests/scope-and-listing`.

### D-0074 — CID documents that must not verify, and one that must
Five definitions in `auth/cid`, made possible by what the format already has. Every standalone
identity with a `webid` under the fixture base and an `identityDocument` is served by the fixture
host, and the document may say anything. So each case is an identity whose credential is well formed
and signed with the run's CID key, and whose document breaks one rule of CID 1.0 section 3.3:
- `authn-cid-document-id-mismatch` (MUST): the document at the subject URL names another `id`
  (validation-dereference-sub-cid);
- `authn-cid-key-not-for-authentication` (MUST): the key is a `verificationMethod` referenced only
  from `assertionMethod`;
- `authn-cid-key-revoked` (MUST): the authentication method was `revoked` in 2000;
- `authn-cid-foreign-controller` (MUST): the method's `controller` is another document;
- `authn-cid-referenced-method` (MUST, positive): `authentication` refers to the method by id and
  `verificationMethod` defines it, the reference form beside embedding. `authn-cid-valid-credential`
  covers only embedding.

The refusals expect 400 `invalid_request`, as every other refused subject token does. Sources cite
the CID suite's validation section only: CID 1.0 is not in `anchors.json` (no dated snapshot), so the
comments quote it instead.

**Not defined.** A published private key and a Multikey document: the identity templates expose the
key only as `self.publicJwk`, a whole JWK, with no private member and no multibase form. A did:web
subject: the fixture host serves a document at the identity's own URL, and a did:web document lives at
a URL derived from the DID. Each needs an engine addition, noted for later.

**The reference authorization server follows.** It searched `verificationMethod` as well as
`authentication`, and ignored `controller`, `revoked` and `expires`. It now retrieves the method by
CID 1.0 section 3.3: the method must be embedded in `authentication` or referenced from it and
defined in the document, controlled by the subject, and not revoked or expired. The broken
authorization server exchanges anything, so the four refusals join the auth negative tests that must
catch it (23 → 27). Pinned counts move from 198 to 203, `auth` from 26 to 31. Drafted by an agent;
waits on branch `tests/cid-documents`.

## 2026-10-05

### D-0075 — testing LWS clients: the developer drives, Touchstone plays the server
The drafts define an LWS Client conformance class (`conformance-client-class`). The catalog already
holds its obligations, untagged among the server clauses. About twenty of them show in the requests
a server receives. Touchstone will test clients. [CLIENT-TESTING.md](CLIENT-TESTING.md) is the
brief, and DESIGN.md section 1 points to it. Proposed, not begun.

**The developer runs the client; Touchstone never drives it.** Touchstone gives a session:
- a private storage, identities, and a checklist of tasks, some of which arm a fault;
- a web page that judges each request against the catalog and explains every finding;
- an HTTP API, so the developer's own CI can create a session, run the client's tests against
  it, and fail on MUST findings.

Rejected: an adapter contract that would let Touchstone drive clients (per-language bindings, or an
MCP-controlled client harness). It puts the per-language cost on Touchstone, needs browser automation
for web clients, and tests the adapter as much as the client. Inverting control leaves HTTP as the
only interface, which every client already speaks. The session API gives the automation the adapter
was for, written in the developer's language.

**Touchstone implements the server side itself, from `RefLwsServer` and `RefAuthorizationServer`. It
does not depend on lws-server.**
- *Neutrality:* Touchstone grades lws-server. If lws-server's behaviour were also the yardstick for
  clients, its readings of the spec and its bugs would become expectations, and its releases would
  move client verdicts.
- *Control:* client tests need behaviour no production server should have:
  - faults armed for one request;
  - traps: opaque page URLs, URIs that don't mirror containment, a decoy challenge with a foreign
    realm;
  - per-session recording.
- *Lockstep:* the reference servers change in the same commit as the definitions, and the self-test
  holds them to it.
- *Weight:* lws-server is about 22,000 lines on Spring Boot, Jena TDB2 and pac4j. The reference
  deployment is about 3,900 lines on plain Jetty.

The real work is making `RefLwsServer` a public, multi-session service (state split from lifecycle,
quotas, expiry), not reimplementing LWS. lws-server keeps two roles. It is a cross-check: where it
and the reference servers both pass and still differ, the spec is ambiguous or a test is missing.
And it can sit behind a later, optional proxy mode that records clients against real servers.
Targets there come only from `targets.yaml`, per DESIGN.md section 7.1.

**Consequences.**
- Client rules are YAML-LD definitions of a new type (provisionally `ObservationTest`) in
  `definitions/lws10/clients/`, citing catalog requirements. A failure always cites a clause.
- Outcomes add `untested` (`earl:untested`) for rules the session never triggered. EARL runs record
  `earl:mode earl:semiAuto`.
- The catalog gains a conformance-class tag per requirement (phase C0).
- New security invariants cover a public service that accepts strangers' requests and delivers to
  their inboxes: capability-protected sessions, quotas, in-memory state only, outbound delivery only
  to public addresses. They sit beside DESIGN.md section 7, which is unchanged.
- Hosting, gating session creation, and OpenID client registration are open questions for Erich.
- **Gate C:** the `ObservationTest` schema waits for Erich's review before the first rule is
  written.

### D-0076 — every requirement names the roles it binds (client testing phase C0)
`touchstone:appliesTo` (catalog vocabulary 0.2.0) names who can break each clause, by role:

| Role | Requirements |
|---|---:|
| `Server` | 223 |
| `Client` | 75 |
| `AuthorizationServer` | 26 |
| `IdentityProvider` | 16 |
| `Receiver` | 4 |
| `Specification` | 2 |

A clause binding several roles names each one, and counts in each row above. 39 bind both servers
and clients, for example "servers and clients SHOULD use conditional requests". 248 of the 296 bind
a server or an authorization server; 48 bind neither.

**Deviation from CLIENT-TESTING.md as first written.** It proposed one value per requirement with
"mixed" for clauses binding several roles. Listing each role says which ones, and a filter on one
role then finds every clause that binds it. Two values the brief lacked are added:
- `IdentityProvider` covers OpenID Providers and SAML identity providers alike;
- `Specification` covers `authn-suite-token-type-uri` and
  `notification-suite-subscription-type-identifier`, which oblige suites, not implementations.

**How a clause was assigned.**
- A clause that defines a message binds whoever produces the message:
  - the ID Token and SAML assertion clauses bind the identity provider;
  - the CID suite's JWT clauses bind the client, which issues that credential for itself;
  - the core credential data model binds both the identity provider and the client;
  - subscription request, access request and grant, query and token request clauses bind the
    client. Where the server must also support or enforce the clause, it binds the server too.
- A clause that validates or refuses binds the verifier:
  - the suites' validation clauses bind the authorization server;
  - the webhook verification steps bind the receiver. Two of those steps also constrain what the
    server publishes, so they bind it as well.
- The curation file of the core draft carries the roles of its generated entries.
  `emit_candidates.py` refuses an entry without them, because only a reviewer can tell. The
  regenerated file differs from the old one only by the new lines.

**The lint** (`lint_definitions.py`) now checks two things:
- every catalog requirement names roles from the vocabulary;
- every test that cites requirements cites one binding a `Server` or `AuthorizationServer`.

A negative test may instead rest on a `Client` or `IdentityProvider` clause: it forges that
party's message, and refusing the message is what it checks. Nine tests do so:
- three subscription refusals;
- six refusals of malformed credentials.

No core clause explicitly obliges a server to refuse a malformed subscription; that may be worth
raising with the working group. One validation test cited only a `Specification` clause:
`authz-metadata-subject-token-types-are-uris` now also cites
`authz-metadata-subject-token-types`, the authorization server's clause for the metadata member
it checks.

**Coverage counts server-side requirements only:** 225 of 248 are cited. That applies to:
- `touchstone coverage`, which also says how many it left out;
- the MCP `coverage` tool, which returns them as `notCounted`;
- every report, since the HTML, JSON, Markdown and PDF reports share one model.

A report still lists a requirement of another role when one of its tests cites it, so the test's
link resolves, but that row is not counted in coverage. A requirement with no roles, from an older
or a fixture catalog, counts as server-side.

**Elsewhere:**
- MCP `list_requirements` gains a `role` filter, and requirement summaries and details carry
  `appliesTo`.
- `definitions/COVERAGE.md` gains section 4: the requirement counts by role, and the 79 client and
  receiver requirements, each with the server tests that already cite it. That generated list
  replaces the hand-made inventory in CLIENT-TESTING.md section 11. Checking §11 against the tags
  showed one mistake: `access-endpoints-jsonld-payloads` binds servers, so the client row now
  cites `access-jsonld-context-lws-v1`.

Drafted by an agent; waits on branch `catalog/conformance-classes`.

### D-0077 — client sessions (phase C1): a mountable reference deployment, legal traps, a recorded traffic log
The new module `harness-clients` is the client-session service of CLIENT-TESTING.md. It is plain
embedded Jetty and depends on `harness-fixtures`. Each session is a reference storage and
authorization server of its own under `{base}/s/{sid}/`, with the session API, a session page
and a traffic log. Phase C1's acceptance holds: `curl` with a session token creates, lists and
deletes, and the log shows each exchange redacted and annotated.

**The reference servers mount.**
- `RefLwsServer.mounted(storageUri, as, owner, traps)` and `RefAuthorizationServer.mounted(issuer)`
  build servers without a Jetty server of their own; `handler()` serves them inside another.
- A mounted storage builds its URLs from its public URI, not from the request, so it works
  behind a reverse proxy.
- A mounted authorization server's issuer has a path, so its metadata is where RFC 8414 section
  3.1 puts it: `/.well-known/lws-configuration` followed by that path.
- `TokenValidator` takes the authorization server's keys in process.
- The standalone servers and the self-test are unchanged.

**Containment is no longer read from paths.** A stored resource records its container, so:
- `rel="up"`, deletion and subscription topics work for URLs that do not nest;
- a topic covers a resource when it is one of the resource's ancestors, not a prefix of its URL;
- topic and search lookups map a URI to a path through the storage's base.

**Traps** (`Traps`, CLIENT-TESTING.md section 6.1) are off by default:
- opaque page URLs;
- flat resource URLs;
- opaque linkset URLs;
- PUT only on text, JSON, XML and RDF media types;
- a decoy, listed first in the root so that a client reading one page meets it;
- an index lag.

A new self-test scenario, `TRAPPED`, runs every definition against a secured deployment with all
traps set and a 1-second lag. All 203 pass, which is what shows the traps are legal.

**The trapped self-test found a definition that assumed nested URIs.**
- `type-search-content-location-protected` found alice's search result by her test
  container's path in the result's id, and checked bob's answer for that path.
- With flat URLs neither works, and the test went inapplicable after a minute of polling.
- It now gives her resource a type whose fragment, `#ContentLocationProtectedSecret`, appears
  nowhere else. A precondition requires her result to carry that type (lws10-index: "each item
  ... MUST carry at least the matched resource's id and its type"), and the check looks for the
  fragment in bob's answer.
- It still fails against the broken storage.

**One change to the reference's behaviour:** every read now advertises the methods the resource
supports in `Allow`, and for a data resource the patch format in `Accept-Patch`. That is the
core MUST that servers "use standard HTTP headers to advertise their capabilities", and it is
what a client is told to check. No definition's outcome changed. The class comment's claim that
deliveries are unsigned and never retried, stale since D-0066 and D-0070, is corrected.

**The traffic log.**
- The storage marks each request with what it addressed and whose valid token it carried.
- The service records every request to a session's storage and authorization server, with:
  - its answer, the response body kept up to 64 KiB;
  - how the token was presented, and its fingerprint (the first twelve hex digits of its
    SHA-256);
  - what the URL last advertised.
- Credential headers, `access_token` in a query, and the credential fields of token requests and
  responses are fingerprinted, never kept.
- The URL ledger learns what each answer hands out:
  - the URLs in `Location`, `Content-Location` and `Link`;
  - a challenge's `as_uri`, with the metadata URL RFC 8414 derives from it;
  - the session URLs in the JSON the server generates.

  A request outside the ledger is marked built by the client. CORS preflights are answered and
  recorded.

**Sessions.**
- The id is 96 random bits, and public.
- The key is 256 random bits, shown once and stored as a SHA-256 hash, compared in constant time.
- The session page reads the key from its URL's fragment, which never reaches the server or a
  Referer, and calls the API with it. It is served with a strict Content Security Policy and
  writes what clients sent only as text.
- The bounds are those of section 8.2, with defaults in `ClientLabConfig`.
- Notifications are not delivered from a session (`deliverOnlyTo(uri -> false)`) until phase C5
  brings the outbound guard.
- Identity documents and the session OpenID Provider are phase C4. Until then a client
  authenticates with the tokens the session hands out.

Drafted by an agent; waits on branch `clients/c1-sessions`.

### D-0078 — client rules: format 0.8.0 adds `ObservationTest` (proposed, Gate C)
Phase C2 starts at Gate C (D-0075): the format for client rules waits for Erich's review
before the first rule is written. Format 0.8.0 is that format. It is proposed, not frozen.

**What is proposed:**
- `ObservationTest`, a third kind of manifest entry, in the schema (`$id …/0-8-0`), the
  context and the vocabulary;
- `definitions/OBSERVATION.md`, the contract for judging rules: the exchange, the recorder's
  annotations, conditions, how trials are selected, outcomes and EARL.

Nothing a 0.7.0 definition relies on changes. The server engine accepts `0-8-0` and never
meets a client rule, because the server root manifest does not include `clients/`.

**A rule is two conditions on one exchange.** `observe` selects the trials and `expect`
judges each one, and both use one vocabulary:
- the request's own terms, `contentType`, `linkHeaders`, `otherHeaders`, `bodyMatches` and
  `json`, reused from the response vocabulary and applied to the request;
- `statusCode`, for the session's answer;
- the recorder's annotations;
- `anyOf`, for alternatives.

`after` expresses "the next X after Y". There are no variables and no captures, so a rule is
a plain predicate on exchanges and reads the same in the traffic log as in its definition.

**The cleverness lives in the recorder** (CLIENT-TESTING.md section 4.3). Annotations are
the facts only the server knows, computed and tested in one place:
- `server` and `role`: what the request addressed;
- `issued`, `builtBy` and `builtFromRole`: whether the session handed the URL out, and if not,
  which handed-out URL the client built it from, by query or by path;
- `presentation`: where the request carried a credential;
- `methodAdvertised`, `patchFormatAdvertised` and `queryFormatAdvertised`: what the URL
  advertised before the request.

Their values are plain strings, not vocabulary terms. Roles such as `container` would
otherwise collide with the traits of the same name.

**The format was tried on the C2 rules before review.** Twenty-five draft rules, 18 MUST, 6
SHOULD and 1 MAY, cover every C2 row of CLIENT-TESTING.md section 11. They exist to test the
format and are not committed, because of the gate; section 11 lists them. They pass the
YAML-LD, schema and JSON-LD export checks. Seventeen broken copies were all rejected,
including a rule with `steps`, `after` inside `expect`, an unknown role and an `anyOf` of one.

**Seven defaults were chosen. Each is open at Gate C.**
1. **`client-no-assumed-methods-405-415` is read as being about linksets,** where the clause
   sits: the metadata section's modifiability considerations. The session's linksets refuse
   PUT, so the rules bite there. Read generally, the clause would also cover data resources,
   where the trap that refuses PUT on binary resources (D-0077) would back it.
2. **A rule takes the level of the obligation it observes,** not that of the clause it
   cites. The client halves of two MUST-level clauses are SHOULDs: not assuming methods, and
   conditional linkset writes. The lint allows a rule weaker than its requirement, never a
   stronger one.
3. **The "authenticated POST" of `subscription-create-post-lws-json` is not judged per
   request.** Discovery works by trying without a token and being challenged.
4. **Access documents get one rule per property,** eleven in all, so each failure cites its
   own clause. The optional members (target, constraint, inbox) are judged only in documents
   that have them. A client that never sends one sees *untested*, not a vacuous pass.
5. **MAY rules are information.** One is proposed: a conditional DELETE. Two MAY rows of
   section 11 get no rule:
   - `prefer-link-relations-filtering`: the draft leaves its syntax open, so nothing can be
     checked;
   - `client-415-accept-query`: while the session accepts only the baseline format, it
     cannot be told apart from `client-query-baseline-after-415`.
6. **`presentation` is a set.** A token in both the header and the query string fails, as
   RFC 6750 section 2 allows one method per request.
7. **Deferred to phase C3, as a later format version:**
   - tasks and faults: `task`, `arm` and a `fault` annotation;
   - `followedBy`, for an absence within a window, which "no blind retry" needs.

   Each will get its own entry, as additions to a frozen format do.

**After the freeze,** in order:
1. the loader and lint for `ObservationTest` in harness-core;
2. the recorder's new annotations;
3. the rule evaluator in harness-clients;
4. the rules;
5. `RefLwsClient` and its first twins, in `ClientRulesSelfTest`.

The documentation pages that say "format 0.7.0, frozen" change when 0.8.0 is frozen.

Drafted by an agent; waits on branch `clients/c2-rules`, which is stacked on
`clients/c1-sessions`.

### D-0079 — Gate C closed: format 0.8.0 is frozen, with the seven defaults accepted
Erich approved the proposal of D-0078 on 2026-10-05. The freeze covers the schema
(`$id …/0-8-0`), `context.jsonld`, `vocab.yamlld`, `EXECUTION.md` and the new
`OBSERVATION.md`. The seven defaults D-0078 left open are accepted as written:
1. `client-no-assumed-methods-405-415` is about linksets;
2. a rule takes the level of the obligation it observes;
3. the subscription POST's authentication is not judged per request;
4. access documents get one rule per property;
5. MAY rules are information, and two MAY rows get no rule;
6. `presentation` is a set;
7. tasks, faults and `followedBy` come with phase C3, as a later format version.

**One clarification at the freeze.** The proposal's `OBSERVATION.md` section 3 said request
bodies "are kept whole". Rules do judge them whole, as each exchange is recorded, but the
traffic log keeps only the first 64 KiB, as it did in phase C1. Section 3 now says both.

A later change to any of the five files bumps the schema `$id` and needs its own entry, as
before. Adding, correcting or retiring a client rule is content, not format.

### D-0080 — client rules (phase C2): 25 rules, judged as each exchange is recorded, proven by a reference client and 25 twins
Phase C2 is built. Its acceptance criterion was that every C2 rule passes for the reference
client and fails for its twin. It holds for all 25 rules.

**The rules** are the 25 of D-0078, unchanged, in `definitions/lws10/clients/` (core,
notifications, index). `COVERAGE.md` lists them in a new section 5. Its role table gains a
column of the requirements a client rule cites: 32 of the 79 that bind a client or a receiver.

**harness-core** gains client-rule loading, and the matching it shares with the engine:
- **`DefinitionLoader.loadClientRules`** reads `lws10/clients/` through the same YAML, schema
  and JSON-LD checks, then the lint of `OBSERVATION.md` section 2 (`ClientRuleLint`). It loads
  the server tests too, because names are unique across both. The server loader still refuses
  a client rule in a server manifest.
- **`Matching`** is a public facade over the response checks. The status, Link and header
  checks moved out of `Evaluator` into `MessageChecks`, which both use. A term therefore means
  the same on a client's request as on a server's response, with one implementation.

**harness-clients** now depends on harness-core, as CLIENT-TESTING.md section 4.1 planned:
- **The recorder** computes the rest of `OBSERVATION.md` section 4:
  - `server`;
  - `builtBy`, `builtFrom` and `builtFromRole`. The ledger keeps the order URLs were handed out
    in, and the role of each URL's latest exchange.
  - `presentation`, now a set. A token the session issued is found anywhere: in another header
    or a query parameter. The session keeps its tokens in memory, those of its API and those
    its token endpoint answers with.
  - the three `…Advertised` booleans. A 415 now advertises, as a 405 already did, since it
    carries `Accept-Patch` or `Accept-Query`.
- **`Judge`** applies the rules to each exchange under the log's lock, in the log's order, with
  `Conditions` evaluating each condition. Each exchange in the log carries the verdicts of the
  rules it was a trial of.
- **The session API** gains `GET …/results` (each rule's outcome, trials, first failure and
  guidance, and the verdict) and `POST …/reset`.
- **The session page** shows the rules and their evidence, and a Rules column in the traffic
  log.
- **The launcher** takes `--definitions` and `--catalog`, and exits 2 if a rule fails its
  checks.

**Some linksets now accept PUT, in sessions only.** The session's linksets all refused PUT.
That left `client-linkset-put-only-when-advertised` with no way to pass: its only possible
trials were failures, so a conformant client could only ever be *untested*. In a session, a data
resource's linkset now accepts PUT and lists it in `Allow`, while a container's refuses it. A
client therefore cannot assume either way.

The draft makes PUT on a linkset optional in so many words ("If advertised in the Allow
header, a client MAY replace the entire linkset"). It is a switch of its own on
`RefLwsServer`, `linksetPutOnDataResources`, not one of the `Traps`. The trapped server
self-test leaves it off, because `linkset-put-405-when-unsupported` needs a data resource's
linkset that refuses PUT, and would otherwise be inapplicable.

**The proof.**
- **`RefLwsClient`** (`harness-fixtures`) is a scripted client on the JDK `HttpClient`. It
  reads before it writes, makes its writes conditional, follows the links it is given,
  composes access documents and a subscription as the drafts define them, and retries a
  refused search in the baseline format.
- **Its `Flaw`s** make 25 twins, one per rule, each getting exactly one thing wrong.
- **`ClientRulesSelfTest`** runs each in a session of its own:
  - the reference passes all 25 rules, none of them *untested*, and the verdict reads "no MUST
    failure in 18 MUST rules exercised, of 18 that apply";
  - every twin fails exactly the rule aimed at it.

  The evidence was read, not only the outcomes, to confirm each twin fails for the reason it
  exists. For example, the page builder fails at `?page=2` on "issued: expected true, was
  false".
- **Checks:** 12 new schema controls for client rules are all rejected, and the Python lint
  enforces section 2.

**Not yet:**
- tasks and faults, phase C3;
- the EARL and JUnit XML forms of the results, and choosing areas out of scope when a session
  starts, phase C6 (the judge already makes such rules *inapplicable*);
- clearer evidence for a quantified JSON expectation (`every`, `some`, `none`). It shows the
  whole nested list rather than the member that failed, which is enough for a log but not for
  the page that phase C6 builds.

Drafted by an agent; waits on branch `clients/c2-rules`.

### D-0081 — client tasks and faults (phase C3), and format 0.9.0
Phase C3 is built. Its acceptance criterion, that every C3 rule discriminates in the self-test,
holds: the reference client passes all five, and each of the five C3 twins fails exactly the
rules aimed at it. The 25 rules of phase C2 still discriminate as before.

**Format 0.9.0** adds three things to client rules and changes nothing a 0.8.0 rule relies on:
- **`task`**, with a `prompt` and an optional `arm`: what the developer is asked to do so the
  rule can be tried (`OBSERVATION.md` section 6.1).
  - A task without `arm` stands for the developer's intent. Each start of it opens a trigger,
    and the first exchange after it that satisfies `observe` is the trial.
  - A task with `arm` arms a fault (section 6.2). The rule still selects its trials with
    `after`, its trigger being the answer the fault produces, so a server that gives that
    answer for its own reasons triggers the rule too.
- **`repeat`**: whether the request has the method, Content-Type and body digest of the
  previous request to the same URL (section 4.6).
- **`containerEmpty`**: whether a container had no members when the request arrived (section
  4.7).

The schema `$id` is `…/0-9-0`. As for 0.4.0 to 0.7.0, the additions are frozen with this
entry, not at a gate. Like the rest of C3, they wait on the branch for review before they
merge.

**Five rules** (`definitions/lws10/clients/`):
- `client-create-container-type-link` (MUST): after the task "create a container", the first
  POST into a container carries `Link: rel="type"` to `lws#Container`;
- `client-delete-container-depth` (MUST): after the task "delete a container with its
  contents", the first DELETE of a container sends `Depth: infinity`, or the container was
  already empty;
- `client-no-repeat-after-405-415` (MUST): after a linkset answers 405 or 415, the client's next
  request to it is not the same request again. This is the visible part of "MUST handle 405 or
  415 gracefully".
- `client-no-blind-retry-of-create` (SHOULD): after a POST to a container gets a 5xx, the next
  request to the container is not the same POST again, so a client that checks the listing
  first passes. The clause also allows unique identifiers. The session cannot see an
  identifier inside a body, and the comment says so.
- `client-restart-after-refused-page` (SHOULD): after a page of search results gets 404 or 410,
  the next request to the search or index service is a fresh QUERY, or the type index again.

**Three faults**, each something a server may legally do (`RefLwsServer.Fault`):
- `methodNotAllowed`: a 405 for a PUT on a linkset that supported the optional PUT;
- `lostCreateResponse`: a create performed, then a 503;
- `pageGone`: a 410 for a page link, as for one that expired, which the index draft allows.

The session API gains `POST …/tasks/{rule}` and `POST …/faults/{fault}`. Its description
lists the faults armed, the results give each rule's task, and the session page shows each
task with a Start button.

**Four faults of the plan were dropped**, and CLIENT-TESTING.md section 6.2 says why:
- **`preconditionFailedOnce`.** All a 412 could judge is that the next write stays
  conditional. `client-put-conditional` already judges that on every PUT. Re-reading after a
  412 is good practice that no clause requires.
- **`unsupportedMediaTypeOnce`.** Refusing JSON Merge Patch on a linkset would break a server
  MUST. Natural 415s still trigger the 405/415 rule.
- **`queryFormat415`.** Refusing the baseline query format would break a server MUST.
- **`tokenExpired`.** It moves to phase C4 with the realm check. Until a client can obtain
  tokens through the session's own OpenID Provider or CID documents, a refresh goes through
  the session API, which is not recorded.

The window-bounded absence check D-0078 deferred (`followedBy`) proved unnecessary. "Not the
same request again", judged on the next request to the target, covers every C3 rule.

**The proof.** `RefLwsClient` gains a `Tasks` callback, which the self-test wires to the
session API, and five flaws:
- a POST without the container link;
- a DELETE without `Depth`;
- resending the refused PUT;
- re-POSTing the lost create at once;
- asking for the refused page again.

The twin that resends a refused PUT also fails `client-linkset-put-only-when-advertised`,
because the 405 told it PUT is not supported. `ClientRulesSelfTest` aims it at both rules.

As for phase C2, the evidence was read, not only the outcomes. The page twin, for example,
fails at `search?…&page=2` on "role: expected typeSearch or typeIndex, was searchPage". The
self-test runs its sessions without index lag, so that a search has a second page at once. The
reference client also tolerates the lag: it asks again, up to five seconds, until the results
have a next page.

Drafted by an agent; waits on branch `clients/c3-tasks`.

### D-0082 — authentication for client sessions (phase C4), and format 0.10.0
Phase C4 is built. Its acceptance criterion holds: the reference client authenticates all three
ways a session offers, and each broken-credential twin fails. The rules of phases C2 and C3 still
discriminate as before.

**Client registration (CLIENT-TESTING.md section 12.3): redirect URIs on the page.** Erich chose
this on 2026-10-05, over client identifiers that resolve to metadata documents. A developer
registers redirect URIs on the session page or with `POST …/clients`, and may choose the
client identifier, an absolute URI; otherwise the session assigns one. Resolvable client
identifiers can come later, if lws10-authn-openid comes to require them.

**What a session now runs** (`harness-fixtures`, `harness-clients`):
- **An OpenID Provider** at `{base}/s/{sid}/op` (`RefOpenIdProvider`). It offers discovery, a
  JWKS, an authorization endpoint with a sign-in form, and a token endpoint, for the
  authorization code flow with PKCE.
  - S256 only, as RFC 9700 recommends.
  - Public clients only.
  - A redirect URI matches exactly, but a loopback one may use any port (RFC 8252 section 7.3).
  - It answers with a 303 carrying `iss` (RFC 9207).
  - Its ES256 ID Tokens name the client in `azp`, and the client and the session's
    authorization server in `aud`, as the OpenID suite asks.
  - alice and bob sign in with passwords the session API gives the key holder. A password is
    needed because the session id is public: without one, anyone who knew it could get a code
    sent to a loopback redirect URI on their own machine.
- **Identity documents** at `{base}/s/{sid}/id/{name}`, served as `application/cid`. Each names
  a P-256 key as a `JsonWebKey` authentication method, and the provider as an `OpenIdProvider`
  service. `GET …/credentials/{name}` gives the private key, a JWK whose `kid` is the
  verification method's URL, and the password.
- **An authorization server that dereferences nothing.** `SubjectTokens` fetched a subject's
  document, the provider's discovery document and its JWKS over HTTP. A client could have made
  the service fetch any URL, against invariant 8.3. The session's server now reads them from
  the session in process (`RefAuthorizationServer.dereferenceOnly`), and refuses any other
  subject, issuer or key as untrusted. The server self-test's authorization server still
  fetches, as before.
- **The fault `tokenExpired`.** The next storage request with a valid token, other than to the
  decoy, is answered 401 with `error="invalid_token"`, and that token is refused from then on.
  A storage refusing a bad token now does so once the target's role is known, so that the
  traffic log says what was addressed. The answer is the same.

**Format 0.10.0** adds, for client rules only, and changes nothing an earlier rule relies on:
- the servers `openidProvider` and `identityHost`;
- the roles `opDiscovery`, `opJwks`, `opAuthorize`, `opToken` and `identityDocument`;
- what the recorder knows of a token request (`OBSERVATION.md` sections 4.9 and 4.10):
  - `credentialSource`: `selfIssued`, `openidProvider`, `authorizationServer` or `other`;
  - the credential's JWT header and claims, which the new condition `credential` judges
    with `json` expectations, as the server tests' `jwt` does;
  - `audienceIncludesAs` and `identifiersAgree`, which compare values no rule could name
    without variables: the session's own issuer, and three claims with each other;
  - `realmContainsRequest`: the realm the request asks a token for contains the URL of the
    latest request a 401 named that realm for;
- the condition `form`, `json` expectations on a form body's parameters;
- the fault `tokenExpired`.

The schema `$id` is `…/0-10-0`. As for 0.9.0, the additions are frozen with this entry, and
like the rest of C4 they wait on the branch for review before they merge.

**What "self-issued" means.** The CID rules must not judge an ID Token, whose claims are the
provider's business, nor be dodged by a credential that breaks the very claim they check. So
the recorder classifies credentials by what it knows, not by the token type the client
declares:
- an ID Token the session's provider issued, matched by value;
- an access token the session issued;
- otherwise, a JWT whose `kid`, `iss`, `sub` or `client_id` names one of the session's
  identities.

A credential without `sub` is still self-issued by its `iss` or `kid`, and fails only the `sub`
rule.

**Fourteen rules** (`definitions/lws10/clients/authentication.yamlld`, area `authentication`;
CLIENT-TESTING.md section 11), thirteen of them MUST:
- the token exchange's `resource` and `subject_token`;
- the realm check;
- the CID suite's token type, signature (`alg` not `none`), and claims: `sub`, `iss`,
  `client_id`, their agreement, `aud` naming the authorization server, `exp` and `iat`;
- the core draft's recommended audience restriction (SHOULD);
- the OpenID suite's token type.

**The realm check needs a trap and a fault.** A client must check that "the URI of the
originating request is logically contained within the realm" before it acts on a challenge.
- A client that checks does nothing visible: it leaves the decoy alone.
- A client that does not check asks for a token for the decoy's realm.

So the rule's trial is the next token request after any storage 401, and a client passes when
the realm it asks for contains the URL that 401 answered. Its task arms `tokenExpired`, so that
a client which already has a token gets a reason to ask for a new one after meeting the decoy.
A client that never asks again after the decoy stays untested, not passed.

**No rule for `token-type-saml2`.** A session has no SAML identity provider, so no client can
present an assertion it would accept. The ID Token's own claims bind the OpenID Provider, not
the client, so no rule judges them either.

**The proof.**
- `RefLwsClient` finds the authorization server from the storage's 401, as the core draft
  says, and checks the realm before it authenticates. It authenticates three ways:
  - alice starts with the session's token;
  - when that token "expires", she signs a credential with her key;
  - bob signs in at his provider, which his identity document names, on the provider's own
    form.
- It has fourteen new flaws. Ten break a credential or its declared type; the others leave out
  `resource`, send the credential as `assertion`, or ask for a token for the decoy's realm. A
  twin makes its mistake once, then authenticates properly, so the rest of its script runs as
  the reference does.
- `ClientRulesSelfTest`: the reference passes all 44 rules ("no MUST failure in 34 MUST rules
  exercised, of 34 that apply"), and each of the 44 twins fails exactly the rules aimed at it.

The evidence was read, not only the outcomes:
- the unsigned twin fails on `alg` `"none"`;
- the twin whose `client_id` differs fails `identifiersAgree`, false;
- the foreign-realm twin fails `realmContainsRequest`, false, at its token request after the
  decoy.

A traffic log was checked as well: no password, code, private key or raw token appears in it.

`ClientLabTest` covers the rest: registration's checks, the sign-in's refusals (an unknown
client or redirect URI gets a page, never a redirect), single-use codes, the ID Token's claims,
the authorization server refusing a subject outside the session, and an expired token staying
refused.

A small fix rides along. A check on a credential-bearing member recorded its expected value
"a value at /subject_token" as `[REDACTED]`, which hid a presence check behind a redaction. The
expected value now reads as it is, in server reports too.

Drafted by an agent; waits on branch `clients/c4-authentication`.

### D-0083 — notifications for client sessions (phase C5), and format 0.11.0
Phase C5 is built. Its acceptance criterion holds: the self-test's reference inbox refuses every
forgery and acknowledges every genuine notification, and a twin that accepts everything fails.
The rules of phases C2 to C4 still discriminate as before.

**Deliveries leave the service only through the outbound guard** (CLIENT-TESTING.md section 8.3,
`Outbound`).
- `RefLwsServer` now hands each signed notification to a `Courier`. A standalone storage still
  sends it with the JDK client; a session's courier guards, sends, records and judges it.
- The session sends with Jetty's HTTP client, whose version jetty-bom already manages. Its
  address resolver filters the addresses the client connects to, so the check is made on what
  is connected, not on an earlier lookup, and DNS rebinding gains nothing.
- Only `https` URLs pass, to public unicast addresses. Excluded: loopback, RFC 1918,
  link-local with the cloud metadata address, CGNAT, unique local, multicast, reserved and
  documentation ranges, and the IPv6 prefixes that embed an IPv4 address.
- Redirects are not followed and no cookie is kept. Jetty's protocol handlers are removed: its
  authentication handler failed a 401 that carried no `WWW-Authenticate`, which is how an inbox
  refuses a forgery, and turned the inbox's answer into no answer.
- Each delivery is bounded: ten seconds, 64 KiB of answer kept, 500 per session.
- `--allow-private-inboxes` lifts the scheme and address checks, for local development and the
  self-test only.

**Format 0.11.0** adds, for client rules only, and changes nothing an earlier rule relies on:
- **deliveries as exchanges** (`OBSERVATION.md` section 3): the session's POST to an inbox and
  the inbox's answer, with the role `delivery` and no server. `statusCode` is the inbox's
  status, and 0 when nothing answered;
- `deliverySignature`: `genuine`, or the forgery a delivery carries;
- `inboxShared`: whether a subscription request names an inbox a subscription already
  delivers to;
- the role `keyDocument`, and four forgery faults;
- **a task that arms a fault may select its trials by `observe` alone.** In 0.9.0 such a rule
  needed `after`, its trigger the fault's answer. A forged notification is itself the trial,
  which `deliverySignature` identifies; `RuleDefinition.taskTriggered` now leaves rules whose
  task arms a fault to `observe`.

The schema `$id` is `…/0-11-0`. As for 0.9.0 and 0.10.0, the additions are frozen with this
entry, and like the rest of C5 they wait on the branch for review.

**The forgeries are attacks, not server behaviour.** OBSERVATION.md section 6.2 said every fault
is something a server may legally do. That still holds for the first four; the forgeries are what
an attacker sends, which the inbox must withstand. Each targets one step of the webhook suite's
section 5.2, so that each has a twin that skips exactly that step:
- `forgedUnpublishedKey`: signed with a key the storage description does not publish, under the
  published key's keyid (step 5, the signature);
- `forgedAlteredBody`: altered after signing, its Content-Digest the signed one. The signature
  covers the body only through content-digest (RFC 9421 section 7.2.8), so verifying it
  includes checking the digest (RFC 9530);
- `forgedKeyidWithoutFragment`: signed with the published key, but the keyid is the storage URL
  alone (step 1). A lenient inbox that then takes the description's only key accepts it;
- `forgedForeignKeyDocument`: signed with the key of a document under the storage, at
  `{storage}_t/keys`, whose id is the storage's, not its own URL's (step 3). Anyone who can
  write a resource under a storage could publish one.

**The plan's stale `created` was dropped.** Checking `created` against a clock-skew window is
encouraged only in the webhook suite's non-normative security considerations, so a rule would
cite no clause.

**Six rules**, in `notifications.yamlld`:
- **four MUST**, one per forgery: the inbox does not answer it with a 2xx, since "a 2xx response
  indicates successful receipt";
- **one SHOULD**, citing `receiver-verification-steps`: a genuine notification gets a 2xx. It is
  only a SHOULD because an inbox may refuse a genuine notification for reasons of its own, such
  as a 410 to end a subscription;
- **one MAY**, `per-subscription-inbox-urls`: each subscription's inbox is its own. It is
  informational.

`client-no-blind-retry-of-create` now observes the storage only. Without that, a delivery the
session retried after an inbox's 5xx would have counted as the client re-sending a create.

**A gap in the webhook suite.** Section 5.2 never ties the keyid to the storage the inbox
subscribed to, or to the notification's `storage`. A notification signed with a key from any
storage's own, self-consistent description passes all five steps. No rule can require more than
the steps do, so CLIENT-TESTING.md section 12.4 takes this to the working group.

**The proof.** `RefInbox`, in `harness-fixtures`, verifies as section 5.2 says. It was written
apart from the storage's signer and from harness-core's verifier, so that a bug in either shows.
`RefLwsClient` now:
- subscribes twice, each subscription with its own inbox;
- starts the four forgery tasks, creating a note after each;
- waits for each notification.

Seven more twins:
- four inboxes that each skip one check;
- one that accepts everything, aimed at all four forgery rules;
- one that refuses everything;
- a client that gives both subscriptions one inbox.

`ClientRulesSelfTest` waits until no delivery is in flight before it reads results. The reference
passes all 50 rules ("no MUST failure in 38 MUST rules exercised, of 38 that apply"), and each of
the 51 twins fails exactly the rules aimed at it.

The evidence was read. The digest twin, for example, fails `client-inbox-refuses-altered-body`
on "statusCode: expected 3xx or 4xx or 5xx, was 204". The log shows each forged delivery once,
with the inbox's 401 and its reason. `OutboundTest` covers the address ranges, the https rule, a
private address refused at connect time, a redirect not followed, and a 401 kept. `ClientLabTest`
records a refused http inbox and a loopback name, each with status 0 and the reason.

Drafted by an agent; waits on branch `clients/c5-notifications`.

### D-0084 — the page and reports for client sessions (phase C6), and where the service runs

**2026-10-05.** Phase C6 of CLIENT-TESTING.md: the session page with guidance, the EARL, JUnit
XML and JSON exports, the docs-site page "Testing a client", and deployment. Erich settled
section 12's two open questions:
- **Hosting (§12.1): vulcan.** The service runs there as its own process and system user,
  `touchstone`, behind the nginx in front of Halcyon, at `/touchstone/clients/`. It never talks
  to Halcyon, so section 8.6's separation holds. ebremer.com has 3 GB for everything and shares
  Apache with regalbait.
- **Session creation (§12.2): open and rate-limited**, as phase C1 built it. A sign-in can come
  later if the service is abused.

The pilot with real clients waits for Erich to choose them.

**The developer names the client.** `POST /sessions` takes an optional body, which
`PATCH /sessions/{sid}` can change later:
- `clientUnderTest`: a name, version and homepage, the subject of the EARL report;
- `areas`: the areas in scope. A rule of an area left out is *inapplicable*, and judges nothing
  while it is out.

The body is untrusted input, checked whole before anything applies. The name is at most 100
characters and the version 50, neither with a control character. The homepage is an absolute
http or https URL without user information or characters a Turtle IRI cannot hold. An unknown
member is refused. The settings are checked before the session counts against the address's
limit, so a typo does not cost one of its ten sessions.

**The exports** come from one results document, so they cannot disagree.
`results?format=json|earl|junit` names each for saving. EARL and JUnit XML reuse harness-core's
writers, which server runs use, so a client report has the shape of a server report. Each rule
becomes a `TestResult`:
- its id is the rule's (`clients/core#…`), so the EARL test is the rule's IRI;
- its first failing trial is the step that failed, with the term, the expected value, the
  actual one, and the exchange's number, method, URL and status;
- an *untested* rule's reason names its task, if it has one.

`EarlReport` gained a subject and a mode. A server run still asserts about the target's storage
in `earl:automatic`. A client session asserts about the client in `earl:semiAuto`, as
OBSERVATION.md section 8 says. The subject is a `doap:Project` with `doap:name`, a `doap:release`
with its `doap:revision`, and `doap:homepage`. Its IRI is the homepage when there is one, else a
blank node. A session with no name has its own URL as the subject.

Two changes reach server reports too:
- **`earl:info`.** A result that did not pass says why. It is the failure's description, the
  same text as the JUnit failure message, or the reason a test was inapplicable or untested. The
  WG's implementation reports can show it.
- **No "(0 ms)".** `Results.describe` leaves out a duration of 0, since a rule's result gathers
  trials over a session and has none.

**The results say more:**
- each rule's `source`, the specification links its definition cites, so a failure links to its
  clause;
- the evidence's `status`;
- `clientUnderTest`, `areas`, `since` (the session's start or its latest reset) and the
  harness's name and version.

A reset now also restarts `since`, the date of the EARL results and the JUnit timestamp.

**The page.**
- The start page takes the client's name, version, homepage and areas, explains the five steps
  from starting a session to exporting, and shows the CI call.
- The session page opens with the same steps as a getting-started guide, its in-page links
  scrolling without touching the address, whose fragment holds the key. Then come:
  - *Your client*, to change the settings;
  - a **checklist**: the ten rules with tasks, grouped by area, each with its fault named and its
    outcome;
  - **the rules, grouped by area** and filtered by outcome, each with its requirements and
    specification links. A failure's exchange is a button that opens it in the traffic log;
  - *Export*, three buttons and the curl calls;
  - the traffic log, and *End the session*.
- The rule rows are built once and updated in place, so the 2-second poll no longer rebuilds the
  table under the developer's cursor, and status messages stay up for eight seconds before the
  poll's "live" replaces them.
- A read-only share link (section 3, item 6) was left out: an export does that job for now.

**Bounds for a public service** (section 8.2):
- **The log is bounded by size, not only count.** It keeps 5,000 exchanges, and 8 KiB of body text
  each on average, about 40 million characters; the oldest go first, but never the latest. A
  session's worst case was 5,000 exchanges of 128 KiB of text each.
- **The URL ledger is bounded.** It remembers at most 10,000 URLs in each of its maps. A client
  requesting made-up URLs at the rate limit for a day could otherwise grow them by millions. A
  real session's storage hands out far fewer.

**The docs.** `docs/testing-a-client.md` walks a client developer through a session, the three
ways to authenticate, the traps, the checklist and faults, the results, notifications, the
exports, CI and running the service. The docs home links it, and the harness-clients README
documents the settings, `PATCH` and the exports.

**The proof.** `ClientLabTest` adds a test of the settings and exports:
- seven bad settings, each refused with `400`;
- settings that apply, and areas that make rules inapplicable;
- a failure with its status and specification link;
- the JSON export's file name;
- EARL that Jena parses back: one assertion per rule, all `earl:semiAuto`, the client by its
  homepage with its `doap:name`, and the failure's outcome and `earl:info`;
- JUnit XML with one case per rule and the failure under `clients/core`;
- `PATCH`, a refused `PATCH`, and a reset that moves `since`.

None of the exports holds the token. `RecorderTest` covers both new bounds, and `EarlReportTest`
the subject, the mode and `earl:info`.

**"Done when" was walked in a browser.** The unit tests run no JavaScript, which is how phase
C4's page shipped stuck on "Loading…". A puppeteer script drove Firefox through what a newcomer
does:
- names a client and leaves notifications out on the start page;
- takes alice's token from the session page;
- sends three requests, one with the token in the query string;
- filters the rules to failures, opens a failure's exchange, starts a task;
- downloads EARL, JUnit XML and JSON.

There was no script error, and the address kept its key throughout. The walk found the status
line's messages overwritten by the poll within two seconds, which is fixed.

**Deployed on vulcan, 2026-10-05**, from this branch, at
`https://vulcan.bmi.stonybrook.edu/touchstone/clients/`. Our deploy repository records the
details; outside it, these points matter:
- the service runs as its own system user under systemd, sandboxed, with an 8 GB heap. 100
  sessions at their bounds need about 6 GB;
- nginx forwards the base path and `/.well-known/lws-configuration/touchstone/clients/`, each
  with `^~` ahead of Halcyon's `/`;
- nginx *replaces* `X-Forwarded-For` with the connection's address. The service takes the
  header's first entry as the client's address, so an appended header would let anyone dodge
  the per-address limit;
- Halcyon answered byte for byte as before the change.

Against the public service:
- `RefLwsClient`, authenticating all three ways through the proxy, gets "no MUST failure in 34
  MUST rules exercised, of 38 that apply". The other four MUST rules, and the inbox SHOULD, judge
  the inbox, and stay untested: its inbox is on `http://127.0.0.1`, which the guard refuses. The
  log holds 21 deliveries with status 0 and "an inbox URL must use https";
- the Firefox walk passes as it did locally;
- a browser preflight gets the session's own CORS answer.

Drafted by an agent; waits on branch `clients/c6-reports`.

### D-0085 — proxy mode and the read-only MCP tools for client sessions (phase C7)

**2026-10-05.** Phase C7 of CLIENT-TESTING.md. Erich chose the front-door design for proxy mode,
and to run it locally and in tests only.

**Why a front-door proxy.** The plan's sketch put the proxy in front of an existing deployment.
That proxy would have to rewrite the server's URLs to its own, and authentication breaks:
- **The realm.** If the proxy rewrites the challenge's `realm`, the server's authorization
  server refuses a token for it. If it leaves it alone, the realm does not contain the URL the
  client was refused, so a conformant client, by `client-token-for-containing-realm`, asks for
  no token at all.
- **CID credentials.** A self-issued credential's `aud` is signed, so the proxy cannot rewrite
  it.
- **Accounts.** A developer would also need an account that server accepts.

So a proxy target is deployed behind the service, configured with `{base}/p/{id}/` as the
start of its public URLs, and nothing is rewritten. The service forwards that prefix to the
target's `proxy.backend`, and the authorization server's metadata path unchanged to the
backend's origin. A target's URLs are its own, not a session's, so one session holds a target at
a time; another gets 409. With no holder, the target's URLs answer 503 and forward nothing.

**Where.** Proxy targets come from a target registry passed with `--proxy-targets`, never from
a developer (DESIGN.md §7.1). Each is checked as it loads:
- its id is a simple name;
- its `baseUrl`, the storage as clients see it, lies under its prefix;
- its `proxy.backend` is an http(s) URL ending in a slash.

The public service on vulcan registers none: a stranger's session should not reach a real
server.

**Roles are inferred.** The session's own storage tells the recorder each URL's role; a real
server does not. `ProxySession` reads it from what the server handed out, by the order
OBSERVATION.md section 11 sets:
1. the endpoints the storage description and the authorization server's metadata name, and what
   their services created;
2. linksets, and pages, which are search pages when a search gave them;
3. for a 2xx, a POST is to a container, and a type link or a CID media type says the rest;
4. a 404 or 410 addresses nothing;
5. the storage's root is its description or the root container, by `Accept`;
6. otherwise, the URL's earlier role.

The self-test compares this with the reference server's own roles, request by request, and
they agree. It caught two mistakes first:
- a POST's 201 carries the *new* resource's type link, which made the container a data resource;
- the root URL's role was taken from an earlier description request. The browser walk found
  this one, and a test now covers it.

**What a proxy session judges.** A rule is inapplicable in a proxy session when any of these
holds:
- its conditions use a fact only the session's own servers can compute: `credentialSource`,
  `credential`, `audienceIncludesAs`, `identifiersAgree`, `deliverySignature`, `inboxShared` or
  `containerEmpty`;
- it observes a role only they have: deliveries, the decoy, the key document, identity documents,
  or the OpenID Provider;
- its task arms a fault the proxy cannot inject.

That is 18 of the 50 rules, decided from the definitions, not listed by hand. The results give
such a rule `"inapplicableBecause": "proxy"`, and starting its task gets 409, not a silent 204.
`realmContainsRequest` still applies, since it needs only the challenges the recorder saw; the
other token-request facts are left null.

**Four faults** are injected by the proxy alone: `methodNotAllowed`, `lostCreateResponse`,
`pageGone` and `tokenExpired`. The 405 lists the linkset's advertised `Allow` without PUT; the
401 carries the server's last realm and `as_uri`. The plan's 412 and 415 faults were dropped in
C3 (D-0081), and stay dropped. A real server delivers its notifications itself, so the forgeries
have no place here.

**The session's own parts.** A proxy session serves no storage or authorization server of its
own, and hands out no tokens. Its identities and OpenID Provider remain, and work if the server
trusts them. A target's optional `proxy.issuer` is added to the audience of the provider's ID
Tokens, since the server's authorization server requires its own issuer there.

**The forwarding** uses Jetty's client:
- redirects are not followed, cookies not kept, content not decoded, and no handler acts on a
  401;
- hop-by-hop headers, `Origin` and the client's own `X-Forwarded-*` are dropped, and the
  service's are set;
- the server's `Access-Control-*` headers are dropped, since the session answers CORS;
- an answer is kept up to 16 MiB, and a server that does not answer gets the client a recorded
  502.

**The MCP tools.** `get_client_session`, `get_client_findings` and `get_client_exchange` read a
session through its API, so a developer's coding agent can read the feedback:
- they never drive the client, start a task, arm a fault or reset results;
- they take the session page's address with its key, but read only sessions of the services
  `touchstone.clients.services` registers, and never repeat the key in an answer or an error;
- `touchstone.clients.session` names a default session, so the key need not pass through the
  agent at all;
- they are marked read-only and idempotent, and open-world, since the service is elsewhere.

**A logging fix.** harness-clients shipped `logback.xml`, which configured every classpath it
landed on. The MCP server's tests, which now have harness-clients on theirs, printed log lines
to the stdio transport's standard output. It is now `touchstone-clients-logback.xml`, which
`ClientLabMain` names, with a `logback-test.xml` for the module's own tests.

**The proof.** `ProxyRulesSelfTest` runs every client through the proxy against a fresh
reference server, owned by the session's alice and trusting the session's identities, with no
traps:
- the reference client passes all 32 rules a proxy session can judge ("no MUST failure in 23
  MUST rules exercised, of 23 that apply"). The other 18 are inapplicable;
- each of the 30 twins whose mistake shows without a trap fails exactly its aimed rules. Two
  twins need a trap: one builds the `?page=2` URL a server without opaque pages really issues,
  and one asks for a token for the decoy's realm;
- a target serves only the session that holds it, a second session is refused, the proxy
  target cannot be changed, a forgery cannot be armed, and a server that is down gets a recorded
  502.

`ProxyTargetsTest` covers the registry's checks and the forwarding URLs.
`ClientSessionToolsTest` reads a live session, its findings and an exchange through the tools,
and finds neither the key nor the client's token in what they return. A browser walk through a
proxy session, from choosing the target on the start page to the judged traffic, had no script
error.

Drafted by an agent; waits on branch `clients/c7-proxy`.

### D-0086 — the 5 October 2026 core draft: JSON Patch replaces JSON Merge Patch
Erich asked for Touchstone to be up to date with the LWS specifications of 5 October 2026.
That day W3C published a new core Working Draft; nothing else moved:

| Document | Latest version on 5 October 2026 | Touchstone was on |
|---|---|---|
| LWS Protocol 1.0 | **WD 5 October 2026** | WD 21 September 2026 |
| Authentication suite: CID | WD 21 September 2026 | the same |
| Authentication suites: OpenID Connect, SAML 2.0 | WD 3 August 2026 | the same |
| Webhook notifications, search and type index | editor's drafts, not on `/TR/` | renders of 2 October, the same text |

`check_published.py` found it (the weekly `Spec drift` job would have, on its next run). The
only w3c/lws-protocol commit after 9b03b32 (28 September, D-0057) is ef02548, PR #255, which
changes three normative blocks of the core draft and its storage description example. Servers
now MUST support and advertise **JSON Patch** (RFC 6902, `application/json-patch+json`) as the
baseline patch format, on data resources and on linksets, where the draft named JSON Merge Patch
and cited RFC 7386, the obsoleted predecessor of RFC 7396. JSON Merge Patch remains an optional
format a server MAY add and then MUST advertise.

**The core catalog moves to WD-lws10-core-20261005.** It still holds 190 requirements with the
same levels. The 188 unchanged blocks keep their entries; the three that changed:
- `patch-json-merge-patch-baseline` and `linkset-accept-patch-advertised` were **Approved
  seeds**. They are retired, and their successors are the Draft entries
  `patch-json-patch-baseline` and `linkset-accept-patch-json-patch`. D-0057's rule decides
  it: a seed keeps Approved when only its words change or a part is deleted, and requiring a
  different format is a different obligation. As in D-0040 and D-0057, the judgement is
  flagged for Erich; promoting either is moving it above the generated marker.
- `linkset-patch-merge-patch` (Draft) is renamed `linkset-patch-json-patch` for what it now
  requires.

Every seed and entry now cites the 5 October draft in `sourceDraft`, as do the definitions'
`source` and `specification` lists; `anchors.json` holds the new snapshot's anchors, which
are the 21 September draft's.

**The definitions test JSON Patch.**
- `patch-merge-patch-baseline` becomes `patch-json-patch-baseline`. A test, a replace, an add, a
  remove and an append with the `-` index exercise the pointer forms a server has to resolve
  and the order operations apply in. It no longer `supersedes` the retired manifest
  `core/patch-merge-patch-baseline`, which tested the old format; COVERAGE.md table 2 says so.
- **New, `patch-json-patch-atomic`** (NegativeTest, MUST): a patch whose second operation is a
  failing `test` is refused with a 4xx, and its first operation must not have applied. RFC
  6902 section 5 and RFC 5789 section 2 require it, and it is what a server applying operations
  one at a time gets wrong while looking correct, as the `null` removal was for merge patch.
- The linkset tests send JSON Patch. `linkset-advertises-patch` expects
  `application/json-patch+json` in `Accept-Patch`. The happy path, `linkset-patch-json-patch`,
  adds a `license` member to `/linkset/0`. The draft does not say which link context object
  is the resource's own, but a non-root resource's link to its parent is part of its metadata,
  so its linkset has one, and the test takes it to be the first. Unlike the merge patch, which
  replaced the whole `linkset` array, this leaves every other link alone. It stays a SHOULD,
  since servers MAY restrict links. `linkset-up-not-redirected` sets `/linkset/0/up`, and
  `linkset-patch-stays-linkset` replaces `/linkset` with a string; both accept refusal or
  acceptance, as before.
- The four index tests that give a resource `describedby` through its linkset add it at
  `/linkset/0/describedby`.
- The client rule `client-linkset-patch-format-advertised` keeps its rule. Its guidance names
  JSON Patch as the format every server accepts.

That is 204 server tests (162 MUST), one more than before; coverage is unchanged at 225 of the
248 requirements that bind a server or an authorization server.

**The reference deployment speaks JSON Patch only.** `RefLwsServer` applies RFC 6902 with RFC
6901 pointers (`JsonPatch`, in harness-fixtures) to a copy of the document and stores it only
when every operation succeeded. It answers:
- 400 for a malformed patch document;
- 409 when the patch does not fit the resource's state (RFC 5789 section 2.2);
- 415 for any other format, or for a data resource whose representation is not JSON;
- 422 for a linkset patch whose result is not a linkset document.

`Accept-Patch` lists `application/json-patch+json` alone. Merge patch, now optional, is not
offered, so a client session still advertises a single format (CLIENT-TESTING.md section
6.1). `RefLwsClient` patches the linkset in JSON Patch; its twin
`LINKSET_PATCH_FORMAT_UNADVERTISED` now sends JSON Merge Patch, which the session does not
list.

Verified:
- `clause_hash.py --check` passes on all six catalogs;
- `check_drift.py` against the 5 October snapshot reports no drift and no dead anchor;
- `check_published.py` reports every catalog current;
- `tools/definitions/check.py` passes 7 of 7;
- `./mvnw install` is green in all five modules (77, 23, 107, 15 and 6 tests). That includes
  `DefinitionsSelfTest`, where the reference deployment passes all 204 definitions but the
  inapplicable single-page pagination test, with and without traps, and `ClientRulesSelfTest`,
  where the merge-patch twin fails exactly its rule.

Drafted by an agent; waits on branch `spec/wd-2026-10-05`.

## 2026-10-07

### D-0087 — the gaps in client coverage: three citations, three rules, a SAML identity provider, and a reason for the rest
Erich asked for the gaps in what client sessions judge to be closed, on a branch for his review.
The catalog tags 79 requirements as binding a `Client` (75) or a `Receiver` (4). The 50 client
rules cited 58 of them: 50 of the 58 MUSTs, 6 of the 8 SHOULDs, 2 of the 13 MAYs. Now 53 rules
cite 64: **56 MUST, 6 SHOULD, 2 MAY**. COVERAGE.md section 4 gives a reason for each of the other
15, instead of a blank.

**Needs Erich's review before merge:**
1. **Format 0.12.0 extends the frozen schema.** It adds one value, `samlIdentityProvider`, to
   `credentialSource` (`OBSERVATION.md` section 4.9); the schema `$id` is `…/0-12-0`. Nothing a
   0.11.0 definition relies on changes. It is the only change to the schema or the rule DSL: the
   two new core rules use terms that exist (`otherHeaders`, `linkHeaders` with `absent`, a task
   without `arm`). The SAML rule needs it, because a rule cannot see inside a redacted
   `subject_token`, and the token type a client declares is what the rule judges, so it cannot
   select its trials.
2. **The design of the session's SAML identity provider** (below): no endpoint, assertions handed
   out by the session API, and harness-core's `SamlAssertions` made public through a new
   `issue()`.
3. **The readings behind the two core rules**, both MUST: that `linkset` is the one
   server-managed relation a create can carry, and that a combined update needs a task.
4. **The reasons in `NOT_JUDGED`**, above all that the two profile-equivalence SHOULDs are not
   observable.

**Tested but not credited: three citations.** Each was checked against its clause text.
- `lws10-notifications-webhook/keyid-url-with-fragment` (receiver half), "The keyid value MUST
  be a URL with a fragment component", is step 1 of section 5.2, which
  `client-inbox-refuses-keyid-without-fragment` forges.
- `storage-description-id-matches` (receiver half), "The id property of the top-level document
  map MUST match the storage identifier", is step 3, which
  `client-inbox-refuses-foreign-key-document` forges: the keyid names `{storage}_t/keys`, whose
  document's id is the storage's.
- `lws10-core/linkset-put-405-if-unsupported` (client half): "If advertised in the Allow header,
  a client MAY replace the entire linkset." The permission is bounded the way
  `client-linkset-put-only-when-advertised` judges; the 405 is the server's half. The rule stays
  a SHOULD, from `client-no-assumed-methods-405-415`'s SHOULD NOT, since a PUT outside the
  permission breaks no client MUST.

**Two core rules** (`clients/core.yamlld`, MUST):
- **`client-create-no-server-managed-links`** (`create-server-managed-metadata-protected`). "Clients
  MAY provide initial user-managed metadata … by including one or more Link headers in the POST
  request", and server-managed metadata "MUST NOT be overridden by client-provided links". Its
  trials are the creates that carry a `Link` header, and each must name no `rel="linkset"`. The
  metadata section lists linkset, type, format, size and modified as system managed. Of those,
  only linkset is a relation a create can carry that is never the client's: `rel="type"` to
  `lws#Container` is how a client asks for a container (a MUST of its own), the index draft
  derives a resource's other types from the `rel="type"` links of its create, and the other three
  are not link relations. `up` is core metadata, the client's. Judging `type` or the storage link
  would fail clients the drafts allow.
- **`client-combined-update-prefer-set-linkset`** (`update-content-vs-metadata-prefer-set-linkset`).
  A combined update of content and metadata "MUST be invoked explicitly via the Prefer header".
  Link headers on a PUT or PATCH are not wrong in themselves: the index draft says servers SHOULD
  derive types "from HTTP Link headers provided by the client during resource creation or
  modification". A passive rule would fail those clients, so this one needs the developer's word,
  as `client-create-container-type-link` does. After its task, the first PUT or PATCH of a data
  resource that carries a `Link` header must carry a `Prefer` that lists `set-linkset`, in any
  case, with or without a value or parameters. The session's storage does no combined updates,
  which are optional for servers, and ignores the preference, as such a server must.

**A SAML 2.0 identity provider in every session.**
- **It has no endpoint.** The SAML suite leaves open how a client obtains an assertion, and leaves
  trust in an identity provider to configuration. So `POST {base}/sessions/{sid}/assertions/{name}`
  hands one out, as `tokens/{name}` does a token. The entity identifier is `{base}/s/{sid}/saml`,
  which serves nothing.
- **Its assertions follow the suite's section 4:** NameID the identity's WebID, persistent;
  Issuer the provider; Recipient the client; Audience the client and the session's authorization
  server. They are signed RSA-SHA256 with an enveloped signature that carries the key by value,
  valid for five minutes, and base64url-encoded without padding, as RFC 8693 section 3 defines the
  saml2 type. The client is the session's own identifier, or a `client_id` the request names, an
  absolute URI. The API answer also gives the issuer, subject, recipient and audiences, but not the
  token type: that is what the rule judges.
- **Reuse.** `harness-fixtures` has the verifying side of SAML, which the server self-test uses:
  `RefAuthorizationServer.trustSamlIdentityProvider` and `SubjectTokens`'s XML Signature check.
  The session's authorization server uses them unchanged. The minting is not in `harness-fixtures`:
  it is harness-core's `SamlAssertions`, which mints the server tests' assertions, and which
  `harness-fixtures` depends on only for its tests. It gains a public `issue()`, and the session's
  provider, a small class in `harness-clients`, calls it. Minting and verifying stay apart, as on
  the server side, so a shared bug cannot cancel out. `harness-core` gains no client logic, only
  a public entry to existing code.
- **Its key is made on first use**, a 2048-bit RSA pair, and the session's authorization server
  then trusts it, in process. Nothing is fetched, as CLIENT-TESTING.md section 8.3 requires.
- **The recorder** classifies a subject token as `samlIdentityProvider` when it decodes, as
  base64url or else base64, to the bytes of an assertion the provider issued; it compares their
  SHA-256 and never parses the XML. A client that re-encodes the assertion is still recognized, and
  then judged on the type it declares.
- **The rule:** `client-saml-token-type-saml2` (MUST, `token-type-saml2`), in the area
  `authentication`. Those token requests carry
  `subject_token_type=urn:ietf:params:oauth:token-type:saml2`. The suite's other clauses bind the
  identity provider (the assertion's content) or the authorization server (validation), so this is
  the suite's one client rule.
- **Proxy sessions** hand out no assertions (`404`), and the rule is inapplicable there, as every
  rule that uses `credentialSource` is: a real server would not trust a key made for the session.
  19 of the 53 rules are inapplicable in a proxy session.
- D-0082's "no rule for `token-type-saml2`" is superseded.

**Not judged, and why** (`NOT_JUDGED` in `tools/definitions/gen_coverage.py`). A curated list in
the tool, like its notes on lws-test-suite, rather than a new term in the catalog vocabulary,
whose changes are gated. Each entry has a kind and a reason. The generator fails when a client or
receiver requirement has neither a rule nor a reason, or both, or when the list names a
requirement that does not bind a client or a receiver.
- **permission (11):** the MAYs a client cannot break whatever it sends. They are the optional
  inbox, target, constraint and `expires`; extra properties and extra subscription fields;
  QUERY being safe and idempotent; the `PreferLinkRelations` filter, whose syntax the draft leaves
  open; the index's `type` key; the first-page flow, whose keyword is the server's and whose client
  flow `client-page-urls-issued` judges; and consulting `Accept-Query` after a 415, which looks the
  same as `client-query-baseline-after-415` while the session accepts only the baseline (D-0078).
- **unobservable (3):**
  - `client-no-read-your-writes`: an assumption inside the client.
  - `lws-profile-equivalence` and `iana-ld-json-profile-equivalence`: a client SHOULD take
    `application/ld+json; profile="https://www.w3.org/ns/lws/v1"` as `application/lws+json`. The
    trap considered was to label a listing that way and judge whether the client carries on with
    it, rather than retrying or failing. It is not sound:
    - a server must answer a container in the type asked for (`conneg-media-type-equivalence`), so
      the session could send the profile only to a client whose `Accept` allows `application/ld+json`
      or anything. A client that asks for `application/lws+json` never meets it.
    - A client that does not take the type for LWS shows that by stopping, or by reading the
      container again with another `Accept`. Stopping is not a request, and a conformant client
      may read a container again for reasons of its own, so a failure would fail conformant
      clients.
    - Carrying on, by following a member of that listing, proves only that the client parsed
      JSON, which every client that asked for JSON does.

    So no rule is written.
- **aggregate (1):** `conformance-client-class`, which the session's verdict answers for.

COVERAGE.md section 4 now has a table by level: MUST 56 of 58 judged (one unobservable, the
class), SHOULD 6 of 8 (two unobservable), MAY 2 of 13 (eleven permissions).

**The proof.**
- `RefLwsClient` gives its first note a type of its own on create, does the combined-update task
  with `Prefer: set-linkset`, and has bob, after his OpenID sign-in, read the note alice granted him
  with a SAML assertion from the session API. Its three new twins:
  - `CREATES_WITH_LINKSET_LINK` names a linkset of its own on that create;
  - `UPDATES_LINKS_WITHOUT_PREFER` leaves `Prefer` out of the combined update;
  - `SAML_TYPED_AS_JWT` first presents the assertion typed jwt.

  The evidence was read: the first fails on "linkHeaders: no such link", the second on "header
  Prefer matches", the third on "subject_token_type equals … saml2, was … jwt".
- `ClientRulesSelfTest`: the reference passes all 53 ("no MUST failure in 41 MUST rules exercised,
  of 41 that apply"), and each of the 54 twins fails exactly the rules aimed at it.
  `ProxyRulesSelfTest`: 19 rules are inapplicable; the reference passes the other 34 ("no MUST
  failure in 25 MUST rules exercised, of 25 that apply"), and the two new core twins fail exactly
  their rules through the proxy too, 32 twins in all.
- `ClientLabTest` adds crafted traffic: a relation list with `LinkSet` in it, a `Prefer` list, a
  preference with parameters, a near miss (`set-linksets`), and Link headers without the task;
  and the SAML API end to end: refusals, the assertion's content, its exchange for an access token
  for bob and the client it names, a standard-base64 re-encoding still recognized, and a forged
  assertion refused and classified `other`.

Verified:
- `tools/definitions/check.py` passes 7 of 7, with COVERAGE.md and vocab.yamlld regenerated;
- `./mvnw -B verify` is green in all five modules (77, 23, 114, 15 and 6 tests), including
  `DefinitionsSelfTest`, which loads the server definitions under the 0.12.0 schema unchanged;
- the session page, driven in headless Firefox, shows the provider and the new column, and its
  *Get an assertion* fills the assertion box.

**Not done:** a check that a saml2 subject token is base64url, as RFC 8693 defines the type. No
catalog clause states it, so a rule would cite none. Nor an informational rule on the shape of
the index's `type` key, which the plan counted a permission. TODO.md lists both.

Drafted by an agent; waits on branch `clients/coverage-gaps`.

### D-0088 — 20 sessions per address per hour
Erich raised the per-address limit of client sessions from 10 to 20 an hour (D-0084 set 10). The
lws-client driver's runner on vulcan starts one session per language, all from vulcan's address,
and with Kotlin it needs eleven: run `20261007T212143Z` had to be split into two batches an hour
apart. 20 fits a full run with room for a rerun of a few languages or another language or two. The
other bounds stay: 100 live sessions, a burst of 200 requests then 20 a second per session.

Only the default in `ClientLabConfig.defaults` changes; the bound stays out of the command line,
as the others are. `ClientLabTest.theBoundsHold` builds its own tight configuration (2 an hour),
so no test depends on the number. CLIENT-TESTING.md section 12, `docs/testing-a-client.md` and
`harness-clients/README.md` say 20.

## 2026-10-08

Running Touchstone against five servers (Halcyon, lws-server, sparq-lws-core, the Community Solid
Server and lws-drupal) showed five places where it marked correct behaviour down or gave results
that depended on the run. D-0089 to D-0093 fix them, on branch `server-run-fixes`.

### D-0089 — `type-search-reflects-update` asks for a combined update
The test replaced a resource of type Alpha with a PUT whose Turtle and `Link rel="type"` named
Beta, and expected a search on Alpha to come to omit it. It sent no `Prefer`. Core's update
section says servers "MUST handle PUT and PATCH requests on resource URIs as modifications to
the resource content only, with no default impact on the associated linkset". Link headers
change the linkset only in a combined update, which is "OPTIONAL for servers but, if supported,
MUST be invoked explicitly via the Prefer header"; a server without it "MUST ignore the
preference or respond with 501". So a server that follows Core keeps the type the create's
Link header gave, and could never pass the last step. lws-drupal failed it for exactly that.

**The test now asks.** The PUT carries `Prefer: set-linkset`, and is a precondition: it must
answer 200 or 204 with a `Preference-Applied` that lists `set-linkset` (RFC 7240 section 3),
matched as the client rule `client-combined-update-prefer-set-linkset` matches the preference:
any case, with or without a value or parameters. A server that does no combined updates makes
the test inapplicable, not failed. The comment says why, and the test cites the core update
section as a second source.

Judgment calls:
- **One step, a precondition.** A PUT that fails for another reason (a 500, a 412) now makes the
  test inapplicable rather than failed. The alternative, a judged PUT followed by a second,
  identical PUT as the precondition, would test the same thing twice to keep a finding that
  `updateDataResource` already reports. The reason names the status, so nothing is hidden.
- **`Preference-Applied`, not the linkset.** A server that applies the preference without saying
  so is inapplicable too. RFC 7240 defines `Preference-Applied` as the way to say it, and the
  linkset's rendering of a resource's types is not something the drafts let a test read
  reliably.
- **Not cited:** `update-content-vs-metadata-prefer-set-linkset`. It is a MUST, and this test is
  a SHOULD, whose failure would mark the MUST's row failed.

**The reference server follows Core.** Its PUT re-derived the client's Link-declared types and
relations from every PUT, which is the default impact on the linkset that Core forbids. Now a
PUT changes only the content (types stated in Turtle are re-read, since they are content),
unless it asks for `set-linkset`: then its Link headers replace the types and descriptive links
the client declared, and the answer carries `Preference-Applied: set-linkset`. A new trap,
`noCombinedUpdates`, has it ignore the preference instead, as the draft allows.
- Client sessions set every trap, so their storage ignores the preference, as
  `docs/testing-a-client.md` already said it did. The trap is listed in CLIENT-TESTING.md section
  6.1, on the session page and in the session API's `traps`.
- In the server self-test's trapped deployment, `type-search-reflects-update` is inapplicable,
  with a reason naming `Preference-Applied`: the proof that a server without combined updates is
  not failed. The compliant deployment passes it. `RefLwsServerTest` checks the header both ways.

### D-0090 — what the content-type tests cite, and a MUST test for content types
The requirement row of a report is FAIL when any test citing it fails (`HtmlReport`). Two
citations made rows fail for servers that broke nothing:
- `type-search-type-from-content` (MAY) cited `content-types-identical`, the conditional MUST
  "When a server enriches the type index from resource content, the types it surfaces MUST be
  treated identically to those derived from Link headers for the purposes of indexing, search,
  and authorization filtering". A server that never reads content fails the MAY test, as it may,
  and so showed FAIL on a MUST row. The same test cited `reflect-change-bounded`.
- `type-search-reflects-update` (SHOULD) cited `types-from-content`, so the MAY row showed FAIL
  whenever that test failed, even when the test aimed at the MAY passed.

**The changes:**
- `type-search-type-from-content` cites only `types-from-content`. A test of whether a server
  derives a type at all cites only the derivation requirement; for the same reason,
  `type-search-type-from-link-header` no longer cites `reflect-change-bounded`. A server that
  derives no type that way has nothing to reflect, and the tests that need a derived type are
  inapplicable for it, as D-0067 set out.
- `type-search-reflects-update` cites what it tests: `reflect-change-bounded` and
  `types-from-link-headers`. Since D-0089 its replacement is declared by a Link header in a
  combined update, and a server that reads only content would find Beta in the new body anyway.
- `type-index-lists-readable-types` and `type-search-by-type` no longer cite
  `content-types-identical` and `types-from-content`. Their resources declare each type both
  ways, so they pass whether or not a server reads content, and credited both rows with a PASS
  that showed nothing about content. The first test's comment loses its sentence on the MUST.
- **New: `type-search-content-types-identical` (MUST)**, the only test citing
  `content-types-identical`. A Turtle resource states `<> a <#Alpha>` and has no Link header.
  - It applies when the storage offers both services and alice's search on Alpha finds the
    resource, polled: the server takes types from content. A server that does not makes the
    conditional MUST, and the test, inapplicable.
  - Then the type is checked the way the Link-header tests check theirs. bob, who may not read
    the resource, does not find it in a search, and his type index does not list Alpha
    (`type-search-authorization-filtered`, `type-index-omits-unreadable-type`); neither is
    polled, since authorization may not be eventually consistent.
  - alice grants him read through the access grant service, as `type-search-revoked-not-shown`
    does, and a precondition checks that he can now read the resource. Then his search finds
    it, and his type index lists Alpha (`type-index-lists-readable-types`); both are polled,
    since they wait for something to appear.
  - Indexing is what the first step shows, search and authorization filtering the rest.
- **Not asked: Alpha in the item's `type`.** A first draft also wanted bob's search item to
  carry Alpha among its types, as `type-search-by-type` checks for a type declared both ways.
  lws-drupal failed that step: its items carry the types it took from Link headers, but not the
  ones it took from content. The clause on items asks for "the matched resource's id and its
  type, mirroring a container member", and a container member's type is its LWS class, which
  lws-drupal's items carry. So the draft does not clearly ask for every derived type in an item,
  and the check was dropped rather than mark down a reading the draft allows. Whether
  `type-search-by-type`'s `hasValue` on the item's type asks too much in the same way is left for
  review; lws-drupal passes it, since its Link-derived types are in the item.

**Review.** The new test is `status: Proposed`, as every test is until Erich approves it (the
human gate on test authoring, DESIGN.md section 7.4): an agent drafted it on this branch. It
passes against the reference deployment and its trapped twin, and fails against
BROKEN_STORAGE, which lets bob see everything: the self-test now expects 24 failures there.
COVERAGE.md is regenerated: 205 tests, 163 of them MUST.

### D-0091 — documents minted for a run are served at URLs of the run's own; format 0.13.0
A run of `auth/cid` started 2 min 17 s after another against lws-drupal, and
`authn-cid-valid-credential` and `authn-cid-referenced-method` failed: the token exchange
answered `invalid_request`, "The "kid" names no verification method the subject controls and
authenticates with." The fixture host serves each CID identity's controlled identifier document
at a fixed URL, `${fixtures.baseUrl}agents/cid` and its kin, with a P-256 key made for the run.
lws-drupal caches a document for 300 s, as a verifier may, so the second run's credential was
checked against the first run's key. The server was right; the harness reused a URL for content
that had changed.

**The rule.** A document whose content the harness mints per run is served at a URL unique to
the run. Format 0.13.0 adds the built-in variable `run.id`, the run's identifier (EXECUTION.md
section 3), and the six CID identities' webids become `${fixtures.baseUrl}agents/${run.id}/cid`
and so on. An earlier run's URL then answers 404 from the new run's fixture host, and a verifier's
cache of it can never stand for the new document. The variable is explicit in the registry rather
than a rewrite inside the engine, so the definitions still say where each document is.
- A run id now has to be made of RFC 3986 unreserved characters, since it goes into a URL as it
  is; the engine's own ids are eight hex digits, and `RunSession` refuses an id with any other
  character.
- `run.id` is a built-in for both lints. Nothing in the schema changes, but `EXECUTION.md` does,
  so the format moves to 0.13.0 (D-0053's rule), with the `$id` `…/0-13-0`. D-0092 and D-0093
  add to the same version on this branch.

**What stays where it is**, and why:
- **alice and bob.** Their webids come from the target (`webid.alice`, `webid.bob`), and servers
  are configured with them, as storage owner for one. The harness hosts no document for them, so
  no per-run key is published under them. When a target gives one a did:key credential to
  exchange (`didkey.jwk.<name>`), the key is the pinned one, so the did:key, and the document the
  verifier derives from it, are the same every run. So there is no limitation to record here: no
  per-run key sits behind a stable alice or bob URL.
- **The OpenID Provider's issuer**, `${fixtures.baseUrl}op`, its discovery document and its JWKS
  URL. Deployments list the issuer as trusted, so it cannot move. Its signing key is still new
  each run, under a new `kid` (`op-` and eight hex digits), at the same JWKS URL. A verifier that
  caches the JWKS for longer than the gap between two runs will meet a `kid` it does not know.
  OpenID Connect Core section 10.1.1 describes exactly this as key rotation: "The verifier knows
  to go back to the jwks_uri location to re-retrieve the keys when it sees an unfamiliar kid
  value." So that case is left as it is, and recorded as a known limitation: a verifier that does
  not re-fetch on an unfamiliar `kid` can fail `auth/oidc` on a second run soon after a first.
  Giving the JWKS a per-run URL would not help a verifier that caches the discovery document,
  which names the JWKS URL, and would break one that caches discovery by issuer. Pinning the
  provider's key in the target configuration would remove the case; nothing asks for it yet.
- **The OpenID subject's document**, `agents/oidc`: it names the provider and carries no key, so
  its content is the same every run. The rogue provider's documents are only ever meant to be
  refused. The SAML identity has a webid but no document.

`FixtureDocumentsTest` opens two runs against a stub storage: each run's six CID documents are
under `agents/<run id>/`, the first run's URL is gone in the second, the keys differ, and the
issuer, discovery, JWKS and `agents/oidc` paths are the same in both; a run id with a `/` is
refused.

### D-0092 — a 429 or 503 is waited out, not failed
On a server's fourth run within an hour, its per-agent limit on subscriptions answered `429` with
a `Retry-After`, and Touchstone recorded 17 notification tests, most of them MUST, as failed:
"expected 2xx, actual 429". A rate limit is legitimate behaviour, and so is a `503` with a
`Retry-After`: the server has not answered the request, so the answer is no evidence either way.

**The engine now waits them out** (`RateLimits`, EXECUTION.md section 4.5):
- A `429` or `503` with a `Retry-After` (delta-seconds, or an HTTP-date in any of RFC 9110's
  three forms) of at most 30 s is waited for, and the request sent again, at most 3 times. The
  target properties `retryAfter.maxWait` and `retryAfter.retries` change the two bounds;
  lws-drupal's token exchange, for one, asks for 60 s.
- A refusal without `Retry-After`, with a longer one, or still there after the retries ends the
  test **cantTell**, with a reason that names the status and why the engine stopped. That holds in
  a precondition step too: a rate limit says nothing about whether a feature exists.
- A **polled** step treats such a refusal as an attempt that does not hold yet, and polls on; it
  ends cantTell only if the refusal is still the answer when its time is up.
- Every attempt sent again stays in the step's record, labelled with the refusal and the wait.
- The same waiting covers every request the engine sends. Where a refusal used to make a test
  inapplicable, it now makes it cantTell: the anonymous probe behind `${as.*}`, a grant
  prerequisite, a token exchange for alice or bob. A `connegEquivalent` fetch still refused is
  cantTell rather than a failed expectation.

**A deviation from DESIGN.md section 5.3**, "retries OFF by default (a flaky SUT is a finding,
not noise)", and from EXECUTION.md's "Nothing is retried". A server that answers `429` or `503`
with `Retry-After` is not flaky: it is telling the client, in the protocol, when to ask again.
Retries stay off for everything else: a 5xx other than 503, a timeout or a reset connection is
still a finding or cantTell, as before. EXECUTION.md is part of the frozen format, so the rule
joins format 0.13.0 (D-0091); it changes nothing a definition relies on.

Judgment calls:
- **What "expects the status" means.** A step whose `statusCode` names 429 or 503 as an integer
  is judged on the refusal as it came, with no waiting: no definition does so today, and one that
  tests a rate limit would. A class does not name it. A negative test expecting `"4xx"` learns
  nothing from a 429, since the server did not evaluate the request, so it is waited for like any
  other step.
- **A class that accepts the refusal.** When waiting does not get past a refusal and the step's
  `statusCode` accepts it by class (a `"4xx"` step and a 429 without `Retry-After`), it is judged
  as it came, as before. The alternative, cantTell, would turn passed tests into cantTell on a
  tidying-up step (`["2xx", "4xx"]`, "not judged"). The cost is that such a negative test still
  passes on a bare 429, as it always has; with a `Retry-After`, it is now judged on the real
  answer.
- **Every method is sent again**, POST included. Both statuses say the request was not handled
  (RFC 6585 section 4, RFC 9110 section 15.6.4), and the definitions create only inside their own
  test containers, which are deleted at the end.
- The wait is bounded per request (at most 3 × 30 s by default), not per run. Lowering
  `parallelism` is the way to stay under a limit; the troubleshooting guide says so.

`RateLimitsTest` covers the `Retry-After` forms, the bounds and which statuses are named;
`RateLimitedStepsTest` runs steps through the engine against a stub storage: retried and passed,
cantTell without `Retry-After`, cantTell (not inapplicable) in a precondition, a named 429 judged
at once, a class-accepted 429 judged as it came, and a polled step that waits a refusal out or
ends cantTell. Documented in EXECUTION.md section 4.5, `docs/troubleshooting.md`,
`docs/targets.md`, `docs/how-it-works.md` and `docs/reports.md`.

### D-0093 — a step reads a paged result whole
`type-search-and-or` read only the first page of each search. Its precondition, "[[Alpha, Gamma]]
finds all three", fails on the first page when the server's search pages hold fewer than three
items, so at small page sizes the test was inapplicable; and its "only the first" checks, `none`
on the first page, could pass while a wrong item sat on the second. `type-search-next-page`
applies only when a page holds fewer than five. D-0067 assumed a test's own types would keep
every search on one page, which is up to the server.

The definitions could not say "read every page": a step captures `rel="next"` only if it is
there, a capture that never happens is cantTell, and nothing loops. So the engine gains one term,
the smallest that does it.

**`pages: M` on a step** (format 0.13.0, EXECUTION.md section 4.6; 2 ≤ M ≤ 20):
- page 1 is the step's own response; while the last page read links `rel="next"` and fewer than
  M pages are read, the engine GETs it as the step's identity, with the step's `Accept`. A 429 or
  503 there is waited out as D-0092 says;
- the `json` expectations read page 1's object with `items` replaced by every page's items, in
  order. An `id` on a later page is resolved against that page's URL first, since `equalsIri`
  resolves against the step's request URL. Status, headers, captures and the body checks stay
  page 1's;
- a later page that is not a 200 JSON object with an `items` array, or a `next` link to a page
  already read, fails the step (inapplicable in a precondition). Page M still linking another
  page is cantTell, since a `none` cannot be judged on part of a result;
- a polled step reads every page on every attempt, and a page that is not one yet is an attempt
  that does not hold yet;
- each page after the first is in the step's record as an exchange of its own.

A single integer rather than an object like `poll`: there is one thing to say. `next` is the only
relation followed, as the LWS pagination model and the index draft use it to reach "subsequent
pages". The schema gains `pages`, the context and vocabulary the term `lwst:pages`, and two
negative controls reject `pages: 1` and a non-number.

**`type-search-and-or`** reads each of its three searches with `pages: 10`, so the precondition
holds and the `none` checks see every item at any page size. Three resources make three pages at
most. `type-search-next-page` is unchanged: following one page is its point, and it applies when
a result spans pages.

`PagedStepsTest` runs a paged search through the engine against a stub: the items of page 2 are
judged, and are not without `pages`; a wrong item on page 2 fails a `none`; a 404 page fails the
step, and makes a precondition inapplicable; a `next` back to a page already read fails; a result
longer than `pages` is cantTell; a single page is judged as it is. The reference search answers in
one page for three resources, so the self-test runs the new path on its first page only.

**Verified, D-0089 to D-0093** (2026-10-08):
- `./mvnw -B verify` is green in all five modules (104, 24, 114, 15 and 6 tests), enforcer
  included. One run before it lost one test container to a transport error in the trapped
  self-test ("HTTP/1.1 header parser received no bytes"); the rerun did not repeat it.
- `tools/definitions/check.py` passes 7 of 7, with COVERAGE.md and vocab.yamlld regenerated.
- Against lws-drupal on MariaDB (target `drupal-mariadb`: content types on, storage page size 4),
  with its flood table, log and caches reset before each run except where said:
  - `auth/cid` twice, the second 7 s after the first with the cache kept: 22 of 22 passed both
    times, `authn-cid-valid-credential` and `authn-cid-referenced-method` included, each run's
    documents under `agents/<run id>/`;
  - the whole suite: 198 passed, 0 failed, 0 cantTell, 7 inapplicable, where it had been 196,
    1 (`type-search-reflects-update`), 0 and 7. `type-search-reflects-update`,
    `type-search-content-types-identical`, `type-search-and-or` and
    `type-search-type-from-content` passed. At page size 4 the and-or searches fit on one page,
    so `PagedStepsTest` is what exercises reading on.

## 2026-10-14

### D-0094 — target servers in containers: `targetservers/`
Touchstone has been run against five server implementations (Halcyon, lws-server, sparq-lws-core, the Community
Solid Server with LWS, lws-drupal), each installed by hand on its own host or path with its own proxy rules, so every
new one meant another hand-made deployment. Erich asked for a container per implementation, kept here, to run on one
host behind a generic mapping, so that adding an implementation is adding a container.

**`targetservers/`** holds one directory per implementation (Dockerfile, and an entrypoint that turns the contract's
environment into the server's own configuration), a router, and `compose.yaml`. Every target is published at
`<origin>/targets/<name>/`, where `<name>` is the directory and the compose service; the router (nginx) finds the
container by that name through Docker's DNS, so a new target needs no proxy change. The contract (README.md): HTTP on
port 8080; the public base URL from `LWS_PUBLIC_URL`; served from the container's own root with the prefix stripped,
unless the router's keep list says otherwise (CSS, which matches request paths against its base URL); the
authorization server's issuer is the base URL, and the router sends its RFC 8414 metadata URL,
`<origin>/.well-known/lws-configuration/targets/<name>`, to the target's own `/.well-known/lws-configuration`; the
owner from `LWS_OWNER`; state in `/data`; built from source at a pinned commit, from a stage named `source` that a
build context can replace with a local checkout.

Path prefixes rather than a port or a host name per target: one TLS origin, one proxy rule, no DNS or firewall change
per target. The cost is that every server must work below a path, and two did not quite:

- sparq-lws-core builds IRIs as its base URL plus the request path, so it needs the prefix stripped, while CSS needs it
  kept: hence the keep list, one line per exception, defaulting to strip.
- lws-drupal's authorization server took the bare origin as its issuer, so below a path its metadata had to be at the
  host's root, which belongs to whatever else the host runs. lws-drupal now keeps the base URL's path in the issuer
  (branch `path-issuer`, `c18d4be`); origin-rooted sites are unchanged.

Nothing here names a deployment: the origin, the owners and the database password come from `.env` (`.env.example`
lists them; `targetservers/.env` is ignored), as the registry keeps deployments out of `targets.yaml`. The harness
itself is unchanged.

**Verified** (2026-10-14) on an Ubuntu 26.04 host with Docker 29.1.3 and Compose 2.40.3: all six images build, every
target answers at its path through the host's TLS proxy and the router, and each authorization server's metadata is
at its RFC 8414 URL with the issuer `<origin>/targets/<name>`. lws-drupal's change passes its own suite (711 tests on
SQLite, phpcs and phpstan clean). Touchstone master `6a3206e` against each container gave every one of the 205 tests
the outcome it had against the same implementation's earlier deployment: Halcyon 190 passed, 0 failed, 15
inapplicable; lws-server 193/0/12; sparq-lws-core 204/0/1; the Community Solid Server 129/24/52; lws-drupal 198/0/7.
lws-server matched only once its `lws.audience` also named the storage our ID Tokens are issued for (their identity
provider adds it), a deployment setting that `compose.yaml` passes through as `LWS_SERVER_PROPERTIES`. A run made while
the router was being replaced ended with 84 cantTell, every one a 502 from the proxy in front of it: replacing the
router interrupts every target, so a deployment that names services rebuilds only those.

### D-0095 — lwsd as a target server, and a third way to take the prefix
[lwsd](https://github.com/linkedwebstorage/lwsd), the LWS daemon (JavaScriptSolidServer with an `lws` plugin, Node.js,
AGPL-3.0), joins the target servers as `targetservers/lwsd`, built from `main` at `dd1871b` (`npm install`: it has no
lock file, and its one dependency, javascript-solid-server, is pinned to a narrow range).

lwsd mounts its storage at a path prefix of the server and builds every URL as `<scheme>://<Host><prefix>`; its
authorization server's issuer is the same, and it answers that issuer's RFC 8414 metadata itself, at
`/.well-known/lws-configuration<prefix>`. Neither of D-0094's two ways fits: stripping the prefix loses it from
every URL, and keeping it sends the metadata request to `<prefix>/.well-known/lws-configuration`, which lwsd does not
serve. So the router's keep list becomes a mode per target, `$prefix_mode`: `strip` (the default), `keep` (CSS), and
`whole` (lwsd), which passes every path as requested, the metadata URL included. The entrypoint mounts the plugin at
the path of `LWS_PUBLIC_URL`; scheme and host come from each request, which JSS takes from the proxy's headers
(`trustProxy`).

It is configured as lwsd's own Touchstone runner configures an authenticated run: JSS's access control off
(`--public`, so the plugin decides every request under the prefix), public read off, `LWS_OWNER` its one writer, and
an authorization server key made at the first start in `/data/as-key.json`, which a deployment hands the harness for
`HarnessIssuedTokens`. JSS's own routes outside the prefix are then open, which is harmless only because the router
sends the container nothing else; the entrypoint says so.

**Verified** (2026-10-14), against our deployment of it, with the fixture host's alice as its writer: Touchstone
master `6a3206e`, 205 tests, 197 passed, 0 failed, 8 inapplicable (the three SAML tests, lwsd having no SAML suite,
and five preconditions for optional behaviour), conformant. lwsd's own README reports 196 of 203 on `5c49679`. Through the
reworked router, the Community Solid Server (`keep`), sparq-lws-core and lws-drupal (`strip`) gave every test the
outcome they had before it; Halcyon and lws-server, also `strip`, were not run again.

### D-0096 — anyone can run the suite against every target server: `targetservers/run-all.sh`
Erich asked whether someone could download Touchstone and run the same conformance tests against all the known
servers easily. They could not: the Docker image did not build on master (issue #2, fixed by #3), and everything that
made our runs work was in a private deployment (the registry, the keys, the token minting, the identities of two
servers, and a public HTTPS address for the fixture host).

`targetservers/run-all.sh` does all of it with nothing but Docker. It builds the harness image and every target from
source, starts them on a network of their own (compose project `lws-local` by default, so a second set can run beside
a deployment's), makes the keys a run needs, writes the registry, creates the container each run goes in as alice,
runs Touchstone against each target in turn, and writes `summary.md` (totals and verdicts) and `matrix.html` (the
requirements matrix) beside the report bundles in `targetservers/runs/<UTC time>/`. How a target is tested is data in
its directory, `touchstone.env`: where runs go, how alice and bob get tokens (`harness`: minted with the server's own
key, read from its container, with the fixture host's alice as owner; `didkey`: a did:key made for the run owns the
storage and both agents exchange did:key credentials, for servers whose key cannot be read), where the key is, and
the server's name and language. The helpers are `tools/lws.mjs` (Node.js, no packages) and `tools/matrix.py`.

**Local mode** (`compose.local.yaml`). The servers are at `http://router:8080/targets/<name>/`; the harness runs on the
same network, and its fixture host is fronted by a service `fixtures`: `https://fixtures/` with a certificate from a
CA made for the run, and `http://fixtures:18080/`. Plain HTTP alone would not do: did:web documents are only ever
fetched over HTTPS (Halcyon, lws-server and lws-drupal hard-code it), and Halcyon's self-issued CID suite takes only
`https` subjects. HTTPS alone would not do either: sparq-lws-core trusts only the root certificates built into it. So
each target names its fixture URL (`TS_FIXTURES`), HTTPS for the three that resolve did:web, which are told to trust
the run's CA through a new optional variable of the contract, `LWS_EXTRA_CA`; and the harness trusts it too, as it
reads its own webhook sink back. Every server refuses private addresses by default (against server-side request
forgery), and each is told the two hosts it may reach, `fixtures` and `router` (the notification tests' inboxes are
containers in the storage under test): Halcyon `allowedInternalHosts`, lws-server `lws.fetch.allowed-hosts` and
`lws.webhook.allowed-hosts`, lws-drupal `lws_outbound_allowlist`, sparq-lws-core
`SOLID_SERVER_LWS_ALLOW_INSECURE_FETCH`, lwsd `LWS_CID_ALLOW_LOOPBACK`; the Community Solid Server's LWS code has no
such guard. Nothing else differs from a deployment.

**Verified** (2026-10-14), on an Ubuntu 26.04 host with Docker 29.1.3: every target gave every one of the 205 tests
of master `6dbb624`'s definitions the outcome it has on the published conformance page (Halcyon 190 passed / 0 failed /
15 inapplicable, lws-server 193/0/12, sparq-lws-core 204/0/1, the Community Solid Server 129/24/52, lws-drupal 198/0/7,
lwsd 197/0/8). It took three rounds: first the inboxes in the storages were refused (the servers had been told only
of `fixtures`), then the harness could not read its own HTTPS webhook sink; one run also saw Halcyon's MAY test
`type-search-safe` fail once (a container ETag that changed during a search), which did not recur.

**Building Halcyon with nothing cached** (found by the check from a fresh clone, the same day). Halcyon's pom lists
its first-party repository, cursus.bmi.stonybrookmedicine.edu, before Maven Central, so a build with an empty local
repository asks it first for every one of some 4,700 artifacts. It answers a burst like that with 403 Forbidden to
every request from that address, for minutes at least, and the build failed. Retrying the 403s only prolonged the
refusal. So `halcyon/Dockerfile` has Maven ask that repository only for the group it serves, `com.ebremer` (Maven
Resolver's groupId repository filter); checked against a stand-in repository, Maven then asks it for nothing else, not
even plugins.

**From a fresh clone** (the same evening, master `5060be5`, the same host with BuildKit's cache mounts emptied, so
every dependency was downloaded): `git clone` and `targetservers/run-all.sh --no-cache` built the harness and the seven
images in under four minutes and ran the six targets in thirteen more, and every target again gave every test the
outcome it has on the published page. The exit status was 1, as documented: every target ran, and one, the Community
Solid Server, is not conformant.

### D-0097 — every lws-client against every target server: `targetservers/interop-all.sh`
Erich asked for each LWS client, in each of its languages, to be tested against every LWS server: driven by the
Touchstone the conformance runs use, against the servers of the published conformance page; the same check
reproducible by anyone who downloads Touchstone; and a page of the results with the servers as columns and the
clients as rows.

The clients are the eleven of [lws-client](https://github.com/ebremer/lws-client) (Java, JavaScript, Python, Go, Rust,
C++, C#, Swift, PHP, Kotlin, and the Rust one as a WebAssembly component), driven through the MCP tools of its
driver, as the driver's own runner already drives them through Touchstone's client sessions (D-0088). Touchstone
itself still drives no client (D-0075). `targetservers/clients/` builds that driver with every
adapter from source, at the commit the deployed driver runs (`99b8b10`), in one image: a stage per toolchain and a
Debian runtime. `tools/interop.mjs` is the runner. For each target it makes the container the clients work in, then
drives each client in turn through one scenario, adapted from lws-client's own interop scenario (written for its mock
server) to real servers: discover the storage; sign in and create a container; create and read a resource;
conditional requests (304, If-Match, a stale If-Match refused with 412); JSON Patch; the linkset (PATCH, or PUT where
PATCH is refused); a listing of seven members, through every page; type index and search; notifications to the
driver's webhook inbox, verified by the client; access requests and grants; and a recursive delete. A step for a
service the storage does not advertise is inapplicable. A combination works when every applicable step passes.
`interop-all.sh` runs it all on one machine with nothing but Docker, beside the targets in local mode
(`compose.interop.yaml`).

**One agent, the standard way.** A client can exercise a storage only as an agent the server lets write. The targets
Touchstone tests each belong to a different identity (an OpenID Connect user, a did:key, and for four the fixture
host's alice, whose document exists only while a run goes), so the interop runs use a set of targets of their own,
every storage owned by one agent with a controlled identifier document. Every client signs in as it the same way: a
self-signed credential (the CID suite, which all six pass with HTTPS subjects) exchanged at the server's authorization
server. Locally the agent is made for the run and the service `fixtures` serves its document; a deployment serves it
at a public URL. A second set beside the first is published under another path segment (`LWS_TARGETS_PATH`); the
router now takes the segment from the request, `/<set>/<name>/`, so one router configuration serves either.

**Found on the way.** The router passed every `Upgrade` header on, as WebSocket needs; Java's HttpClient asks for an
HTTP/2 cleartext upgrade (`h2c`) on every plain-HTTP request, and the Java and Kotlin clients then failed against the
Community Solid Server (400) and Halcyon ("the token endpoint returned no JSON object"). The router now passes only
WebSocket upgrades, as nothing behind TLS ever sees `h2c`. Two first drafts of the scenario were wrong, not the
servers: lws-server requires If-Match on a PATCH (428), as a server may, so the scenario sends it as a careful client
does; and lws-drupal refuses an access request whose assignee is not the requester (403), so the request names the
agent itself and only the grant names another.

**Results** (2026-10-15 UTC, the same both ways: locally on a Docker host, and on the deployment with the clients on
another host): 55 of the 66 combinations work. Every client works with Halcyon, lws-drupal, lws-server, lwsd and
sparq-lws-core. No client works fully with the Community Solid Server, and the same three steps fail for every one:
JSON Patch (415; it takes N3 Patch and SPARQL Update), the linkset (PATCH 415, PUT 405), and notifications (its
notification service sends a client to exchange a token for the service's own URL, which its authorization server
refuses: `invalid_target`). In the first two local runs, each right after the servers started, the C# client listed
six of the seven members of a Halcyon container; it did not recur in five later runs. The scenario takes about three
minutes locally and 78 seconds against the deployment.

**From a fresh clone** (master `71d27ab`): `interop-all.sh` gave the same 66 results, and `run-all.sh css lwsd halcyon`,
whose targets take the router's three modes (keep, whole, strip), gave every test the outcome it has on the published
page, so the router's new rule changed nothing for them.

### D-0098 — the deployment's client sessions are no longer public
Erich: no one but him should be able to run tests on his deployments. The client sessions at
`https://vulcan.bmi.stonybrook.edu/touchstone/clients/` had been open to anyone since D-0084 (rate-limited, 20 sessions
per address per hour), and the site's *Testing a client* page invited people to use them. From 2026-10-15 that
deployment answers only the hosts his own runs come from (its front proxy refuses everyone else with 403), and so do the
target servers it runs (D-0094, D-0097). The service itself is unchanged: it stays open by default, with its
per-address limit, for whoever runs it. The documentation no longer names a public instance and tells readers to run
their own (*Running the service yourself*); the example that pointed a CI job at the deployment now points at a local
one.

### D-0099 — a target can be registered by its storage (issue #1)
elf Pavlik asked ([ebremer/touchstone#1](https://github.com/ebremer/touchstone/issues/1), 2026-09-24) that a run start
where LWS.net's manifest in lws-test-suite starts: with the storage URL, the `id` of the storage description (a
controlled identifier document), from which a client discovers the storage root through the `StorageRoot` service. The
same steps can then be compared side by side. Touchstone started from a `baseUrl` in `targets.yaml`, a container the
run root is created in, and never read the description to get there.

A target may now name `storage` instead of `baseUrl` (one of the two, never both). The engine GETs the storage URL with
`Accept: application/lws+cid`, anonymously, and again as alice if that answers 401; takes the `serviceEndpoint` of the
first `StorageRoot` service, resolved against the storage URL, which must be http or https; and creates the run root
there. `${target.baseUrl}` is that root. With no description, or no `StorageRoot` in it, there is no run (exit code
2): finding the root is provisioning, as creating the run root is, and the discovery tests judge the description
itself. The registry is still the boundary (DESIGN.md 7.1): the URL a run starts from comes only from `targets.yaml`,
and the root it reaches is the server's own word, as every `Location` the engine follows already is.

`baseUrl` stays, for a server with no storage description yet, and for a storage whose root is no place for runs: the
Community Solid Server's pod root is readable by anyone, and its `touchstone.env` keeps runs in a container below it
for that reason. EXECUTION.md section 4.1 says how
the root is found. A definition cannot tell the difference, so the format stays 0.13.0. The GitHub Action takes
`storage-url` as the alternative to `target-url`, and `run-all.sh` registers sparq-lws-core and lws-drupal, whose runs
already went in the storage root, by their storage (`TS_REGISTER=storage` in their `touchstone.env`).

## 2026-10-19

### D-0100 — the drafts of 19 October 2026: protected resource metadata, the LWS profile, moving resources; format 0.14.0
Erich asked for Touchstone to be up to date with the W3C LWS specifications of 19 October 2026.
`check_published.py` found that W3C had published new versions of four of the six documents:

| Document | Latest version on 19 October 2026 | Touchstone was on |
|---|---|---|
| LWS Protocol 1.0 | **WD 19 October 2026** | WD 5 October 2026 |
| Authentication suites: OpenID Connect, SAML 2.0 | **WD 15 October 2026** | WD 3 August 2026 |
| Authentication suite: CID | **WD 15 October 2026** | WD 21 September 2026 |
| Webhook notifications, search and type index | editor's drafts, not on `/TR/` | renders of 2 October, the same text |

The w3c/lws-protocol commits after ef02548 (D-0086) to 9a08ff6 (19 October) change three things
in the core draft, each with tests to follow:
- **#256, RFC 9728 for discovery.** A 401's conforming challenge now MUST carry
  `resource_metadata`, the URL of the requested resource's protected resource metadata, in place
  of `as_uri` and `realm`, and the response MUST link to the storage that holds the resource. The
  metadata names the authorization servers. A client MUST check, before it asks for a token, that
  the metadata URL and the storage's root are on the origin it requested and that the metadata's
  `resource` is the URL it requested. The token request's `resource` MUST be that storage, which
  becomes the token's audience, and a storage server now checks that `aud` *includes* its URI,
  where it checked that `aud` held exactly one value.
- **#253, content negotiation.** Only `application/lws+json` MUST be honoured on a container;
  `application/ld+json` and `application/json` are no longer equivalent to it. A representation
  asked for in the *LWS profile*, an RDF media type with `profile="https://www.w3.org/ns/lws/v1"`,
  MUST be RDF isomorphic to the `application/lws+json` one and say so in its `Content-Type`.
- **#237, moving resources.** A client moves a resource by patching the up link in its linkset. A
  storage that allows it describes a `MoveResource` capability, whose `appliesTo` says whether
  containers move too and `preservesIdentifier` whether a moved resource keeps its URI. A move is
  atomic, needs delete on the resource and create in the destination, refuses cycles, and is
  announced as one `Move` activity.

The authentication suites changed words only (#269, #270, #271, #273), as did the core draft
elsewhere (#264, #275). The vocabulary changes (#265, #268, #274) touch no catalogued text.

**The core catalog moves to WD-lws10-core-20261019** and grows from 190 requirements to **215**
(170 MUST, 23 SHOULD, 22 MAY). The 178 blocks whose text did not change keep their entries,
aligned by text; fifteen of them, one a seed, moved from section `metadata` to `metadata-0`, the
id the draft now gives "9.1.1 Metadata" inside a new "9.1 Resource metadata" (whose id is the
old `metadata`, which still resolves). Of the 13 blocks that changed:
- *Six keep their slug with the new words:* `authz-401-www-authenticate-challenge` (the conforming
  challenge is now defined in the same sentence, by `resource_metadata`),
  `authz-token-exchange-resource-param` (the resource MUST be the storage the 401 links to),
  `authz-access-token-aud-claim`, `authz-invalid-token-401-error-param` (the challenge carries
  `resource_metadata` too), `read-container-listing-member-metadata` (now said of
  `application/lws+json` only) and `conneg-vary-accept` (when the representation depends on
  Accept).
- *One is renamed:* `linkset-restricted-links` becomes `linkset-restricted-links-preserved`. It
  was a MAY; it is now also a MUST to preserve the links a client may not change, and to describe
  `MoveResource` when the up link can be changed.
- *Five are retired without successor:* `authz-challenge-as-uri-param`,
  `authz-challenge-realm-param`, `read-401-www-authenticate-discoverability` (its paragraph lost
  its keyword), `lws-profile-equivalence` and `iana-ld-json-profile-equivalence` (both
  paragraphs are gone).
- *The Approved seed `conneg-media-type-equivalence` is retired,* and its successor
  `conneg-lws-json-honored` is a Draft entry. The obligation narrowed to one media type, which
  D-0057's rule would let keep Approved, but the sentence was rewritten, and its Content-Type
  clause now covers every representation selected, not only the three requested. As in D-0040,
  D-0057 and D-0086 the judgement is flagged for Erich: promoting it is moving it above the
  generated marker.

31 blocks are new: seven for discovery (`authz-401-storage-link`, `authz-prm-conforms-rfc9728`,
`authz-prm-authorization-servers`, `authz-client-discovery-validation`,
`authz-client-resource-metadata-same-origin`, `authz-client-prm-resource-matches`,
`authz-client-storage-root-same-origin`), two for content negotiation (`conneg-lws-json-honored`,
`conneg-lws-profile-isomorphic`) and 22 for moving (`capability-move-*`,
`containment-integrity-move`, `move-*`, `notification-activity-move`, `security-move-*`,
`privacy-move-redirect-access-control`). The clauses of the security and privacy considerations
carry BCP 14 keywords, so they are catalogued, as `security-notifications` was.

**The three suites move to their 15 October WDs.** Five SAML clauses call `saml:NameID`,
`saml:Issuer`, `saml:SubjectConfirmationData` and `saml:Audience` elements and `Recipient` an
attribute, where they said assertion and parameter; two CID clauses say "the JWT" for "the ID
Token" and "key ID" for "key id"; no OpenID Connect clause changed. Every entry keeps its slug.
The snapshots replace the old ones, and the whole catalog holds **321 requirements** (254 MUST,
29 SHOULD, 38 MAY), 272 of which bind a server or an authorization server.

**Format 0.14.0** (awaiting review) is the first format to change what an older definition relies
on:
- `${as.resource}`, the storage the anonymous probe's 401 links to, replaces `${as.realm}`;
  `${as.uri}` is the first issuer in the `authorization_servers` of the protected resource
  metadata the challenge names. **The engine still reads the challenge of the earlier drafts**
  (`as_uri` and `realm`) from a server that sends it, and logs that it did, so that a run against
  a server that has not followed the draft yet tests everything else; the tests of the challenge
  fail such a server. Every target server Touchstone is run against is in that position today.
- `sameOrigin`, on parameter and JSON expectations: the value has the scheme and authority of a
  URL, for the discovery checks.
- `rdfIsomorphicWith`, on a response: the URL fetched again with another media type encodes an
  isomorphic RDF dataset, each response read by its own `Content-Type` (JSON-LD with the bundled
  contexts, Turtle, TriG, N-Triples, N-Quads).
- For client rules, `discoveryValid` replaces `realmContainsRequest` (OBSERVATION.md section 4.10).

**The bundled `lws/v1` context is replaced** (amending D-0026). The copy of the 22 June draft's
inline context mapped terms the vocabulary has since renamed (`mediaType`, `as:totalItems`), so a
correct Turtle representation would not have been isomorphic to the JSON-LD the harness read.
`https://www.w3.org/ns/lws/v1` still answers 404, so the bundled file is the context the Working
Group's CI builds from `lws10-vocab/vocabulary.yml`, as published at
`https://w3c.github.io/lws-protocol/lws10-vocab/vocabulary.context.jsonld` after 9a08ff6
(Last-Modified 19 October 2026 13:37 GMT), unmodified; sha256
`b2dda589fea8bb68cdd8f741c46f60e0f439dd303d6765a94498031b18033e50`. It is what the WG's own check
of its tabbed examples reads lws+json with. Nothing is fetched at run time.

**The definitions follow the draft**, 221 server tests (181 MUST, 29 SHOULD, 11 MAY; was 205), citing
243 of the 272 requirements that bind a server or an authorization server:
- Every citation names the new drafts. `anchors.json` was rebuilt from the archived snapshots,
  keeping the editor's-draft entries, which `fetch_anchors.py` would have dropped.
- **Challenges.** The 401 tests expect `resource_metadata`; `getContainer-private-unauthorized`
  also expects it on the requested URL's origin. New: `protected-resource-metadata` and
  `protected-resource-metadata-data-resource` (the metadata is JSON whose `resource` is the URL
  requested, character for character, and which names an authorization server) and
  `storage-root-same-origin` (the linked storage's root is on the requested origin; inapplicable
  when its description cannot be read without a token). `discovery-unauthorized-response-headers`
  becomes a MUST, closing open question 1 of definitions/README.md.
- **`authz-token-multiple-audiences-rejected` is retired**: it asserted "contains exactly one
  value", which the draft dropped. A stricter server is not wrong, so nothing replaces it; the
  identity `alice-multiple-audiences` and the fault `MultipleAudiences` stay, unused.
- **Content negotiation.** `container-conneg` asks for `application/lws+json` alone.
  `container-conneg-vary` applies only to a container that also answers `application/ld+json`,
  since a single representation does not depend on Accept. `container-conneg-weighted` ranks an
  invented type above `application/lws+json`, where it ranked `text/html` above ld+json: a server
  with HTML views honoured the client's first choice and was failed for it. The SHOULD
  `container-ld-json-lws-profile` is replaced by `container-lws-profile-ld-json` and
  `container-lws-profile-turtle` (MUST), which apply when the server selects that media type and
  then require the profile in its Content-Type and `rdfIsomorphicWith: application/lws+json`.
- **Linksets.** `linkset-up-not-redirected` now requires the refusal of an up link to a container
  that does not exist (a NegativeTest, MUST); new `linkset-patch-preserves-server-links` (MUST).
- **Moving**, a new manifest `core/moving.yamlld` with twelve MUST tests:
  `discovery-move-capability`, `move-data-resource`, `move-updates-container-etags`,
  `move-keeps-identifier-content-and-links`, `move-invalid-destination-refused`, `move-container`,
  `move-container-into-itself-refused`, `move-container-refused-without-container-support`,
  `move-refused-without-capability`, `move-needs-create-in-destination`,
  `move-needs-delete-of-resource` and `move-notification`. Each reads the storage description
  first and applies only to the storages its precondition describes. A move patch replaces
  `/linkset/0/up/0/href`, as the draft's examples do; a linkset laid out otherwise makes the test
  inapplicable, after `move-data-resource` has checked that the linkset shows the up link at all.
  Not tested: a storage that does not preserve identifiers (`move-new-identifier-response`), whose
  test no reference deployment could exercise, and the redirects and cross-storage moves the draft
  leaves to servers.

**Client rules.** `client-token-for-containing-realm` becomes `client-token-after-discovery-checks`
(MUST). The session's decoy now answers with a 401 whose protected resource metadata is in order,
but whose Link names a storage, `_t/vault/`, whose public description puts the storage root on
another origin; a client that does not check asks for a token for that storage. The other two
checks need a second origin or wrong metadata, which a session does not have: they are listed in
`NOT_JUDGED` with a new kind, *untried*, beside four move-capability client halves that do not
show in what a client sends. `client-linkset-write-conditional` also cites `move-request-json-patch`.
A proxy session cannot know where a real server's storages have their roots, so the new rule is
inapplicable there (20 such rules, was 19). The rules cite 66 of the 85 requirements that bind a
client or a receiver.

**The reference deployment follows the draft.**
- `RefLwsServer` answers a 401 with `Bearer resource_metadata="…"` and the storage link, and
  serves protected resource metadata at `/.well-known/oauth-protected-resource` followed by the
  resource's path (RFC 9728 section 3.1). Its token validator accepts an `aud` that includes the
  storage.
- It serves a container as `application/lws+json`, as `application/ld+json` and
  `application/json` (the same document), and as `text/turtle`, with the profile in the
  Content-Type when it was asked for. The Turtle is written from the listing by hand, not
  converted by Jena, so that `rdfIsomorphicWith` compares two independent readings of the
  context: the context scopes `format`, `size` and `modified` to data resources, so a contained
  container is only typed.
- Its linksets show the server's own links, `up` and `type`, in the resource's link context. A
  patch that changes `type` is refused with 409; one that changes `up` is a move, refused with
  409 unless the destination is an existing container of the storage that is not the resource
  itself or inside it, and with 403 unless the agent may delete everything moved and create in
  the destination. A move is atomic, keeps the identifier, gives both containers a new ETag, and
  sends one `Move` activity to each subscriber whose topic covered the resource before or after.
  It describes `MoveResource` with `appliesTo [DataResource, Container]` and
  `preservesIdentifier true`; the trap `dataMovesOnly`, set in client sessions and the trapped
  deployment, describes it bare, and the open deployment moves nothing. So each move test
  applies to one of the three.
- `RefLwsClient` makes the three discovery checks, caching storage descriptions; its twin
  `SKIPS_DISCOVERY_CHECKS` replaces `TOKEN_FOR_FOREIGN_REALM`.
- Client sessions route `/.well-known/oauth-protected-resource{base}/s/{sid}/storage/…` to the
  session's storage and `…/p/{id}/…` to a proxy target. A deployment behind a front proxy needs
  that prefix forwarded as `/.well-known/lws-configuration{base}/` already is.
- RFC 9728 builds the metadata URL from the URL requested, query and all, so a 401 to a request
  that carried its token in the query would echo the token in `WWW-Authenticate`. The reference
  server leaves an `access_token` parameter out of the resource identifier it reports (RFC 6750
  section 2.3 makes it a credential, not part of the name), and client sessions redact the
  credential fields of every URL quoted in a recorded `WWW-Authenticate`, as they already did a
  `Location`'s. `ClientSessionToolsTest` caught the echo.

Verified:
- `clause_hash.py --check` passes on all six catalogs; `check_drift.py` reports no drift and no
  dead anchor against the 19 October core and the three 15 October suite snapshots;
- `tools/definitions/check.py` passes 7 of 7;
- `./mvnw -B -o clean verify` is green in all five modules (115, 24, 114, 15 and 6 tests). That includes
  `DefinitionsSelfTest`: the compliant deployment passes 218 of the 221 definitions, and the
  other three are inapplicable to it (`pagination-single-page`, `move-refused-without-capability`,
  `move-container-refused-without-container-support`); the trapped and open deployments run the
  move tests the compliant one cannot; the broken storage fails the new challenge, metadata and
  move-authorization tests as well as the old ones. `ClientRulesSelfTest` has the new twin fail
  exactly `client-token-after-discovery-checks`. New engine tests cover `sameOrigin`, the RDF
  reading (a Turtle body that states a contained container's `modified` is not isomorphic) and
  the discovery of `${as.*}`, with and without the earlier challenge.

**Needs Erich's review before merge:**
1. `conneg-lws-json-honored` left Draft (above).
2. The engine's fallback to the earlier challenge, and format 0.14.0 dropping `as.realm` and
   `realmContainsRequest`.
3. Retiring `authz-token-multiple-audiences-rejected` with no successor.
4. The readings in the new tests: the `/linkset/0/up/0` position, `container-conneg-vary`'s
   precondition, the invented media type in `container-conneg-weighted`, and the three
   conditional MUSTs (profile, storage root) being inapplicable rather than failed when the
   server makes the other legal choice.
5. The decoy trying only the storage-root check, and the *untried* kind in `NOT_JUDGED`.

Drafted by an agent; waits on branch `spec/wd-2026-10-19`.

## 2026-10-26

### D-0101 — format 0.15.0: an agent's identifier is a CID URL, not a WebID
The LWS drafts never say "WebID". lws10-core calls an end user's identifier the subject, which
MUST be a URI; lws10-authn-openid has the verifier dereference it to a controlled identifier
document (CID 1.0) whose `lws:OpenIdProvider` service names the issuer; the self-signed suite takes
an HTTPS URL, a `did:key` or a `did:web`. "WebID" is Solid's term, for an HTTP URI whose profile
names its provider with `solid:oidcIssuer`; LWS replaced both the profile and the predicate.
Touchstone nevertheless named the identifier `webid` everywhere, and every target that configured
one repeated the Solid term. Halcyon and lws-drupal made the same change on the same day, and
lws-server relabelled its console.

Format 0.15.0 renames it `cidUrl` wherever it is an interface, and keeps every earlier name:

| | before (still accepted) | 0.15.0 |
|---|---|---|
| an identity's template | `webid:` | `cidUrl:` (one or the other, never both) |
| variables | `${identity.<name>.webid}`, `${self.webid}` | `${identity.<name>.cidUrl}`, `${self.cidUrl}` |
| a target property | `webid.<name>` | `cidUrl.<name>` |
| an environment variable | `TOUCHSTONE_WEBID_<NAME>` | `TOUCHSTONE_CID_URL_<NAME>` |
| a client session's identity (JSON) | `webid` | `cidUrl`, beside `webid` with the same value |

The new name wins when a target sets both. The schema's `$id` and `Definitions.SCHEMA_ID` are
`…/definitions/0-15-0`; the context and vocabulary gain `lwst:cidUrl` and keep `lwst:webid`,
described as its deprecated name. The change is additive: every 0.14.0 definition validates and
runs unchanged, which `DefinitionLoaderTest` and `CidUrlNamesTest` now pin. The definitions, the
client lab, the docs, the GitHub Action (which passes both sets of variables) and the target
servers' scripts use the new names. For a did:key subject the value is a DID, not a URL; the
variable keeps one name for the subject whatever its scheme, as `webid` did.

Two Solid names stay, because they are Solid's and an interoperating client may use them: the
reference OpenID Provider advertises the `webid` scope and the reference client requests it. The
Community Solid Server target's comments keep "WebID", which is that server's own term.

Checked:
- `./mvnw -B verify` is green in all five modules (119, 24, 114, 15 and 6 tests); the four new
  core tests are the aliases. `DefinitionsSelfTest` passes as before.
- `tools/definitions/check.py` passes 7 of 7, with the JSON-LD graph unchanged at 17834 triples,
  run with `LWS_TEST_SUITE` pointing at a clean clone of lws-test-suite `b8cb134`: the local
  checkout's `lws10/auth/oidc` and `saml` are uncommitted symlinks into a path that does not
  exist, so the lint and coverage steps cannot read them there.

**Needs Erich's review before merge:**
1. The names: `cidUrl`, `TOUCHSTONE_CID_URL_<NAME>`, and calling a did:key subject a cidUrl.
2. Keeping the Solid `webid` scope in the reference OpenID Provider and client.
3. When to retire the aliases (TODO.md).

Drafted by an agent; waits on branch `cid-url-names`.

### D-0102 — Factoidal as a target server, tested at an origin of its own
Erich asked for [Factoidal](https://github.com/danbri/factoidal-core) (Dan Brickley; RDF and LWS written in Lean 4 and
compiled to one wasm module that Node.js runs; Apache-2.0) to join the target servers. It does as
`targetservers/factoidal`: `factoidal lws-serve --authz`, the LWS server and its authorization server in one process,
adapted from factoidal-core's own `deploy/lws-target`. alice owns the storage as the fixture host serves her, and the
harness mints tokens with the server's signing key (`factoidal authz-keys /data/as --private`, the first key of the
set); tokens are for the storage `/.well-known/lws-storage`, as Factoidal refuses one for the root.

Two departures from the contract:

- **Not from a commit.** Its wasm module is built by a Lean 4 toolchain and is not in the repository, so the image
  unpacks the release's npm package, `@factoidal/core` 0.18.0 (tag `v0.18.0`, `788ee43`), checked against the
  registry's `dist.integrity` (`FACTOIDAL_VERSION`, `FACTOIDAL_INTEGRITY`). The package has no dependencies.
- **Not behind the router.** 0.18.0 builds absolute URLs from `--base`, path included, but writes every other
  reference root-relative (`Location: /x/`, `Link: </>; rel="up"`, `</x/.acl>`); under `/targets/factoidal/` those
  resolve outside the target, and the harness's setup stops at "the server made /touchstone/ instead". It answers
  404 to a prefixed path, so `keep` and `whole` do not help, and rewriting its headers in the router would test the
  router. So a target's `touchstone.env` may name the URL it is tested at, `TS_URL` (here `http://factoidal:8080`),
  which `run-all.sh` and `interop-all.sh` use instead of `<router>/targets/<name>`; `compose.local.yaml` gives the
  server that URL as `LWS_PUBLIC_URL`, and `compose.interop.yaml` lets the clients go there. A deployment behind a
  path prefix cannot test it until Factoidal resolves its references against the base URL, so its service is in the
  compose profile `own-origin`: a plain `docker compose up -d` of a deployment leaves it out, and the scripts, which
  name every target they test, start it.

**Verified** (2026-10-27) with Touchstone `5fa668a`: `run-all.sh factoidal` (Docker Desktop on Windows), run
`585775ae`, 221 tests, 212 passed, 0 failed, 9 inapplicable (the three SAML tests, as it is configured with no SAML
identity provider; three for servers that do less than it does: a linkset without PUT, moving data resources only, no
moving at all; the move test for a storage that says it keeps identifiers; single-page pagination, as a page holds
four members; and `type-search-content-location-protected`, as its search response names no result resource),
conformant; test for test the same as a run made by hand that morning, `f8e37aa5`, and again with the profile,
`182b21a6`. `interop-all.sh` was not run against it.

## 2026-10-29

### D-0103 — Touchstone may drive clients: a driver protocol, an MCP harness and starter kits (phase C8, proposed)
Erich asked for a Touchstone MCP harness that drives LWS clients, with a common interface in each
language for client developers to map their clients to, since there are now clients beyond
lws-client. That reverses part of D-0075, which rejected an adapter contract and an
MCP-controlled client harness, and part of D-0085, which kept the client MCP tools read-only. So
it is a new decision, and CLIENT-TESTING.md gains phase C8 and section 14.

Erich settled four questions, each as recommended:
1. **A second path, not a replacement.** The developer still drives by default, and a client
   without an adapter is tested as before. The rest of D-0075 stands: Touchstone implements the
   servers itself, HTTP is the only thing judged, and the rules are the same.
2. **A protocol Touchstone owns,** `touchstone-driver/1` ([`driver/PROTOCOL.md`](driver/PROTOCOL.md)).
   It starts from lws-client's `lws-driver/1`, whose eleven adapters have driven lws-client's
   clients through sessions since D-0088, and keeps its framing, messages and conventions. It
   renames or drops what was lws-client's API rather than the drafts': its error classes, its
   single-page reads, `linkset_url`, `accepted_query_formats`, the retired `didKey` (D-0058) and
   the bearer `realm` (D-0100). It adds `saml` (D-0087) and `update`'s `links`. PROTOCOL.md
   section 7 lists each change. Adopting `lws-driver/1` as it is would have made one client
   library's API what every client is measured against: D-0075's neutrality argument, applied to
   clients.
3. **Starter kits in the repository,** for the ten languages of lws-client: an interface, a
   runner and a stub for each, as templates to copy, not packages published to ten registries.
4. **The steps in the rules.** Format 0.16.0 gives a rule `drive`, the steps that make a client do
   what the rule judges (OBSERVATION.md section 12).

**How D-0075's three objections are answered** (CLIENT-TESTING.md section 14.1): the adapter is
the client developers' code, so the per-language cost stays with them; driving is optional, so a
web client needs no browser automation from Touchstone; and the traffic decides, never the
adapter, so a drive that stops is a note beside its rule, never a failure.

**Clarified while drafting:**
- `drive` sits beside `task`, not inside it as the question put it: 42 of the 53 rules have no
  task, and passive rules need driving too. A rule with a task starts it with a `startTask` step.
- Drive steps take `EXECUTION.md`'s templates and captures. Gate C's "rules have no variables"
  still holds where outcomes are decided, in `observe` and `expect`: the lint allows `${` only in
  drive steps' arguments.
- A driven session's EARL mode is `earl:automatic`; one a person drives stays `earl:semiAuto`.
- The driving tools live only in harness-mcp's stdio profile. The hosted endpoint keeps D-0085's
  read-only tools. Adapters are registered in configuration and the tools take a client id, as
  server targets are registered and tools take a target id (DESIGN.md §7.1).
- Proxy sessions are not driven in format 0.16.0: the session's identities do not exist on the
  real server behind one.

**Gate D.** The protocol, its JSON Schema and OBSERVATION.md section 12 wait for Erich's review,
and nothing of C8 is built before the gate closes. `driver/protocol.schema.json` is generated by
`tools/driver/gen_schema.py`. `tools/driver/check_schema.js` compiles it with Ajv in strict mode,
as `tools/definitions` does: it accepts the protocol's 12 example lines and rejects 13 broken ones,
among them an `lws-driver/1` hello, a retired auth kind and an error named after a library's
exception.

**Open at the gate:**
1. The operations and their names (PROTOCOL.md sections 5 and 7), and the lws-client operations
   dropped.
2. The inbox. The driver hosts it and asks the adapter to verify each delivery, as `lws-driver/1`
   does, so the client's verdict becomes the inbox's answer. A client whose inbox is a server of
   its own cannot show that server this way; an operation for an inbox the client hosts could
   come later.
3. The default identity of a drive: alice, with `cid` when the client supports it, otherwise
   `bearer`.
4. The kits' ten languages, and their CI outside `./mvnw verify`, in a container per toolchain.
5. lws-client's move to `touchstone-driver/1`, which happens in Erich's lws-client repository
   (C8.4).

The documentation changes when C8 is built. Until then the methodology's "Touchstone never drives
the client" is still true.

### D-0104 — Gate D closed: `touchstone-driver/1` and format 0.16.0's `drive` frozen
Erich reviewed the questions D-0103 left open and settled each as recommended:
1. **The operations** of PROTOCOL.md section 5 stand, without the lws-client operations section 7
   drops. Operations can be added within `/1`; none can be removed.
2. **The inbox:** the driver hosts it and the adapter verifies each delivery (`verify_notification`).
   An inbox the client hosts itself can come later, within `/1`.
3. **A drive's default identity** is alice: with `cid` when the client supports it, otherwise
   `bearer`.
4. **Starter kits for all ten languages.** Their runners may start from lws-client's adapters,
   which already do the framing in each language; lws-client is MIT-licensed, so a kit that does
   keeps its notice. CI checks them in a container per toolchain when `driver/` changes, outside
   `./mvnw verify`.
5. **lws-client's move to `touchstone-driver/1`** is done by the agent working on Touchstone, in
   the lws-client repository, at C8.4.

Frozen: [`driver/PROTOCOL.md`](driver/PROTOCOL.md), `driver/protocol.schema.json`
(`$id …/schema/driver/1`) and OBSERVATION.md section 12. Phase C8.1 starts: format 0.16.0 in the
definitions schema and the lints, `harness-driver`, the reference adapter and `DriverSelfTest`.

### D-0105 — C8.1: the driver, the reference adapter and the drives
Phase C8.1 (CLIENT-TESTING.md section 13) is built, on branch `clients/driver`.

**Format 0.16.0** (OBSERVATION.md section 12, frozen at Gate D, D-0104). The definitions schema
(`$id …/0-16-0`) gives a client rule `drive`, a list of steps of three kinds: an operation of the
driver protocol, `startTask`, or `waitSeconds`. The context makes `drive` a JSON literal (`@json`),
so its steps need no terms of their own, and the export check copies it as it is. The Java lint
(`ClientRuleLint`) and the Python lint check a drive against the frozen protocol:
- its operations and their arguments, read from `driver/protocol.schema.json`, which harness-core
  bundles (`DriverProtocol`; `gen_schema.py` writes both copies, and a test keeps them identical);
- its variables and earlier captures;
- `startTask` only in a rule with a task, and only once.

Ten schema negative controls cover drives. `Templates` is public, for the driver.

**Three clarifications of section 12, found while writing the drives.** None changes a rule.
- *`service.<Type>`*, a variable section 12 lacked. Access requests, subscriptions and searches
  need the storage's service endpoints. The protocol's `services` is an array, and a JSON Pointer
  cannot pick an entry by type. The value is the first service of that type in the description the
  client found when it was set up, and a drive naming a service the storage does not describe
  never starts. It is the drives' counterpart of `EXECUTION.md`'s `service.<Type>`.
- *`drive.inbox` is a URL of each rule's own*, and every URL under it is an inbox too. One URL for
  the whole session would fail the reference client on `client-subscription-own-inbox`. A drive
  that subscribes twice uses `${drive.inbox}container` and `${drive.inbox}note`.
- *The driver waits for deliveries after each drive*, until the session has none awaiting an
  inbox's answer, so a forgery a drive arms applies to that drive's notification.

PROTOCOL.md section 5.2 now also says what the driver has always needed: it verifies deliveries
in a second process of the same adapter, so a delivery never waits for an operation in progress.
An adapter must not assume it is the only process of its kind.

**`harness-driver`**, a new module (plain Java, Jetty for the inbox, no Spring):
- `AdapterConnection` speaks the protocol and checks every line against the schema (networknt,
  string API, D-0016). A line over 16 MiB, a line that is not JSON, a response to another request,
  a result that breaks the schema, or silence past the timeout makes the adapter broken. That ends
  its drive and is never a finding.
- `AdapterLauncher` runs a registered command, its stderr to a log of its own.
- `SessionClient` drives the session API. It signs in at the session's OpenID Provider for
  `credential.<name>.idToken`, as the reference client does, and the session key stays inside it.
- `Inbox` passes each delivery to `verify_notification` and answers 202 or 401.
- `DriveRunner` and `Driver` set up the client as alice (CID when its hello lists it, otherwise
  bearer, D-0104), find the storage through the client, and run each drive in a container of its
  own. Each rule gets a note, which never decides its outcome.
- `AdapterRegistry` reads `adapters.yaml`, the registry of commands and services
  (CLIENT-TESTING.md section 14.3). The repository's copy registers the local service and no client.

**`touchstone drive`** (harness-cli):
- It takes a client id and a service id from the registry, and writes `results.json` (the results
  with each rule's note), `earl.ttl` and `junit.xml`.
- It exits 0, 1 on a MUST failure, or 2 when there is no verdict.
- It prints the session page with its key only with `--show-page`.

**The session API** takes `"driven": true` when a session starts. It is said once, like `proxy`,
and makes the EARL mode `earl:automatic` (OBSERVATION.md section 12). A person-driven session
stays `earl:semiAuto`.

**The reference adapter** (`RefAdapter`, harness-fixtures). The reference client was one script,
with its twins' mistakes as branches in it. Its HTTP, discovery and token exchange move unchanged
into `RefHttp`, which the script and the adapter share. `RefInbox`'s checks become a static
`verify` that the adapter's `verify_notification` calls too. Each twin makes its mistake inside the
operation it concerns: `PUT_UNCONDITIONAL` in `update`, `SHARES_INBOX` in `subscribe`, and so on.
Where the protocol leaves a choice to the client, the adapter chooses as a careful library would:
- it makes a write conditional on what it reads first, when the drive gives no `If-Match`;
- it updates a linkset that does not allow PUT with JSON Patch;
- it tries a richer query format first, and falls back to the baseline when refused;
- it starts a search whose page was refused again;
- it never sends a lost create again.

The map of which rules each twin is aimed at moved from `ClientRulesSelfTest` into
`fixtures.client.Twins`, which both self-tests use. `ClientRulesSelfTest` and
`ProxyRulesSelfTest` pass unchanged after the move (91 tests).

**Drives.** 20 of the 53 rules have one. The other 33 are tried by the setup's traffic (every
token request and every storage request) or by other drives:
- the linkset writes;
- paging;
- one access request and one grant;
- the four tasks of core;
- the decoy and the expired token;
- switching to OpenID and to SAML;
- subscriptions and the four forgeries;
- the expired search page.

**Verified** (`DriverSelfTest`, CLIENT-TESTING.md section 14.5), with the reference adapter in
process:
- the reference client passes all 53 rules ("no MUST failure in 41 MUST rules exercised, of 41 that
  apply"), every drive runs to its end, and the EARL mode is automatic;
- each of the 54 twins fails exactly the rules `Twins` aims it at;
- the same adapter in a process of its own is driven the same way;
- a session of one area drives only that area's rules.

`DriveCommandTest` runs `touchstone drive` against a registry naming the reference adapter as a
command, and `AdapterConnectionTest` covers the adapters that break the protocol.

The self-test's session has an index without lag, as `ClientRulesSelfTest`'s does, so the twins
skip the drives' pauses (`Options.withoutPauses`). The reference client keeps them. That brings the
57 sessions from 316 to about 65 seconds. `tools/definitions/check.py` passes 9 of 9 (the export
check copies `drive` as a JSON literal).

**Not done:**
- the MCP tools (C8.2);
- the checker and the starter kits (C8.3);
- lws-client's move to the protocol, and the docs (C8.4).

Until C8.4, the docs still say that Touchstone never drives a client.

### D-0106 — C8.2: the MCP driving tools, stdio profile only
Phase C8.2 (CLIENT-TESTING.md section 13) is built, on branch `clients/driver`.

**The tools.** Eight tools in harness-mcp, in a `@Profile("stdio")` bean, so the hosted
streamable endpoint never lists them:
- `list_driven_clients`;
- `drive_client` (in the background, with progress) and `get_drive`;
- `drive_rule` (one rule's drive, and the rule's outcome so far);
- `client_operation` (one protocol operation);
- `start_task` and `arm_fault`;
- `stop_driven_client`.

**An open session, not a run.** An agent working both sides needs a driven session that outlives one
call: drive a rule, run an operation, start a task, read the findings, drive again. So
`harness-driver` gains `DriveSession`: an open client session with its running adapters and inbox.
`Driver.drive` is now a loop over one. A session the driver did not start can be attached to,
given its page's address with the key.

**Keys stay with the driver.** A tool names a session by the id of one this server drives, or by a
session page's address with its key. The read-only client tools of C7 read a driven session by its
id: `ClientSessionTools` asks the driver's registry, and `SessionClient.read` fetches only the
description, the results and the traffic log. No answer carries a key, and an error never repeats an
address that holds one.

**One registry for clients and services.** The driving tools use the services `adapters.yaml`
names, as `touchstone drive` does, not `touchstone.clients.services`, which still governs the
read-only tools. Section 14.3 said the latter; it now says the former. Two lists of services for one
driver would differ sooner or later.

**Found by the stdio test:**
- *A tool answer cannot carry a Jackson 2 `JsonNode`.* Spring AI's serializer does not write it as
  JSON, so `parent` came back empty to the agent. Results and evidence now leave as maps, as the C7
  tools' already do. A test that calls the tools in process would never have shown this.
- *A killed server left its adapters running.* On Windows, `Process.destroy` kills the server
  without its shutdown hooks. Its adapters then lived on long enough to hold their logs open. The
  protocol already says an adapter exits at the end of input. `RefAdapter` now does so even while
  its HTTP clients keep threads, and the test waits for the server's children.

**Verified:**
- `TouchstoneMcpStdioTest` runs the server as an agent does, a process on stdio, with the reference
  adapter registered as a command. It drives a rule, runs `discover_storage` and `create_container`
  through `client_operation`, starts a task and does what it asks, arms a fault, and reads the
  findings by the session's id. It also sees `drive_rule` refuse an unregistered client.
- `DriverToolsTest` covers each tool, a background drive to completion, and the refusals: an
  unregistered client, a session of an unregistered service (without repeating its key), an unknown
  session, and an unknown rule.
- `TouchstoneMcpEndToEndTest` finds none of the eight on the hosted endpoint.

### D-0107 — C8.3: the adapter checker and starter kits in ten languages
Phase C8.3 (CLIENT-TESTING.md section 13) is built, on branch `clients/driver`.

**The checker.** The command is `touchstone driver check -- <command>` (`AdapterChecker`). PROTOCOL.md
section 6 had it check an adapter "against a local client session". The checker as built needs no
session: it checks the protocol, and leaves conformance to a drive. Section 6 now lists what it
checks:
- the hello, and `configure`;
- an answer to every listed operation, sent with its required arguments only and a storage that
  cannot be reached (`https://storage.invalid/`);
- `unsupported` for every unlisted operation, and for one the protocol does not define;
- `invalidArguments`, with a null id, for a line that is not a JSON object;
- a clean exit after `shutdown`.

A listed operation that answers `unsupported` fails. With only required arguments sent, that answer
means the hello lists something the client lacks. The Kotlin kit showed why this matters: Kotlin
compiles an inherited default method into a bridge in the class, so detecting overrides by declaring
class listed all 29 operations. The checker passed that hello until this rule. `AdapterCheckerTest`
passes the reference adapter, and fails, each on exactly one check, an adapter that hides an
operation and one that claims one.

**The schema disagreed with the protocol on null.** PROTOCOL.md section 4 says an optional result
member may be omitted or null, and both mean absent. The schema accepted null in optional arguments
only. So an adapter answering `"etag": null`, as Python's `headers.get` and JavaScript's
`Headers.get` naturally do, would have been called broken. The document wins where the two disagree
(PROTOCOL.md, opening). `gen_schema.py` now lets optional members of results be null; required ones
still may not be. This is a correction within `/1`, not a change to it: no adapter that kept the
document is refused by it. `check_schema.js` holds both cases.

**A relative program in `adapters.yaml`** is now found in the client's `directory` on every
platform. Linux and macOS did that already. Windows's process creation looks only beside the driver
and on the PATH, so a kit's `command: [build/lws-driver-adapter]` failed there.

**The kits** are in `driver/kits/<language>/`: Java, Kotlin, JavaScript (with TypeScript types),
Python, Go, Rust, C#, Swift, PHP and C++. Each has an interface with one method per operation, each
defaulting to `unsupported`; a runner for the whole protocol; a stub that implements only
`configure`; and a README.

I wrote the Java kit. Four agents, working in parallel from one brief, wrote the other nine to its
shape. Each kit was then built and checked again here. How each runner learns what is implemented
(CLIENT-TESTING.md section 14.4):
- *by detecting overrides*: reflection in Java, Kotlin (bridges excluded), C#, PHP, JavaScript and
  Python, and member pointers at compile time in C++;
- *by declaration*: Go, Rust and Swift, whose runners answer anything undeclared `unsupported`
  without calling it.

Choices worth knowing:
- *Names that are keywords:* C++ has `delete_` and Rust `move_resource`.
- *JavaScript and Python* call the client's name and auth `clientInfo()`/`authKinds()`, so that a
  field named `client` cannot shadow them. The TypeScript types are `.d.mts` files, the only kind
  `tsc` pairs with `.mjs`.
- *Stray output:* every runner routes it to stderr, so a client's stray print cannot corrupt the
  protocol.

**Versions** were verified when pinned:
- nlohmann/json v3.12.0, fetched by CMake with its SHA-256 (GitHub releases);
- serde_json 1.0.154 (crates.io);
- Kotlin 2.4.21, kotlinx-serialization-json 1.12.0 and maven-shade-plugin 3.6.2 (Maven Central);
- Go 1.27.3 (go.dev);
- the images `maven:3.10.0-eclipse-temurin-25`, `swift:6.4.1-noble`, `php:8.5.12-cli`,
  `golang:1.27.3-trixie`, `rust:1.97.1-slim-trixie`, `node:22.22.0-bookworm-slim`,
  `python:3.13-slim-trixie`, `gcc:15` and `mcr.microsoft.com/dotnet/sdk:8.0` (Docker Hub, MCR).

The Java kit uses Touchstone's own Jackson 2.22.2 and plugin versions, and targets Java 17.

**CI.** `.github/workflows/driver-kits.yml` builds each kit's stub in its toolchain's container and
checks it with `touchstone driver check`, which starts the stub with `docker run -i`. It runs when
`driver/`, the driver, the CLI or the core change. I ran the same steps locally for all ten:
34 of 34 each. `tools/definitions/check.py` gains a tenth check, `check_kits.py`: every kit has a
README and names every operation of the schema. So a kit that falls behind when `/1` gains an
operation fails it.

**The acceptance:** an adapter built from the Java kit over the reference client passes the drive
of C8.1. `DriverSelfTest` compiles the kit's files as they are, with a twenty-line adapter that
wraps `RefAdapter`, which now has a public `call`. It serves that adapter with the kit's own runner,
and every rule passes.

**Found on the way:** harness-clients installs a shaded jar, which carries its own copy of
harness-fixtures' classes. When harness-driver was built alone, a stale copy came first on the test
classpath, and the kit's adapter compiled against an old `RefAdapter`. harness-driver now lists
harness-fixtures first, as harness-mcp and harness-cli already did.

### D-0108 — C8.4: lws-client speaks touchstone-driver/1, and the drives play a careful application
Phase C8.4 (CLIENT-TESTING.md section 13) is done. Erich settled its scope before it began, each question as
recommended:
- lws-client's own MCP driver server moves to the protocol together with its adapters. Touchstone's interop runs
  use it to drive the clients against real servers, which Touchstone's driver, sessions only, cannot do.
- lws-client's `run-sessions.mjs` is retired: `touchstone drive` does what it did, from Touchstone's side. It
  was run once before it went, as the baseline the acceptance compares against.
- Touchstone's interop moves to the ported lws-client now.

**lws-client** (branch `touchstone-driver-1`, commit `ff51462`, one commit past its `main` at `8ccc83b`; **not
pushed**). The commit holds:
- the eleven adapters;
- the driver server: its hello, the catalog of 28 operation tools, `start_client`'s auth types, inbox answers 202
  or 401, and a setting `lws.driver.insecure-http`;
- `check.mjs`, which now checks every response and result against the protocol;
- `driver/PROTOCOL.md`, now a copy of Touchstone's, with the schema;
- its README, CONTRIBUTING and CI.

Every adapter gives `cid`, `openid`, `saml` and `bearer`, `search` in place of `search_all`, and `update` with
`links`. Every adapter passes `check.mjs` 41 of 41 and `touchstone driver check` 34 of 34. Insecure HTTP, which
`configure` can no longer ask for, comes from the adapter's environment, `LWS_DRIVER_INSECURE_HTTP=1`. The
nine-agent split (one for `check.mjs`, one for the server and docs, four for the adapters) worked from one shared
statement of the port's decisions.

**The baseline.** lws-client's runner, at `8ccc83b`, drove all eleven languages through a local session, from an
image built from that commit. Two things happened in it:
- The runner never asks for insecure HTTP, and a local session is plain HTTP, so its copy was given
  `allowInsecureHttp` for that run only.
- Six languages passed 45 rules each. For the other five (C#, Java, Kotlin, Python and Swift) the runner's
  scenario stopped at a `get_subscription` the session answered 404, so they passed 31.

No rule failed in any language.

**The acceptance:** `touchstone drive`, with each ported adapter run from an image of `ff51462`, against the same
service. Every one of the eleven languages:
- passes 52 of 53 rules and fails none;
- passes every rule the baseline passed, with no regression;
- gains 7 rules or 21, among them the four forgeries, the genuine delivery, SAML and the combined update. These
  are the rules the runner's scenario never reached, or reached with no inbox it could deliver to.

The one rule left untested, `client-query-baseline-after-415`, was untested in the baseline too. No lws-client
library tries a richer query format first, so no 415 ever happens.

One drive stops at its last step, in every language: `client-token-after-discovery-checks` reads the decoy. The
libraries refuse the decoy with an `authentication` error that has no HTTP status, and `allowStatus` cannot name
an error without a status. The rule passes; only its note says the drive stopped, and why.

**The drives play a careful application** (OBSERVATION.md section 12, a clarification). The first drive of a
ported lws-client, Java, failed three rules the baseline passed, and left a fourth untested:
- `client-put-conditional` and `client-linkset-write-conditional`: the drives gave `update` and `patch_linkset`
  no `If-Match`.
- `client-linkset-put-only-when-advertised`: the drive asked `update_linkset` of a container's linkset, which does
  not allow PUT.
- `client-restart-after-refused-page`: the drive never searched again after the 410.

The reference adapter had hidden all four, as it added its own `If-Match`, fell back to PATCH and restarted the
search inside `search`. A thin adapter, as the protocol wants it, does exactly what it is told. So the drives now
decide what the drafts leave to an application, as a careful one would:
- every write carries an `If-Match` from a read;
- a linkset that does not allow PUT is patched;
- after a refused page, the drive searches again.

The rules are judged as before, on the client's own requests. Behaviour inside an operation stays the client's:
following pages, not retrying a lost create, not repeating a refused PUT, and the discovery checks.

One twin had to follow. `LINKSET_PUT_UNADVERTISED` makes its mistake inside `patch_linkset`, as a library that
writes every linkset with PUT would. `DriverSelfTest` passes as before: 58 tests, the reference with every rule
and every drive to its end, and every twin exactly on its rules.

**Touchstone's interop:**
- `targetservers/clients/Dockerfile` pins `ff51462`.
- `interop.mjs` speaks the new tools: `cid`, errors matched by `http` and status, and `search`.
- `compose.interop.yaml` gives the driver `LWS_DRIVER_INSECURE_HTTP=1`.
- `interop-all.sh` gains `--client-source <dir>`, which builds the clients from a local lws-client checkout for a
  change not yet pushed.

**The interop run** (`interop-all.sh --client-source` with `ff51462`, Docker Desktop on Windows, run
`20261029T192326Z`) put the eleven ported clients against the seven targets, 77 combinations:
- *66 work fully.* That includes Factoidal, which D-0102 added to the targets after interop last ran: every
  client passes all eleven steps against it.
- *The other eleven are the Community Solid Server.* Every client fails there on the same three steps D-0097
  recorded for the old adapters: JSON Patch (415), the linkset (PATCH 415, then PUT 405), and notifications
  (`invalid_target`).

The port changed no result. The run needed two fixes to the script in Git Bash:
- MSYS rewrote the container path `/tools/lws.mjs`.
- Turned off, it handed Docker POSIX host paths that Docker read as `D:\d\...`.

`interop-all.sh` now detects Git Bash: it sets `MSYS_NO_PATHCONV=1`, and takes its own paths with `pwd -W`.

**For Erich: push lws-client's `touchstone-driver-1`.** Until `ff51462` is on GitHub, a fresh clone of Touchstone
cannot build the interop clients from the pin, and needs `--client-source` pointing at a checkout.

**Open, for later:**
- *Unknown arguments.* PROTOCOL.md section 8 says an adapter answers an argument it does not know `unsupported`.
  Neither lws-client's adapters nor Touchstone's starter kits do; they ignore it, and the checker does not test
  it. No driver sends one today, since Touchstone's driver and lws-client's server both check arguments against
  the schema. It matters as `/1` grows.
- *An empty `links`.* Every adapter treats `links: []` as a combined update with no Link header. No drive sends
  one.
- *An error without a status.* `allowStatus` cannot name one, which makes the decoy's drive stop at its last step
  (above). An `allowKinds` would need a format change.

### D-0109 — Factoidal's LWS client is driven through an adapter Touchstone keeps
2026-10-29. Erich asked for an adapter for the LWS client of Factoidal (D-0102), kept in Touchstone. This entry
clarifies CLIENT-TESTING.md section 14.4, which assumes a client's developers own its adapter.

**Why Touchstone keeps it.** Factoidal ships an adapter (`deploy/lws-client-adapter/adapter.mjs` in
factoidal-core), but for `lws-driver/1`, the protocol lws-client spoke until `ff51462` (D-0108). So
`driver/adapters/factoidal/` holds one for `touchstone-driver/1` until Factoidal's own speaks it; then
`adapters.yaml` points at theirs and this one goes. `driver/adapters/<client>/` is only for that case.

**What it wraps.** It wraps the library `@factoidal/core/lws/client`, not the `factoidal lws-client` command. The
command runs one operation per process: it keeps no token between operations, signs no CID credential, and has no
way to verify a notification. The library does all three: a session that lives as long as the client,
`selfIssued` credentials, and `verifyNotification`.

The package is 0.18.0, pinned with its integrity in `package-lock.json`: the integrity
`targetservers/factoidal` checks. The adapter is built on the JavaScript kit, imported from `driver/kits/js`
rather than copied.

**What it decides.** Very little, because the client reports each result in the shapes of `lws-driver/1`, which
`touchstone-driver/1` kept (`Report.lean` in Factoidal), and names each error the same way. The adapter:
- makes those names the protocol's kinds: a status-specific name is `http` with its status;
- cuts a followed listing at `limit`;
- gives an access document's one policy to the client as members;
- answers `unsupported` for what 0.18.0 cannot send: a write's `If-None-Match` other than `*`, `ifMatch` with
  `ifNoneMatch`, and a document with several policies. A document with no policy is `invalidArguments`.

One mapping follows from 0.18.0's API: `subscribe` is given its first topic as the operation's URL, and the client
finds the notification service from it through the storage description. The first drive gave it `serviceUrl`.
0.18.0 read that as a resource of the storage, asked it for its storage link, and stopped (`noStorageLink`), so
the ten notification rules were untested. A direct test showed 0.18.0 ignores an `endpoint` member, which
Factoidal's main branch has since added.

**Results.**
- *Check.* `touchstone driver check` passes 34 of 34, also in `node:24.21.0-trixie-slim` as CI runs it (a new job,
  `factoidal`, in `.github/workflows/driver-kits.yml`).
- *Drive.* `touchstone drive --client factoidal`, against the local client-session service, passes 52 of 53 rules
  and fails none.
- *As lws-client.* That is lws-client's result. The one untested rule is `client-query-baseline-after-415`, which
  no drive reaches. The decoy's drive in `client-token-after-discovery-checks` stops at its last step, as for
  lws-client: an `authentication` error with no status.
- *Sign-ins.* The drive signed in with `cid`, which the driver prefers. The OpenID and SAML drives pass. `bearer`
  was checked by hand only.

**Not done** (TODO.md):
- Factoidal in the interop matrix: lws-client's driver server would need the package and this adapter.
- Moving to Factoidal's next release.
- Handing the adapter to Factoidal.

### D-0110 — the servers and clients Touchstone tests, at their latest versions
2026-10-29. Erich asked for every LWS server and client Touchstone tests to be moved to its latest version. Each pin
against its upstream that day:

| Implementation | Was | Now |
|---|---|---|
| Halcyon (`next`) | `f173c88` | `e94e4d0`: "CID URL" for "WebID" in its UI, login paths and settings (the old names kept as aliases), and a watcher fix on Windows |
| lws-server (`master`) | `2bee2c6` | `aef56f2`: "CID URL" in its messages and sign-in page |
| sparq-lws-core | PR #6650, `5501efa` | `main`, `01b5ad8` (below) |
| Community Solid Server | PR #126, `311b367` | unchanged: the PR is open and its head has not moved since 7 October |
| lws-drupal (`main`) | `6f3dbe1` | `4ee4a5c`: "CID URL", and `cidUrl.<name>` in its example registry (D-0101) |
| lws-client, in lws-drupal | `8ccc83b` | `ff51462`, the commit the clients image builds (D-0108); its PHP library differs only in its README |
| lwsd | `v0.0.6`, `1999965` | `v0.0.7`, `c7fb260`: CORS for the LWS surface, 409 rather than 500 for a container that just appeared, webhook delivery into one of the storage's own containers, `--browser` |
| Factoidal, server and client | 0.18.0, `788ee43` | 0.26.0, `7a58d95` (below) |
| lws-client, the eleven clients | `ff51462` | unchanged: the head of its `main` |

None of the entrypoints needed a change. Halcyon's renamed keys are ones its entrypoint does not write (it writes
`enabled` and `allowedInternalHosts`); lwsd's launcher change is in `index.js`, and its entrypoint starts `jss` with
the plugin directly; sparq `main` still reads every `SOLID_SERVER_*` variable the entrypoint and local mode set.

**sparq: from a pull request to its main branch.** The target built the head of PR #6650. That PR was rewritten and
merged on 11 October as "type index and type search", and the LWS 1.0 mode it had carried reached `main` through
several PRs, among them #6728 (resources, containers and preconditions), #6730 (access requests and grants), #6731
(webhook notifications) and #6805 and #6806 (JSON Patch). `5501efa` is not an ancestor of what was merged. So the
target builds `main`, which since has RFC 9728 discovery (#7212), configurable CORS origins and an optional durable
store. Its toolchain is still Rust 1.97.1. The storage stays in memory: the entrypoint sets no
`SOLID_SERVER_DATA_DIR`.

**Factoidal 0.26.0.** Eight releases in three days, mostly XML and XPath. For the target, `lws-serve --authz` takes
the same options; it now holds a lock file in its storage directory, and says on standard error whether the storage
is sealed at rest. It still writes root-relative references: served by hand under a base URL with a path, a create
answered `Location: /probe…` with `</>; rel="up"`, the root linked `</.acl>`, and the prefixed path answered 404. So
D-0102's origin of its own stays. For the client, 0.26.0 adds what the adapter answered `unsupported` for
(factoidal issue 1116) and the notification endpoint (issue 1115), as TODO.md expected. The adapter now:
- gives a write's `ifNoneMatch`, `*` or entity tags, whole as `ifNoneMatchTags`, alone or with the `If-Match`;
- gives every policy of an access document as `policies`;
- gives `subscribe` its `serviceUrl` as both its URL and its `endpoint`, so the client POSTs there with no discovery,
  which is what the protocol's `serviceUrl` means.

It answers `unsupported` for nothing it lists. It does not set 0.26.0's `legacyChallenge`, which follows the 401
challenge of the drafts before 19 October and skips two discovery checks: a client session sends the current one.
Factoidal's own adapter still speaks `lws-driver/1`, so D-0109 stands.

**Verified** (2026-10-29), with Touchstone `26dd365` and these changes:
- *Factoidal's client.* `touchstone driver check` passes 34 of 34. `touchstone drive --client factoidal`, against
  the local client-session service, passes 52 of 53 rules and fails none; the untested one is
  `client-query-baseline-after-415`, as with 0.18.0. Only the `cid` sign-in was driven.
- *Factoidal's server.* Not in its image: the package's `factoidal lws-serve`, with the target's options at an origin
  of its own, under Node.js 22.23.4, with tokens minted as `run-all.sh` mints them. Run `a2f6df90`: 221 tests, 212
  passed, 0 failed, 9 inapplicable, conformant; test for test the same as that day's run of 0.18.0 (`run-all.sh`,
  `20261029T211900Z`).
- *Not yet.* `run-all.sh` and `interop-all.sh`, which build every image. Docker Desktop's WSL integration was down in
  this session (no `/var/run/docker.sock`), so no image was built and the other targets were not run.

## 2026-11-09

### D-0111 — the drafts of 9 November 2026: a create in a missing container, and 404 for 403
Erich asked for Touchstone to be compliant with the 9 November 2026 edition of the W3C LWS specifications.
`check_published.py` found new versions of two of the six documents:

| Document | Latest version on 9 November 2026 | Touchstone was on |
|---|---|---|
| LWS Protocol 1.0 | **WD 9 November 2026** (after a WD of 23 October) | WD 19 October 2026 |
| Authentication suite: SAML 2.0 | **WD 9 November 2026** | WD 15 October 2026 |
| Authentication suites: OpenID Connect, CID | WD 15 October 2026 | the same |
| Webhook notifications, search and type index | editor's drafts, not on `/TR/` | renders of 2 October, the same text |

The w3c/lws-protocol commits after 9a08ff6 (D-0100) to db64f56 (9 November) are five:
- **#263** (181ed0d, in the WD of 23 October), on a create in a container that does not exist. The sentence "If the
  target container /alice/notes/ does not exist, the server MUST return a 404 error status unless another status
  code is more appropriate" is gone. The create resource operation now "adds a new served resource to an existing
  container", a POST to one that does not exist is an example the server answers with the *Target Not Found*
  outcome, and the status table maps *Unknown Requester*, *Not Permitted* and *Target Not Found* to 401, 403 and
  404. None of that carries a BCP 14 keyword. The table gains one that does: "A server that does not want to reveal
  whether a resource exists to a client that is not permitted to access it MAY respond with 404 Not Found instead of
  403 Forbidden, as described in [RFC9110]." A note says the specification does not define creating several levels
  of containers in one operation.
- **#281** (bf85b7b): section references are ReSpec's, so two catalogued blocks say "Section 9.1 Resource metadata"
  where they said "Section 8.1" and "Section 9.3.2"; the IANA registrations cite core's own *Authorization* section.
- **#298** (cec4067): the SAML example's outer `</ds:Signature>` closing tag had been printed as a second
  `</ds:SignedInfo>`. No SAML clause changed.
- #300 and #302: the editors' preview and CI.

**The core catalog moves to WD-lws10-core-20261109** and still holds **215 requirements** (169 MUST, 23 SHOULD,
23 MAY; was 170, 23, 22). The 213 blocks whose text did not change keep their entries, aligned by position (the
draft repeats a few short sentences, "This property is REQUIRED." among them, so text alone does not align them).
- *The Approved seed `create-post-missing-container-404` is retired without successor.* Its sentence is gone, and
  what replaced it, the outcome and the table row, has no keyword; D-0057's rule retires an entry whose clause lost
  every keyword, and no definition may assert a clause the draft removed.
- *Two entries keep their slug with the new words:* `read-type-distinction-metadata-links` and
  `update-content-vs-metadata-prefer-set-linkset`, whose only change is the section reference.
- *One is new:* `status-404-instead-of-403` (MAY, Server), the table's sentence above.

**The SAML catalog moves to WD-lws10-authn-saml-20261109**: its extraction is byte for byte the 15 October one, so
only the snapshot, the header and the `sourceDraft` IRIs change. The whole catalog holds **321 requirements** (253
MUST, 29 SHOULD, 39 MAY).

**The definitions follow the draft**, 219 server tests (180 MUST, 28 SHOULD, 11 MAY; was 221), covering 243 of the
272 requirements that bind a server or an authorization server, as before:
- Every `source` and `specification` that named the 19 October core or the 15 October SAML draft names its
  9 November successor. Both snapshots have exactly their predecessors' section anchors, so `anchors.json` changes
  only its two keys (rebuilt from the archived snapshots, keeping the editor's-draft entries).
- **`create-in-missing-container-rejected` (MUST) and `create-in-missing-container-404` (SHOULD) are retired.**
  Both cited only the retired seed: the first held a server to a 4xx and no side effect, the second to the 404.
  Neither survives as a requirement: the 404 is now the table's, without a keyword, and the one keyword left nearby,
  containment integrity's "No orphans", is satisfied by a server that creates the missing container on the way,
  which the first test failed. The retired manifest `core/create-in-missing-container-404` they superseded is
  now one of three that "the specification no longer says" (COVERAGE.md table 2).
- **The status-for-denial tests cite the new MAY.** Every test that expects 403 already accepted 404 as well, so
  none had to change what it accepts. `authz-non-owner-read-rejected` and `authz-non-owner-write-rejected`, whose
  comments justified the 404 by RFC 9110, now cite `status-404-instead-of-403` and the status table section; the
  read test's comment quotes it. The other tests that accept 404 for a denial (access grants, notifications, the
  index) are about their own subject and do not cite it.

Nothing else moves. The reference deployment already answers a create in a missing container with 404, a denied
request with 403, and an unauthenticated one with 401; its javadoc names the new draft. No client rule cites the
retired requirement, and the client sessions' storage answers the same. Four Java tests that pin the number of
definitions (221) and the reference run (218 passed, 3 inapplicable) pin 219 and 216.

Verified:
- `clause_hash.py --check` passes on all six catalogs; `check_drift.py` reports no drift and no dead anchor against
  the 9 November core and SAML snapshots; `check_published.py` reports every catalog current;
- `tools/definitions/check.py` passes 10 of 10 (lint: 0 errors, the 13 standing warnings);
- `./mvnw -B clean verify` is green in all six modules (122, 24, 114, 76, 17 and 10 tests). That includes
  `DefinitionsSelfTest`, where the secured reference deployment passes 216 of the 219 definitions and the other
  three are inapplicable to it, as before (`pagination-single-page`, `move-refused-without-capability`,
  `move-container-refused-without-container-support`), and `ClientRulesSelfTest`;
- `touchstone coverage`: 243 of 272 covered by 219 tests (core MUST 147 of 154, MAY 9 of 20).

**Needs Erich's review before merge:**
1. Retiring the Approved seed `create-post-missing-container-404` with no successor.
2. Retiring both missing-container tests. #263 meant the table to say which status goes with which outcome, but
   the catalog holds BCP 14 clauses only (DESIGN.md section 5.1), so Touchstone can hold no server to it. If the
   404 should be tested, the cleanest route is a keyword upstream ("a server MUST use the status code the table
   gives for each response"); cataloguing keyword-less text would change DESIGN.md section 5.1 itself.
3. Citing `status-404-instead-of-403` from the two non-owner tests and no others.

Drafted by an agent; waits on branch `spec/wd-2026-11-09`.

### D-0112 — the servers and clients Touchstone tests, at their latest versions (9 November)
2026-11-09. Erich asked again for every server and client Touchstone tests to be at its latest version. Each pin
against its upstream that evening:

| Implementation | Was | Now |
|---|---|---|
| Halcyon (`next`) | `e94e4d0` | `9dddc0a`: a test of a create in a missing container, the disk mirror's creating `PUT` documented (no change on the wire) |
| lws-server (`master`) | `aef56f2` | `97e8ace`: a write into a missing container is refused as absent, so a create there is `404` in every posture (it was `401` in open mode and `403` to an owner with masking off) |
| sparq-lws-core (`main`) | `01b5ad8` | `8fde60b` (v0.1.8): 30 commits, among them per-pod envelope encryption, an object-store adapter and Yjs sync, all opt-in features; `authn-saml` and the defaults unchanged, Rust 1.97.1 still |
| Community Solid Server | PR #126, `311b367` | PR #126, `6d7e9df`: eight commits of 6 November, among them RFC 9728 discovery, JSON Patch on LWS JSON and linksets, the LWS profile, and storage tokens at the subscription endpoint |
| lws-drupal (`main`) | `4ee4a5c` | `41d3ff8`: a test of a create in a missing container, citations (no change on the wire) |
| lws-client, in lws-drupal and the clients image | `ff51462` | `4d4d562`: `check.mjs` checks the core's create-in-a-missing-container example; its PHP library, driver and adapters are unchanged |
| lwsd | `v0.0.7`, `c7fb260` | unchanged: still its newest tag and npm release |
| Factoidal, server and client | 0.26.0, `7a58d95` | 0.34.0 (published 2026-11-08 with no git tag; the newest tag is `v0.31.1`) |

**Factoidal 0.34.0, one change to the target.** Mostly XMPP and XML. For the LWS server, issue 1126 put every outbound
request whose URL a remote party chooses under one decision, and added `--delivery-dest-limit`: at most 10 webhook
deliveries a minute to one destination (an inbox's host and port) for all subscriptions together, the rest held to
the window's end and batched. Every inbox of a Touchstone run is on its one fixture host, and a notification test
waits 30 seconds for its delivery, so under the default four MUST tests failed
(`notification-not-delivered-for-unreadable-resource`, `notification-stops-after-revocation`,
`webhook-signing-key-published`, `webhook-signature-verifies`) and the MAY `webhook-delivery-retried`: run `781f9ce1`,
205/5/9, every inbox empty. The deliveries were not refused (`--allow-private-fetch` still covers them), only held.
`entrypoint.sh` now passes `--delivery-dest-limit ${LWS_DELIVERY_DEST_LIMIT:-0}`, no limit unless set, as it passes
`--page-size 4`: a setting for a test deployment, not a change to what is judged. `lws-serve` takes every other option
it did. Its storage lock (0.26.0's) refuses a lock left by a process on another host, so a container killed without
its volume being removed will not start again on that volume: `run-all.sh`'s teardown, which leaves the
`own-origin` profile running, makes that easy to meet. The client: `createLwsClient` and `LwsClientError` as before,
nothing in the adapter changed.

**Verified** (2026-11-09, this PC, Docker Desktop through Git Bash, Touchstone `a6dbffd`, local mode):
- *Factoidal's client.* `touchstone driver check` 34 of 34; `touchstone drive --client factoidal` against the local
  client-session service: 52 passed, none failed, `client-query-baseline-after-415` untested, as with 0.26.0.
- *Factoidal's server.* `run-all.sh factoidal`: run `b23b9b96`, 219 tests, 210 passed, 0 failed, 9 inapplicable,
  conformant, as 0.26.0's runs today.
- *lws-server, sparq-lws, css.* `run-all.sh lws-server sparq-lws css` (each image built from its new pin):
  lws-server `c15cee30` 205/0/14, conformant; sparq-lws `4a037565` 201/4/14, not conformant, the same four MUST
  failures as `01b5ad8`'s (an `up` change accepted without `MoveResource`, two tests; the storage's protected resource
  metadata named for every resource, two tests); **the Community Solid Server `18e5e094` 160/0/59, conformant** for
  the first time (it was 116/40/63).
- *Not run here.* Halcyon and lws-drupal, whose new commits change no behaviour (tests, comments, docs), and the
  clients image. lwsd did not move.
- *Deployed* (2026-11-09 evening): vulcan's halcyon, lws-server, sparq-lws, css and lws-drupal rebuilt from this branch
  (`deploy-targetservers.sh halcyon lws-server sparq-lws css lws-drupal`, deploy repository; 240 s, the interop set with
  them), and every target run there with Touchstone `14f315e` (harness, definitions and catalog as this branch's):
  docker-halcyon `782752d9` 202/0/17 (a first run, `6a7c7705`, ended `type-search-next-page` cantTell: a prerequisite
  create refused 401, "the LWS credential could not be verified", nine minutes in; the re-run was clean),
  docker-lws-server `8c85f283` 204/0/15, docker-sparq-lws `7223d7c2` 201/4/14 (the same four), docker-css `6b80088d`
  160/0/59, conformant, docker-lws-drupal `606b6d38` 208/0/11, docker-lwsd `26ba32bc` 207/0/12: test for test as
  today's earlier runs for all but the Community Solid Server. `touchstone drive` of all twelve clients: 52/0/1 each.
  `interop-all.sh` (local, the new target images, the clients image of `ff51462`): 72 of 84, where it was 71; the
  Community Solid Server fails only notifications for the eleven lws-clients: its notification endpoint is outside its
  storage root, so a client subscribes without a token, and the 401 names the protected resource metadata of the topic
  container, not of the endpoint asked, which every lws-client refuses (RFC 9728 section 3.3). The conformance pages
  (`/lws/conformance` revision 738, `/lws/conformance/clients` 739, `/lws/interop` 740) show these runs.

## 2026-11-10

### D-0113 — the notification service's own challenge (a new server test)
2026-11-10. Erich asked for a test of what the interop run of D-0112 found: against the Community Solid Server
(PR #126, `6d7e9df`) every lws-client failed to subscribe, while Touchstone judged the server conformant. Its
subscription endpoint, `/.notifications/lws/`, lies outside every storage, so a client that keeps its token to the
storage subscribes without one; the 401 then named the protected resource metadata of the *topic* (CSS `ef6d664f`
does so on purpose), and every client refused it, as RFC 9728 section 3.3 has it: the metadata's `resource` "MUST be
identical to the requested URI". No test saw it: every subscription test sends a token, and the protected resource
metadata tests ask about resources in the storage.

**The test**, `core/storage_authorization#notification-service-challenge` (MUST, Proposed), applies requirements the
catalog already has to the notification service endpoint, a protected resource like any other: an anonymous
subscription is answered `401` with a `Bearer` challenge naming `resource_metadata` and a `Link` to a storage
(`authz-401-www-authenticate-challenge`, `authz-401-storage-link`); that metadata's `resource` is the endpoint,
character for character, and it names an authorization server (`authz-prm-conforms-rfc9728`,
`authz-prm-authorization-servers`, `authz-client-prm-resource-matches`); and with an access token for the storage
the same subscription is accepted. It needs `Authentication` and `ReachableFixtures` and applies only where the
storage offers webhook subscriptions. **A judgment call:** the core does not say which storage the 401 of an endpoint
that serves several should link, so the test does not check the linked storage, only that a token for the storage
then subscribes.

**Results** (2026-11-10, this PC, `run-all.sh --module core/storage_authorization`, the D-0112 images): passed by
lws-server, lws-drupal, lwsd and Factoidal, and by the reference deployment; failed by
- the Community Solid Server: the metadata's `resource` is the test container, the topic, not the endpoint;
- sparq-lws-core (`8fde60b`): the metadata is the storage's, `resource` the storage root, its known fault
  (D-0112) met once more;
- Halcyon (`9dddc0a`): `403` "a subscription must be made by an authenticated agent", not `401`: an anonymous
  request that needs authentication is the core's *Unknown Requester*, answered `401` with `WWW-Authenticate`;
  `403` is *Not Permitted*, for a known identity. lws-client never met it, as Halcyon's endpoint is inside the
  storage and so gets the client's token.

**Counts:** 220 definitions (181 MUST), coverage 243 of 272 unchanged (every requirement it cites was covered);
the reference run 217 passed, 3 inapplicable; `DefinitionsSelfTest`'s broken storage now fails this test too (it
accepts the anonymous subscription), and its list says so. `check.py --write`: 10 of 10. `./mvnw -B -o clean
verify`: every module green but `harness-mcp`'s `TouchstoneMcpStdioTest`, whose two tests timed out waiting 30 s for
the stdio server to start while another build loaded the machine (load average 23 on 16 cores); re-run at load
5, the module is green (`TouchstoneMcp*`, 5 tests).

**Needs Erich's review before merge** (DESIGN.md section 7, the human gate on test authoring):
1. The test itself, and that it is MUST: it judges three of the seven servers non-conformant, Halcyon among them.
2. Not checking which storage the 401 links (the judgment call above).

Drafted by an agent on branch `tests/notification-endpoint-challenge`; Erich asked for it to be merged into `master`
(2026-11-10), as it stands: MUST, and the linked storage not checked.

### D-0114 — the servers and clients Touchstone tests, at their latest versions (11 November)
2026-11-11. Erich asked again for every server and client Touchstone tests to be at its latest version, for
Touchstone to be deployed again, and for every run and page to be renewed. Each pin against its upstream that
morning, from D-0112's (the two pin commits between, `2496463` and `20b5d58`, are included):

| Implementation | D-0112 | Now |
|---|---|---|
| Halcyon (`next`) | `9dddc0a` | `40f74b6` (`e99bede` in `2496463`): controlled identifier documents cached, and a 503 when one cannot be fetched (the late-run 401s of `docker-halcyon`); an anonymous subscription answered with a 401 and the challenge, not a 403 (D-0113's test) |
| lws-server (`master`) | `97e8ace` | unchanged |
| sparq-lws-core (`main`) | `8fde60b` (v0.1.8) | `c5d9b03` (no tag; v0.1.8 is still the newest): each 401 names the protected resource metadata of the resource asked for, at every path and service endpoint; a change of `up` without a described `MoveResource` refused with 409; no 503 from a listing under churn |
| Community Solid Server | PR #126, `6d7e9df` | PR #126, `ed404e9` (`904e0c5` in `2496463`): the subscription endpoint's 401 names the endpoint's own metadata; a GET, HEAD or DELETE of a subscription without a token is a 401 challenge, not a 404 |
| lws-drupal (`main`) | `41d3ff8` | unchanged |
| lws-client, in lws-drupal and the clients image | `4d4d562` | unchanged |
| lwsd | `v0.0.7`, `c7fb260` | unchanged: still its newest tag |
| Factoidal, server and client | 0.34.0 | 0.35.1 (published 2026-11-11 with no git tag; the newest tag is still `v0.31.1`) |

**Factoidal 0.35.1, nothing to change in the target.** 0.35.0 and 0.35.1 are mostly Foafnaut, its JavaScript engine
and XMPP. For LWS only the client changed: `verifyNotification` derives the RFC 9421 `@query` component from the
inbox URL, where it looked `@query` up as a header field and refused every notification that covered it. That was
the one failing interop cell, Factoidal's client against sparq-lws-core, whose deliveries cover `@query`.
`lws-serve` takes the same options as 0.34.0's, `--delivery-dest-limit` among them, and the adapter the same
module.

The targets `css` and `sparq-lws` are rebuilt on vulcan; `factoidal` runs where `run-all.sh` runs it. No
definition changes: the runs use D-0113's 220 tests and the 53 client rules.

- *Deployed* (2026-11-11): Touchstone `3890870` on vulcan (`deploy-touchstone.sh`) and ebremer.com, harness,
  definitions and catalog unchanged since D-0113; vulcan's css and sparq-lws rebuilt (`deploy-targetservers.sh css
  sparq-lws`, deploy repository; 238 s, the interop set with them). Every target run, all **conformant**:
  docker-halcyon `41ce8fc0` 203/0/17, docker-lws-server `91e888c2` 205/0/15, docker-sparq-lws `9cb1caca` 206/0/14
  (its five failures gone), docker-css `c1a4fc40` 161/0/59, docker-lws-drupal `0bd9fa6a` 209/0/11, docker-lwsd
  `a1a3b308` 208/0/12, and Factoidal 0.35.1 `3b0f06ee` 211/0/9 (`run-all.sh`, on Erich's PC). The docker-* runs
  share the fixture port 18110, so `touchstone.sh` runs them one at a time. `touchstone drive` of all twelve
  clients: 52/0/1 each; `touchstone driver check` of the Factoidal adapter: 34 of 34. `interop-all.sh` (local,
  the new target images and a clients image of `4d4d562`): **84 of 84**, where it was 72. The Community Solid
  Server now challenges an unsubscribe without a token, and Factoidal's client verifies sparq-lws-core's
  deliveries. The conformance pages (`/lws/conformance` revision 747, `/lws/conformance/clients` 745,
  `/lws/interop` 746) show these runs.

### D-0115 — the specifications of 30 November 2026: the LWS OAuth Profile, the LWS profile's media type, representations
2026-12-01. Erich asked for Touchstone to be updated to the W3C LWS specification of 30 November 2026. W3C
published nothing that day: `check_published.py` found the core draft of 23 November and the three
authentication suites of 16 November on `/TR/`, and the w3c/lws-protocol commits of 30 November (`dbb9121`,
`81768d3`) touch only the repository's tooling. So "the specification of 30 November 2026" is what stood that
day: the latest Working Drafts, and the editor's drafts at `81768d3`, among them a new one, the **LWS OAuth
Profile** (`lws10-oauth`), which the core draft now cites normatively.

| Document | As of 30 November 2026 | Touchstone was on |
|---|---|---|
| LWS Protocol 1.0 | **WD 23 November 2026** | WD 9 November 2026 |
| LWS OAuth Profile 1.0 | **editor's draft** (new; not on `/TR/`) | (its text was core's Authentication and Authorization sections) |
| Authentication suites: OpenID Connect, CID, SAML 2.0 | **WD 16 November 2026** | WD 15 October 2026 (SAML 9 November) |
| Webhook notifications, search and type index | editor's drafts, not on `/TR/` | renders of 2 October 2026 |

The w3c/lws-protocol commits after `db64f56` (D-0111) that change a specification:
- **#299** (`c3538e8`): the core draft's Authentication and Authorization sections, with their security,
  privacy and IANA considerations, become a document of their own, the LWS OAuth Profile. The core draft keeps a
  section *Authentication and Authorization* with two new sentences: "An LWS Server MUST conform to the
  requirements for a storage server in [LWS10-OAUTH]. An LWS Client MUST conform to the requirements for a client
  in [LWS10-OAUTH]", and "An LWS Server MAY support additional authorization mechanisms beyond this baseline".
  The conformance classes now name that section beside *Operations*. Two sentences changed on the way: the 401's
  storage Link cites the core draft's *Discovery and Binding*, and the create operation's "servers SHOULD include
  a Link header with rel=lws#storage on 401 responses" is gone. The three authentication suites now cite the
  profile for *authentication credential* and *authentication suite* (their WDs of 16 November); no clause of
  theirs changed.
- **#301** (`389d2cb`): a failed token validation's example error parameter is `invalid_token` alone, where it
  listed `invalid_request` and `insufficient_scope` too.
- **#307** (`fcea764`): `application/lws+json` is gone. A container representation, a subscription request and
  response, a webhook delivery, the access endpoints' JSON-LD and the index services' default response use
  `application/ld+json; profile="https://www.w3.org/ns/lws/v1"`, and "a JSON-LD document conforms to the LWS
  profile if it is in compacted document form using the LWS JSON-LD context"; a representation in another RDF
  media type conforms if it is RDF isomorphic to *that* one. "Servers MUST honor requests for
  application/ld+json; profile=... on containers, and MUST set the Content-Type response header to the media type
  of the selected representation, including any profile parameter."
- **#306** (`b8cfdde`): a storage description's media type is `application/cid` (CID 1.0's own), where it was
  `application/lws+cid`.
- **#277** (`5612627`): "A media type and a size belong to a representation of a resource rather than to the
  resource itself." A data resource's contained resource description "MUST also include: representations", an
  array of representation descriptions, each with a `format` (MUST) and a `size` (SHOULD); "the array MUST
  describe the representation in the media type with which a client most recently created or replaced the
  resource, and MAY describe other representations that the server can produce through content negotiation". The
  vocabulary gains `lws:Representation` and `lws:representations`, and the LWS context scopes `format` and `size`
  to a representation.
- #293 (`b1adf9d`) is editorial; #316 and #319 are the repository's tooling.

**The catalog has seven modules.**
- **`lws10-core.ttl` moves to WD-lws10-core-20261123** and holds **180 requirements** (139 MUST, 20 SHOULD, 21
  MAY; it held 215). Of the 39 entries of the Authentication and Authorization sections, 38 are retired here;
  the other, `authz-oauth2-baseline`, keeps its slug with the core's own MAY. Seven entries are **renamed** for the
  media type they now require, as D-0086 renamed `linkset-patch-merge-patch`:
  `storage-uri-returns-cid-document`, `storage-description-cid`, `cid-media-type-storage-description`,
  `lws-profile-media-type-container-representation`, `conneg-lws-profile-honored`,
  `subscription-create-post-lws-profile` and `subscription-response-lws-profile`. `conneg-lws-profile-isomorphic`
  and `read-container-listing-member-metadata` keep their slugs with the new words, as do the two conformance
  classes. `contained-format-for-dataresources` and `create-401-storage-link` are **retired**, the first for
  the representation entries, the second without successor in core (the profile's MUST `authz-401-storage-link`
  says more). Five entries are **new**: `oauth-profile-conformance` (MUST, Server and Client),
  `contained-dataresource-representations`, `representations-include-stored-media-type`,
  `representation-description-format` (MUST) and `representation-description-size` (SHOULD). Seventeen blocks
  changed only their section numbers, since one section stands where two did, and keep their slugs. No seed
  changed; the other blocks keep their entries, aligned by position.
- **`lws10-oauth.ttl` is new**: the profile's editor's draft, rendered by W3C's spec generator on 1 December
  (its text is that of `81768d3`, 30 November), **39 requirements** (34 MUST, 3 SHOULD, 2 MAY), every one Draft.
  38 are the retired core entries under the same slugs in the module's namespace
  (`https://example.org/touchstone/req/lws10-oauth/<slug>`), with the text the profile gives them; one is new,
  `conformance-product-classes`. The header carries `editors-draft` and `shortname`, so `check_published.py`
  renders the draft weekly and reports its publication on `/TR/`, as for the webhook and index suites (D-0066).
- **The three authentication suites move to their WDs of 16 November**: their extractions are byte for byte the
  previous ones, so only the snapshots, headers and `sourceDraft` IRIs change.
- **The webhook and index suites are re-rendered** (1 December, text of `81768d3`). Four clauses changed for
  #307 and #277: the index's `search-default-containerpage`, `not-acceptable-406` and `result-item-metadata` keep
  their slugs with the new words; the webhook suite's `delivery-lws-json` is renamed `delivery-lws-profile`.

The catalog holds **325 requirements** (257 MUST, 29 SHOULD, 39 MAY; was 321), 276 of which bind a server or an
authorization server (was 272). `anchors.json` is rebuilt from the archived snapshots, the profile's included.

**Format 0.17.0** (awaiting review). Turtle in the LWS profile must now be isomorphic to JSON-LD in the profile,
`application/ld+json; profile="https://www.w3.org/ns/lws/v1"`, so a response's `rdfIsomorphicWith` may name a
media type with parameters (schema `$id` `0-17-0`, `EXECUTION.md` section 7.11). Nothing else in the format
changes; response `contentType` stays a bare media type, and where a test is about the profile parameter it
checks the `Content-Type` header with a pattern, as D-0100's profile tests did, so a server that omits the
parameter fails the tests about it and no others.

**The bundled `lws/v1` context is the WG's build of 30 November** (`vocabulary.context.jsonld` after `81768d3`,
Last-Modified 30 November 2026 17:15 GMT, unmodified; sha256
`e9cbd524866c0434cea8249681cb498a0b162809946b8bb25117dd7bcc8ac9e0`): it defines `representations` on a
DataResource, and `format` and `size` on a representation. `https://www.w3.org/ns/lws/v1` still answers 404.

**The engine reads the drafts' media types, with their predecessors at a lower weight.** For its own purposes
(the storage root, `${storage}`, `${service.<Type>}`, clearing a run, the fixture host's key lookup) it asks
for `application/cid, application/lws+cid;q=0.5` and for `application/ld+json; profile="...",
application/lws+json;q=0.5`, so a target still on an earlier draft can be tested at all, and fails only the
tests about the media types. The tests themselves ask for the new media types alone. A grant it makes for a
prerequisite is sent as JSON-LD in the profile.

**The definitions follow the drafts: 221 server tests** (182 MUST, 28 SHOULD, 11 MAY; was 220), covering **245
of the 276** requirements that bind a server or an authorization server (was 243 of 272).
- Every citation of the 9 November core draft names the 23 November one, or the profile's editor's draft for an
  anchor that moved there; every citation of the authentication suites names their 16 November WDs; every
  requirement of the 38 moved entries names its `lws10-oauth` IRI, and every renamed one its new slug. The
  manifests that cite the profile list it in `specification`. `core/storage_authorization` and
  `core/authorization_server` are labelled *LWS OAuth Profile*, and keep their place, and test names, under
  `core/`.
- Every request asks for `application/ld+json; profile="https://www.w3.org/ns/lws/v1"` where it asked for
  `application/lws+json`, and for `application/cid` where it asked for `application/lws+cid`; every POST of a
  subscription or grant is sent as that; every response expected as `application/lws+json` is expected as
  `application/ld+json`.
- **Profile parameter.** `container-conneg` (MUST) now also requires the `Content-Type` to name the profile,
  as does `subscription-create` for the subscription response and `type-search-by-type` for the default search
  response; `webhook-delivery-lws-json` is renamed **`webhook-delivery-lws-profile`** and requires a delivery's
  `Content-Type` to be `application/ld+json` naming the profile, and its body's `@context` to name the LWS
  context.
- **Representations.** `getContainer-containmentIntegrity`, `contained-resource-format`,
  `contained-resource-size-modified` and `container-listing-filtered-metadata` read a member's `format` and `size`
  from its `representations`, and cite the new entries. **New, `contained-resource-format-after-replace`** (MUST):
  a member created as `text/csv` and replaced by a conditional PUT as `text/plain` has a representation whose
  format is `text/plain` (the array may still describe the `text/csv` one).
- **The LWS profile.** `container-lws-profile-ld-json` compared JSON-LD in the profile with
  `application/lws+json`, which is gone; it now checks what the profile means for JSON-LD: the `@context` names
  the LWS context, and the container and its members are the context's terms. `container-lws-profile-turtle`
  compares Turtle in the profile with JSON-LD in the profile (a representation is a blank node, which RDF
  isomorphism matches).
- `container-conneg-vary` asks for Turtle where it asked for `application/ld+json`, now the default's own media
  type; `type-search-vary-accept` asks for plain `application/json` for the same reason (the index services
  define no RDF beyond the profile's JSON-LD, so Turtle would need invented IRIs).
- `discovery-unauthorized-response-headers` no longer cites the retired `create-401-storage-link`.
- The client rule `client-subscription-media-type` expects `application/ld+json` naming the profile, and an
  `@context` naming the LWS context; the drive of `client-delete-container-depth` reads the container in the profile.
- Comments that cite core section numbers follow the new numbering, or name the profile.

**The reference deployment follows the drafts.** `RefLwsServer` serves a container as JSON-LD in the LWS
profile, for `application/ld+json` with or without the profile, for any wildcard, and for
`application/lws+json` (so a client written for the earlier drafts still reads it), with the profile named in
`Content-Type`; plain JSON and Turtle as before, Turtle in the profile when asked. A data resource member has a
`representations` array with the one representation it keeps, the one last created or replaced, with `format`
and `size`; the Turtle says the same with a blank node. The storage description is `application/cid`, for an
`Accept` naming it or `application/lws+cid`. Subscriptions accept a JSON-LD body (or `application/lws+json`) and
answer in the profile; deliveries are posted and signed as `application/ld+json; profile=...`; the access
services and the subscription listing answer in the profile and describe their members' representations. The
index services answer in the profile, or as plain JSON for a client that prefers it. The reference client, its
adapter and inbox, and the client sessions' proxy speak the new types (the proxy also recognises a description
in `application/lws+cid`, for a server on an earlier draft).

Verified:
- `clause_hash.py --check` passes on all seven catalogs; `check_drift.py` reports no drift and no dead anchor
  against each new snapshot; `check_published.py` reports every catalog current, the profile's editor's draft
  among them;
- `tools/definitions/check.py` passes 10 of 10 (lint: 0 errors, the 14 standing warnings);
- `./mvnw -B clean verify` is green in all six modules (122, 24, 114, 76, 17 and 10 tests). That includes
  `DefinitionsSelfTest`, where the secured reference deployment passes 218 of the 221 definitions and the other
  three are inapplicable to it, as before; `ClientRulesSelfTest` and `ProxyRulesSelfTest`, where the reference
  client passes every rule and each twin fails the rules aimed at it; and the CLI's and the MCP server's
  end-to-end runs;
- `touchstone coverage`: 245 of 276 covered by 221 tests (core MUST 124 of 132; the profile's MUST 25 of 26).

**Not changed:** the target servers and the lws-client library. None of the seven target servers speaks the
drafts of 23 November yet: each answers a container in `application/lws+json`, a storage description in
`application/lws+cid`, and lists `format` and `size` on the member. Against this Touchstone they will fail the
tests about the media types and representations until they move; the engine's fallbacks keep the rest of their
runs meaningful. The deployed instances (vulcan, ebremer.com) still run D-0114's `3890870`.

**Needs Erich's review before merge:**
1. Taking "the specification of 30 November 2026" to be the latest WDs plus the editor's drafts at `81768d3`,
   and cataloguing the LWS OAuth Profile, an editor's draft, as a module of its own (D-0066's way), moving the
   38 entries to its namespace rather than keeping their `lws10-core` IRIs.
2. Renaming the seven core entries and one webhook entry for their new media types (D-0086's rule for Draft
   entries), which changes their IRIs, and the test `webhook-delivery-lws-json`.
3. Format 0.17.0's one change (`rdfIsomorphicWith` with parameters), and the engine's lower-weight fallbacks to
   the old media types, which no draft defines any more.
4. Repurposing `container-lws-profile-ld-json` (it checks the compacted form with the LWS context) rather than
   retiring it, and the reference server's answering `application/lws+json` with the profile's JSON-LD.

Drafted by an agent on branch `spec/2026-11-30`; merged into master at Erich's request (2026-12-01), the review
points above still open.

- *Deployed* (2026-12-01, at Erich's request): master `aeeff3c` on vulcan (`deploy-touchstone.sh`, lws-client runner
  still `8ccc83b`'s; the live nginx site was copied into the deploy repository first, since it held a BeakGraph change
  of 19 November the repository lacked) and ebremer.com (`/data/touchstone`, old jar kept as `touchstone.jar.3890870`);
  both `VERSION` "master aeeff3c", jar sha256 `b41a0c69…`. No target was run: the seven target servers are still on
  the drafts before 23 November (see "Not changed" above).

## 2026-12-01

### D-0116 — format 0.18.0: the LWS media types are named, not written out (approved)
2026-12-01. Erich asked for Touchstone's test model to be compared with the `langsamu/abstract-dsl` branch of
lws-contrib/LWS.net (16 commits of 15 November 2026, not merged), whose `templates.ttl` defines parameterised step
templates (`:StepTemplate`) that a Turtle manifest instantiates and its loader expands by rewriting the graph. One
thing that design does answered a cost Touchstone had just paid: there a media type sits in one template
(`:ReadContainer`'s Accept), while Touchstone wrote it out in every test, so following the drafts of 23 November,
which renamed two media types, rewrote about 260 lines across 20 definition files (D-0115). Erich asked for that
idea as format 0.18.0. The rest was not taken: user-defined step templates would make these tests longer, not
shorter (a template call there takes 20 lines, the same step here 9 with its expectation); most of theirs
(`CreateContainer`, `CreateResource`, `ReadStorageDescription`) are setup that `prereqs`, `${storage}` and
`${service.*}` already declare; and their parameters are untyped, expansion deletes triples, and templates are
loaded for every document rather than named by the ones that use them.

**The format.**
- Three variables (`EXECUTION.md` section 3): `${media.lws}`, `application/ld+json; profile="https://www.w3.org/ns/lws/v1"`;
  `${media.storageDescription}`, `application/cid`; `${media.typeQuery}`, `application/lws-query+json`. They are the
  media types the LWS specifications define or choose for themselves, the ones that move with the drafts. Media types
  registered for other specifications (`application/json`, `application/linkset+json`, `application/json-patch+json`,
  `application/problem+json`, `text/turtle`) are written as they are.
- A request's `accept` and `contentType`, a prerequisite's `contentType`, and a response's `contentType` and
  `rdfIsomorphicWith` are templates. On a response the schema allows a media type or exactly one media variable,
  nothing else. A response's `contentType` still compares essences, so `${media.lws}` there expects
  `application/ld+json`; the tests about the profile parameter still check the `Content-Type` header (D-0115), and a
  server that omits the parameter still fails only those.
- The engine's lint (section 2.5) refuses a `${media.*}` the table does not name. The CI lint also refuses an
  `accept`, `contentType` or `rdfIsomorphicWith` that writes one of the three out (README.md, authoring rule 15),
  and warns of a response's `contentType: application/ld+json`, the essence of `${media.lws}`, since a test may mean
  any JSON-LD. The engine itself runs a definition that writes one out: its verdict is still about the server, and
  section 2.5 refuses only definitions whose verdict could not be.
- Schema `$id` `0-18-0`, with six new negative controls (a malformed template in `accept` and in a request's
  `contentType`, a response `contentType` naming a capture or carrying parameters, an `rdfIsomorphicWith` naming a
  capture, a client rule expecting a media variable). The vocabulary's comments on `accept`, `contentType` and
  `rdfIsomorphicWith` say they are templates; no term is added or removed, so the context is unchanged.
- One table: `MediaTypes` in `harness-core` holds the three, the engine's own reads (`RunSession.LWS_PROFILE` and
  `STORAGE_DESCRIPTION`) build on them, `MediaTypesTest` keeps them equal to the table in section 3, and
  `lint_definitions.py` reads that table. A rename is one row there and one constant here.
- No older definition changes meaning: none wrote `${` in those values.

**The definitions** name the three wherever they wrote them out, 351 lines: 165 of the LWS profile as written; 19
response `contentType: application/ld+json`, each after a request for the profile; 96 `application/cid`; 69
`application/lws-query+json`; and the weighted Accepts of `container-conneg-weighted` and `type-search-not-acceptable`, now
`"application/x-touchstone-unservable;q=0.9, ${media.lws};q=0.5"` and `"image/png, ${media.lws};q=0.1"`. The
comparison proposed keeping those two literal, as tests of a particular spelling; they are tests of weights, and a
stale spelling would fail them for the wrong reason. Left as they are: the two `text/turtle; profile=...` Accepts
(Turtle in the profile is no media type of the drafts' own), the regular expressions that find the profile in a
`Content-Type`, and prose. `README.md`, `COMPARISON.md` and `docs/writing-tests.md` show the variables in their
examples, and the MCP `draft_test` prompt asks for them.

**Not in 0.18.0:**
- *Client rules.* A rule's conditions have no variables (`OBSERVATION.md` section 5), so `client-query-baseline-after-415`
  and `client-subscription-media-type` keep their media types written out. A drive's arguments are templates, but
  their variables are section 12's, frozen at Gate D; `client-delete-container-depth` keeps its written-out Accept.
  Naming them there would take `harness-driver`'s resolver and both lints.
- `connegEquivalent` (no definition uses it) compares each listed type with a response's essence, and `linkHeaders`'
  `mediaType` names only `application/linkset+json`: neither is a template.
- The engine's lower-weight fallbacks, `application/lws+json;q=0.5` and `application/lws+cid;q=0.5`, name types no
  draft defines any more (D-0115), so no variable does.

**Also:** `tools/definitions/_paths.py` treats a link the system cannot follow (WinError 1920) as absent, so its
fallback to lws-test-suite's physical manifest paths works on a Windows checkout made with symlinks. The lint and
COVERAGE steps had failed on `D:\lws\lws-test-suite`'s `auth/oidc` and `auth/saml` links since October.

Verified:
- `tools/definitions/check.py` passes 10 of 10 (lint: 0 errors, the 14 standing warnings; 61 schema negative
  controls rejected; export trial 24 of 24 identical; `COVERAGE.md` unchanged). With a storage description's
  `accept` written out and a `${media.container}` put into a copy of `core/discovery`, the lint reports both;
- `./mvnw -B clean verify` is green in core, fixtures, client sessions, driver and CLI (129, 24, 114, 76 and 17
  tests); that includes `DefinitionsSelfTest`, where the converted definitions pass against the reference deployment
  as before and the twins still fail the tests aimed at them, and seven new tests: `MediaTypesTest` (the engine's
  table is section 3's; the lint refuses an unknown `${media.*}`, in a step and in a prerequisite) and
  `MediaVariablesTest` (each new template position sends or expects the expanded type, against a stub storage).
  The MCP server's 10 tests pass in a reactor build of it and the modules it depends on, after one fix: the CLI's
  and the MCP server's end-to-end tests break a copy of `getContainer` by matching its text, which now reads
  `contentType: "${media.lws}"`, and the MCP test's `replaceFirst` must quote a replacement that holds `${`.

**Needs Erich's review before merge:**
1. The three names, and drawing the line at media types the LWS drafts define, with RFC-registered ones written out.
2. A response's `contentType: "${media.lws}"` meaning its essence, rather than leaving responses literal or
   comparing parameters.
3. The CI lint making a written-out media type an error (the bare essence a warning), while the engine runs it.
4. Leaving client rules, drives, `connegEquivalent` and the engine's fallbacks out.

Drafted by an agent on branch `format/0.18.0-media-variables`; merged into master at Erich's request (2026-12-01),
the review points above still open.

### D-0117 — a broken twin for every server definition, and tests for the testable uncited MUSTs (approved)
2026-12-01. Erich asked whether Touchstone has enough tests for full LWS conformance. The answer was no, for two
reasons he then asked to fix. First, 161 of the 221 server definitions had only ever been seen to pass. The
self-test loop had broken twins for the authorization server (27 definitions), access control (30) and notification
delivery (3) only; the rest (CRUD, containers, conditional requests, linksets, moves, pagination, discovery,
negotiation, the index services, webhooks) had never been shown able to fail (D-0017). Second, 11 MUSTs that bind a
server were cited by no test: 3 define a conformance class, 7 had no test, and `containment-no-cycles` was tested
but not cited.

**Broken twins.**
- `harness-fixtures` gets `lws.Defect`, 138 named behaviours the drafts forbid, and `RefAuthorizationServer.Defect`,
  7 more. `RefLwsServer.inject` and `RefAuthorizationServer.inject` switch one on, and the server is then a broken
  twin of the reference. A defect differs from a `RefLwsServer.Fault`, which is legal behaviour a client session
  arms. Examples: a stale `If-Match` that never gets 412, a listing that never names what was created, a recursive
  DELETE that removes what it may and refuses the rest (it half-succeeds), a 405 without `Allow`, a search that
  ORs groups it should AND, an extension query format that ignores authorization, an authorization server that
  mints tokens for itself. `TokenValidator` can leave out its `aud`, `iss`, `nbf` or `iat` check for those twins.
- `BrokenTwinsSelfTest` lists 146 twins. Each is the compliant secured deployment, or a legal variant of it
  (no MoveResource capability, data resources only, new identifiers on a move, eight-member pages), with one
  defect. It names the definitions that must catch the defect. Against each twin only those run, and each must be
  *failed*, not inapplicable or cantTell. The twins run 24 at a time, each with its own storage and authorization
  server, and the whole test takes about 70 s. It also writes every failure to `target/broken-twins.txt`, so a
  reviewer can check that each definition fails at the step aimed at the defect. On this run every one did (one
  twin failed for the wrong reason, a 500 from an oversized page link, and its defect was changed).
- Only the aimed definitions run against each twin. The three existing twins run every definition and expect an
  exact failing set; running all 229 against 146 twins would take about 45 minutes. The guarantee is weaker:
  nothing shows that a twin fails *only* its aimed definitions. Attribution still holds, because the same
  definitions pass against the compliant deployment (`DefinitionsSelfTest`), so the defect is what fails them.
- `everyServerDefinitionIsCaughtBySomeTwin` asserts that every server definition is aimed at by some twin, here
  or among the three of `DefinitionsSelfTest`, whose expected sets are now constants both tests share. A new
  definition needs a twin that fails it, as a new client rule already does (`ClientRulesSelfTest`).

**The reference, where the compliant behaviour changed.**
- A recursive DELETE is all or nothing. It checks that the agent may delete everything the container holds, and
  otherwise refuses with 403 and deletes nothing (section 8.5: "the client has permissions for all contents";
  section 8: no "partial side effects"). Before, it checked only the container. This was a reference bug, which
  the new atomicity test exposed. Every existing recursive delete is alice's, so no other definition noticed.
- `moveCapability(containers, preservesIdentifier)` makes the capability's two properties settable, which `Traps`
  had fixed before. With `preservesIdentifier` false, a move renames the resource and everything inside it under
  the destination. It answers 200 with the linkset anchored at the new identifier and a `Content-Location` for the
  linkset. The old identifiers of the resource and its linkset answer 301 to whoever may read it, and 404 to
  anyone else. Stored linksets, grants and subscriptions follow the new identifiers (sections 8.6 and 16.3).
- `paging(size, linkSinglePage)` sets how listings are paged. The default is unchanged, so the compliant
  deployment is too.
- `sparqlExtension`: the type search also takes `application/sparql-query`, in one shape only
  (`SELECT ?x WHERE { ?x a <type> }`, answered as the ContainerPage of the same baseline search, anything else
  400), and lists it in `Accept-Query`. It is off by default, so client sessions do not change. `ReferenceScenario`
  turns it on for the server self-test.
- `subtree` no longer recurses forever on a containment cycle; only a broken twin can make one.

**New definitions** (229 server definitions, from 221; format unchanged):
- `core/containers#delete-container-recursive-needs-every-member` (MUST): bob may delete the container and one of
  its two members. His recursive DELETE is refused, and nothing is deleted. Cites `operations-core-four-atomic` and
  `delete-401-403-404-semantics`. Inapplicable where alice's own recursive DELETE is not accepted.
- `core/moving#move-container-needs-delete-of-subtree` (MUST): bob may delete the container, but not the
  resource it holds. His move is refused and nothing moves. Cites `move-container-subtree-authorization` and
  `security-move-container-subtree`.
- `core/moving#move-capability-keeps-type-link` (MUST): on a storage with a MoveResource capability, a patch of
  the type link is refused or ignored. The resource and its linkset still say DataResource. Cites
  `security-move-capability-restraint` and `linkset-restricted-links-preserved`.
- `core/moving#move-new-identifier-response` (MUST): on a storage whose MoveResource says `preservesIdentifier`
  false, the move is answered 200 with the linkset anchored at the new identifier and a `Content-Location`. The
  new identifiers are then followed.
- `core/moving#move-old-identifier-redirects` (SHOULD) and `core/moving#move-redirect-access-controlled`
  (SHOULD): the 301s the same clause asks for, and `privacy-move-redirect-access-control` (a SHOULD no test cited
  before). The renaming reference made both cheap to add.
- `index/manifest#type-search-relations-not-enumerated` (MUST): once a search shows describedby is indexed, the
  storage description does not name it.
- `index/manifest#type-search-extension-format-filtered` (MUST): where `Accept-Query` names
  `application/sparql-query`, bob's SPARQL search returns only what he may read.
- `move-container-into-itself-refused` now also cites `containment-no-cycles`.

**Self-test.** `DefinitionsSelfTest` gains two compliant deployments. Against a storage that renames moved
resources, every definition passes except those of a storage that keeps identifiers. Against one that pages at
eight members and links a single page, `pagination-single-page` passes; before, it was inapplicable everywhere.
Against the secured deployment, 223 of 229 pass and 6 are inapplicable. The whole-run broken storage, which
forbids nothing, now also fails three of the new definitions (the subtree move, the recursive delete and the
SPARQL search), so its expected set has 33.

**Coverage.** Server and authorization-server requirements cited: 254 of 276, from 245. The MUSTs no test cites
are the three conformance classes (`conformance-server-class`, `oauth-profile-conformance`,
`conformance-product-classes`), for which the verdict answers.

**Needs Erich's review before merge:**
1. Running only the aimed definitions against each twin, rather than all of them with an exact failing set. This
   is faster, but it does not show that nothing else fails.
2. The SPARQL extension. The reference understands one shape of SPARQL so that the extensions clause has a
   passing implementation. The test applies only to servers whose `Accept-Query` names SPARQL, and assumes their
   answer is a ContainerPage (section 7.1, the service "still uses" the LWS profile "for its responses"). A
   server that answers SPARQL results JSON makes it inapplicable. Is one known format the right reach for "any
   extension query mechanism"?
3. `type-search-relations-not-enumerated` checks only the storage description. "Nor elsewhere" cannot be
   searched, and Accept-Query has its own test.
4. `move-new-identifier-response` applies only where `preservesIdentifier` is false. A server that leaves the
   property out and renames is not tested, because a test cannot know which it will do before the move it judges.
5. `operations-core-four-atomic` is tested through recursive delete only. Its SHOULD, error responses that do not
   leak sensitive detail, is not tested.
6. The recursive-delete fix in the reference, and the two SHOULD tests beyond the eight MUSTs asked for.

Verified:
- `tools/definitions/check.py` passes 10 of 10 (lint: 0 errors, the 14 standing warnings; `COVERAGE.md`
  regenerated);
- `BrokenTwinsSelfTest`: all 146 twins fail every definition aimed at them, and every server definition is aimed
  at by some twin;
- `DefinitionsSelfTest`: the secured, trapped, open, renaming and long-page deployments and the three whole-run
  twins, as above;
- `./mvnw -B verify` is green: core 129, fixtures 28, client sessions 114, driver 76, CLI 17 and MCP server 10
  tests (core in one build, the rest in a build resumed from the fixtures after the CLI's and MCP server's
  end-to-end tests were told there are now 229 definitions, 21 of them containers, and 223 pass);
- `touchstone coverage`: 254 of 276, lws10-core MUST 130 of 132, lws10-index MUST 39 of 39.

Drafted by an agent on branch `tests/broken-twins-and-uncited-musts`.

### D-0118 — tests for two server MAYs; four requirements that need more than a test (proposed)
2026-12-01. After D-0117 Erich asked for tests for the requirements still without one that a test can check. Six
were candidates. Two got tests; for the other four a test alone is not enough, and why is recorded here.

**Tested** (231 server definitions, from 229; format unchanged):
- `core/notifications#notification-batched-activities-well-formed` (MAY, `notification-batching`). Two resources
  are created in a subscribed container. Once both Creates have arrived, the test applies if some delivery's
  `activity` is an array, and then every activity delivered must carry an id, a type array, an object with an id
  and a type array, and a published time. A server that never batches makes it inapplicable. The subscription is
  cancelled before that is decided, so an inapplicable run leaves nothing behind.
- `index/manifest#type-search-result-item-metadata` (MAY, `result-item-metadata`). Where the item for a data
  resource carries `modified`, it is an ISO 8601 date-time, and `representations`, if given, is an array of
  descriptions with a string `format` and a numeric `size` if any: the terms mean what they mean in a container
  listing. A server that adds no metadata, or only representations, makes it inapplicable.

**The reference.**
- `batchNotifications(true)`: every activity of a subscription within 500 ms goes out in one envelope whose
  `activity` is an array, even of one. It is off by default. `DefinitionsSelfTest` runs every definition against
  a batching deployment, and all pass except those the secured deployment leaves inapplicable, so no definition
  assumes notifications come one by one.
- Search result items now carry `modified` and, for data resources, `representations`, as listings do. This is
  on everywhere, client sessions included, since it is a MAY any client must tolerate.
- Two twins: `BATCHED_ACTIVITIES_MALFORMED` (batched activities without id or published) and
  `SEARCH_ITEM_METADATA_MALFORMED` (modified "yesterday", representations a string). 148 twins in all, and every
  server definition is still aimed at by one.

**Not tested, and why:**
1. `access-notify-grant-created` (SHOULD): "the requesting agent SHOULD be notified at the inbox specified in the
   associated access request". The draft gives a grant no way to name the request it answers, and says nothing
   of how a server would associate them. A test would have to assume an association (a matching assignee and
   target, say) that a conforming server need not make. This is a gap in the draft, worth raising upstream: a
   grant property naming its request would make the clause testable.
2. `move-cross-storage-may-reject` (MAY): refusing such a move is always allowed, so the test judges only a
   server that accepts one, which must then complete it atomically. That needs a container in a second storage
   on the same deployment, which the harness can name and read. Access tokens are minted for one storage (`aud`
   is `${as.resource}`), so reading the second storage needs credentials for it too. That means a new target
   property and capability, a new variable (a format change) and provisioning a second storage for every target.
   That is a lot of machinery for a MAY whose refusal branch always passes; it waits for Erich to want it.
3. `lws10-oauth/authz-client-prm-resource-matches` (client MUST): it can be tried within the session's one origin.
   A second decoy whose protected resource metadata names another resource would do it, and the recorder already
   computes `discoveryValid`. It adds a trap every client session sets, though, and changes OBSERVATION.md section
   4.10, `client-token-after-discovery-checks`, `RefLwsClient` and its twins. That is a client-facing change for
   Erich to approve first.
4. `lws10-oauth/authz-client-resource-metadata-same-origin` (client MUST): a 401 must name protected resource
   metadata on another origin, and the session must be able to see whether the client fetches it. That needs the
   client session reachable at a second authority, a deployment change.

**Needs Erich's review before merge:**
1. Search result items carrying metadata in client sessions too.
2. Whether to raise the grant-to-request association upstream (item 1), and whether to do items 3 and 4.

Verified:
- `tools/definitions/check.py` passes 10 of 10 (lint: 0 errors, the 14 standing warnings; `COVERAGE.md`
  regenerated);
- `BrokenTwinsSelfTest`: 148 twins, each failing what it is aimed at; `DefinitionsSelfTest`: 9 deployments and
  whole-run twins, including the new batching deployment;
- `./mvnw -B verify` is green in one build: core 129, fixtures 29, client sessions 114, driver 76, CLI 17 and MCP
  server 10 tests (the CLI's end-to-end run: 224 passed, 7 inapplicable);
- `touchstone coverage`: 256 of 276; lws10-core MAY 10 of 18, lws10-index MAY 7 of 10.

Drafted by an agent on branch `tests/broken-twins-and-uncited-musts`.

### D-0119 — client sessions try the protected resource metadata check: a second decoy (proposed)
2026-12-01. Erich asked for item 3 of D-0118: client sessions never tried `authz-client-prm-resource-matches` (a
client MUST: the protected resource metadata's `resource` must be the URL requested, RFC 9728 section 3.3), because
the session's metadata always named the URL requested.

- **The trap.** With `Traps#decoy`, the root container now lists a second decoy, `_t/decoy-metadata`, after the
  first. Its 401 names protected resource metadata on the session's origin, as any 401 does, and links to a
  storage (`_t/vault-local/`) whose description puts the storage root on the session's origin too. The metadata
  served for it gives the storage root as its `resource`, not the decoy's URL. So the metadata check is the only
  one that fails, and a client that skips it asks for a token for that storage. Every client session sets it, and
  so does the server self-test's trapped deployment, where every server definition still passes.
- **The judgement.** The recorder learns which URLs' metadata names them (`RefLwsServer.metadataNamesRequest`), and
  `discoveryValid` (OBSERVATION.md section 4.10) is false for a token request after the second decoy's 401.
- **A rule of its own**, `client-token-after-metadata-check` (MUST), with its own task and drive, which read the
  second entry of the root. A first version extended `client-token-after-discovery-checks` to read both decoys.
  Driving Factoidal showed why that fails: an adapter that reports a refused discovery as an error, not a 401, ends
  the drive at the first decoy (TODO.md, "An error without a status"), so the second was never tried. Two rules judge
  the same trials (the next token request after a storage 401), so each leaves out a token request for the other
  decoy's storage (a `form` match on `resource`): each decoy's violation fails one rule. No format change.
- **The reference client** already made the check. A new twin, `SKIPS_METADATA_RESOURCE_CHECK`, checks the storage
  root but not the metadata, and fails exactly the new rule, in a session (`ClientRulesSelfTest`) and driven
  (`DriverSelfTest`). 54 client rules, 42 of them MUST; 55 twins; 21 rules a proxy session cannot judge.
- **Coverage.** Client rules cite 67 of 87 client and receiver requirements, from 66. The one check still untried is
  `authz-client-resource-metadata-same-origin`, which needs a second origin.
- **Factoidal 0.40.0, driven** against a local session: both decoy rules pass; it refuses the first decoy for the
  storage root's origin and the second for the metadata's resource.

**Effect on clients.** Every client tested meets the second decoy. One that does not check the metadata now fails
`client-token-after-discovery-checks`, a MUST it passed before. lws-client's languages and Factoidal have not been
run against it yet.

**Needs Erich's review before merge:** the decoy's metadata naming the storage root (a resource the client may
well have a token for) rather than an unrelated URL; a new rule rather than a second trap in the existing one; and
the two rules telling their trials apart by the session's own storage paths (`_t/vault/`, `_t/vault-local/`).

Verified: `tools/definitions/check.py` 10 of 10; `./mvnw -B verify`: core 129, fixtures 29, client sessions 115,
driver 77, CLI 17 and MCP server 10 tests.

Drafted by an agent on branch `tests/broken-twins-and-uncited-musts`.

### D-0120 — the servers and clients Touchstone tests, at their latest versions (1 December)
2026-12-01. Erich asked again for every server and client Touchstone tests to be at its latest version. Each pin
against its upstream that afternoon, from D-0114's:

| Implementation | D-0114 | Now |
|---|---|---|
| Halcyon | `next` `40f74b6` | `master` `c9b24d7`: `next` is gone, merged into `master`, 25 commits on. Among them the drafts of 30 November (JSON-LD in the LWS profile, `application/cid`, representations; `c9f17a7`), Spring AI 2.0.2 and Jetty 12.1.14 |
| lws-server (`master`) | `97e8ace` | `62ce47f`: the drafts of 30 November (`593003c`) |
| sparq-lws-core (`main`) | `c5d9b03` | `290049f`: 66 commits, most for the zk-query crates; for sparq-lws-core, index writes fenced across journal recovery, a bounded wait for a container listing's fallback, an opt-in native base-path mount, an insert without Read stored as an append, and smaller ACL reads. No commit names the drafts of 23 or 30 November |
| Community Solid Server | PR #126, `ed404e9` | unchanged: still the PR's head |
| lws-drupal (`main`) | `41d3ff8` | `5a4b5a5`: the drafts of 30 November (R3), and a request without `Accept` gets JSON-LD in the LWS profile |
| lws-client, in lws-drupal and the clients image | `4d4d562` | `d3202ec`: all eleven languages on the drafts of 30 November, and a `representations` member that is null counts as absent |
| lwsd | `v0.0.7`, `c7fb260` | unchanged: still its newest tag and npm version. Its branch (`gh-pages`, `421aaf1`) has two fixes since, untagged: it accepts javascript-solid-server 0.0.222, and a symlinked directory lists as a container |
| Factoidal, server and client | 0.35.1 | 0.40.0 (published 2026-12-01, now tagged `v0.40.0` in factoidal-core). For LWS only 0.36.0 changed: `lws-serve` refuses with 409 a request that would leave `/.acl` with no agent holding `acl:Control` on the root, and `--root-acl` now installs a root ACL into an existing storage that has none. 0.37 to 0.40 are Foafnaut, the engine and XML Encryption. It is not on the 23 November drafts yet |

**Factoidal's client, driven** (`touchstone drive`, local session, the rules of D-0119): 52 passed, 1 failed, 1
untested. It fails `client-subscription-media-type`: it still posts a subscription as `application/lws+json`, the
media type before 23 November. `touchstone driver check` of the adapter: 34 of 34.

**`run-all.sh` on Git Bash.** It passed `/tools/lws.mjs` and the `-v host:/tools:ro` mounts through Git Bash's
path conversion, which mangled both (a stray `targetservers/tools;C` was left by an earlier attempt). It now does
what `interop-all.sh` already did: on MINGW or MSYS it turns the conversion off and takes host paths in Windows form.

**Runs** (local, `run-all.sh` and `interop-all.sh` on Erich's PC, the harness of this branch: 231 server tests):

| Target | Passed | Failed | cantTell | Inapplicable | Verdict |
|---|---:|---:|---:|---:|---|
| halcyon | 212 | 0 | 0 | 19 | conformant |
| lws-server | 212 | 0 | 0 | 19 | conformant |
| lws-drupal | 215 | 0 | 0 | 16 | conformant |
| factoidal | 183 | 33 | 0 | 15 | not conformant (26 MUST) |
| sparq-lws | 124 | 9 | 0 | 98 | not conformant (7 MUST) |
| lwsd | 111 | 16 | 0 | 104 | not conformant (13 MUST) |
| css | 107 | 8 | 25 | 91 | not conformant (28 MUST) |

lws-server, lws-drupal and factoidal are from a rerun after the test fixes below; halcyon, sparq-lws, lwsd and css
from the run before them, whose fixes touch only the three tests named there (css's two cantTell subtree tests may
read otherwise now).

The four that are not conformant have not moved to the drafts of 23 and 30 November: they fail the storage
description's media type and model, the representations of a listing's members and the subscription media type, and
the engine finds less of what it reads with the new types, hence the inapplicable tests. Halcyon, lws-server and
lws-drupal, which moved today, are conformant. One finding is new and is Factoidal's own:
`delete-container-recursive-needs-every-member` fails. bob may not delete the member directly, yet his recursive
DELETE of the container deletes it (the bug the reference had, D-0117).

**Two of D-0117's tests were wrong, and are fixed.** Against the first run, lws-server and lws-drupal failed
`delete-container-recursive-needs-every-member` and `move-container-needs-delete-of-subtree`. Both servers let a grant
on a container reach its members, which the drafts leave open (definitions/README.md, "Grant scope"), so bob may
delete what the container holds and the 204 is right. Each test now first tries, as bob, to delete the member he has
no grant for, and does not apply where that succeeds; against both servers they are now inapplicable. And
`move-old-identifier-redirects` asked a moved resource's linkset for a 301 too, and compared Location with the new
identifier as written: lws-drupal's opaque linkset URL does not change in a move, so it is still the linkset's own,
and Factoidal answered a relative Content-Location with an absolute Location. The test now asks only the resource's
old identifier, and only that its 301 has a Location. The broken-storage whole-run twin no longer counts the two
subtree tests (they are inapplicable there now, since it lets bob delete anything); their own twins still fail
them. A rerun of `DefinitionsSelfTest` once ended `createDataResource-unauthorized` cantTell on a transport error
("header parser received no bytes") against the renaming deployment, and passed when run again.

**Clients.** `touchstone drive`, local session, the 54 rules: lws-client's JavaScript client at `d3202ec`, 53
passed, none failed, one untested (`client-query-baseline-after-415`); it refuses both decoys, the first for its
storage root's origin and the second for its metadata's resource. Factoidal 0.40.0: 52 passed, 1 failed
(`client-subscription-media-type`), 1 untested. `interop-all.sh`, the eleven lws-client languages against the seven
targets: every language works with Halcyon, lws-drupal and lws-server (11 of 11 each); against Factoidal and
sparq-lws-core 10 of 11 (each refuses the new subscription media type with 415), against lwsd 9 of 11 (an unsupported
subscription type and an access request refused with 400), and against the Community Solid Server 0 of 11 (its
storage URL answers a Container where a storage description is asked for). 682 of 847 in all; every failing cell is
a server not yet on the new drafts. The other ten lws-client languages were not driven through a session.

Drafted by an agent on branch `tests/broken-twins-and-uncited-musts`; nothing deployed.

### D-0121 — tests for the SHOULDs a test can check (proposed)
2026-12-01. Erich asked for every SHOULD that can be coded as a test. Of the catalog's 29 SHOULD requirements, 26
were cited by a test or a client rule; the gaps were mostly the SHOULD sentences inside 24 clauses the catalog files
as MUST or MAY, which the tests citing them pass over or treat as not applying. Seven got tests, two tests got the
citation they lacked, and the rest cannot be tested, for the reasons below.

**Tested** (238 server definitions, from 231; 37 SHOULD, from 30; format unchanged):
- `core/access_grants#access-request-cancel` (`access-endpoints-get-post-delete`). DELETE on the access endpoints is
  RECOMMENDED, and the access request endpoint lists DELETE as cancelling a request; only DELETE on a grant was
  tested (`access-grant-revoke`). bob submits a request and cancels it with DELETE (200 or 204), and alice then gets
  404 or 410 for it. The draft does not say who may cancel; the test asks the agent that submitted it, as
  lws-server, lws-drupal and the reference all allow.
- `core/access_grants#access-service-conforms-to` (`access-services-advertised`). "A service object SHOULD include a
  conformsTo property whose value is a collection of one or more URIs". Every AccessRequestService and
  AccessGrantService in the storage description must have one, a URI or a non-empty array of URIs. Other tests
  read `conformsTo` only to decide whether they apply.
- `core/moving#move-capability-declares-preserves-identifier` (`move-identifier-preserved`). Servers "SHOULD declare
  whether they do so with the preservesIdentifier property"; `discovery-move-capability` checks only that it is a
  boolean where given.
- `core/moving#move-preserves-identifier` (`move-identifier-preserved`). "Servers SHOULD therefore preserve the
  identifier of a moved resource". `move-keeps-identifier-content-and-links` applies only where the storage says
  `preservesIdentifier: true`; this asks it of every storage with a MoveResource capability: after the move the old
  URI answers 200, linked up to the destination, and the destination lists it by that URI.
- `core/moving#move-updates-container-totals` (`move-containment-atomic`). "The totalItems count of both containers
  SHOULD be updated accordingly." Two members in the source and none in the destination; after one moves, each
  counts one. Counts already off before the move make it inapplicable (`container-total-items-accurate` judges
  those).
- `core/notifications#notification-subscription-survives-partial-revocation` (`subscription-authorization-revoked`).
  "The server SHOULD NOT terminate the entire subscription unless the subscriber has lost access to all resources
  in the topic array." Where the server ends it, `notification-stops-after-revocation` does not apply, and nothing
  failed. bob subscribes to two resources, one through a grant of its own; alice revokes that grant and updates the
  other, and its Update must arrive.
- `core/authorization_server#authz-access-token-short-lived` (`authz-access-token-exp-short-lived`). "Authorization
  servers SHOULD issue tokens with short lifetimes (RECOMMENDED: 300 seconds or less)". The format cannot subtract
  `iat` from `exp`, so the test reads the lifetime from the token response's `expires_in`, which RFC 6749 and
  RFC 8693 RECOMMEND: a whole number from 1 to 300. A response without `expires_in` states no lifetime and fails.
  lws-server, lws-drupal and the reference all send it. Checking `exp` itself needs a numeric comparison in the
  format, a change for Gate D.

**Citations only.**
- `core/containers#container-total-items-accurate` already checks totalItems after a delete; it now also cites
  `delete-removes-from-parent-listing` ("The parent container's totalItems count SHOULD be updated").
- `core/conditional_requests#conditional-get-container-304` cited nothing. Its note ("Same catalog drift as
  conditional-get-304") dated from the 21 August baseline, where conditional requests were a MUST; the
  21 September re-baseline gave `conditional-get-304` its citation of `conditional-requests-supported` and left
  this one behind. It now cites it too.

**Not testable.**
- `access-notify-request-created`: the storage controller "SHOULD be notified" of a new access request, but the
  draft says neither where nor how.
- `access-notify-grant-created`, and the access-request half of `access-inbox-notifications`: the notification goes
  to the inbox of "the associated access request", and the draft gives a grant no way to name its request (the
  open upstream question of D-0118).
- `pagination-over-threshold`, and the webhook listing's "SHOULD support LWS Paging": the threshold is the
  server's, so one that never pages can always claim a higher one. The pagination tests already do not apply to it.
- `security-move-capability-restraint`'s SHOULDs (describe the capability only where needed; restrict
  `appliesTo`): judgements about the deployment.
- `authz-jwt-signature-jwks-rotation`'s "SHOULD cache these keys": inside the server.
- The client SHOULDs are all judged by client rules, but `client-no-read-your-writes`'s "SHOULD tolerate transient
  staleness", which does not show in what a client sends. The SHOULDs of the OpenID Connect `aud` claim and the
  SAML `Audience` element bind an identity provider, which the harness plays itself, and the IANA token-type URI
  binds the specifications.

**The reference.** The compliant reference passes all seven. Five new twins: `ACCESS_REQUESTS_NOT_CANCELLABLE`
(DELETE on a request gets 405), `REQUEST_SERVICE_WITHOUT_CONFORMS_TO` (the request service has none, the grant
service keeps its own), `MOVE_LEAVES_TOTALS`, `SUBSCRIPTION_ENDED_ON_REVOCATION` (revoking a grant ends every
subscription naming what it covered), and the authorization server's `ACCESS_TOKENS_LONG_LIVED` (an hour, and
`expires_in` says so). The two identifier SHOULDs need no defect: the renaming deployment fails
`move-preserves-identifier` and the data-moves-only deployment, which says nothing of identifiers, fails
`move-capability-declares-preserves-identifier`. `BrokenTwinsSelfTest` takes a twin that is a legal deployment
with nothing broken for them; 155 twins in all. The token endpoint now issues through `issue` with the lifetime it
reports, and the unused `mint` is gone.

**A SHOULD may fail against a legal deployment.** Until now every whole-run deployment of `DefinitionsSelfTest`
other than the broken ones passed every definition that applied. Two legal deployments now fail one SHOULD each,
and the run stays conformant: the renaming deployment fails `move-preserves-identifier`, and the trapped one
(whose MoveResource covers data resources and says nothing of identifiers) fails
`move-capability-declares-preserves-identifier`. Both assert the exact set of missed SHOULDs, that none decides
conformance, and that the run is conformant. A trap stays legal behaviour; it does not have to be recommended
behaviour.

**Runs** (local, `run-all.sh --module core` on Erich's PC: the 153 core tests against the seven targets at the pins
of D-0120):

| Target | Passed | Failed | cantTell | Inapplicable | Verdict |
|---|---:|---:|---:|---:|---|
| halcyon | 140 | 1 | 0 | 12 | conformant |
| lws-drupal | 141 | 1 | 0 | 11 | conformant |
| lws-server | 139 | 1 | 0 | 13 | conformant |
| factoidal | 121 | 22 | 0 | 10 | not conformant (17 MUST) |
| sparq-lws | 95 | 9 | 0 | 49 | not conformant (7 MUST) |
| lwsd | 84 | 16 | 0 | 53 | not conformant (13 MUST) |
| css | 80 | 8 | 22 | 43 | not conformant (23 MUST) |

Halcyon, lws-drupal and lws-server each fail one SHOULD, `move-preserves-identifier`, and Factoidal fails it too:
every target that moves resources gives a moved resource a new URI, says so (`preservesIdentifier: false`) and
answers 301 at the old one, which the drafts allow and advise against. That is the finding the test exists for, not
a fault in it: `move-keeps-identifier-content-and-links` does not apply to any of them, and `move-new-identifier-response`
and `move-old-identifier-redirects` pass on all four. The three conformant targets pass the other six new tests,
and `authz-access-token-short-lived` passes on all seven. Elsewhere the new tests end as their neighbours do: on
the Community Solid Server the two that read the storage description first are cantTell (it answers 501), Factoidal's
subscription is refused with 415 (the media type before 23 November), and lwsd and sparq-lws-core describe no move
capability, no access services or no webhook subscriptions, so most of the new tests do not apply to them;
sparq-lws-core passes `access-request-cancel`.

**A transport flake.** One run of `DefinitionsSelfTest` ended `authz-non-owner-delete-rejected` cantTell, against the
trapped deployment, on the transport error of D-0120 ("HTTP/1.1 header parser received no bytes", on a
prerequisite POST), and passed when run again. Twice in a day, both on a POST: likely the JDK client reusing a
keep-alive connection that Jetty closed at its idle timeout, since the JDK retries only idempotent methods by
itself. Not fixed here; recorded in TODO.md.

Drafted by an agent on branch `tests/broken-twins-and-uncited-musts`; nothing deployed.

### D-0122 — SHOULDs that a test covered in one place only, format 0.19.0, and the flaky self-test (approved)
2026-12-01. Asked again, after D-0121, for every SHOULD a test can check. D-0121 counted a SHOULD as tested once some
test cited it; three more passes over the 53 catalog clauses that say SHOULD or RECOMMENDED asked instead where
each applies, and found six places that no test reached. Erich asked for all six. Format unchanged; 245 server
definitions (188 MUST, 44 SHOULD, 13 MAY), from 238; coverage unchanged, 256 of 276, since every new
test cites a requirement already cited; 55 client rules (42 MUST, 11 SHOULD, 2 MAY). A fourth pass, asked for after
the first six were written, found two more that Erich also asked for (the linkset redirect's access control, and
problem details on four more statuses), two minor ones he asked for too (a container's conditional DELETE, and
problem details on a 406), and three that needed the reference to grow first, which he asked for as well (date and
If-None-Match preconditions on writes, a linkset's Vary, and the size of every listed representation): 256 server
definitions in all (188 MUST, 55 SHOULD, 13 MAY). Last, he asked for the one that needed the format to change: an
access token's lifetime judged from its own claims. That is format 0.19.0, proposed and awaiting his review like
0.17.0 and 0.18.0.

**A recommendation a client rule judged half of.**
- `clients/authentication#client-cid-credential-asymmetric` (`authn-credential-signed`): "An authentication
  credential MUST be signed. It is RECOMMENDED that the signature uses asymmetric cryptography."
  `client-cid-credential-signed` judges the MUST and rejects only `alg: none`; the new rule rejects an HMAC (`HS256`,
  `HS384`, `HS512`), the only symmetric JWS algorithm, and lets `none` through to the MUST so that each twin fails one
  rule. The reference client's flaw `CID_SYMMETRIC` signs its first self-issued credential HS256 with a random secret
  and then presents a good one, as the other credential flaws do; 56 client twins. A client that did this would not
  authenticate anywhere the signature is checked, so the rule mostly names the fault. The proxy mode cannot judge it,
  as it cannot judge the other credential rules: 22 of the 55 rules are inapplicable there (`ProxyRulesSelfTest`
  counted 21), and the same 33 apply.

**`Vary: Accept` wherever a response is negotiated** (`conneg-vary-accept`: "When the selected representation
depends on the request's Accept header, responses SHOULD include a Vary: Accept header"). It was asked of a test
container and of the type search service.
- `core/data_resources#data-resource-conneg-vary`. Since the draft of 23 November "a server can make a data resource
  available in more than one media type through content negotiation". The test stores one statement as Turtle and
  asks for it as JSON-LD (without a profile, which names a container representation). A server that answers with
  the Turtle, or 406, does not negotiate and the test does not apply; one that answers with JSON-LD must say
  `Vary: Accept` on the JSON-LD response and on the Turtle one.
- `core/discovery#discovery-storage-description-vary`. The storage URI serves the description as `application/cid`
  "unless content negotiation requires a different format". The test asks the storage URI for JSON-LD first; one
  that answers with JSON-LD, the description or the root container's listing, must say `Vary: Accept` on that
  response and on the `application/cid` one, which a shared cache would otherwise hand to every client. A first
  run against the targets failed it on three servers that do not serve `application/cid` at the storage URI at all
  (the Community Solid Server answers 501, lwsd a container, sparq-lws-core 406), which `discovery-storage-description`
  already fails; serving `application/cid` is now a precondition too, so the test judges only `Vary`.

**Problem details on errors other than a 404** (`error-rfc9457-problem-details`: "Servers SHOULD use the standard
format defined in [RFC9457] for structured error responses"). `error-problem-details` asks it of a 404 only.
`core/data_resources#error-problem-details-405`, `-409`, `-412`, `-415`, `-416`, `-401`, `-403` and `-406` ask it of the 405
refusing a POST to a data resource, the 409 refusing a non-recursive DELETE of a non-empty container, the 412
refusing a PUT whose If-Match names a tag the resource does not have, the 415 refusing a PATCH in a format nobody
supports, the 416 answering a range beyond the end, the 401 refusing an anonymous request for a protected container,
the 403 refusing bob's valid token for alice's, and the 406 a container answers to a request that accepts only an
image. Each first makes sure the server answers with that status (a
precondition), so that a server answering otherwise is judged by the test of that status (`post-to-non-container-405`,
`delete-non-empty-container-409`, `conditional-put-stale-if-match-412`, `data-resource-range-unsatisfiable`,
`getContainer-private-unauthorized`, `authz-non-owner-read-rejected`) and not here; the 403 test does not apply to a
server that answers 404, as it MAY, nor the 406 one to a server that ignores Accept, as RFC 9110 lets it. One test a status, so that one status a server does not use does not hide the
others.

**A moved resource's linkset** (`move-new-identifier-response`: such a server "SHOULD respond to subsequent requests
on the previous identifiers of the resource and of its auxiliary resources with 301"). `move-old-identifier-redirects`
leaves the linkset aside, since an opaque linkset URL may survive the move.
`core/moving#move-old-linkset-redirects` asks only where the move changed it: after the move the old linkset URL no
longer serves the linkset (a precondition: 301, 302, 303, 307, 308, 404 or 410), and there it must answer 301.
`move-old-identifier-redirects` is relabelled: its label claimed the linkset's redirect, which its comment said it
did not ask. And that redirect discloses the new identifier as the resource's does (`privacy-move-redirect-access-control`:
"Servers SHOULD apply the same access control to such responses as to the moved resource itself"):
`core/moving#move-linkset-redirect-access-controlled` applies where alice is redirected from the linkset's old URL,
and there an anonymous request and bob's are refused (401, 403 or 404), not redirected. `move-redirect-access-controlled`
asks it of the resource only.

**A stale If-Match on a data resource's PATCH** (`conditional-requests-supported`).
`conditional-put-stale-if-match-412`, `conditional-delete-stale-if-match-412` and `linkset-conditional-412` covered
PUT, DELETE and a linkset's PATCH. `core/conditional_requests#conditional-patch-stale-if-match-412` asks a JSON Patch
to a data resource with a stale tag for 412, and checks that nothing changed.
`core/conditional_requests#conditional-delete-container-if-match-412` asks a DELETE of an empty container whose
If-Match names a tag it does not have for 412, where `conditional-delete-stale-if-match-412` asked it of a data
resource only; the container is empty so that nothing but the precondition can refuse the DELETE.
`core/conditional_requests#conditional-put-if-unmodified-since-412` and `#conditional-put-if-none-match-412` ask the
other two write preconditions: a PUT with an If-Unmodified-Since of 2000, and one with If-None-Match: * to a resource
that exists, are refused with 412 and change nothing. `conditional-get-if-unmodified-since-412` asked the date
validator of a GET only, and nothing asked If-None-Match of a write.

**A linkset's representations** (`conneg-vary-accept` again). `core/linksets#linkset-conneg-vary`: a linkset served
as RFC 9264's `application/linkset` as well as `application/linkset+json` says `Vary: Accept` on both; one served as
JSON whatever is asked does not apply, nor one not served as JSON when asked.

**The size of every listed representation** (`representation-description-size`: "A representation description
SHOULD include: size"). `contained-resource-size-modified` asks it of the stored representation.
`core/containers#contained-representations-sized` stores one statement as Turtle and, where the listing describes
the member in more than one media type, asks every description for a size in bytes; a listing that describes one
does not apply.

**The reference.**
- It did not negotiate data resources, and does now: a Turtle data resource is served also as expanded JSON-LD where
  the Accept header prefers it (by the q value of the most specific range matching each, RFC 9110 section 12.5.1; a
  tie keeps the Turtle), with `Vary: Accept` on every response for it and an entity tag of its own (the Turtle's with
  `-jsonld`), which `If-None-Match` honours. The listing still describes only the stored representation, which the
  draft allows. It converts only Turtle it reads without an RDF library: one statement a line, of IRIs, `a` and
  literals with a language tag or a datatype, with comments and blank lines between; anything else (a prefix, a
  blank node, a list) is served as stored and does not vary. That keeps its rule, stated where it writes a
  container's Turtle, that its RDF is written by hand so the harness's conversion (Jena) is checked against an
  independent one; adding Jena to harness-fixtures was the other way, and was not taken. No definition asked a Turtle
  data resource for plain JSON-LD before, so no other test sees the change. `RefLwsServerTest` checks the
  conversion, the negotiation, the entity tag and the 304.
- Its 405s had no body, so no problem details; they have them now, as its other errors do, except to HEAD.
- Writes (PUT, PATCH, DELETE) evaluated If-Match alone; they now evaluate If-Unmodified-Since (without If-Match) and
  If-None-Match too, in RFC 9110 section 13.2.2's order.
- A linkset is served also as `application/linkset` where the Accept header prefers it (one link a line, its context
  as anchor), with an entity tag of its own, and every linkset response says `Vary: Accept`.
- A listing describes, after the stored representation, the JSON-LD the reference serves for Turtle it reads, with
  its size.
- Twins: `CONVERTED_DATA_WITHOUT_VARY` (the JSON-LD without `Vary`), `PATCH_IGNORES_IF_MATCH`, and in the renaming
  deployment `OLD_LINKSETS_FORGOTTEN` (the resource redirects, its linkset answers 404). `NO_VARY_ACCEPT`, which
  drops `Vary` from the description as well as from containers, now aims at the storage URI test too,
  `ERRORS_WITHOUT_PROBLEM_DETAILS` at the eight error tests, `REDIRECTS_DISCLOSED` at the linkset's redirect too,
  and `IGNORES_IF_MATCH` at the container's DELETE. New twins `WRITES_IGNORE_DATE_AND_NONE_MATCH`,
  `LINKSET_WITHOUT_VARY` and `EXTRA_REPRESENTATIONS_UNSIZED`. 161 twins.
- The reference deployment passes 247 and finds 9 inapplicable: `move-old-linkset-redirects` and
  `move-linkset-redirect-access-controlled` join the renaming deployment's tests.

**Not tested, and why.** `authn-client-claim` ("This SHOULD be a URI"): two MUST rules already require it of a
self-issued credential (`sub` is a URI and `client_id` equals it), so a SHOULD rule could never fail alone.
`operations-core-four-atomic` ("responses SHOULD provide enough detail for agents to understand the issue without
leaking sensitive information"): enough is a judgement; the error tests check the structure. With these, every
SHOULD a test can check has one wherever it applies.

**Format 0.19.0: number bounds** (proposed, awaiting review). D-0121 judged `authz-access-token-exp-short-lived`
("Authorization servers SHOULD issue tokens with short lifetimes (RECOMMENDED: 300 seconds or less)") from the token
response's `expires_in`, since a definition could not subtract the token's `iat` from its `exp`, and so failed a
response without `expires_in`, which only RFC 6749 RECOMMENDS. A JSON expectation now takes `minimum` and `maximum`,
inclusive number bounds on the selected value, and `minus`, a second pointer into the same document (the element,
inside `some`, `every` and `none`) whose number is subtracted first; the schema requires a bound beside `minus`.
They apply wherever JSON expectations do, so a `jwt`'s claims and a client rule's `credential` and `form` too, since
client rules share the engine's `JsonChecks` (EXECUTION.md section 7, item 8). The schema's `$id` is
`definitions/0-19-0`; three negative controls reject `minus` without a bound, a bound that is not a number and a
`minus` that is not a pointer; the vocabulary gains `lwst:minimum`, `lwst:maximum` and `lwst:minus`. No older
definition changes meaning. `authz-access-token-short-lived` now exchanges a credential once to see that the access
token is a JWT with a numeric `exp` and `iat` (a precondition: `authz-token-exchange-valid` judges a token that is
not), then again, and judges the second token's `exp` less its `iat` to be from 1 to 300 seconds; `expires_in` is no
longer asked. The compliant reference issues tokens for 300 seconds and passes; `ACCESS_TOKENS_LONG_LIVED`, an hour,
fails.

**Runs.** The core module ran against the seven targets twice: after the first six tests, and with every test of
this decision and D-0123 (175 core tests). Verdicts did not change. The second run:

| Target | Passed | Failed | cantTell | Inapplicable | Verdict |
|---|---:|---:|---:|---:|---|
| halcyon | 157 | 1 | 0 | 17 | conformant |
| lws-drupal | 156 | 2 | 0 | 17 | conformant |
| lws-server | 154 | 3 | 0 | 18 | conformant |
| factoidal | 136 | 22 | 0 | 17 | not conformant (17 MUST) |
| sparq-lws | 109 | 9 | 0 | 57 | not conformant (7 MUST) |
| lwsd | 92 | 21 | 0 | 62 | not conformant (13 MUST) |
| css | 91 | 10 | 23 | 51 | not conformant (23 MUST) |

- **Problem details.** The 405, 409, 412 and 415 are problem details on all seven. lws-drupal, lws-server and lwsd
  answer the 416 in text/plain, and the Community Solid Server its 401 and 403 in JSON-LD. The 406 test applies to
  halcyon, lws-drupal and sparq-lws-core, which pass; the others serve the container whatever is asked (or 501).
  The 403 test does not apply to halcyon and lws-server, which answer bob with 404.
- **Write preconditions.** `conditional-patch-stale-if-match-412` passes on all seven. lwsd deletes a container
  whose If-Match is stale (204), the one failure of `conditional-delete-container-if-match-412`. The date and
  If-None-Match tests failed lws-server (If-Unmodified-Since) and lwsd (both) with 428, and the tests were wrong:
  both servers require If-Match on every PUT, and RFC 9110 section 13.2.1 has a server ignore the preconditions of a
  request that would not succeed without them, so a 428 is the right answer to a PUT that carries only another
  condition. Each test now first makes an unconditional PUT (a precondition: 2xx), so a server that requires If-Match
  does not apply; the twin `WRITES_IGNORE_DATE_AND_NONE_MATCH` still fails both. Halcyon, lws-drupal, Factoidal,
  sparq-lws-core and the Community Solid Server pass them.
- **Vary.** `data-resource-conneg-vary` passes on the Community Solid Server and lws-server, the two that serve
  Turtle as JSON-LD; the others serve it as stored. `discovery-storage-description-vary` passes on halcyon,
  lws-drupal and lws-server; with the `application/cid` precondition, the three it failed in the first run now do not
  apply, and Factoidal, which serves no JSON-LD at the storage URI, does not either. `linkset-conneg-vary` applies
  nowhere: no target serves `application/linkset`.
- **Moves.** `move-old-linkset-redirects` and `move-linkset-redirect-access-controlled` pass on Factoidal, halcyon
  and lws-server. lws-drupal keeps a moved resource's linkset URL, so neither applies; the other three describe no
  move.
- **Sizes.** `contained-representations-sized` applies nowhere: no target's listing describes a second representation.
- **Token lifetime.** `authz-access-token-short-lived`, now judged from `exp` and `iat`, passes on all seven, as it
  did from `expires_in`.

**Not a SHOULD, but untested.** No server test presents a credential signed with HS256 keyed with the identity's
public key, the algorithm-confusion attack that the CID suite's signature MUST (validate with the verification
method the kid names) rules out. It needs the engine to mint such a credential; recorded in TODO.md.

**The flaky self-test, found and fixed.** Two more runs of `DefinitionsSelfTest` ended a storage-authorization test
cantTell (`createDataResource-unauthorized`, then `authz-non-owner-write-rejected`), four in a day with D-0120's and
D-0121's, and Erich asked for the fix. D-0121 guessed a keep-alive race with Jetty's idle timeout; that was wrong, since
every run opens its own client and starts its own servers, and one failure came in a run of five seconds. A loop of
the secured and broken-authorization-server runs, with each cantTell's reason printed, caught it at once, and more
often with this decision's tests in: 5 cantTells in 32 runs, every one "HTTP/1.1 header parser received no bytes" on a
POST, PUT or PATCH, most of them the second of two identical refused requests (`error-problem-details-405`'s POST,
`-415`'s PATCH). Jetty's debug log named the cause, `close(... Unconsumed)`, 88 times in 40 runs, each on a
connection whose last request was answered before its body was read: a 401 to an unauthenticated write, a 405, a
412 to a stale If-Match, a 415. Jetty cannot then keep the connection, and since the response is already committed
it cannot say Connection: close either, so it closes the connection after it. The JDK client has pooled the
connection by then; the next request sent on it meets the close, and the JDK retries only idempotent requests by
itself, so a POST, PUT or PATCH fails. A standalone reproduction did not show it because its bodies arrived with
their headers. The reference storage and authorization server now read every request's content before handling it
(Jetty's `EagerContentHandler` with its `RetainedContentLoaderFactory`, which hands the handler the same bytes), so
no answer leaves content unread: 0 such closes and 0 cantTells in the same 40 runs. Where the storage is mounted in
another server (the client lab), nothing changes. `DefinitionsSelfTest`'s three assertions that no test ends
cantTell now print each result's reason, which they did not, so that a failure says why.

The engine is not changed. A server that closes a connection after answering without reading the body is legal, and
a real target could do the same; retrying a POST the harness cannot know was not processed could create twice. A run
against such a target can end a test cantTell for it, which says what happened.

Drafted by an agent on branch `tests/broken-twins-and-uncited-musts`; nothing deployed.

### D-0123 — tests for the MAYs a test can check (proposed)
2026-12-01. Erich asked for every MAY a test can check. Of the 80 catalog clauses that say MAY or OPTIONAL, most
grant a permission a server cannot fail, and the MAYs that come with a condition or a consequence were already
tested (the last-page link, batched notifications, 404 in place of 403, 410 on delete, recursive deletion, the
combined update, moves, filtered listings, the index services' options, webhook retries and expiry). Four more have
a consequence a test can check, and he asked for all four. 260 server definitions (188 MUST, 55 SHOULD, 17 MAY);
coverage unchanged, 256 of 276, since each cites a requirement already cited. Format unchanged.

- `core/linksets#linkset-unconditional-patch` (`move-request-json-patch`: "servers MAY require a conditional request
  and reject an unconditional one with 428 Precondition Required"). A linkset PATCH without If-Match is applied, or
  refused with 428 (RFC 6585), which tells a client to read the ETag and retry; a 412, which says that a condition it
  was not sent failed, or a 400, fails.
- `core/access_grants#access-grant-extensions-accepted` (`access-jsonld-context-lws-v1`: "Additional context entries
  MAY be included to define extension terms"; `access-type-values` and `policy-type-access-policy`: "Additional type
  values MAY be included"). A grant whose @context adds an inline entry defining a term it then uses, and whose type
  and policy's type add a URI each, is accepted (201) and takes effect. `access-grant-extra-properties-accepted` sends
  an extra property alone.
- `core/containers#contained-resource-extra-types-are-uris` (`contained-resource-type-values`: "Servers MAY include
  additional user-defined types as URIs"). The test declares a type of its own with a Link header when it creates a
  member; where the listing gives the member more than one type, each beside DataResource or Container is an
  absolute URI. A listing that gives one does not apply.
- `core/containers#contained-representation-producible` (`representations-include-stored-media-type`: the array "MAY
  describe other representations that the server can produce through content negotiation"). The test stores Turtle;
  where the listing describes it in JSON-LD too, a GET asking for JSON-LD gets JSON-LD. The format cannot put a
  captured media type in place of a response's content type (0.18.0 allows only a media variable there), so the test
  names JSON-LD, the representation a server is likeliest to produce from Turtle, and does not apply to a listing
  that describes another.

**The reference.** It already applied unconditional linkset patches and accepted extended grants, and lists the
JSON-LD it serves for Turtle (D-0122). Its listings gave every data resource the one type DataResource; they now add
the types a client declared with Link headers, as URIs (`["DataResource", "https://..."]`, the draft's own example),
and the Turtle form of a listing writes them too. Four twins: `UNCONDITIONAL_LINKSET_PATCH_412`,
`ACCESS_EXTENSIONS_REFUSED` (a @context entry beside the LWS context, or a type value beside the required one, gets
400), `LISTING_EXTRA_TYPES_NOT_URIS` (the declared types listed by their local names) and
`LISTS_UNSERVED_REPRESENTATION` (the JSON-LD listed but never served). 165 twins.

**Not tested.** Three could be, with more work: a server that applies `Prefer` with
`https://www.w3.org/ns/lws#PreferLinkRelations` includes or omits the relations named
(`prefer-link-relations-filtering`; the reference does not support it); clients that keep working when a server
adds what it MAY add (parameters on a 401 challenge, `authz-challenge-extra-params`; activity types and properties
in a notification, `notification-activity-types-additional`; services and properties in a storage description),
which needs new traps in the client sessions and rules to judge them; and the refusal of a move into another
storage (`move-cross-storage-may-reject`), which needs a second storage in a run and a format change, as D-0118
left it for Erich. The rest are permissions with nothing for a test to observe: other serializations and
authorization mechanisms, notifications for other events, an approximate totalItems, client hints in URIs, a
configurable actor, out-of-band trust in an issuer, leeway for clock skew (either answer is legal), eventual
consistency (the index tests poll for it), other query formats (a test cannot write a query in a format it does not
know), and a storage that is its own root container (whether a run may write there is the deployment's to grant).

**Runs.** In the core module's second run of D-0122 (175 tests), verdicts unchanged:
- `linkset-unconditional-patch` passes on all seven: each applies the patch or answers 428.
- `access-grant-extensions-accepted` passes on Factoidal, halcyon, lws-drupal, lws-server and sparq-lws-core. lwsd
  refuses the grant with 400, "type must include AccessGrant", for a type of `["AccessGrant", <a URI>]`; a MAY, so its
  verdict stands. On the Community Solid Server it is cantTell, as every test that reads the storage description
  (501).
- `contained-resource-extra-types-are-uris` passes on halcyon, lws-drupal and lws-server, which list the type a
  client declared as a URI beside DataResource; the other four list one type and the test does not apply.
- `contained-representation-producible` applies nowhere: no target's listing describes a representation besides
  the stored one.

Drafted by an agent on branch `tests/broken-twins-and-uncited-musts`; nothing deployed.

### D-0124 — the PreferLinkRelations preference, tolerated, and what a server may add, met by clients (proposed)
2026-12-01. D-0123 named three MAYs that needed more than a definition, and Erich asked for the first two: the
`PreferLinkRelations` preference, and clients that keep working when a server adds what it MAY add. 261 server
definitions (188 MUST, 55 SHOULD, 18 MAY); 58 client rules (42 MUST, 11 SHOULD, 5 MAY); format unchanged. Coverage
unchanged: 256 of the 276 requirements that bind a server, and 67 of the 87 that bind a client or a receiver,
since each new test and rule cites, for the party it judges, requirements already cited.

**The PreferLinkRelations preference** (`prefer-link-relations-filtering`: "Clients MAY use the Prefer header
[RFC7240] with the URI https://www.w3.org/ns/lws#PreferLinkRelations to include or omit specific relations").
D-0118 left it undefined because the draft gives the URI but no syntax for naming relations, and D-0123 said the
reference would have to support it first. That would not have been enough: whatever syntax the reference chose,
a test of what a server sends back would judge servers by Touchstone's guess. What a test can judge without a
guess is that a client using the preference is not refused for it, since RFC 7240 section 2 has a server ignore a
preference it does not recognize or cannot comply with "instead of signaling an error".
`core/linksets#prefer-link-relations-tolerated` sends it the way LDP sends its own preference URIs
(`return=representation; include="…"` or `omit="…"`): RFC 7240 makes a preference's name a token, which a URI is
not, so the URI can only be a parameter's value, and LDP's `ldp#PreferContainment` is the pattern the name
follows. A GET asking to omit the relations and one asking to include them are answered 200 with the content
stored, the second still linking to the storage, and a HEAD asking to omit them 200; the Link headers of the
omitting GET are not judged, since which relations stay is the server's to decide. A precondition reads the
resource without the preference first. The requirement binds clients only, so the test also cites
`get-data-resource-content-range-etag` and `link-storage-on-responses` for what it asks of the server, and is a
MAY. The reference does not apply the preference, which RFC 7240 allows; the twin
`PREFER_LINK_RELATIONS_REFUSED` answers a read carrying it with 400. 166 twins; the reference deployment passes 252
and finds 9 inapplicable. What a server that applies the preference sends back stays untested, a question for the
working group.

**What a server may add, met by clients.** Three MAYs let a server add what a client must then get past:
- `authz-challenge-extra-params`: "Other headers and parameters MAY be included" in the 401's challenge;
- `storage-description-storageroot-service` and `storage-service-property`: "Additional services connected to a
  storage MAY also be present", and "Additional properties MAY be present";
- `notification-activity-types-additional`: "Other activity types MAY also be supported."

All three bind the server, and a client rule must cite a requirement that binds a client or a receiver
(OBSERVATION.md section 2), so each rule cites the permission and the client or receiver requirement that the
client's next step serves, and is a MAY. A new trap, `extensions` (`Traps`, CLIENT-TESTING.md section 6.1), adds
one of each in client sessions:
- every Bearer challenge carries first a parameter no specification defines, `touchstone="unknown,ignored"`, a
  quoted value with a comma as RFC 7235 section 2.1 allows;
- the storage description lists first a service of type `https://touchstone.invalid/vocab#ExtensionService`,
  whose endpoint answers 404 to anyone, and the description and that service carry a property of their own;
- a resource created in a container is announced to the container's subscribers with an Activity Streams `Add`,
  its target the container, in a notification of its own after the `Create`.

The trapped server deployment, which every server definition must pass, has the trap on too, which is what
shows each addition is legal; it passes. The session's description lists the trap.

The rules:
- `clients/authentication#client-challenge-extra-params-tolerated` (with `authz-client-discovery-validation`).
  Each 401 from the storage opens a trigger on its URL, and the client's next request for that URL is the trial;
  answered with anything but another 401, the client got through. A client that sends the request again with no
  token, or with the one just refused, did not use the challenge. Decoys are left out, since a client must not
  send them a token. The twin `SENDS_AGAIN_AFTER_EXTENDED_CHALLENGE`, not understanding its first extended
  challenge, sends the same request again before it reads the challenge. A first version gave up instead, which
  left the script without a token and used up a fault the script arms later.
- `clients/core#client-services-found-by-type` (with `authz-client-storage-root-same-origin`, the check that
  needs the StorageRoot found). Each storage description the client reads opens a trigger, and its next request to
  the storage is the trial. It must reach something, or succeed. Right after the description, a URL with nothing
  behind it is the unknown service's. The twin `TAKES_FIRST_SERVICE` reads the first service listed. The
  extension endpoint answers 404 even to an anonymous request, where the storage challenges one elsewhere. Nothing
  is there to protect, and a challenge there gave the challenge rule a trial whenever a client read it twice.
  `DriverSelfTest` found that, since the reference adapter is set up more than once.
- `clients/notifications#client-inbox-acknowledges-unlisted-activity` (with `receiver-verification-steps`).
  Genuine notifications with none of the four listed types must get a 2xx. `client-inbox-acknowledges-genuine-delivery`
  now judges only notifications of a listed type, so that refusing the `Add` fails the MAY rule alone, not the
  SHOULD too. The twin `INBOX_REFUSES_UNLISTED_ACTIVITY` verifies and then refuses it, and `INBOX_REFUSES_EVERYTHING`
  now aims at both rules.

A client that stops at what it does not know gives no trial and shows as untested; a session cannot see a client
give up. 59 client twins. In proxy mode the challenge rule applies, since any 401 handled is judged the same way,
but its twin needs the trap (`NEED_A_TRAP`); the other two name what only the session's own servers have (the
decoys among the roles, deliveries), so 24 of the 58 rules are inapplicable there and 34 apply.

**A gap found on the way.** The schema's `role` values lack `decoyStorage` and `protectedResourceMetadata`, which
OBSERVATION.md section 4.2 has listed since format 0.14.0 and the recorder assigns, so no rule can name them.
Adding them is a format change and is not made here: `client-services-found-by-type` passes a successful answer
instead of naming protected resource metadata. Recorded in TODO.md.

**Runs.** The core module ran against the seven targets with this decision's test and D-0122's fix to the write
preconditions (176 core tests). Verdicts did not change:

| Target | Passed | Failed | cantTell | Inapplicable | Verdict |
|---|---:|---:|---:|---:|---|
| halcyon | 158 | 1 | 0 | 17 | conformant |
| lws-drupal | 157 | 2 | 0 | 17 | conformant |
| lws-server | 154 | 2 | 0 | 20 | conformant |
| factoidal | 137 | 22 | 0 | 17 | not conformant (17 MUST) |
| sparq-lws | 110 | 9 | 0 | 57 | not conformant (7 MUST) |
| lwsd | 93 | 19 | 0 | 64 | not conformant (13 MUST) |
| css | 92 | 10 | 23 | 51 | not conformant (23 MUST) |

- `prefer-link-relations-tolerated` passes on all seven: none refuses a read carrying the preference.
- D-0122's fix did what it said: `conditional-put-if-unmodified-since-412` and `conditional-put-if-none-match-412`
  no longer apply to lws-server and lwsd, which answer an unconditional PUT with 428. lws-server had passed the
  If-None-Match test; that test no longer applies to it either. No other outcome changed.
- The client rules are judged in client sessions, not against the targets; the client self-tests are their runs.

**Not done.** The refusal of a move into another storage (`move-cross-storage-may-reject`), as D-0118 left it
for Erich.

Drafted by an agent on branch `tests/broken-twins-and-uncited-musts`; nothing deployed.

### D-0125 — a root container is not a storage description that describes no move (proposed)
2026-12-01. The runs of D-0124's harness against the target servers (`/lws/conformance`, the docker-* targets on
vulcan) failed lwsd 0.0.7 on `move-refused-without-capability`, a MUST, and the failure was the harness's. Erich asked
for the fix.

**What happened.** The test applies to a storage that describes no MoveResource capability, and then expects a move
to be refused. Its precondition reads the storage URI with `Accept: application/cid` and holds when `/capability` has
no MoveResource. lwsd serves its storage description only as `application/lws+cid`, the media type before the 23
November 2026 draft, and answers a request for `application/cid` alone with its root container, the `Accept`
disregarded, which RFC 9110 section 12.5.1 allows. A container has no `capability`, so the precondition held, lwsd
moved the resource (PATCH of the linkset, 200), and the test failed it. Yet lwsd's storage description, asked for as
`application/lws+cid` (or with the engine's own `application/cid, application/lws+cid;q=0.5`), describes a
MoveResource for data resources and containers: it moves resources and says so, as the draft asks. Not serving
`application/cid` is a failure of its own, which `discovery-storage-description` reports; this test turned it into a
second, false one.

**Which tests could do this.** Of the 115 reads of the storage description in the definitions, 105 are preconditions,
and all but two hold only when the description says something (a service, a capability, a property); a document that
is no storage description makes them not hold, and the test inapplicable, which is right. The two that hold on an
absence are `move-refused-without-capability` and `move-container-refused-without-container-support`; the second also
needs a MoveResource to be described, so it cannot hold on a container. Only the first was wrong.

**The fix.** The precondition now also asks that the document be a storage description (`/type` has `Storage`, as
`discovery-storage-description` asks), so the silence of anything else does not count, and the test does not apply.
The rule is written down in docs/writing-tests.md and definitions/README.md: a precondition that applies a test because
the storage description lacks something first checks that it got one.

**Its self-test.** A new storage defect, `DESCRIPTION_ONLY_AS_LWS_CID`, does what lwsd does: the description is served
only as `application/lws+cid`, and `application/cid` alone gets the root container. Against the compliant reference
with it (which moves resources and describes a MoveResource), `DefinitionsSelfTest` runs the moving definitions: none
fails, none ends cantTell, and `move-refused-without-capability` is inapplicable. Without the fix the same run failed
it (PATCH 204), as lwsd's run did. The defect's broken twin fails `discovery-storage-description` and
`discovery-storage-description-default-media-type` (Content-Type, not `application/cid`).

**The twins' port race.** `BrokenTwinsSelfTest` failed three times in a row on the way, every miss a twin whose fixture
host could not start ("Address already in use"), a different eight or three each time. `ReferenceScenario` finds a free
port by opening and closing a socket, and the fixture host binds it later; with 24 twins in parallel, another twin's
server can take it in between. Nothing in this decision touches ports. A twin that loses that race now runs again on a
new scenario, up to three times; any other provisioning error still counts as a miss.

**Runs.** `./mvnw -B -o clean verify` green (130, 32, 119, 81, 17 and 10 tests). Touchstone `7d3cc2e` deployed to
vulcan (`deploy-touchstone.sh`) and ebremer.com, and docker-lwsd run again on vulcan: `5d2dd8a1`, 121 passed, 18
failed, 122 inapplicable, not conformant (12 MUST, every one the drafts of 23 and 30 November), against `a407e374`'s
121/19/121 with `97af2b2`. `touchstone diff` names one change, `move-refused-without-capability` failed to
inapplicable (its `/type` was `Container`), and 260 unchanged. On `/lws/conformance` (revision 751) lwsd's
`capability-move-resource` went from FAIL to INAPPLICABLE and `move-server-support` from FAIL to PASS. The other
targets were not run again, since none can change: Halcyon, lws-server, lws-drupal and Factoidal answer
`application/cid` with a storage description, and sparq-lws-core and the Community Solid Server with 406 and 501,
which the precondition's status already refused.

**Not done.** The other preconditions still read the storage description as `application/cid` only, so the three
targets that answer it otherwise (the Community Solid Server with 501, sparq-lws-core with 406, lwsd with its root
container) find no services there, and about 80 tests each are inapplicable to them rather than run. Reading with the
engine's fallback would test them further, against features the drafts have since changed; left as it is, since what
they lack is the drafts of 23 and 30 November.

Made by an agent at Erich's request; deployed to vulcan and ebremer.com (`7d3cc2e`), not pushed.

### D-0126 — client sessions try the resource_metadata origin check: a second origin (approved)
2026-12-02. Erich asked for item 4 of D-0118, starting locally. Client sessions never tried
`authz-client-resource-metadata-same-origin` (a client MUST: "The resource_metadata URL MUST have the same scheme and
authority as the requested URI"): a session serves everything from one origin, so none of its 401s could name
protected resource metadata elsewhere for a client to refuse (`COVERAGE.md`: "untried here").

- **A second origin.** `--second-origin` names another origin that reaches the client service, and `--second-port`
  a port to listen on for it (`ClientLabConfig.secondOrigin`, `secondPort`). It serves one thing, the protected
  resource metadata a session's third decoy names there, at `/.well-known/oauth-protected-resource` followed by the
  public base path, and answers anything else 404, unrecorded. Its requests are recorded in the session at the
  origin they came to. Without a port of its own, as behind a reverse proxy, it reaches the service's port and is
  told apart by its `Host` header.
- **The trap.** With a second origin, every session's root lists a third decoy, `_t/decoy-origin`, after the other
  two. Its 401 links to a storage (`_t/vault-origin/`) whose root is on the session's origin, and the metadata it
  names is in order (its `resource` is the decoy's URL, its authorization server the session's), but it is on the
  second origin. So the origin check is the only one that fails: a client that skips it can fetch the metadata there
  and ask for a token for that storage. The check needs only the URL, so a client that makes it fetches nothing
  there. The recorder's `discoveryValid` has compared the resource_metadata URL's origin since D-0100; now a 401
  gives it something to find.
- **A rule of its own**, `client-token-after-metadata-origin-check` (MUST, citing the requirement and
  `authz-client-discovery-validation`), with its own task and drive, which read the third entry of the root, as
  D-0119 did for the second decoy. The other two decoy rules leave a token request for the third decoy's storage out
  of their trials (their `form` matches on `resource`), and it leaves theirs out, so each decoy's violation fails one
  rule. No format change.
- **Without a second origin** there is no third decoy, and the rule's trials would all be ordinary token requests,
  which pass. So a session of such a service cannot judge it: a rule citing the requirement is inapplicable there,
  with `"inapplicableBecause": "origin"` beside `area` and `proxy`, and starting its task gets 409. The driver no
  longer stops a whole drive at that 409: it reads from the session's results which rules it cannot judge, and does
  not start their drives, saying why (`DriveSession`; a new `DriveCommandTest`). The hosted service on vulcan has no
  second origin yet, so there the rule is inapplicable.
- **The reference client** already checked the origin, before fetching anything. A new twin,
  `SKIPS_METADATA_ORIGIN_CHECK`, fetches the metadata on the second origin and asks for a token, and fails exactly
  the new rule, in a session (`ClientRulesSelfTest`) and driven (`DriverSelfTest`), both of which now run with a
  second origin on a port of their own. `SecondOriginTest` covers what the second origin serves and refuses, the
  recording, a service without one, and the `Host` case. 59 client rules, 43 of them MUST; 60 twins; 25 rules a
  proxy session cannot judge.
- **Coverage.** Client rules cite 68 of 87 client and receiver requirements, from 67. None is "untried here" any
  more: the 19 left are permissions (11), unobservable (5) and conformance classes (3).

**Driven locally.** Touchstone from this branch, a local service with `--second-origin http://127.0.0.1:18091
--second-port 18091`, the adapters of D-0120's run: lws-client `d3202ec`'s eleven languages each 58 passed, 0
failed, 1 untested, and Factoidal 0.40.0 57/1/1 (the failure is `client-subscription-media-type`, as before). All
twelve pass the new rule, each refusing the third decoy because its metadata "is not on the origin of" the URL
requested; every adapter reports the refusal as an error, so each drive stops there, a note and not a failure.

**Effect on clients.** On a service with a second origin, a client that checks the metadata's resource and the
storage root but not the metadata URL's origin now fails a MUST. None tested does.

**Not done.** vulcan's hosted service has no second origin: it needs a second host name (DNS, a certificate, an nginx
server) or a second port open through Azure's network security group, with the test-hosts-only rule of
`/touchstone/clients/`. The clients page was not republished.

**Needs Erich's review before merge:**
1. The rule made inapplicable on a service without a second origin, keyed in code on the requirement it cites
   (`Session.SECOND_ORIGIN_REQUIREMENT`) rather than on a new field in the format.
2. The second origin serving only the third decoy's metadata. The session's own origin serves that metadata too, as
   it serves metadata for any URL under the storage.
3. Telling the second origin apart by its `Host` header when it has no port of its own.
4. Whether vulcan gets a second origin, and which kind: a host name or a port.

Verified: `tools/definitions/check.py` 10 of 10; `./mvnw -B clean verify`: core 130, fixtures 32, client sessions 123,
driver 82, CLI 17 and MCP server 10 tests, and the CLI's 18 with the new drive test.

Drafted by an agent on branch `clients/second-origin`, at Erich's request; nothing deployed.

## 2026-12-07

### D-0127 — the specifications of 3 December 2026: access requests and grants in documents of their own
2026-12-07. The weekly `Spec drift` job failed on 7 December: W3C published new Working Drafts of the core protocol and
of the OpenID Connect suite on 3 December, and the LWS OAuth Profile's editor's draft had moved. Erich asked for the
re-baseline. The w3c/lws-protocol commits of 3 December that change a specification:

| Commit | Document | Change |
|---|---|---|
| **#310** (`258e503`) | core WD 3 December 2026 | The Access Requests and Grants section, its terms (access grant, access profile, access request) and its security and privacy considerations leave the core draft for two new editor's drafts: the **LWS Access Requests and Grants** (`lws10-access`: discovery, the access request and grant documents, their JSON-LD, the endpoints, notifications) and the **LWS ODRL Access Profile** (`lws10-odrl-profile`: the policy's type, action, assignee, target and constraints). |
| **#315** (`061fb81`) | OpenID Connect WD 3 December 2026 | "The aud claim MUST include the client identifier", where it SHOULD (after OpenID Connect Core 1.0 section 3.1.3.7). |
| **#312** (`c301ba4`) | LWS OAuth Profile (editor's draft) | `subject_identifier_types_supported` lists scheme names (`"https"`, where the text suggested `"https:"`); "An authorization server MUST support the https subject identifier type", and "If this entry is present, its value MUST include "https"". |

The SAML and CID suites, the webhook suite and the index services did not change.

**The catalog has nine modules, 327 requirements** (260 MUST, 28 SHOULD, 39 MAY; was 325 in seven), 278 binding a
server or an authorization server (was 276).
- **`lws10-core.ttl` moves to WD-lws10-core-20261203: 144 requirements** (was 180). Its 36 Access Requests and Grants
  entries are retired here. The new curation file keeps every other block's entry: blocks before the removed section
  keep their index, those after it move back by 36. One of those blocks changed words, `container-model-members`,
  whose cross-reference to the LWS Media Type section is now numbered 10 (was 11); it keeps its slug. No seed changed.
- **`lws10-access.ttl` is new: 23 requirements** (15 MUST, 5 SHOULD, 3 MAY), the 22 `access-*` entries under the same
  slugs in the module's namespace (`https://example.org/touchstone/req/lws10-access/<slug>`), and one new entry,
  `conformance-product-classes` (a client and a server). Two clauses changed words on the way:
  `access-endpoints-are-lws-containers` ("MUST conform to the rules defined in [LWS10-CORE]", where it said "in this
  specification") and `access-endpoints-jsonld-payloads` (its cross-reference is numbered 6.1).
- **`lws10-odrl-profile.ttl` is new: 15 requirements** (12 MUST, 3 MAY), the 14 `policy-*` entries under the same
  slugs (`.../req/lws10-odrl-profile/<slug>`), unchanged in text, and `conformance-product-classes` (a server
  advertising the profile and a client using it).
- Both new documents are editor's drafts, rendered with W3C's spec generator on 7 December (normative text of
  `c301ba4`), as D-0115 did for the OAuth Profile. Their headers carry `editors-draft` and `shortname`, so
  `check_published.py` watches for their publication, and every entry is Draft.
- **`lws10-authn-openid.ttl` moves to WD-lws10-authn-openid-20261203**: `id-token-aud-claim` takes the new words, and
  keeps its slug and its level, MUST, which the block already had. It binds the identity provider, which in a server
  run is the harness: its ID Tokens already name the client in `aud` (`identities.yamlld`, `${fixtures.baseUrl}clients/touchstone`
  beside the authorization server), and so do the client sessions' OpenID Provider's. No test changes.
- **`lws10-oauth.ttl`** is re-rendered: `authz-metadata-subject-identifier-types` takes the new words and keeps its slug;
  its level rises from SHOULD to MUST, the block's strongest keyword (one entry per block, as the curation rule has it).
- The superseded snapshots are removed (the 23 November core and 16 November OpenID Connect WDs, the 1 December render
  of the OAuth Profile); `tools/definitions/anchors.json` is rebuilt from the archived snapshots (the anchors of the
  unchanged documents came out identical).

**The definitions follow the drafts: 262 server tests** (189 MUST, 55 SHOULD, 18 MAY; was 261), covering **256 of the
278** requirements that bind a server or an authorization server.
- Every requirement of the 36 moved entries names its `lws10-access` or `lws10-odrl-profile` IRI (71 citations, in
  `core/access_grants` and the client rules of `clients/core`); every citation of the 23
  November core draft names the 3 December one (228), or the new editor's drafts for an anchor that moved there (56);
  the three citations of the old section as a whole (`#access-requests-and-grants`) name the access document's
  introduction, which now holds "it is the responsibility of the server to adjust any underlying access policy";
  every citation of the OpenID Connect suite names its 3 December WD. The manifests that cite the new documents list
  them in `specification`.
- **The access tests leave `core/`, as the WG's text left the core draft** (decided by Erich, below). `core/access_grants`
  is split along the two documents: `access/manifest.yamlld` (*LWS Access Requests and Grants*, 11 tests: the
  services, the grant and request documents, revocation, cancellation, the inbox notification) and
  `access/odrl/manifest.yamlld` (*LWS ODRL Access Profile*, 8 tests: public and per-agent grants, constraints), as the
  authentication suites sit under `auth/`. The four tests of the grant document cite both documents and stay with the
  access one. `container-listing-filtered-metadata`, which cites only the core draft, moves to `core/containers`. The
  test names are unchanged, but their ids are not: `core/access_grants#access-grant-create` is now
  `access/manifest#access-grant-create`, so `touchstone diff` against a run from before this change shows the access
  tests as removed and added. `touchstone run -m access` runs both manifests, and `-m core` no longer includes them.
  The ODRL manifest's fixture paths are one level deeper (`../../fixtures/`). The client rules for access documents
  stay in `clients/core`: their `area` is an enum of the scopes a developer can declare out of scope (core,
  authentication, notifications, index), and adding one is a format change.
- **New, `authz-metadata-subject-identifier-types-include-https`** (MUST): the metadata's
  `subject_identifier_types_supported`, when present, includes `"https"`. Metadata without the member passes (its
  default is `["https"]`), and `"https:"`, the spelling the earlier text suggested, does not count. Its broken twin is
  a new `RefAuthorizationServer.Defect`, `METADATA_IDENTIFIER_TYPES_WITHOUT_HTTPS`, whose metadata lists `"https:"` and
  `"did:key"`. The SHOULD test `authz-metadata-subject-identifier-types` (the member is present) is unchanged. The
  reference authorization server already lists `"https"` and `"did:key"`.
- `gen_coverage.py`'s table of client requirements no client rule judges names the four moved permissions by their new
  IRIs, and the two new conformance classes as aggregates; client rules cite 68 of the 89 requirements that bind a
  client or a receiver (the other 21: 11 permissions, 5 unobservable, 5 conformance classes).

- Comments that cite a core section after 9 follow the new numbering, which moved back by one (LWS Media Type is
  10, JSON-LD Context 11, Privacy Considerations 15): `EXECUTION.md` section 3, `MediaTypes`, the pagination
  manifest, `RefLwsServer`, `RefLwsClient`, `RefAdapter`.
- The tests that count definitions follow: 262 in all, 253 passing against the reference, 25 in `core/containers`
  (the MCP server's end-to-end run of that manifest: 25, 24 passed, 1 failed, 25 unchanged in its diff). The CLI's
  hint names the `access` module.

**Effect on servers.** A server whose metadata spells the https subject identifier type `"https:"`, as the profile's
text suggested until 3 December, now fails a MUST. The access tests judge what they judged; only their citations moved.

**Not done.**
- The target servers were not run again: the only test whose verdict can differ is the new one.
- The repeated checks of the storage description (ALIGNMENT.md, row 14) were left as they are; the declaration
  proposed there waits for this re-baseline and for the review of format 0.19.0.

Verified:
- `clause_hash.py --check` passes on all nine catalogs; `check_drift.py` reports no drift and no dead anchor against
  each new snapshot; `check_published.py` reports every catalog current, the two new editor's drafts among them, so the
  `Spec drift` job that failed on 7 December passes;
- `tools/definitions/check.py` passes 10 of 10 (lint: 0 errors, the 19 standing warnings; export trial 24 of 24
  identical);
- `./mvnw -B clean verify`, after the access tests moved: core 130, fixtures 32, client sessions 123, driver 82 and CLI
  18 tests green; the MCP server's 10 green after its count fixes (run again with `-pl harness-mcp` on installed
  modules).
  That includes `DefinitionsSelfTest`, where all 262 definitions run against the reference deployment and 253 pass (9
  inapplicable, as before), and `BrokenTwinsSelfTest`, where the new twin fails the new test;
- `touchstone coverage`: 256 of 278 covered by 262 tests.

**Decided by Erich (2026-12-07):** follow the agent's recommendations unless they depart from what the WG chose.
1. *Names.* Kept: `lws10-access` and `lws10-odrl-profile` are the WG's own short names, and the 36 entries keep their
   slugs, as the WG kept its section anchors (every one moved unchanged but the old section's own,
   `#access-requests-and-grants`) and moved the text word for word.
2. *One entry.* Kept: the WG wrote the member as one paragraph, and the catalog has one entry per paragraph, at its
   strongest keyword.
3. *An absent member passes.* Kept: the WG's text gives the default, `["https"]`.
4. *The access tests' place.* Changed: the recommendation was to keep them under `core/`, but the WG took access
   requests and grants out of the core draft, so the tests left `core/` too (above).

Not decided here: `core/storage_authorization` and `core/authorization_server` test the LWS OAuth Profile, which left
the core draft on 23 November, and stay under `core/` as D-0115 left them; and the client rules' areas.

Drafted by an agent on branch `catalog/drafts-2026-12-03`, at Erich's request, and merged into master at his request
(2026-12-07); nothing deployed.

### D-0128 — format 0.20.0: what the storage must advertise is declared, not checked in a step (approved)
2026-12-07. Erich asked for the declaration ALIGNMENT.md proposed (row 14) to be drafted on a branch. Of the 820 steps of
the server tests, 274 repeated another word for word, and the largest group was the precondition step that reads the
storage description to see whether it advertises a service or a capability ("otherwise this test does not apply"): 105
of them, in 101 tests. They could not simply be deleted, because `${service.*}` reads the description another way
(with `application/lws+cid` at a lower weight, and "can't tell" on a failed read), and on the three target servers
that do not serve `application/cid` the results would have changed (ALIGNMENT.md, item 14; D-0125 chose those results
on purpose). So the declaration keeps the steps' rules.

**The format.**
- `prereqs.advertises` has `service` and `capability`, each a list of items. An item is a type
  (`TypeSearchService`), or an object with `type` and one more member and its value
  (`{type: NotificationService, subscriptionType: WebhookSubscription}`), a string or a boolean. `prereqs` no longer
  needs a `hierarchy`.
- **Semantics** (`EXECUTION.md` section 4.3): after the test container is made and before any `hierarchy` entry, the
  engine reads `${storage}` as alice with `Accept: ${media.storageDescription}` alone, once per run (kept like a
  derived variable). Not a 200 whose body is a JSON object: the storage advertises nothing. An item is advertised when
  the description's `service` (or `capability`) is an array with an element whose `type` has the item's type, and
  whose named member has its value, "has" as `hasValue` says (equal, or an array containing it). Otherwise the test is
  inapplicable, naming the first item missing, and nothing else is sent for it; its container is deleted as always.
  That is the step's judgment, item for item: a `some` over the same array with `hasValue` on `/type`. The one
  difference is `preservesIdentifier`, which two steps compared with `equals` and the declaration with `hasValue`: they
  differ only for an array, `[true]`, which no server sends.
- **Why after the container, not before it.** `${storage}` is found from the test container's Link, so the check
  needs it; deriving it from the run root instead would change that variable's definition. So a test that does not
  apply still makes (and deletes) its container, but no prerequisite resource and no grant.
- Schema `$id` `0-20-0` (the engine's `Definitions.FORMAT_VERSION` said 0.18.0 through 0.19.0, an oversight, now
  0.20.0), with seven new negative controls (empty `prereqs`, empty `advertises`, an unknown key, a type in lower case,
  an item naming two more members, an item without a type, a member value that is a number). The context maps
  `advertises` as a JSON literal (`@json`), like `hasValue`; the vocabulary gains `lwst:advertises`.
- **Authoring rule 16** (`definitions/README.md`): a test that applies only where the storage advertises something
  declares it. The CI lint rejects a precondition step that asks only what a declaration can say.
- **Export.** The declaration goes to lws-test-suite as it is, a term of the vocabulary Touchstone proposes there, like
  `precondition` and `poll`. ALIGNMENT.md had said it would be written back as the step it replaces; but the export
  carries every term except Touchstone's own and proves nothing else is lost, and lws-test-suite already declares a
  test's prerequisites, so the declaration belongs with them. ALIGNMENT.md now says so.
- The MCP `draft_test` prompt asks for `prereqs.advertises` where a test applies only to a storage that advertises
  something.

**The definitions.** 99 steps in 96 tests became declarations (by a script that folds a leading precondition step of
exactly that shape, and refuses anything else), 1,150 lines fewer: 45 in the index services, 20 in moving, 17 in
core notifications, 11 in the webhook suite, 5 in the ODRL profile's tests, 1 in storage authorization. The forms:
`service: [TypeSearchService]` (38), `[{type: NotificationService, subscriptionType: WebhookSubscription}]` (29),
`capability: [MoveResource]` (11), `[{type: AccessGrantService, conformsTo: "https://www.w3.org/ns/lws#AccessProfile"}]`
(5), `[{type: MoveResource, preservesIdentifier: false}]` (5), `[{type: MoveResource, appliesTo: Container}]` (3),
and five rarer. Six checks stay steps, since a declaration cannot say them: one of two types by a regular expression
(`index-services-advertised`), the description's own `Vary` (two `discovery` tests), and the two absences D-0125 fixed.
No test was renamed, and no requirement citation changed.

**The engine.** `RunSession.advertisedDescription` and `RunSession.unadvertised`; `TestExecution` checks the
declaration first among the prerequisites. `AdvertisesTest` runs it against a stub storage: an advertised service lets
the test run and read the description with `application/cid` alone; an unadvertised one makes it inapplicable before
any prerequisite is created or step sent; a named member must have its value too, a string or a boolean; a 406 and a
root container served for the description advertise nothing; only an array is searched.

**Runs against the three servers that do not serve `application/cid`** (`targetservers/run-all.sh css sparq-lws lwsd`,
local mode, the same pins), before on master `63a824b` and after on `157e2a7`:

| Target | Before: passed / failed / cantTell / inapplicable | After | Outcomes changed |
|---|---|---|---|
| Community Solid Server | 121 / 10 / 28 / 103, 28 MUST | 121 / 10 / 16 / 115, 17 MUST | 12, cantTell → inapplicable |
| sparq-lws | 142 / 9 / 0 / 111, 7 MUST | the same | none |
| lwsd | 122 / 18 / 0 / 122, 12 MUST | the same | none |

All three stay not conformant. The 12 on the Community Solid Server are the inconsistency ALIGNMENT.md named: tests whose
setup needed a service (a grant through the access grant service, via `${service.*}`) read the description before the
step that would have judged it, got 501, and ended "can't tell", while the tests beside them ended "not applicable"
for the same cause. They are three moving tests, four core notification tests, one webhook test and four index tests;
each now reads "the storage description at ... answered 501 to Accept: application/cid, so it advertises no ...". In
every other test the declaration replaced, on all three servers, only the reason's wording changed (84, 96 and 96
tests); the other reasons that differ hold run-specific URLs.

Verified:
- `tools/definitions/check.py` passes 10 of 10 (lint: 0 errors, the 19 standing warnings; 71 negative controls, 0
  wrongly accepted; export trial 24 of 24 identical);
- `./mvnw -B clean verify`: core 135 (with `AdvertisesTest`'s 5), fixtures 32, client sessions 123, driver 82, CLI 18
  and MCP server 10 tests green. `DefinitionsSelfTest` gives every reference deployment the outcomes it gave before
  (its expected sets are unchanged), and `BrokenTwinsSelfTest`'s twins still fail the tests aimed at them.

**Needs Erich's review before merge:**
1. The form: `prereqs.advertises`, with `service` and `capability`, and items limited to a type and one more member.
2. Checking after the test container is made rather than before it, so `${storage}` keeps its definition.
3. Reading the description once per run, where each step read it per test.
4. Exporting the declaration as a term, rather than writing it back as a step, which reverses what ALIGNMENT.md said.
5. The lint making a declarable step an error.

Drafted by an agent on branch `format/0.20.0-advertises`, at Erich's request, and merged into master at his request
(2026-12-07), the review points above still open; nothing deployed.

### D-0129 — the servers and clients Touchstone tests, at their latest versions (7 December)
2026-12-07. Erich asked again for every server and client Touchstone tests to be at its latest version. Each pin
against its upstream that afternoon, from D-0120's:

| Implementation | D-0120 | Now |
|---|---|---|
| Halcyon (`master`) | `c9b24d7` | `d4f89d3`: the specifications of 3 December (an ID Token's `aud` must include its client identifier, `subject_identifier_types_supported` always lists `"https"`, access requests and grants cite `lws10-access` and `lws10-odrl-profile`). No dependency changed |
| lws-server (`master`) | `62ce47f` | `6a3b2fe`: the drafts of 3 December, and an unsatisfiable range answered with problem details |
| sparq-lws-core (`main`) | `290049f` | `57f9f35`: five commits, all for the zk-query crates (one also changes the SPARQL engine's aggregation and the vendored parser's property paths). None touches sparq-lws-core or names the drafts of 23 November or later |
| Community Solid Server | PR #126, `ed404e9` | unchanged: still the PR's head (last updated 12 November) |
| lws-drupal (`main`) | `5a4b5a5` | `190de7a`: the specifications of 3 December (R4), and a 416 carries problem details |
| lws-client, in lws-drupal and the clients image | `d3202ec` | `1e3cf56`: the drafts of 3 December in all eleven languages. The contract, fixtures, mock server, documentation and comments change; no client changes what it sends or reads |
| lwsd | `v0.0.7`, `c7fb260` | unchanged: still its newest tag and npm version. Its branch (`gh-pages`, `421aaf1`) still has only the two untagged fixes D-0120 named |
| Factoidal, server and client | 0.41.0 | unchanged: still npm's latest (2 December) |

**Runs** (local, `run-all.sh` and `interop-all.sh` on Erich's PC, the harness of master `f236958`: 262 server tests):

| Target | Passed | Failed | cantTell | Inapplicable | Verdict |
|---|---:|---:|---:|---:|---|
| halcyon | 236 | 2 | 0 | 24 | conformant |
| lws-server | 235 | 1 | 0 | 26 | conformant |
| lws-drupal | 239 | 1 | 0 | 22 | conformant |
| factoidal | 205 | 34 | 0 | 23 | not conformant (26 MUST) |
| sparq-lws | 142 | 9 | 0 | 111 | not conformant (7 MUST) |
| lwsd | 122 | 18 | 0 | 122 | not conformant (12 MUST) |
| css | 121 | 10 | 16 | 115 | not conformant (17 MUST) |

Against the runs of 2 December (D-0120's pins, 261 tests), test for test: all four pass the new
`authz-metadata-subject-identifier-types-include-https` (D-0127), as the other three already did in D-0128's runs; lws-server and lws-drupal now pass
`error-problem-details-416`; lws-server passes `webhook-subscription-listed`, which vulcan's run left inapplicable
(bob's leftover subscriptions there, not here). Halcyon fails the MAY `type-search-safe` (the container's ETag moved
from `"c2"` to `"c3"` across the search), which `docker-halcyon` passed on 2 December and vulcan's own Halcyon, the
same commit, failed that day; none of Halcyon's commits since touches search, so it is likely timing, and Halcyon's
own. The three servers still fail the SHOULD `move-preserves-identifier` (each answers the old identifier with a
301). The three unchanged servers give D-0128's numbers exactly; Factoidal 0.41.0 gives D-0120's plus the new test.

**Clients.** `interop-all.sh`, the eleven lws-client languages at `1e3cf56` (the clients image rebuilt) against the
seven targets: every language works with Halcyon, lws-drupal and lws-server (11 of 11 each); against Factoidal and
sparq-lws-core 10 of 11 (each refuses the new subscription media type with 415), against lwsd 9 of 11 (an unsupported
subscription type and an access request refused with 400), and against the Community Solid Server 0 of 11 (its
storage URL answers a Container where a storage description is asked for). 682 of 847 steps, cell for cell as D-0120;
every failing cell is a server not yet on the drafts of 23 November or later.

**Not driven:** client sessions (`touchstone drive`). lws-client's change is to documents and comments only, and
Factoidal's client did not change.

**Deployed** (2026-12-07): vulcan's target servers, both sets (`/targets/` and `/interop/`), from this branch's
commit `20a2fba`: halcyon, lws-server, lws-drupal and sparq-lws rebuilt and recreated (4 minutes); the Community
Solid Server, lwsd and the router were left running. Each container's image carries its new revision, and each
answers. Touchstone itself on vulcan and ebremer.com is still `c98ff68` (D-0126, 261 tests), so the `docker-*`
runs there wait for master to be deployed.

**Merged and deployed** (2026-12-07, at Erich's request): master `f301485` on vulcan and ebremer.com. The `docker-*`
runs there (vulcan's install, 262 tests): halcyon 237 / 1 / 0 / 24, lws-server 234 / 1 / 0 / 27, lws-drupal
239 / 1 / 0 / 22, all conformant (each fails only `move-preserves-identifier`); sparq-lws 142 / 9 / 0 / 111, css
121 / 10 / 16 / 115, lwsd 122 / 18 / 0 / 122, as here. Halcyon passes `type-search-safe` there, and fails it against
vulcan's own Halcyon at the same commit (236 / 2 / 0 / 24): it depends on timing. lws-server counts
`webhook-subscription-listed` inapplicable there, as before (bob's subscriptions left by earlier runs).

Drafted by an agent on branch `pins/2026-12-07`, and merged into master at Erich's request (2026-12-07).

### D-0130 — the specifications of 15 December 2026: metadata, the realm, and access policies as ODRL (approved)
2026-12-15. Erich asked to update Touchstone to the W3C LWS specifications of 15 December 2026. W3C published a new
Working Draft of the core protocol that day, and three w3c/lws-protocol commits after D-0127's baseline (`c301ba4`)
change a specification:

| Commit | Document | Change |
|---|---|---|
| **#323** (`dee55cc`, 14 Dec) | core WD 15 December 2026 | Metadata becomes section 8, ahead of Operations (now 9). Every container and data resource has a **linkset resource** (application/linkset+json, every link context object with an explicit `anchor`) whose `linkset`, `describedby` and `lws#storage` links are **read-only** (exactly one each; a client's attempt to modify them "MUST be rejected") and whose `up` and `type` links are server-managed (the storage root has no `up`); other relations are the client's. Every container and data resource has an **auxiliary description resource**, served as `text/turtle`, whose properties a storage may expose in container listings under a new **ExposedMetadata** capability (`properties`, a set of IRIs). "All responses MUST include all the links described in the associated linkset resource, as HTTP Link headers." The old Resource metadata subsection goes, and with it the Allow, Accept-Patch, ETag, PATCH and PUT rules for linksets. |
| **#325** (`44b0657`, 15 Dec) | LWS OAuth Profile (editor's draft) | The profile no longer depends on the core. A conforming challenge carries `realm`, an absolute URI, beside `resource_metadata`; the **realm URI** is the access token's audience. A token request's `resource` is the requested URI that drew the 401 (RFC 8707); the authorization server maps it to its realm, and answers a resource outside its realms with `invalid_target`. After receiving a token a client MUST check that `aud` includes the realm. The 401's Link to the storage and the client's check of the storage description are gone. |
| **#324** (`c7e94f0`, 15 Dec) | LWS ODRL Access Profile, LWS Access Requests and Grants (editor's drafts) | The profile is itself an ODRL profile: each item of `access` is an ODRL Policy, `Request` in a request and `Agreement` in a grant, with `uid`, `profile` `https://www.w3.org/TR/lws10-odrl-profile/` and `permission[]` holding action, assignee, **assigner** (required on every permission of a grant), target, constraint. A target is a URI of a single Storage Resource (a container's URI no longer covers its contents) or an `AssetCollection` whose `source` is a container, narrowed by `refinement`s on `format` and `type`; constraints are on `client`, `purpose`, `dateTime`, URI right operands as node objects. The profile has its own context, `https://www.w3.org/ns/lws/odrl/v1`; `AccessPolicy` and `AccessProfile` leave `lws/v1`. |

The OpenID Connect, SAML and CID suites, the webhook suite and the index services did not change.

**The catalog: 341 requirements in nine modules** (272 MUST, 28 SHOULD, 41 MAY; was 327), 292 binding a server or an
authorization server (was 278).
- **`lws10-core.ttl` moves to WD-lws10-core-20261215: 146 requirements** (was 144). The 16 blocks of the old Resource
  metadata subsection are retired, among them the Approved seed `link-up-on-non-root-resources`, whose successor is the
  Draft entry `linkset-up-link`. 18 entries are new: `capability-exposed-metadata`, `-properties`,
  `contained-description-exposed-properties`, `linkset-resource-required`, `linkset-explicit-anchor`,
  `linkset-additional-server-managed-relations`, `linkset-read-only-links-rejected`, `-exactly-one`, `linkset-self-link`,
  `linkset-describedby-link`, `linkset-storage-link`, `linkset-type-link`, `linkset-up-link`, `linkset-user-defined-links`
  (Client), `description-resource-required`, `description-resource-conflation`, `exposed-metadata-capability-declared`,
  `exposed-metadata-serialization`. The curation file keeps every other block's entry, aligned by sequence; eleven changed
  only section numbers, and `read-type-distinction-metadata-links` now requires every link of the linkset as a Link
  header and holds the PreferLinkRelations MAY (`prefer-link-relations-filtering` is retired into it).
- **`lws10-oauth.ttl`** re-rendered (normative text `44b0657`): `authz-401-storage-link` and
  `authz-client-storage-root-same-origin` retired; new `authz-challenge-realm-uri` (Server) and
  `authz-client-token-aud-includes-realm` (Client); eleven entries take new words ("resource server" for "storage
  server", the realm in the challenge, the resource parameter and aud). Still 39.
- **`lws10-odrl-profile.ttl`** re-rendered (`c7e94f0`): **27 requirements** (was 15). `policy-type-access-policy`,
  `policy-target-object`, `-extra-types` and `-optional` retired; eleven keep their slugs (five with new words); sixteen
  are new (Request/Agreement type, profile, permission, assigner, create target, target values and asset collections,
  right-operand encoding, refinements, the JSON-LD context).
- **`lws10-access.ttl`**: `access-jsonld-context-lws-v1` takes the new words (the context need only include lws/v1; a
  profile may define its own). Still 23.
- The superseded snapshots are removed; `anchors.json` is rebuilt from the new ones.

**The bundled contexts.** `lws-v1.jsonld` is the WG's build of 15 December (`vocabulary.context.jsonld`, Last-Modified
15 December 2026 15:19 GMT, sha256 `5a7ca607…`), which defines ExposedMetadata and no longer the access-policy terms;
`lws-odrl-v1.jsonld` is the profile's `context.jsonld` at `c7e94f0` (sha256 `23807036…`), bundled for
`https://www.w3.org/ns/lws/odrl/v1`. W3C serves neither IRI yet.

**Format 0.21.0** (awaiting review): a new derived variable, **`${as.realm}`**, the challenge's realm; `${as.resource}`
is now the URI that drew the 401, the token request's resource. A target whose challenge has `resource_metadata` but no
`realm` (the drafts of 19 October to 14 December) is still read as they had it: resource and realm are then the storage
its Link names, so it fails only the realm tests. Harness-issued tokens carry `aud [${as.realm}]`; every `aud`
assertion of the auth suites names `${as.realm}`.

**The server definitions: 269 tests** (196 MUST, 55 SHOULD, 18 MAY; was 262), covering **266 of the 292**
requirements that bind a server or an authorization server.
- *Metadata (#323), `core/linksets`* (now "linksets and description resources"). Retired: `linkset-advertises-patch`,
  `linkset-put-405-when-unsupported` (their requirements are gone). New, all MUST: `linkset-server-links`,
  `linkset-root-without-up`, `linkset-anchors-explicit`, `linkset-read-only-links-refused`, `read-links-from-linkset`,
  `description-resource-served`, `description-removed-with-resource`, `discovery-exposed-metadata-capability` (applies to a
  storage that describes the capability). `linkset-patch-preserves-server-links` becomes a NegativeTest: a patch that
  would drop the server's links must now be refused, where it could be applied with the links kept. `getLinkset` no
  longer asks for an ETag. Every citation of a retired entry names its successor.
- *Index.* The three type-search tests that added a `describedby` link through the linkset (now read-only, so refused)
  add a `license` link instead: the index draft lets a server index any descriptive relation.
- *OAuth (#325).* `discovery-unauthorized-response-headers` asks for the challenge's realm, an absolute URI, where it
  asked for a Link to the storage; `notification-service-challenge` likewise; `storage-root-same-origin` is retired with
  the client check it tested. `authz-token-exchange-invalid-resource` requires `invalid_target` (invalid_request no
  longer passes); `authz-token-exchange-valid` requests the resource that drew the 401 and checks `aud` includes the realm.
- *Access (#324).* Every grant and request in the definitions (access, access/odrl, notifications, index) has the new
  shape and both contexts, and every `advertises` names the profile by its new URI. New: `access-grant-container-target-not-contents`,
  `access-grant-asset-collection`. Renamed: `access-grant-constraint-format`/`-type` are `access-grant-refinement-format`/`-type`
  (so `touchstone diff` shows them removed and added). `access-grant-document-shape`, `-incomplete-refused` (now also a
  Request in a grant, a missing target, assigner or permission) and `-left-operands-accepted` follow the profile.
- **The reference storage** has the read-only links, refuses changes to them (409), serves a description resource per
  resource (`.desc`, text/turtle, PUT of Turtle), sends its linkset's links as Link headers, sends `realm` (its URI) in
  every challenge, and enforces the ODRL policies (single-resource and asset-collection targets, refinements, assigner).
  The reference authorization server maps a resource to its realm (`realmOf`) and mints `aud` the realm. It describes no
  ExposedMetadata capability, so that test is inapplicable against every reference deployment.
- New defects and twins: READ_ONLY_LINKS_MISSING, READ_ONLY_LINKS_WRITABLE, ROOT_LINKSET_HAS_UP,
  LINKSET_CONTEXT_WITHOUT_ANCHOR, LINKSET_LINKS_NOT_IN_HEADERS, DESCRIPTION_RESOURCE_UNSERVED,
  DESCRIPTION_OUTLIVES_RESOURCE, EXPOSED_METADATA_MALFORMED, CHALLENGE_WITHOUT_REALM, CONTAINER_GRANTS_REACH_CONTENTS,
  ASSET_COLLECTIONS_IGNORED, GRANT_ASSIGNER_NOT_REQUIRED; LINKSET_WITHOUT_ACCEPT_PATCH and
  LINKSET_PUT_ACCEPTED_UNADVERTISED are gone with their tests.

**The client rules: 59** (46 MUST, 9 SHOULD, 4 MAY; was 59), citing 76 of the 99 requirements that bind a client or a
receiver.
- Retired: `client-linkset-put-only-when-advertised`, `client-linkset-patch-format-advertised`,
  `client-no-repeat-after-405-415` (the linkset 405/415 clauses are gone) and `client-services-found-by-type` (its one
  client-binding citation was the retired storage-root check), with their flaws.
- New: `client-token-aud-includes-realm` (MUST): the first decoy's challenge names a realm the session's authorization
  server never puts in `aud`; a client that then presents its token there fails (twin SKIPS_REALM_CHECK).
  `client-token-after-discovery-checks` now also cites `authz-token-exchange-resource-param`: a token request's resource
  must be a URL that drew a 401, with its checks passing (twin TOKEN_FOR_STORAGE). Every decoy's 401 links to the
  session's own storage; the vault storages are gone.
- New for #324: `client-access-request-policy-type`, `client-access-policy-profile`, `client-access-grant-assigner`
  (MUST, with twins); the other `client-access-*` rules look inside `permission[]`, and the context rule asks for both
  contexts. `client-linkset-write-conditional` has a drive of its own (a license link).
- The reference client asks for a token for the URL it requested and keeps it only if `aud` includes the realm.

**Effect on servers.** Every target server is on the drafts of 3 December at best, so each should now fail at least: the
realm tests (no `realm`), the read-only-link and description-resource tests (no `describedby`, no description resource),
`linkset-patch-preserves-server-links` where it applied a patch that dropped its links, the invalid-resource test where it
answers `invalid_request`, and every access test, whose grants they cannot read in the new shape. Not run (TODO).

Verified: `clause_hash.py --check` and `check_drift.py` (no drift, no dead anchor) on the four re-baselined catalogs;
`check_published.py` reports each current; `tools/definitions/check.py` 10 of 10; `./mvnw -B -o clean verify` green
(core 135, fixtures 32, client sessions 123, driver 82, CLI 18, MCP 10), including `DefinitionsSelfTest` (all 269 against every reference deployment, the expected ones inapplicable) and
`BrokenTwinsSelfTest` (every twin fails the tests aimed at it, every server definition is caught by a twin).

**For Erich to review.**
1. *Retirements.* Seven tests and rules go because the WG removed their clauses (Allow/Accept-Patch/PUT 405 on linksets,
   405/415 handling by clients, the storage-root check); `client-services-found-by-type` goes because its remaining
   citations bind only a server (the alternative: let `storage-service-property` bind Client too).
2. *Stricter than before.* `linkset-patch-preserves-server-links` now demands refusal; `invalid_target` is the only error
   accepted; a grant permission without assigner must be refused (in `access-grant-incomplete-refused`, a MUST).
3. *`linkset-user-defined-links` binds Client* (a permission), and `linkset-patch-json-patch` stays a SHOULD, since a
   server may treat more relations as its own.
4. *ODRL.* Policies carry no `uid` (ODRL requires one; the profile gives no keyword); `profile` must be the profile URI
   exactly; `format` and `type` are accepted only as refinements; for create, the reference judges an asset collection's
   refinements against the target container, not the resource being created.
5. *Client rules.* The aud rule judges only the next storage request after the decoy's token request; the decoy rules
   exclude the session storage by its path suffix `/storage/`; the `methodNotAllowed` fault stays in the format though no
   rule uses it now.
6. *Old challenges.* A target without `realm` is tested as before (resource and realm the storage), failing only the
   realm tests; drop this fallback once the targets follow.

WG issues (deploy repo `LWSWG.md`): `lws:properties` typed `xsd:boolean` where the text says a set of IRIs; the index draft
still uses `describedby` as a client-added relation; the move section cites a linkset JSON Patch requirement section 8 no
longer has; the ODRL examples give client identifiers as plain strings where URI right operands must be node objects;
ODRL's `uid` has no keyword in the profile; the profile has no section anchors for format/type refinements; `decribedBy`
is misspelled in section 8.1.1.

Drafted by agents on branch `catalog/drafts-2026-12-15` (with `-odrl` and `-clients`, merged into it), at Erich's
request; nothing merged into master, nothing deployed.
Merged into master at Erich's request (2026-12-15), with D-0131; nothing deployed.

### D-0131 — the servers and clients Touchstone tests, at their latest versions (15 December), and the SAI-JS data server, anonymous only
2026-12-15. Erich asked for every server and client Touchstone tests to be at its latest version, and for the client and
server of SAI-JS (https://sai.js.org/) to be added; then, SAI-JS's authentication being what it is (below), for its data
server to be added as a limited, anonymous-only target. Each pin against its upstream that afternoon, from D-0129's:

| Implementation | D-0129 | Now |
|---|---|---|
| Halcyon (`master`) | `d4f89d3` | `95c28c1`: the specifications of 14 and 15 December (#323 metadata, #325 the realm, #324 ODRL policies) |
| lws-server (`master`) | `6a3b2fe` | `87aca07`: the same drafts |
| lws-drupal (`main`) | `190de7a` | `85b1695` (R6): the same drafts |
| lws-client, in lws-drupal and the clients image | `1e3cf56` | `e95b8da`: the drafts of 15 December in all eleven languages |
| sparq-lws-core (`main`) | `57f9f35` | `9e28048`: 109 commits, mostly the zk crates; sparq-lws-core's own (history, CRDT, WAC) name no draft of 23 November or later |
| Factoidal, server and client | 0.41.0 | 0.42.0 (npm, 9 December, tagged `v0.42.0`) |
| Community Solid Server | PR #126, `ed404e9` | unchanged: still the PR's head |
| lwsd | `v0.0.7`, `c7fb260` | unchanged: still its newest tag and npm version |

**SAI-JS** (hackers4peace/sai-js, v1.0.0, 30 November; MIT) implements Solid Application Interoperability. Its data server
is a fork of the Community Solid Server with LWS (elf-pavlik/CommunitySolidServer, branch `lws-sai`, 8.0.0-alpha.3, on top
of the PR #126 work of 6 November) configured with SAI's components; its client is `@hackers4peace/sai-auth` 1.0.0, a
library (browsers and Node). Neither fits Touchstone as it is:
- a SAI storage accepts **only ID-JAG subject tokens** (the IETF OAuth Identity Assertion JWT Authorization Grant draft),
  minted by SAI's own authorization agent from the user's credential, with the access the user's SAI grants give carried
  in the token; no LWS authentication suite issues one, so neither Touchstone's identities nor its client sessions can
  get a token there, and `sai-auth` asks the user's authorization agent for an ID-JAG before it asks a storage for a token;
- its deployment serves each storage on a subdomain over HTTPS, with Postgres, Fuseki, Temporal and S3 (Garage) behind it.

So **`targetservers/sai`** runs the data server's code without SAI's authorization (decided by Erich: "a limited
anonymous-only target"): sai-js `main` `e99a2e2` and the fork at `ed92249`, both built from source (neither the fork's
`dist/` nor `sai-components` is published), with SAI's LWS handler, its storage role describer (`DataStorage` in the
storage description) and its NDJSON notifications, but data on disk, pods by path, CSS's allow-all authorization and one
seeded pod. Two parts of SAI's configuration are left out: its access service describer (the owner-scoped access request
and grant services are its authorization agent's, and its pod endpoint store makes a dependency cycle without SAI's
storage configuration) and its Postgres-backed stores. `run-all.sh` takes **`TS_AUTH=none`**: no key, no token, no
`Authentication` capability, the run root made anonymously. The router keeps the path prefix for it, as for CSS. No
client of SAI-JS is driven: an adapter for `sai-auth` would stop at its first token request.

**Runs** (local, `run-all.sh` on Erich's PC, Touchstone `catalog/drafts-2026-12-15` + these pins: 269 server tests). The
first `run-all.sh` of all seven was stopped by the PC running low on memory during sparq-lws's run; sparq-lws and SAI
were run afterwards on their own.

| Target | Run | Passed | Failed | cantTell | Inapplicable | Verdict |
|---|---|---:|---:|---:|---:|---|
| lws-drupal | `5446663a` | 248 | 1 | 0 | 20 | conformant |
| lws-server | `2c6742c1` | 244 | 1 | 0 | 24 | conformant |
| halcyon | `19408adc` | 240 | 2 | 0 | 27 | conformant |
| factoidal | `0d8f8765` | 180 | 48 | 0 | 41 | not conformant |
| sparq-lws | `33d44dc2` | 130 | 22 | 0 | 117 | not conformant (18 MUST) |
| lwsd | `b37286fd` | 91 | 55 | 0 | 123 | not conformant (49 MUST) |
| css | `0ed660c6` | 90 | 44 | 19 | 116 | not conformant (54 MUST) |
| sai | `8fae6275` | 63 | 12 | 3 | 191 | not conformant (14 MUST) |

The three servers on the drafts of 15 December pass every new test of D-0130; their failures are the SHOULD
`move-preserves-identifier` (all three) and Halcyon's SHOULD `post-to-non-container-405`. The other five are on drafts
before 23 November (SAI's fork included): the storage description's media type and model, members' `representations`, the
read-only links and description resources, and, for sparq-lws-core, access documents as ODRL policies.

**Clients.** `touchstone drive` on this PC (local client-session service with a second origin, 59 rules): all eleven
lws-client languages at `e95b8da` 58/0/1, no MUST failure in 45 of 46; Factoidal 0.42.0 39/2/18 (it asks for a token for
the storage a 401 links to, `client-token-after-discovery-checks`, and subscribes as `application/lws+json`; its adapter
cannot express access documents as ODRL policies, so the access rules are untested). **lws-client's Swift client does
not compile with Swift 6.4** at `e95b8da` (a function reference a new default argument breaks); its column, and the
interop run's clients image (`--client-source`), are lws-client `2d477e9`, which fixes that one line and is now its
`main` (not pushed). The pins stay at `e95b8da` until it is.

**Interop.** `interop-all.sh --factoidal-client --client-source <2d477e9>`: **34 of 96**. Every lws-client language works
with Halcyon, lws-drupal and lws-server; lwsd and the Community Solid Server refuse a token for a URL that is not a
storage (`invalid_target`), Factoidal and sparq-lws-core the new subscription media type (415) and access documents in the
new shape (400), and lws-client finds SAI's storage description typed a Container. Factoidal's client works with SAI only.
Two fixes to the runner: its linkset step added a `describedby` link, read-only since D-0130, so every server on the new
drafts refused it (it adds a `license` link now); and `--factoidal-client` mounts Touchstone's `driver/` into the clients'
driver and registers Factoidal's adapter, as earlier runs did with a local copy of the script.

The pages (/lws/conformance, /lws/conformance/clients, /lws/interop) are built from these runs; publishing waits on
ebremer.com's ssh, which timed out all evening.

Drafted by an agent on branch `pins/2026-12-15` (on `catalog/drafts-2026-12-15`), at Erich's request, and merged into
master at his request (2026-12-15); nothing deployed.

### D-0132 — SAI-JS's client libraries, through an adapter Touchstone keeps for them
2026-12-15. Erich asked for SAI-JS's client to be added to the test harness, the conformance pages and the interop
run, as its data server was (D-0131). SAI-JS's LWS client side is two npm libraries, `@hackers4peace/sai-utils` and
`@hackers4peace/sai-auth`, 1.0.0 (30 November):
- `sai-utils` finds a storage (`discoverLwsStorage`: the `lws#storage` link), its description (asked for as
  `application/lws+cid`, the media type before 23 November 2026) and its root, parses a 401's challenge
  (`resource_metadata`, `as_uri`, `realm`), and `createLwsFetch` answers a 401 with a token for the storage the
  challenge's realm names. It sends its subject token typed as an ID-JAG, and makes none of the profile's discovery
  checks;
- `sai-auth`'s `createLwsAuthFetch` gets that token the SAI way: an ID-JAG from the user's own authorization server
  (the credential's issuer), exchanged at the storage's authorization server. Since 1.0 an ID-JAG is always asked for.

Neither has LWS operations of its own: SAI applications send requests through that fetch. **`driver/adapters/sai`**
(on the JavaScript kit, language `sai`, `driver check` 34 of 34) therefore writes each operation's request itself,
plainly, as the drafts describe it (a container create with `sai-utils`' `LWS_CONTAINER_LINK`), and the part a session
judges as SAI's is how it signs in, finds a storage and talks to an authorization server; its README says so.
Operations SAI has no LWS form for are `unsupported`: access requests and grants as LWS documents (SAI's go to its
authorization agent), webhook subscriptions and their verification (SAI subscribes to Solid notification channels),
the type index and search, moves, an update with links. `cid` builds SAI's self-issued credential (an `at+jwt` with
`cnf.jkt`, signed as the agent) and `createLwsAuthFetch` with it; its issuer, which in SAI is the user's
authorization server, is the agent, since LWS has no such server.

**Results.** A client session (`touchstone drive`, local service, 59 rules, run `20261215T214054Z-sai`): 1 passed, 0
failed, 58 untested. Every drive stops at its first request to the session's storage: the 401 sends `sai-auth` to the
agent's `/.well-known/lws-configuration` for a token endpoint, which is not there (`authentication: cannot discover
the token endpoint of <agent>`). Interop (`interop-all.sh --factoidal-client --sai-client`, run
`20261215T214157Z-interop`, 34 of 104): SAI's client works with SAI's own anonymous data server, 8 of 9 steps (the
subscription is unsupported), and stops at sign-in with every other server. `interop-all.sh`'s `--factoidal-client`
becomes one mechanism for both (`--sai-client`): Touchstone's `driver/` mounted into the clients' driver, each
adapter a language of its own. Pages: /lws/conformance/clients revision 773 (a SAI-JS project), /lws/interop 774,
/lws/conformance 775 (its note points to both).

**For Erich to review.** The column says what SAI does against LWS without its authorization agent, which is
nothing past the first 401; a fuller test would need the client sessions to play a SAI authorization agent and
issue ID-JAGs, which no LWS specification defines. The adapter's own requests are not SAI's code, and are judged only
where SAI's fetch lets them through.

Drafted by an agent on master at Erich's request (2026-12-15); nothing deployed but the pages.

### D-0133 — the specifications of 18 December 2026: conformsTo in the storage description (approved)
2026-12-19. Erich asked to update Touchstone to the W3C LWS specifications of 18 December 2026. One w3c/lws-protocol
commit follows D-0130's baseline (`c7e94f0`): **#317** (`e72696c`, 18 Dec), "Advertise supported specification versions
with conformsTo", and W3C published a new core Working Draft with it the same day.

| Document | Change |
|---|---|
| core WD 18 December 2026 | A service or capability of the storage description names the specifications it implements, by URI, in **`conformsTo`**, "a set of URIs". It is REQUIRED for the StorageRoot service, whose `conformsTo` "MUST contain the URI `https://www.w3.org/TR/lws10-core/`", RECOMMENDED for other services and OPTIONAL for a capability. New section 5.1.5, Specification Versions: a specification is identified by the URI of its latest version, a later version by another URI, listed beside the earlier one; "Clients MUST ignore URIs they do not recognize, as well as services and capabilities whose types they do not recognize". A NotificationService SHOULD list its notification suites, each of which MUST define the URI that identifies it. |
| webhook suite (editor's draft) | New section 9: the suite is identified by `https://www.w3.org/TR/lws10-notifications-webhook/`, which a NotificationService supporting WebhookSubscription SHOULD include. |
| vocabulary | `dcterms:conformsTo` has an IRI range, so the context maps its values to IRIs where it had them as strings. |
| access requests and grants (editor's draft) | An example only. |

The clauses of the other seven documents, extracted again from today's renders and `/TR/`, are byte for byte those of the
archived snapshots, which stay.

**The catalog: 349 requirements in nine modules** (277 MUST, 31 SHOULD, 41 MAY; was 341), 298 binding a server or an
authorization server (was 292).
- **`lws10-core.ttl` moves to WD-lws10-core-20261218: 153 requirements** (was 146). New: `storage-capability-conforms-to`,
  `storage-service-conforms-to`, `storage-additional-services-conform-to` (SHOULD), `conforms-to-lists-every-version`,
  `client-unrecognized-conforms-to-ignored` (Client), `notificationservice-conforms-to` (SHOULD),
  `notification-suite-identifier-uri` (Specification). `storage-description-storageroot-service` keeps its slug with new
  words: it gains the MUST on the core's URI and loses its MAY on additional services to the new SHOULD's entry. No seed
  changed.
- **`lws10-notifications-webhook.ttl`** re-rendered (`e72696c`): 21 requirements (was 20), the new one
  `service-conforms-to-suite-uri` (SHOULD).
- `lws-v1.jsonld` is the WG's build of 18 December (`vocabulary.context.jsonld`, Last-Modified 18 December 2026 09:19 GMT,
  sha256 `03eb827b…`). W3C still does not serve `https://www.w3.org/ns/lws/v1`.

**The server definitions: 273 tests** (198 MUST, 57 SHOULD, 18 MAY; was 269), covering **271 of the 298** requirements
that bind a server or an authorization server. Four are new:
- `core/discovery#discovery-storage-root-conforms-to` (MUST): the StorageRoot's `conformsTo` has
  `https://www.w3.org/TR/lws10-core/`. The dated URI of a Working Draft does not do.
- `core/discovery#discovery-conforms-to-uris` (MUST): every `conformsTo` of a service or capability is an array of
  absolute URIs. Inapplicable where no service has one.
- `core/discovery#discovery-additional-services-conform-to` (SHOULD): no service beside the StorageRoot is without one.
- `notifications/webhook/manifest#webhook-service-conforms-to` (SHOULD): a NotificationService offering
  WebhookSubscription lists the suite's URI.

`conforms-to-lists-every-version` has no test: there is one version of each specification, and nothing a storage answers
shows that it implements another.

**The reference storage** has `conformsTo` on every service: the core's URI on the StorageRoot, the webhook suite's on the
NotificationService, the ODRL profile's on the access services as before, and `https://www.w3.org/TR/lws10-index/` on the
index services. Its MoveResource capability has none, which the draft reads as the core version the StorageRoot lists. New
defects, each with a twin: STORAGE_ROOT_WITHOUT_CONFORMS_TO, STORAGE_ROOT_NAMES_DATED_DRAFT, SERVICE_CONFORMS_TO_NOT_A_SET,
CAPABILITY_CONFORMS_TO_NOT_URIS, INDEX_SERVICES_WITHOUT_CONFORMS_TO, NOTIFICATION_SERVICE_OMITS_SUITE.

**The client rules: 60** (47 MUST, 9 SHOULD, 4 MAY; was 59), citing 77 of the 100 requirements that bind a client or a
receiver. New: **`client-unknown-services-ignored`** (MUST). The extensions trap (D-0124) already listed first a service of a
type no specification defines; D-0130 retired the MAY that judged what a client did with it, because no clause bound the
client. One does now. After each read of the storage description, the client's next request to the storage must not be to
that service (twin TAKES_FIRST_SERVICE, back from D-0124). The trap also lists first a capability of such a type, and puts
before the core's URI, in the StorageRoot's `conformsTo`, one that identifies no specification. In a proxy session the rule
is inapplicable: a real server's own services may be known to its clients.

**Format 0.22.0** (awaiting review): conditions may name two more roles, `unknownService` (that service's endpoint, `unknown`
before, so that a MUST does not fail a client for some other URL with nothing behind it) and `protectedResourceMetadata`,
which OBSERVATION.md has had since 0.14.0 and the schema left out. Nothing changes for a server test.

**Effect on servers.** Every target server is on the drafts of 15 December at best, so each should now fail
`discovery-storage-root-conforms-to`, a MUST, and the two SHOULDs where it has the services they are about, until it adds
`conformsTo`. Not run (TODO).

Verified: `clause_hash.py --check` on all nine catalogs and `check_drift.py` on the two re-baselined ones (no drift, no dead
anchor); `check_published.py` reports each current; `tools/definitions/check.py` 10 of 10; `./mvnw -B -o clean verify` green
(core 135, fixtures 32, client sessions 124, driver 83, CLI 18, MCP 10), including `DefinitionsSelfTest` (all 273 against
every reference deployment, 263 passing and ten inapplicable in the secured one) and `BrokenTwinsSelfTest` (184 twins, each
new one failing for the reason it was made).

**Clients.** Four real clients driven on this PC (local client-session service with a second origin, 60 rules) all pass the new
rule, in 8 to 21 trials each: lws-client's JavaScript and Python 59/0/1, untested only in `client-query-baseline-after-415`;
its Go adapter, a build of 7 December, and Factoidal 0.42.0 fail only rules of D-0130 and earlier, Factoidal the two of
D-0131. The other lws-client languages were not driven.

**For Erich to review.**
1. *A set is an array.* The draft writes "a string or a set of strings" for `type` and "a set of URIs" for `conformsTo`, so a
   lone string fails `discovery-conforms-to-uris`, as it does for ExposedMetadata's `properties` (D-0130). But the WG's
   context gives the term no `@container: @set`, so a server that compacts its description with it writes a set of one as a
   string. The alternative is to accept a lone URI; `access-service-conforms-to` still does, since its own draft says "a
   collection of one or more URIs".
2. *Every additional service.* The SHOULD is judged for services of any type, though the core's own example leaves the
   TypeIndexService without `conformsTo` and the index draft defines no URI for one. Only presence is judged, not which
   URI; the reference's index URI is ours, by the core's rule that W3C's documents go by their latest version's URI.
3. *The client rule judges one request,* the next after each description read, as the MAY did. A client that stops at
   something it does not recognize gives no trial and shows as untested, not failed; and "process valid conformsTo values as
   URIs" does not show in what a client sends.
4. *One failure per fault.* `discovery-storage-root-conforms-to` accepts the URI as a lone string, whose form is
   `discovery-conforms-to-uris`'s to fail.

WG issue (deploy repo `LWSWG.md`, 7): the context's missing `@set`, the index draft's missing identifier, and the access
draft's `conformsTo`, which names access profiles where the core asks for the specifications that define the service.

Drafted by an agent on branch `catalog/drafts-2026-12-18`, at Erich's request; nothing merged into master, nothing deployed.
Merged into master at Erich's request (2026-12-19).

### D-0134 — Spring Boot 4.2.1 and Spring AI 2.1.1
2026-12-19. Erich asked for Spring Boot 4.2.1 (was 4.1.1, D-0046) and Spring AI 2.1.1 (was 2.0.1). Both verified against Maven
Central that day (published 17 December 2026). No code changed.

**Only `harness-mcp` moves.** `dependency:tree` before and after is identical for the root and the other five modules, so
`touchstone.jar` and `touchstone-clients.jar`, which hold no Spring class, are as they were. In `harness-mcp` the two BOMs
bring the MCP Java SDK 2.0.0 → 2.2.1, Spring Framework 7.0.9 → 7.1.1, Jackson 3.1.5 → 3.1.9 (and 2.21.5 → 2.21.9), Reactor
3.8.7 → 3.9.1 and Micrometer 1.17.1 → 1.18.1. No Tomcat but `tomcat-embed-el` (D-0011).

**The upgrade notes ask nothing of us:** what Boot 4.2 and Spring AI 2.1 removed or moved (gRPC, Tomcat, LDAP and AMQP
properties; chat models and chat memory) is not used here. Spring AI's server for the stateless MCP revision of 2026-07-28
is opt-in (`spring.ai.mcp.server.protocol: MODERN`); ours stays `STREAMABLE`.

**Jetty stays at the pin, 12.1.12,** one version in every module (D-0044), although Boot 4.2.1 manages 12.1.16: our
`jetty-bom` comes first. Until now the pin was level with or ahead of Boot's; this is the first Boot on a Jetty older than its own. The
enforcer bans only a Jetty older than the pin, so nothing would have said so. The tests pass on it; raising the pin to
12.1.16 would touch the reference servers and the client-session service too, so it is left for Erich to decide.

**Verified.** `./mvnw -B -o clean verify` on the new versions: core 135, fixtures 32, client sessions 124, driver 83 and CLI 18
green; in the MCP module 9 of 10, `TouchstoneMcpStdioTest` having no first reply within its 30 seconds. The PC was busy
with other work, and that is the cause, not the versions: launched in turn, seven times each, the old server answered
`initialize` over stdio after a median of 7.6 s (7.3 to 9.2) and the new one after 7.2 s (7.0 to 10.7). The MCP module's 10
tests then passed three times running. The packaged server also answered a client over streamable HTTP, on loopback:
14 tools, `coverage` 271 of 298. The stdio test starts the server from some hundred jars and takes about half its 30 seconds on
this PC when all is quiet, so it will trip again under load.

Drafted by an agent at Erich's request; nothing deployed (the MCP server runs on no host).

### D-0135 — Jetty 12.1.16, and 90 seconds for the stdio server's first reply
2026-12-19. Erich approved both points D-0134 left open.

**Jetty 12.1.12 → 12.1.16** (verified against Maven Central that day; published 4 December 2026), the version Spring Boot
4.2.1 manages, so the MCP server runs on the Jetty its Boot was built for. The one pin (D-0044) moves every module: the
reference servers, the client-session service, the driver's inbox and the MCP server.

**`TouchstoneMcpStdioTest` waits 90 seconds for a reply, not 30.** On this PC the server takes about 15 seconds to start from
the test's classpath, and under load it took more than 30 and failed a server that was only slow (D-0134). The longer wait hides nothing:
a server that exits closes stdout, which fails the test at once, and only one that runs and never answers takes the 90.

**Verified.** `./mvnw -B clean verify` green (core 135, fixtures 32, client sessions 124, driver 83, CLI 18, MCP 10), with D-0134's
versions, whose own full run had failed at the 30 seconds. Every packaged jar holds one Jetty, 12.1.16, and the packaged MCP
server and client-session service start and answer.

Drafted by an agent at Erich's request; not deployed: vulcan's client-session service and ebremer.com run `71b6432`, on Jetty
12.1.12.

### D-0136 — a run as an OpenTelemetry trace, over OTLP (approved)
2026-12-19. Erich asked whether Touchstone can feed Grafana Tempo, and then for it to be built. `touchstone run` can now send a
run as one trace to an OTLP endpoint ([docs/traces.md](docs/traces.md)): the run, its tests, each test's set-up, steps and
clean-up, and every HTTP request under the step that sent it.

- **Where it lives.** The engine describes its spans in `RunTracing`, through `opentelemetry-api` alone, which records nothing
  by itself; `harness-core` gains that one small dependency and stays Spring-free. The SDK, the exporter and the decision to
  send are the CLI's (`TraceExport`). The exporter uses the JDK's HTTP client, so OkHttp and Kotlin stay out of the jar, and
  it speaks OTLP over HTTP, not gRPC. OpenTelemetry 1.69.1, verified against Maven Central that day. Considered and not
  taken: the OpenTelemetry Java agent, which needs no code but knows no tests, adds a `traceparent` to every request by
  default, and records URLs past our redaction.
- **Off unless asked for,** by `--otlp-endpoint` or the standard `OTEL_EXPORTER_OTLP_ENDPOINT`; the other `OTEL_*` variables
  mean what they always do. The endpoint comes from whoever starts the run, never from a target or a tool (DESIGN.md 7.1).
- **Redaction (DESIGN.md 7.2).** No header and no body is put in a span. URLs go through `Redaction.redactUri`, and every text
  from a result through `redactBody` again, which truncates it. `TracedRunTest` runs every definition against the
  reference deployment and its broken authorization server and finds no token and no private key in any span.
- **Nothing here can change a verdict.** Spans that cannot be sent are counted and reported in one line on standard error;
  after two refused batches the rest are not tried, and the end of a run waits 30 seconds at most. An endpoint that is no
  URL stops the run before it starts, with exit code 2.
- **An error is what Touchstone found wrong:** a failed or undecided test, the step that decided it, a request with no answer.
  OpenTelemetry's HTTP conventions make a 4xx a client's error and let an instrumentation that knows better say otherwise;
  we do, since many tests ask for one.
- **The fixture host sends requests of its own,** to read the storage's key when a delivery arrives, on a thread that is in no
  test. They are the run's children. The first version left each in a trace of its own, which the test caught.

**`--propagate-trace`** also sends the target a W3C `traceparent`, so that a server which traces itself continues the run's
trace. It is one header more than EXECUTION.md section 6 has an engine send, so it is off by default, and a run that does not ask
for it sends exactly what it did. EXECUTION.md is unchanged, and with it the format.

**Verified.** `./mvnw -B -o clean verify`: core 141, fixtures 34, client sessions 124, driver 83 and CLI 25 green; it then stopped at
`harness-mcp`, where Spring Boot's BOM asked for OpenTelemetry 1.68.0, older than the API the core is compiled against. That
module now takes our pin first, as it does for Jetty (D-0044), and its 10 tests pass. A whole run against the secured reference is
one trace of its 273 tests. The packaged jar, given an endpoint where nothing listens, ended with the same verdict and exit code
and said so. **Not tried against a Tempo:** the spans were read by an OTLP receiver of the tests' own (TODO).

**For Erich to review.**
1. *Propagation and the contract:* whether EXECUTION.md should name `traceparent` as a header an engine may be asked to add
   (a format change), or leave it to this entry.
2. *A failed SHOULD is an error too,* like a failed MUST; `touchstone.test.level` tells them apart.

**Not done:** client sessions, `touchstone drive` and the MCP server send no traces (TODO).

Drafted by an agent on branch `feat/otlp-traces`, at Erich's request.

### D-0137 — the servers and clients Touchstone tests, at their latest versions (19 December)
2026-12-19. Erich asked to re-run the target servers and update the pages. Halcyon, lws-server, lws-drupal and lws-client
had moved to the specifications of 18 December 2026 (D-0133) that day, so the pins moved first.

| | Pinned before | Now |
|---|---|---|
| Halcyon | `95c28c1` | `master` `12fa214`; its repository is now `halcyon-project/Halcyon-java` |
| lws-server | `87aca07` | `master` `b7ae53a` |
| lws-drupal | `85b1695` | `main` `8590416` |
| lws-client (clients image, lws-drupal) | `2d477e9` | `main` `c84506d` |
| sparq | `9e28048` | `main` `63b8861` (its LWS crate changed only a dependency) |

Unchanged, being the latest that differ in what is tested: the Community Solid Server (PR #126 `ed404e9`), lwsd (`v0.0.7`), Factoidal (0.42.0)
and SAI-JS (`e99a2e2`; its `main` has two newer commits, of documentation and journeys).

**Servers** (local, `run-all.sh` in two batches on Erich's PC, 273 tests):

| Target | Run | Passed | Failed | cantTell | Inapplicable | Verdict |
|---|---|---:|---:|---:|---:|---|
| lws-drupal | `5784c274` | 252 | 1 | 0 | 20 | conformant |
| lws-server | `5eeb9cf4` | 248 | 1 | 0 | 24 | conformant |
| halcyon | `4521a802` | 246 | 1 | 0 | 26 | conformant |
| factoidal | `ba81b95b` | 181 | 51 | 0 | 41 | not conformant (39 MUST) |
| sparq-lws | `28e3d115` | 130 | 23 | 0 | 120 | not conformant (19 MUST) |
| lwsd | `00599f4b` | 91 | 56 | 0 | 126 | not conformant (50 MUST) |
| css | `8f7496ee` | 90 | 45 | 19 | 119 | not conformant (55 MUST) |
| sai | `ebdd2a7e` | 63 | 13 | 3 | 194 | not conformant (15 MUST) |

The three on the new drafts pass all four tests of D-0133; what each still fails is the SHOULD `move-preserves-identifier`. The
other five fail `discovery-storage-root-conforms-to`, as D-0133 expected. Test for test against the runs of D-0131, nothing
else changed but Halcyon's `post-to-non-container-405`, which now passes, and with it `error-problem-details-405`, which
now applies.

**Clients** (`touchstone drive`, with a second origin, 60 rules, run `20261219T172600Z`): all eleven lws-client languages 59/0/1,
untested only in `client-query-baseline-after-415`; Factoidal 0.42.0 40/2/18 and SAI-JS 1/0/59, as before with the new rule, which
Factoidal passes and SAI-JS does not reach.

**Interop** (`interop-all.sh --factoidal-client --sai-client`, run `20261219T172828Z-interop`): 34 of 104, every cell as in D-0132.

Pages: /lws/conformance revision 776, /lws/conformance/clients 777, /lws/interop 778.

Drafted by an agent on branch `pins/2026-12-19`, at Erich's request. vulcan's own target servers are still at the pins of D-0131.

### D-0138 — traces: the environment's protocol does not stop a run, and the Action passes OTEL_* on
2026-12-19. Two gaps in D-0136 that writing its documentation brought out; Erich asked for both to be closed.

**The protocol is always `http/protobuf`,** the only one the exporter here has. `OTEL_EXPORTER_OTLP_PROTOCOL=grpc`, common where
other programs use OpenTelemetry, stopped a traced run with "Unexpected configuration error" (and `http/json` with
"Unsupported OTLP traces protocol"), although the variable says what those programs speak, not this one. It is no longer read,
except for the message: when spans cannot be sent and the environment asks for another protocol, the line says so,
since its endpoint is then probably a gRPC one. Considered and not taken: shipping the gRPC sender, which brings a second HTTP
client into the jar for an endpoint that nearly always has an HTTP port beside it.

**The GitHub Action passes every `OTEL_*` variable the step has** to the harness, by name (`-e NAME`), as it does the credentials,
so no value is in the command or the log. All of them rather than a list, because the OpenTelemetry SDK reads many and a job that sets one
means it; a job that names no endpoint sends nothing.

Verified: `TraceExportTest` (both protocols, through both variables, with an endpoint that takes the spans and one that
refuses them) and the CLI's 26 tests; the packaged jar with the real variables; and the Action's own step, run with a
`docker` that records its arguments: nothing added without `OTEL_*`, each by name with them, and the exit codes as before.
The Action itself has not run on GitHub with this change.

### D-0139 — a run deletes only what it created, and sends its tokens only to the target (approved)
2026-12-22. From the review of that day (TODO.md), at Erich's request. The engine followed any URL the server named. A server under
`/data/` that answered the first POST with `Location: /` had `DELETE /` sent to it at the end of the run, with `Depth: infinity`; and
an id in a listing took alice's token, and a `DELETE`, to another server.

**The rule** (EXECUTION.md 4.1 to 4.3, 4.6, 5.2 and 10; `Reach`):
- An identity acts only on the target's origins: that of the URL it is registered by, that of the storage root its description
  names (D-0099), and those a new target property, `origins`, lists. A step that would act as alice anywhere else is not sent, and
  the test is *cantTell*, not *failed*: the server may be right to span two origins, and the operator can say that it does.
- A `Location` is something the run created only if it is on one of those origins and is neither the URL the request went to, the
  registered URL, the run root, nor above one of them. For the run root anything else is exit code 2; for a test's container and
  prerequisites it is *cantTell*; for a `cleanup: true` or a grant it is left, and logged.
- A listed member is deleted only if it can also be such a thing and is in the container by more than the listing: by its path, or
  by its own `rel="up"` link, which the core has every resource but the root carry. A server may name its resources as it
  likes, so the path alone cannot be the test.

**Why the operator names further origins, and the server does not.** The URL of a service, or of the storage in a `Link`, is as much the server's
word as a `Location`. The likely mistake is a server under test on localhost that builds its links from its production name, and there
the word is exactly what is wrong. The registry is the boundary (DESIGN.md 7.1), so what widens it goes there. The storage root stays
the exception D-0099 made: naming it is what registering by the storage asks of the description.

**What it changes for real servers: nothing found.** In the 339 recorded runs under `targetservers/runs` and `runs`, all of some 397,000
`Location`, `Link` and `serviceEndpoint` URLs are on the origin of the request, and all 53,253 resources created are below the container they were
created in. Traces hold only the first 2,048 characters of a body, so a listing's later ids were not seen.

**Not caught:** a `Location` that names an existing resource beside the run root (`/data/photos/` for a run in `/data/`). It is where a new
container could be, and nothing in the answer tells them apart.

No definition changes, so the format stays 0.22.0. `ReachTest`, `CleanupTest`; core 176, fixtures 34 and client sessions 124 green.

**Approved** by Erich on 2026-12-22, with D-0140 to D-0142. That includes *cantTell* for a server that spans origins without the
operator having said so: it makes the run non-conformant, with a reason that names the property.

### D-0140 — a client session's bounds hold for what a request makes, not only for what it brings (approved)
2026-12-22. From the same review, at Erich's request. CLIENT-TESTING.md 8.2 promises "bounded everything", and three things were not:
- **A patch.** The storage limit was checked before a request, against its own size. A JSON Patch of 782 bytes, each `copy` doubling
  the document, made 29.9 MB; ten more operations took all the memory of the JVM the sessions share.
- **What was counted.** Linksets, description resources, subscriptions' contents, declared types and links, and the redirects a
  move leaves were not.
- **The session API.** It had no rate limit, and every token it gave was kept for as long as the session lasted.

**Now:**
- `JsonPatch.apply` takes the room there is, and measures before each operation that adds, so a copy too large is never made. The room
  is the smaller of the request body's limit and what the storage has left: a patch makes no document that could not have been
  uploaded. The copies of one patch are bounded together too, since copying and removing in turn costs work without
  growing anything. A document may not nest deeper than Jackson reads back (1,000 levels), for any caller.
- Past a bound the answer is 507, and the exchange is logged as `limited`, `storage`, like the other bounds: it is the service's doing, so
  no rule judges the client by it. It is the one bound a server of the session finds, not the service in front of it (OBSERVATION.md 3).
- `RefLwsServer.bound` sets the limits, and only sessions call it. The reference server as a fixture stays without them.
- The session API has a rate limit of its own, as large as the protocol's, so that neither the page's polling nor a script asking for
  tokens uses up the client's requests. It is taken after the key is checked: someone who only knows a session's id cannot lock its owner out.
  The driver waits and asks again on 429; the page did already.
- A token is remembered until ten minutes after it expires, and at most 1,000 of them; ID Tokens likewise by number. A forgotten token still
  works for as long as it is valid. What is lost is only that the log can tell it from another in a header or an unknown query parameter.

The format stays 0.22.0. `JsonPatchTest`, `ClientLabTest`, `IssuedTokensTest`; fixtures 37, client sessions 129 and driver 83 green.

### D-0141 — the traffic log finds a credential by what it is, not only by where it is (approved)
2026-12-22. From the same review, at Erich's request. The log hid the credential headers and the fields OAuth names, in a form labelled as
one. So a token request that `fetch` had labelled `text/plain`, a token under `?token=` or `X-Auth-Token`, and a real server's
token asked for before its metadata was read, were all kept as they came, and went on into the results and their exports. The start page
promises that credentials never show.

**Now** (OBSERVATION.md 9; `Secrets`, `Redaction`), besides the names:
- **By form:** a compact JWT and a SAML assertion, wherever they are, in a request or an answer, percent-encoded or not.
- **By having been seen:** a token without a form of its own, once a token endpoint has issued it or an `Authorization` field
  has carried it. It must have 16 characters and look like a token, or a client's `Bearer test` would blank the word "test" out of its log.
  The latest 100 are remembered.
- **By endpoint:** a body sent to a token or sign-in endpoint is read as a form or as JSON whatever its label, and replaced whole
  when it is neither. In a proxy session everything below the issuer counts as such an endpoint, and so does whatever answers a POST with a token.

**What stays the same.** Annotations come from the raw request, so `presentation`, `token` and the credential's facts are as
they were, and the fingerprint in the text is the one in the annotation. Rules see the redacted exchange, as OBSERVATION.md already
said; a JWT stored as data in a resource is now a fingerprint for them too, and no rule looks at one. No rule or schema changes, and
the format stays 0.22.0.

**Not caught:** a real server's opaque token the first time it is seen outside the places above, and a password in a field no
specification names, outside a sign-in endpoint. Nothing tells either from other text.

`SecretsTest`, `ClientLabTest`, `ProxyRulesSelfTest`; client sessions 138 and driver 83 green.

### D-0142 — the MCP endpoint answers only the hosts and origins its operator allows (approved)
2026-12-22. From the same review, at Erich's request. D-0046 bound the endpoint to loopback, which keeps other machines out but not the browser on
this one: a page that points its own name at 127.0.0.1 (DNS rebinding) reached it, and could start runs. The MCP specification
has servers check `Origin` for this reason.

- `touchstone.mcp.allowed-hosts` and `touchstone.mcp.allowed-origins` say what is answered. By default that is `127.0.0.1`,
  `localhost` and `[::1]`, on any port, over `http` for an origin. A list replaces its default, and an empty one means the default, since the SDK
  would take an empty list of hosts for "do not check".
- The check is the MCP SDK's own validator (421 for a host, 403 for an origin), in a servlet filter ahead of everything rather than in the
  transport's builder: it then holds whichever HTTP transport `spring.ai.mcp.server.protocol` names.
- A request without `Origin` is answered: clients that are no browser send none.
- **What it can break:** a client that reaches the server by another name, such as `host.docker.internal`, or through a
  reverse proxy that passes the public name on. It gets 421, and the log names the setting. docs/mcp.md has the command.

It is no substitute for authentication: a hosted endpoint still needs what DESIGN.md 7.5 asks for. `McpEndpointGuardTest`; MCP 14 green.

### D-0143 — a request's timeout covers its whole answer, and an answer has a largest size (proposed)
2026-12-22. From the review of 22 December (TODO.md), at Erich's request. EXECUTION.md 4.2 gives every request a 30 s timeout. The engine's
ended when the headers were in, so a server that stalled in the middle of a body held the run for good, and one that never stopped
sending could take all its memory.

- The timeout now runs to the last byte of the body. A body that is not complete by then is a timeout, so cantTell, as before.
- A body is read up to 16 MiB. Past that the engine closes the connection and has no answer to judge: cantTell, not failed, since
  no specification bounds a representation. The target property `maxBody`, in MiB, changes it, as `timeout` changes the other.
- 16 MiB because sixteen tests run at once, and the largest body a definition asks for is under 1 MiB. **For Erich to review**: the number.

The format stays 0.22.0. `HostileResponsesTest`.

### D-0144 — a storage description refused for now leaves a test undecided, not inapplicable (approved)
2026-12-22. From the same review; recommended to Erich, who said to go with it. EXECUTION.md contradicted itself about a 429 or 503 on the storage
description that waiting did not overcome. Section 4.5 has every request of the engine end the test cantTell then, "never inapplicable";
section 4.3 had any answer but 200 mean that the storage advertises nothing, and the engine did that. Kept for the run, one such refusal made every test of an
optional service inapplicable, and a target that would have failed some of them conformant.

- Section 4.5 holds: cantTell, naming the status. The precondition steps `prereqs.advertises` replaced had done the same.
- Any other answer than 200 still means "advertises nothing", as D-0125 settled for a storage that does not serve the description as
  `application/cid`: a 404 or 406 is an answer.
- The refusal is kept for the run, as the failure of any derived variable is, so the server is not asked again by every test.

The format stays 0.22.0. `AdvertisesTest`.

### D-0145 — a token request answers the 401 of the URL it names, and no other (approved)
2026-12-22. From the same review; recommended to Erich, who said to go with it. OBSERVATION.md 4.10 kept the URLs that had drawn a 401 "since the previous
token request", so each token request forgot all of them. A client with several requests in flight, as a browser application has, then failed
`client-token-after-discovery-checks`, a MUST rule, for doing right: 401 for a, 401 for b, token for a, 401 for c, token for b. The
request for b named a URL that had drawn no 401 since the one for a.

- A 401 stays unanswered until a token request names its URL. A token request answers one 401, so two for one URL can be answered one by one.
- `discoveryValid` is false as before for a URL whose checks fail, and for one that drew no 401 when another has since the previous token request,
  such as the storage itself.
- It is absent, as before, when nothing has drawn a 401 since the previous token request and the URL has none unanswered: a client that renews
  its token on its own is not made wrong by a 401 it once chose not to answer.
- **What gets by:** a client that asks for the storage's token whatever URL was refused, if the storage's own 401 was drawn twice and
  answered once. It is found at its next token request.

No rule changes, and the format stays 0.22.0. `RecorderTest`.

### D-0146 — JSON is one value with no member twice, for a server's bodies, a client's and an adapter's lines (proposed)
2026-12-22. From the same review (TODO.md). EXECUTION.md 7.8 fails a body that does not parse, and did not say what parsing is. The engine's parser
stopped at the end of the first value, so `{"a": 1} <html>` passed every `json` expectation, and of a member named twice it took the last.

- Text after the value does not parse: RFC 8259 section 2 defines a JSON text as one value with whitespace around it. This only makes the engine do
  what the contract said.
- A member named twice does not parse either. RFC 8259 section 4 only says that names SHOULD be unique, but also that software receiving such an
  object behaves unpredictably. A verdict that depends on which one the engine happened to read says nothing about what the server's clients will read. **For
  Erich to review**: this fails a server for something its drafts leave to a SHOULD of RFC 8259. The reference sends no such body; whether another server that
  has been tested does was not checked.
- The client rules' `json` terms follow, since OBSERVATION.md section 5 has them as in EXECUTION.md 7.8.
- `driver/PROTOCOL.md` section 2 asks the same of an adapter's lines, and a line that breaks it is a broken adapter, as any line that is not JSON.

The format stays 0.22.0. `HostileResponsesTest`, `ObservedTest`, `AdapterConnectionTest`.

### D-0147 — a notification the client reached no verdict on gets no answer (proposed)
2026-12-22. From the same review. The driver's inbox answered 401 whenever `verify_notification` ended in an error, whatever its kind. An adapter that
could not verify anything, and said so with `internal` or `unsupported`, therefore "refused" each forged notification and passed the
four MUST rules about them.

- Only a `verification` error is a refusal, and is answered 401 (driver/PROTOCOL.md 5.2).
- Anything else closes the connection without an answer. The delivery's status is 0, which no `statusCode` matches, so it is a trial of no rule. A
  503 would not do: the forgery rules pass on any 3xx, 4xx or 5xx, since an inbox that refuses may use any of them.
- The drive is noted as stopped, with the adapter's error, and the rule stays untested unless other traffic tried it.
- **What it asks of adapters:** one that reports a forgery as something else, such as `transport` for a key it could not fetch, has to report `verification`.
  PROTOCOL.md now says so. Until it does, its rules are untested, not failed.

The protocol stays `touchstone-driver/1`. `DriverSelfTest`.

### D-0148 — smaller clarifications from the review of 22 December (proposed)
2026-12-22. Each makes the contract say what the code now does, where it said nothing or the code did something else.

- **References** are resolved by RFC 3986 section 5.2, as EXECUTION.md section 8 already said. `java.net.URI` follows RFC 2396, so `<?page=2>; rel="next"` on `/search`
  led to `/?page=2`. The engine and the reference have a resolver each, tried against the examples of section 5.4, so that neither hides a mistake of the other.
- **A `Location` that is no URI reference** fails the step that received it (EXECUTION.md 7.3). It ended the test as "the engine failed", cantTell.
- **A signature algorithm the engine cannot verify** is cantTell (7.9), and EdDSA is one it can. An Ed25519 key was read as an RSA one, so a server that signs with it failed.
- **`ifMatch: current`** whose HEAD is still refused with 429 or 503 is cantTell (section 6), as any other request of the engine is (4.5). It sent the request without `If-Match`.
- **A client that only takes a token** gets a new one before each drive (OBSERVATION.md section 12). The first `tokenExpired` task had the session refuse the only one, and with
  it every later drive.
- **`lostCreateResponse` in a proxy session** waits for a POST the server answers with 201 (OBSERVATION.md section 11), as section 6.2 has it for the session's own storage.
- **No verdict is exit 2** (docs/cli.md), as D-0048 has it: also for a catalog or definitions directory that is not there, which `run` and `coverage` took for an empty one,
  and for a drive that tested nothing, which exited 0.

The format stays 0.22.0.

### D-0149 — a run keeps its results when a report fails, says why it failed, and cleans up when it is stopped (proposed)
2026-12-22. From the same review (TODO.md). A finished run could lose its verdict to one report format, a failed one was said to be running for ever, and
stopping the MCP server left its runs' containers on their targets.

- **A character a format cannot hold is replaced in that report.** A server's body can hold anything. `junit.xml` shows U+FFFD for what XML 1.0 section 2.2 leaves out,
  and `report.pdf` a space or `?` for what its fonts do not draw. `run.json`, the evidence, keeps the character.
- **Each report is written on its own.** One that fails is removed, since half a report reads as a whole one, and named with the reason: on stderr by the CLI, in
  `problem` by `get_run`. The exit code stays the verdict's, because it is about the server and the run reached it. When no report at all can be written the CLI exits 2,
  as before: a full disk or a wrong `--report-dir` is a broken job.
- **A failed run says why** in `problem`, with credentials taken out as in a trace. The text can quote the server, and the tool's description says so (DESIGN.md 7.3).
- **A run can be ended early** (EXECUTION.md 4.1), and the MCP server ends its runs when it is stopped. A test that had not ended is cantTell. *Untested* would be the
  better word for one that never started, but the verdict of section 9 does not look at untested tests, so a run stopped after two passes would have read "conformant".
  **For Erich to review**: the report of a stopped run therefore says "NOT CONFORMANT", as the report of a run whose target went away already does.
- **A request under way gets 5 s to end** before it is cut off. Grants and subscriptions are not in the run's container, so one whose `Location` never
  arrived could not be deleted. A create that takes longer than that may still leave one.
- **The server waits up to 20 s** for the clean-up, then exits and logs the run it left. Docker kills after 10 s and systemd after 90 s unless told otherwise; the
  runs are told before the web server shuts down, so they do not wait for its clients. That matters: with a client's event stream open, a run had cleaned up and
  written its reports 6 s after SIGTERM, on a busy machine, and the server exited after 31 s, since Spring gives open requests 30 s.

The format stays 0.22.0: no definition changes. `ReportsTest`, `RunStopTest`, `RunStoreTest`, `TouchstoneMcpStdioTest`.

### D-0150 — the CLI ends a run on Ctrl-C as the MCP server does, and that server refuses a directory that is not there (proposed)
2026-12-22. What D-0148 and D-0149 had left to one of the two programs only.

- **`touchstone run` told to exit** by Ctrl-C or SIGTERM ends its run early (EXECUTION.md 4.1), cleans up its target and writes its reports, for up to 20 s,
  as D-0149 has it for the server. It exits with the signal's own code, 130 or 143, and not with the verdict's: such a run has not judged the server.
- **A catalog or definitions directory that is set must be there** and hold something, or the MCP server does not start. A mistyped path gave it an empty catalog, and it
  then ran the tests without checking the requirements they cite. The defaults are therefore no longer set in `application.yml`, where they looked like a choice.
- **An unset one may still be missing.** The client-session tools need neither, and a client that starts the server over stdio chooses its working directory. The log says so.
- **Definitions without a catalog** are refused too, set or not: section 2 of EXECUTION.md has them checked against it.

The format stays 0.22.0. `RunCommandTest`, `StartupDirectoriesTest`.

### D-0151 — an MCP client's runs are limited and can be cancelled; the reference server keeps a client's links and takes one request at a time (proposed)
2026-12-22. From the same review (TODO.md).

**The MCP server.**
- **At most four runs go at once,** `run_one`'s included, and another is refused with the names of those going. Each run sends its target up to sixteen tests' traffic at a time, and
  any number could be started. Four is a guess at what one agent needs; it is a constant, not a setting.
- **The latest twenty finished runs stay in memory.** An older one is read from its bundle, as after a restart. One without a bundle, having failed or been unable to write it, is forgotten.
- **`cancel_run`, a tool of ours.** DESIGN.md 6 does not list it, and 7.3 asks for few tools that change anything. This one only ends a run that `start_run` began, by the
  early end of D-0149, so all it deletes is what that run made. It is marked not read-only and not destructive. A cancelled run is `COMPLETE`, its `problem` says that it was
  cancelled, and it is not conformant, as any run that ended early.
- **What quotes the server says so:** `get_failures` and `get_report` have the `untrustedNote` of a trace, and `report://` starts with it as a Turtle comment, since a client may
  show an agent the text alone (DESIGN.md 7.3). That resource is therefore one line longer than `earl.ttl`.
- **A driven session does one thing at a time.** Drives and operations take turns, a second background drive is refused, and stopping the client ends the drive as `STOPPED`.

**The reference server.**
- **A client's `Link` headers go into the linkset** on a create, and replace it on a PUT with `Prefer: set-linkset` (core 9.1 and 9.3); reads then carry them, as 9.2 asks of
  every link of the linkset. The client's types are in it too, after LWS's own, which 8.1.2 allows. Before, the index alone knew of them.
- **Left out** are links of the server's relations (`type` apart, as above), which 9.1 has a client not override, and a container's paging relations, which its reads carry as their
  own. They are left out silently, as 9.1 asks for no refusal. A `describedby` link is one of them; the index still finds it, which `type-search-relations-not-enumerated` needs.
- **The linkset is then the only source:** once a client writes it, a link it takes away is gone from the index too. It was not, when a header had given it.
- **One request at a time,** under one lock, from the check of the token on. That makes conditional writes atomic, and reads as well, which 9.2 asks for. The session
  service looked up an inbox's name on the thread that answered the request; it now does so on another, so a slow name server holds up nobody.

The format stays 0.22.0. `RunStoreTest`, `DriverToolsTest`, `TouchstoneMcpEndToEndTest`, `RefLwsServerTest`, `LinkFieldTest`.

### D-0152 — the reference server: which JSON a patch may change, what is no IRI, and one entity tag for each representation (proposed)
2026-12-22. From the same review (TODO.md). Each was wrong by an RFC the core draft cites, or answered 500. No definition changes.

- **JSON Patch applies by media type:** `application/json` or a `+json` type, whose content is one JSON text. Anything else is 415, which was the rule, but a `text/plain` body that
  began with a number was patched. The resource keeps its media type; every patch made it `application/json`. An empty resource of a JSON type is still patched as `{}`.
- **What is no IRI is passed over.** A type in Turtle content that `java.net.URI` refuses, such as `<http://example.org/%zz>`, names no type. The content is the client's and is stored
  as it is, so a 400 would refuse data over an index the client may not use. The same goes for the target of a `Link`.
- **Each representation has an entity tag of its own** (RFC 9110 section 8.8.1): a container as JSON-LD, plain JSON and Turtle, each page of each, and the storage description, which
  shared one with the root's listing. A 304 compares the tag of what the request would get, and says `Vary` as the 200 does.
- **`If-Match` on a write takes any of them** while the resource is unchanged. All say the same of its state, which is what the client wants to be sure of, and it may have read
  any of them. That goes for a linkset read as `application/linkset` too, whose tag a `PATCH` refused.
- **A listing's validators change with what it says.** A member's change gives its container a new `Last-Modified`, as it did an ETag; the container's own `modified` stays, since the
  container was not modified. A member added, removed or moved changes that `modified`, which the grandparent lists, so the grandparent's validators change as well, and no further up.

The format stays 0.22.0. `RefLwsServerTest`.

### D-0153 — what a stuck adapter, a failed set-up and a stranger's preflights may cost the driver and the client service (proposed)
2026-12-22. From the same review (TODO.md).

**The driver.**
- **The operation's timeout covers reading the request as well as answering it** (`driver/PROTOCOL.md` section 2 now says so). A write to an adapter that had stopped reading waited for
  good, and so did closing its stdin. The adapter is broken when the time is up, and is then stopped as any other. `/1` stays: no adapter that answers in time is affected.
- **Set-up that fails stops all it started,** the adapter that verifies deliveries and the inbox included.

**The client service.**
- **CORS preflights have a rate limit of their own,** as large as the requests'. They had none. One limit for both would let a stranger who knows a storage's URL use up what the client may
  send, and would halve what a client in a browser may.
- **What no rule judges has a tenth of the traffic log at most,** and drops its own oldest beyond that: preflights, and requests a bound refused. The rate limit alone would not have been
  enough, since a refused request was recorded too, however many came.
- **What is left:** a stranger who knows a storage's URL can still send ordinary requests at the rate limit. They are answered 401, and are judged and logged as the client's, since
  nothing tells the two apart. At 20 a second they fill the log in about four minutes.
- **`--trust-forwarded-for` needs a proxy that replaces the header.** D-0084 says so and vulcan does so, but the documentation asked only for one that sets it. The service still takes the
  first entry; taking the last would make a proxy that appends safe as well, if that is wanted.

The format stays 0.22.0. `AdapterConnectionTest`, `DriverSelfTest`, `RecorderTest`, `ClientLabTest`.

### D-0154 — the reference server refuses the credentials and tokens its specifications refuse (proposed)
2026-12-22. From the same review (TODO.md). Each was accepted, or answered 500. No definition changes, and every token the harness or a client session makes was right already.

- **An ID Token** is refused when the subject's document has another `id`, or none (OpenID suite section 5), and when `aud` leaves out the client that `azp` names (section 4, and OpenID
  Connect Core 3.1.3.7).
- **An access token** says that it is one: `typ` is `at+jwt` or `application/at+jwt`, and "any other value" is refused, as RFC 9068 section 4 has a resource server do. A missing `typ` is too.
- **An Ed25519 credential** names EdDSA (RFC 8037) or Ed25519 (RFC 9864) in its header. **A `did:key`** is multibase, so one without its `z` is not the identifier of its key.
- **A SAML assertion** names its client in the `Recipient` of a `SubjectConfirmationData` (SAML suite section 4) that is within its own period (SAML Core 2.4.1.2). Without one, the server
  took the identity provider for the client. The method of the confirmation is not checked, since the suite does not name one.
- **A malformed token request** gets `invalid_request` in JSON (RFC 6749 section 5.2; RFC 8693 section 2.2.2 for the subject token), and never a 500.

No definition tests a real server for the first of these (TODO.md). The format stays 0.22.0. `SubjectTokensTest`, `SecuredRefLwsServerTest`.

### D-0155 — the drift check fails on a requirement the catalog does not have (proposed)
2026-12-22. From the same review (TODO.md). Five of the nine documents are editor's drafts without a dated version, so only their text shows that they moved, and `check_drift.py` failed
only when a clause was gone or changed. A new MUST was printed as information, and `check_published.py` dropped that.

- **Every BCP 14 keyword must be in a catalogued clause.** One that is not fails the check, whether it came in a block of its own or in a sentence added to a block the catalog knows, which
  was not even printed.
- **One sentence is exempt:** the one that says how to read the keywords, word for word, which every document has.
- **A check that could not run** makes `check_published.py` exit 2, not 1, and says why.

All nine catalogs pass, against their snapshots and against the live documents of 22 December.

### D-0156 — what a starter kit's runner outlives, and how that is tested (proposed)
2026-12-22. From the same review (TODO.md). `driver/PROTOCOL.md` section 3 has an adapter report a failure and keep running, and D-0107 has every runner send the client's prints to
stderr. Not every kit did either, and the stubs, which never print or fail, could not show it. The protocol does not change.

- **What the client writes to stdout goes to stderr in all ten kits:** in Go, C++ and Rust at the level of the file descriptor or handle, so that `printf` and a package's own logger are caught.
- **Any failure of the client is an error of that operation:** a Java `Error`, a Python `CancelledError`, a JavaScript promise nobody waits for, a Go nil `*Error` (which is success).
- **What the protocol does not allow becomes `internal`:** an unknown error kind, `http` without a valid status, a result that is not JSON. The review had the last of these for C# only; Kotlin
  wrote a bare `NaN` too.
- **The JavaScript kit splits lines at `\n` alone,** since `readline` in Node.js 24 also splits at U+2028, which JSON allows in a string.
- **`driver/kit-tests/`** has a client for each kit that does all this, and `tools/driver/check_runner.py` checks what comes back. CI runs both beside the stub's check, and the JavaScript ones on
  Node.js 22 and 24. They are apart from `kits/`, which is what a client's developers copy.
- **`check_kits.py` looks for an operation where a kit declares it,** in its runner and in its interface, not for its name anywhere.

**Still not caught,** and so the client's to avoid: a writer that took the real stdout before the runner started (Java, Python, C#), `process.stdout` in JavaScript, `STDOUT` and
`php://stdout` in PHP, C code called from Go, and on Windows C code called from Rust.

### D-0157 — a target that could not be run is not one that does not conform (proposed)
2026-12-22. From the same review (TODO.md). `run-all.sh` and `interop-all.sh` stopped at the first server that did not build, start or answer, exited 1, which means "not conformant", and left the others
running.

- **Such a target is left out and the rest are tested.** The exit status is then 2, whatever the others' verdicts, and `summary.md` names each target without a verdict and says why.
- **1 needs a verdict:** a run that ended with one, or a scenario that wrote its results. A JVM that does not start and a script that breaks also exit with 1.
- **Whatever ends a run takes the containers down,** an interrupt included, unless `--keep` was given.
- **What holds a secret is its owner's alone to read:** `local.env`, `targets.yaml` and `interop.json`. A mount without Unix permissions, as Windows drives in WSL are by default, ignores this.

### D-0158 — the reference client's inbox, and four checks that ran nowhere (proposed)
2026-12-22. From the same review (TODO.md). No definition or rule changes.

- **The reference inbox refuses a signature that does not cover `content-digest`,** one of the components the webhook suite requires. It compared the body with the header's digest, which
  anyone may have written if the signature leaves it out. The reference client also returns a binary body as it came, and names the activity of a notification it verified.
- **`harness-core` stays Spring-free by the enforcer** (`ban-spring`), as Tomcat stays off `harness-mcp`'s classpath.
- **`check.py` checks the catalog's clause hashes,** so CI does. A clause with no hash after it fails as well.
- **COVERAGE.md's client table has a column for *untried*,** and generating it fails when a row does not add up. The reason that column gives is now that no task asks a client for what the requirement
  is about. It was the session's one origin, which went with the metadata-origin check when that got its own rule (D-0126).
- **Workflows** ask for `contents: read` alone, and the starter kits' also runs when the root `pom.xml` changes.

### D-0159 — the reference server: conditions and ranges as RFC 9110 has them, moves that follow, and no write it cannot read back (proposed)
2026-12-23. From the review of 22 December (TODO.md). Each was wrong by an RFC or a draft, or answered 500. No definition changes.

- **Conditions:** `If-Match` and `If-None-Match` take a list, over several lines too. `If-Match` compares strongly and `If-None-Match` weakly (RFC 9110 sections 13.1.1 and 13.1.2), and `If-Match`
  counts on a read as well.
- **Ranges:** `Range` counts on `GET` alone (14.2). A unit the server does not know, a range that is none, and several at once are ignored, which is a 200; only one beyond the end is 416. An
  `If-Range` that no longer holds gets the whole resource, and so does a date that cannot tell two changes of one second apart (13.1.5).
- **Moves in the renaming deployment:** after A→B→C, A and B both redirect to C. After A→B→A, A answers itself, its linkset too. A redirect to what has been deleted goes with it.
- **A resource's own links take at most 32 KiB** of `Link` headers, since every response for it carries them all (core 9.2). A write that would leave more is 507: a create, a combined `PUT`, and a
  `PATCH` or `PUT` of the linkset. It was accepted, and every read after it was a 500. A response may have 128 KiB of headers, where Jetty's own limit is 16.
- **A type search's filter of more than 4 KiB is 422,** the draft's answer to one "beyond the complexity a server chooses to support" (index 7.2), as more than 32 groups was. The page links carry
  it. One that is no filter is still 400.
- **`Allow` and `Accept-Patch`** name `PATCH` only for a resource of a JSON type, the ones D-0152 has it patch. **An unquoted `rel=type`** counts, as RFC 8288 section 3 allows it. **A recursive
  `DELETE`** is announced for everything it takes, not only for the container (core 10.3.2).
- **A session's log** calls a write refused for its links *limited*, as one refused for the storage's size. The search's 422 is an answer of the drafts, so it is a trial like any other.

**`SelfIssuedVerifier`, `SelfIssuedCredentials`, `IdentityDocumentHost`** (D-0023) and the empty `FixtureServers` are gone. Only their own test used them, so it tested nothing that runs. Its matrix of
single faults is now `SubjectTokensTest`'s, against the authorization server's own check. `RefLwsServerRequestsTest`.

### D-0160 — what a starter kit reports, and what a kept adapter does (proposed)
2026-12-23. From the same review (TODO.md). `driver/PROTOCOL.md` does not change; the kits, the two adapters and the checker did not keep to it.

- **A null inside a document is part of it.** The JavaScript and Python kits took every null out of a result. An optional member may be null (section 4), so they now take out none.
- **The client's own exception for a bad argument is `internal`,** in Java, Kotlin, C#, PHP and C++ as in the others. `invalidArguments` says that the driver's request was wrong, which only the
  adapter can tell, with the error the kit gives it for that. **An adapter copied before today that threw its language's exception to say so** has to be changed when it takes the new runner.
- **An error can carry `problem`,** the response's RFC 9457 document, in all ten kits. Rust's and C#'s could.
- **`shutdown` ends the process.** The Python kit waited for the client's threads, and now ends without them, so nothing registered with `atexit` runs. `driver check` closed the adapter's
  stdin before it waited for the exit, and so passed one that ignores `shutdown`; stdin now stays open until the adapter has exited, or has not within 5 seconds.
- **A kept adapter says what its client could not use:** a listing, a description or a linkset that is none, and a create without a `Location`, are `protocol`. A body that stalls or stops
  is `transport`. SAI's calls `authentication` only what fails while it signs in. A service without an endpoint is left out of `services`, whose members have one, and stays in `raw`.
- **Factoidal's client cannot say a `permission`** (D-0130), so an access document with one is `unsupported`, and the 14 rules on access documents are untested. The adapter could give the client the
  action, assignee and target of each permission, but would drop the assigner and the profile without a word, which section 5 forbids. Driven today: 40 of 60 rules pass, 2 fail, 18 are untested.
- **`tools/driver/check_adapter.py`** gives an adapter a storage that answers badly, and says what it should report. CI runs it for both kept adapters, and `driver check` for SAI's too, which no job did
  (CLIENT-TESTING.md section 14.4).

### D-0161 — small faults of the engine, the services and the Action (proposed)
2026-12-23. From the same review (TODO.md). No definition or rule changes, and the format stays 0.22.0.

- **A registry with a key twice is refused,** in `targets.yaml` and `adapters.yaml` alike, with the line and nothing of its content (DESIGN.md 7.2). YAML has every key once; the last one won.
- **`timeout`, `maxBody` and `fixtures.bind`** are checked before a run starts, and a wrong one is named with its target. `touchstone run` then exits 2.
- **A target with `ReachableFixtures` has one run at a time in the MCP server,** since each would listen at the one address the target knows. Between processes, the second says why it cannot listen.
- **The lint refuses a `capture` inside `some`, `every` or `none`.** The engine never bound one, and the lint counted it as bound. No definition has one.
- **The MCP server ends its clients' event streams when it stops.** Each counted as a request under way, for which the web server waited 30 s.
- **A long answer from an inbox** is cut at 64 KiB, as CLIENT-TESTING.md section 8.3 says, and keeps its status; it counted as no answer. The rest is not read. What the client keeps of an inbox host goes
  a minute after the last delivery to it.
- **The session page** offers no task for a rule that its session cannot judge, whatever the reason, and says why; and it has a text for every trap.
- **The Action has an `artifact-name`,** since a workflow run has each name once. The default is the name it had.

### D-0162 — tests that a server keeps the links a client sends it, and two of the OpenID suite's MUSTs (approved)
2026-12-23. Erich asked for three of TODO.md's open tests. These are two of them, four definitions; the third, a credential
signed with HS256, needs a change of the format and is D-0163. **277 server tests** (201 MUST, 58 SHOULD, 18
MAY), still covering 271 of the 298 requirements that bind a server or an authorization server: each of the four cites
requirements that others cite without testing this side of them. The format stays 0.22.0.

- **`core/linksets#linkset-from-create-links`** (SHOULD): a resource created with a `license` link in a `Link` header has it in its
  linkset, with the resource as its context. No `Prefer` is sent; the draft has `set-linkset` for updates only.
- **`core/linksets#linkset-replaced-by-combined-update`** (MUST): after a PUT with `Prefer: set-linkset`, the content is the new one, the
  linkset has the new license link and not the earlier one, and the server's own links are still there. It applies where the
  server answers `Preference-Applied: set-linkset` (as D-0089 has it) and lets a client add a license link.
- **`auth/oidc/manifest#authn-oidc-document-id-mismatch`** (MUST): an ID Token whose subject's document has another `id` is refused.
- **`auth/oidc/manifest#authn-oidc-audience-excludes-client`** (MUST): so is one whose `aud` is the authorization server alone.

**For Erich to review:**
1. **The create is a SHOULD.** The draft says "Clients MAY provide" the links, which states no duty of the server, and a server MAY
   manage more relations than the draft lists. A MUST would read a duty into the sentence. A MAY would let a server drop,
   without a word, what the client was told it could provide.
2. **Which servers it is for.** On 2 October Halcyon and lws-server kept such links only when the create also said `Prefer: set-linkset`
   (D-0069), and would have failed. In the runs of 19 December (D-0137) `type-search-relation-from-link-header`, which failed for that, passes on
   Halcyon, lws-server, lws-drupal and Factoidal, so they should pass this too. lws-server, lws-drupal and Factoidal also answer
   `Preference-Applied`, so the combined-update test applies to them. None of the four new tests has been run against a target server yet.
3. **Trust beforehand.** The draft has a verifier read the subject's document only "in the absence of a pre-existing trust
   relationship", and a deployment may list the harness's provider (EXECUTION.md section 5.3). So the document test first presents
   an ID Token whose subject's document names no provider, and does not apply where that is accepted. A server that has no
   such trust and reads no document is caught by `authn-oidc-untrusted-issuer`.
4. **The client is `azp`'s.** OpenID Connect Core section 3.1.3.7 is written for the client that asked for the token. A verifier that is not that
   client knows it from `azp`, the LWS client identifier (OpenID suite section 4).

**Twins:** `CREATE_LINKS_NOT_KEPT`, `COMBINED_UPDATE_CONTENT_ONLY`, `COMBINED_UPDATE_ADDS_LINKS`, and the authorization server's
`ID_TOKEN_DOCUMENT_ID_UNCHECKED` and `ID_TOKEN_CLIENT_NOT_IN_AUDIENCE`. The authorization server that exchanges anything seems to trust the
provider beforehand, so the document test does not apply to it.

**Not tested:** a `PATCH` of the content with `Prefer: set-linkset`, which the reference does not support, and a PUT with `Link` headers and no
`Prefer`, which must leave the linkset alone (now D-0164).

### D-0163 — format 0.23.0: a credential whose MAC is keyed with the subject's public key (approved)
2026-12-23. The third of the tests of D-0162. TODO.md had it since D-0122: no server test tried the algorithm confusion of RFC 8725 section 2.1
on a self-issued credential. Erich approved the change of the format, the fault, the same day. **279 server tests** (203 MUST, 58
SHOULD, 18 MAY); what they cover of the catalog does not change.

- **The fault `HmacWithPublicKey`:** the basis credential's `alg` becomes HS256, and the third part is an HMAC keyed with the PEM text of the
  signer's public key. The rest stays. It is for a JWT credential only. It is a fault term, and not claims written out as in D-0062,
  because no template can say how a credential is signed. It is in the context, the vocabulary, the schema and `EXECUTION.md` section 5.3.
- **`auth/cid/manifest#authn-cid-hmac-public-key`** and **`#authn-cid-didkey-hmac-public-key`** (MUST): such a credential is 400
  `invalid_request`, for a subject whose document the harness hosts and for a did:key, which needs nothing reachable. The CID suite has
  the verifier validate the signature with the method the `kid` names (`validation-kid-verification-method`), and that is a P-256 key.
- **The encoding is exact,** down to the last line feed, since another one makes a MAC that no verifier accepts, and then the test tests
  nothing. It is what `openssl ec -pubout` writes. `EnginePartsTest` compares a token with one made by OpenSSL, and the twin checks
  the MAC with a PEM writer that is not the engine's.
- **What a pass says** is that this form is refused. A verifier that holds its keys as DER, or as a JWK's text, and is confused in the same
  way passes. PEM is the form of the known cases, which libraries that take a key as a string had.
- **Twin:** the authorization server's `PUBLIC_KEY_TAKEN_AS_MAC_SECRET`.
- **Left out:** the same for an ID Token and for an access token at the storage (TODO.md).

No target server has been tried with these two yet.

### D-0164 — a test that a PUT without `Prefer: set-linkset` leaves the linkset alone (approved)
2026-12-23. Core section 9.3 has a PUT change "the resource content only, with no default impact on the associated linkset
resource". Three tests cited the sentence's requirement or relied on it, and none sent `Link` headers without the preference and then
read the linkset. Erich asked for the test, which D-0162 had left in TODO.md. **280 server tests** (204 MUST, 58 SHOULD, 18
MAY); what they cover of the catalog does not change, and the format stays 0.23.0.

**`core/linksets#linkset-unchanged-by-content-update`** (MUST): the resource has a license link, put there through its linkset. A PUT without
the preference carries another in a `Link` header. Then the content is the new one, the linkset still has its license link, and it has
not gained the PUT's. It is the counterpart of `linkset-replaced-by-combined-update`, and applies whether or not the server does
combined updates.

**For Erich to review:**
1. **The PUT has to succeed.** A server that refuses it for its `Link` headers, with a 400 say, fails. The sentence says how a PUT is
   handled, and nothing in the draft lets a server refuse one for those headers. The alternative, to accept a 4xx as "no impact", would
   pass a server on which a client that sends a stray `Link` header cannot update.
2. **Where it applies.** A server may manage `license` itself (section 8.1), so the test does not apply where the client's PATCH of the
   linkset is refused, or where the link is not in the linkset afterwards. `linkset-patch-json-patch` reports the second.
3. **What "no impact" is checked by.** The two license links, and not the linkset's entity tag, which a server may change for reasons
   of its own, nor the linkset as a whole, which may hold links the server derives from the content.

**Twins:** `CONTENT_UPDATE_ADDS_LINKS` and `CONTENT_UPDATE_CLEARS_LINKS`, one for each half of the last step.

**Not tested:** a PATCH of the content with `Link` headers, of which the same sentence speaks (TODO.md). No target server has been tried
with the test yet.

### D-0165 — an argument the protocol does not define is `unsupported`, and `driver check` tests it (approved)
2026-12-23. `driver/PROTOCOL.md` section 8 has an adapter answer "an operation or an argument it does not know `unsupported`", so
that an adapter written today keeps working as `touchstone-driver/1` grows. The checker tested the operation and not the argument, and
none of the ten starter kits, nor the reference adapter, kept to it: each ignored the argument, and so would report as done what it had not
been able to do. Erich asked for this open item of TODO.md. The protocol and its schema do not change; section 6, which says what is checked, does.

- **Each kit's runner has a table of every operation's arguments,** and answers one it lacks before the adapter's method is called. The
  adapters in `driver/adapters/` run on the JavaScript kit, so they keep to it too. An adapter copied from a kit before today takes the
  new runner.
- **`touchstone driver check` has one more check,** "an argument the protocol does not define". It sends `noSuchArgument` with the required
  ones to `configure` and to every operation the adapter lists, since an adapter without a common runner may read each operation's arguments
  in its own way, and names those that answered anything else.
- **`check_kits.py` compares the tables with the schema,** and `check_runner.py` has the failing client's kit refuse such an argument and
  accept a null one.

**For Erich to review:**
1. **A null argument is absent.** Section 4 says so of an optional argument. The kits apply it to one they do not know as well, so a
   driver that writes every absent argument as null does not become incompatible when `/1` grows.
2. **`shutdown` is left out.** It ends the adapter whatever it is sent, in the kits and in the check, since an adapter that refuses to stop
   helps nobody.
3. **Only the arguments themselves,** and not the members inside one, such as `auth`'s. Section 8 speaks of arguments.

**What it breaks:** lws-client's adapters ignore such an argument, so the checker now fails them on that one check, tried with the
JavaScript one. They are in their own repository, and nothing here runs the checker on them. (All eleven were changed the same day,
lws-client `923c4e5`, and pass.) Drives are not affected: the driver checks
every request against the schema before it sends it.

### D-0166 — format 0.24.0: a target may pin the harness OpenID Provider's key (approved)
2026-12-23. The provider's key is new in every run, at one JWKS URL, since deployments list its issuer as trusted (D-0091). A verifier that keeps
the JWKS and does not fetch it again for an unfamiliar `kid` then refuses the valid ID Token of a second run, and Touchstone calls a MUST
failed. D-0091 recorded that as a known limitation, and TODO.md had the pin as wanted later; Erich asked for the next open item that
needed no decision. `EXECUTION.md` section 5.3 said without exception that the key is new each run, so this is a change of the format, although no
definition changes and nothing does for a target that does not set it. The tests stay 280.

- **`oidc.opKey`,** a target property: a P-256 private JWK, which the provider signs with in every run. Its `kid` is the JWK's own, else its
  RFC 7638 thumbprint. Only the members a fresh key has are published, so a `use` or a certificate in the JWK given changes nothing.
- **The rogue provider's key stays new each run.** It must never be one a server trusts.
- **An unusable value stops the run,** where a bad `saml.idpKey` or `didkey.jwk.<name>` makes its tests inapplicable. The fixture host answers
  404 for every document when it cannot make one of them, so the CID suite's tests would have failed against a server that did nothing
  wrong. The message does not repeat the value, which may be a private key.
- **Self-test:** the reference authorization server can keep a provider's JWKS for good (`keepProviderKeys`). Over two runs of the OpenID suite,
  without the pin the second fails `authn-oidc-valid-id-token` and nothing else, and with it both pass.

**For Erich to review:**
1. **The format version.** The alternative was to leave `EXECUTION.md` as it was, and have an engine that departs from it when a target asks.
2. **Whether to offer it at all.** A server that never fetches the JWKS again would also break when a real provider rotates its key, which OpenID
   Connect Core section 10.1.1 expects a verifier to handle. The pin hides that from the report. The section requires it of no verifier, though,
   so without the pin Touchstone fails a MUST for what is at most good practice. The documentation has a server's developer look
   at the caching first.
3. **A key that outlives the run.** Whoever holds it can sign ID Tokens as the provider, for as long as a server trusts that issuer.
   The documentation says to make it for the purpose and to keep it out of checked-in files.

**Corrected on the way:** `docs/index.md` gave the catalog 279 MUST requirements. It has 277: the update of the test counts for D-0163 had
changed this one as well. TODO.md still listed a reference server that renames what it moves, which D-0117 had built.

### D-0167 — traces of drives, client sessions and the MCP server's runs (approved)
2026-12-23. D-0136 gave `touchstone run` traces and left these for later (TODO.md); Erich asked for the next open item that needed no
decision. Its principle holds for them: a module describes its spans through `opentelemetry-api`, and whoever starts the process
decides whether they are sent. No format, protocol or verdict changes.

- **A module `harness-traces`** holds the SDK and the exporter that were in `harness-cli`, now that three programs use them.
- **A drive** is a trace of the rules driven and of every operation the client was asked for (`DriveTracing`). An operation's arguments and
  result are left out, since credentials are among them. `--otlp-endpoint` or the environment turns it on, as for `run`.
- **A client session** is a trace of its exchanges, each made from the entry in the traffic log, so redacted as that is, and with the rules it passed or
  failed (`SessionTracing`). Headers and bodies are left out, and all of an inbox's address but its host.
- **A drive and its session are one trace.** The driver sends `traceparent` with the request that starts the session, and nowhere else, so
  the client's traffic is what it would have been. The service takes up a trace that is recorded, and gives any other session one of its own.
- **The MCP server** sends its runs and its drives when its environment names an endpoint, and no tool has a say in it (DESIGN.md section 7.1).
- **A server that keeps running** says in its log, once each, that spans are not being sent and that they are again, and tries every minute.
  `run` still gives up for good. Both servers send what is left when they are stopped.

**For Erich to review:**
1. **The promise that a session leaves nothing behind.** A trace may outlive it. So the service takes `--otlp-endpoint` and does not act on
   an endpoint in the environment alone, unlike the other programs; its pages say when sessions are traced and what of them; and the session API
   has `traced`. The alternative was to have no traces of sessions. The public service is not changed.
2. **What a session's trace shows its operator:** the client's name, and the method, URL, status and time of each request. The operator could
   log as much already, at the proxy in front.
3. **An adapter no longer inherits `OTEL_*`** from the driver, since `OTEL_EXPORTER_OTLP_HEADERS` can hold a credential, and the client under
   test has no need of it. One that is instrumented itself now needs its settings in `adapters.yaml`.
4. **An MCP server's driven client** has a trace that ends when the client is stopped, without the results, which the session has.

**Not tried** against a Tempo, as D-0136 was not: against receivers of the tests' own, and the packaged programs by hand.

### D-0168 — a test that an ID Token whose MAC is keyed with the provider's public key is refused (proposed)
2026-12-23. The ID Token was the first of what D-0163 left out. The format has all it needs, since an ID Token is a JWT credential, and
"the pair that signs the basis credential" is the provider's (`EXECUTION.md` section 5.3). **281 server tests** (205 MUST, 58 SHOULD,
18 MAY); what they cover of the catalog does not change.

- **`auth/oidc/manifest#authn-oidc-hmac-public-key`** (MUST): such an ID Token is 400 `invalid_request`. It is worth more to an attacker than
  the self-issued one, as one provider's key speaks for all its users.
- **Why a MUST, when OpenID Connect allows HS256.** Core section 3.1.3.7 has a MAC keyed with the client's secret, and calls the behaviour
  unspecified for an `aud` of several values, as here. The OpenID suite's section 5 has the verifier find the public portion of the key that
  signed the token instead. No reading makes that key's text a secret, so there is no verifier that may accept this token.
- **Twin:** `PUBLIC_KEY_TAKEN_AS_MAC_SECRET`, which now treats a provider's key as it does a subject's.
- **Still left out** (now D-0169), as each changes the format, which Erich approves: the fault on an access token at the storage, since section 5.3 gives it to
  JWT credentials only and does not say which of the authorization server's keys it would take; and the key as DER or as a JWK's text, which a
  verifier that reads a JWKS is the likelier to hold.

No target server has been tried with it yet.

### D-0169 — format 0.25.0: the public key as DER and as a JWK's text, and the same attack on the storage (format approved, tests proposed)
2026-12-23. The rest of what D-0163 and D-0168 left out. Erich approved the change of the format as drafted on 2026-12-24. **282 server tests**
(206 MUST, 58 SHOULD, 18 MAY); what they cover of the catalog does not change, and no older definition changes meaning.

- **Two faults, `HmacWithPublicKeyDer` and `HmacWithPublicKeyJwk`,** differ from `HmacWithPublicKey` in the MAC's key alone. A verifier is
  fooled only by the form in which it holds the key, so a server that holds DER passed the test of the PEM text.
- **The JWK's text** is that of the document that publishes the key: every member, in its order, without whitespace. A did:key subject's key is
  in no such document, and each verifier would write its own, so the fault does not apply to it.
- **An access token has all three faults.** The key is the one the storage would verify the token with, found in the authorization server's JWKS
  as a `jwt` expectation finds it. It is public, so the test needs no `HarnessIssuedTokens`, and runs wherever alice's token is a JWT.
  Where the token is opaque, or the JWKS has no public key for it, the test does not apply.
- **`core/storage_authorization#authz-token-hmac-public-key-rejected`** (MUST): such a token gets 401 and `invalid_token`, in each of the three
  forms. It is the worst place for this fault, since whoever wrote the token may name any agent.
- **The three tests that exist** try the forms in further steps: PEM, DER and JWK for an HTTPS subject and for an ID Token, PEM and DER for a did:key.
- **The PEM form** now has a definition for RSA and Edwards keys, which an authorization server may sign with: what `openssl pkey -pubout`
  writes. For a P-256 key it is what it was.
- **The forms are exact,** as in D-0163: `EnginePartsTest` compares the MACs of all three with OpenSSL's, and the RSA and Ed25519 keys with its files.
- **Twins:** one for each form, of the authorization server and of the storage, with a writer of the forms that is not the engine's. Each fails
  at its own form and refuses the other two.

**What Erich was asked,** and approved as drafted: three faults, further steps, the JWK form kept, and the two forms of the last point left out.
1. **Three faults, or one with a property** that names the key's form. Three need no new property and no rule for where it may stand; a
   property would take a further form without a new term.
2. **Steps, or a test for each form.** With steps the count stays readable, and the report names the form at which a server fails; but it stops
   there, so a server that is fooled by two learns of the second after it has mended the first.
3. **Whether the JWK's text earns its place.** PEM and DER are what libraries hand out. A verifier must have kept the JSON to be fooled by
   this one, and I know of no case. It costs one request in each of three tests.
4. **Forms still left out:** the PEM text without its last line feed, which a server that trims its configuration would hold, and an RSA key as
   PKCS #1. Each would be one more fault, and the first is the likelier.

No target server has been tried with these yet.

### D-0170 — in a proxy session, a token request is one before the metadata is read (approved)
2026-12-24. Left over from D-0141. A proxy session learns where the token endpoint is from the authorization server's metadata. A client that
knows the endpoint asks for a token without reading that, and OBSERVATION.md section 11 then made its request a create: "a POST is to a
`container`". So the first POST after the task of `client-create-container-type-link` (MUST) could be the token request, and a client that made
no mistake failed the rule; and the two rules on token exchanges never saw the request.

**Now** (OBSERVATION.md section 11, item 4) such a POST is to `asToken`:
- **by its answer,** when that issues a token: JSON with `access_token` and `token_type`, as the traffic log has it since D-0141;
- **by the request,** when it is a form that asks for a token exchange. A refused request is often the one a rule is about, and its answer
  names no token. The request alone does not do where something else is known of the URL, nor where the answer is one that no token
  endpoint gives: 201, 404, 405 or 410.

Its server is `authorizationServer`, on the first request too; the section now says what the server is.

**For Erich to review:**
1. **The request's own word.** A token exchange sent to a wrong URL that answers 400 is judged as a token request. It is one, whatever
   the URL, and both rules are about the request.
2. **Any endpoint that issues a token is `asToken`,** an OpenID Provider's behind the same proxy too, until the metadata says otherwise. No rule a
   proxy session can judge tells them apart, since both rules ask for token exchange's `grant_type`.

No rule or schema changes, and the format stays 0.25.0. `ProxyRulesSelfTest`: against the code before, the rule above is `failed`. Client sessions 160 green.

### D-0171 — a test that a PATCH of the content without `Prefer: set-linkset` leaves the linkset alone (approved)
2026-12-24. The other half of D-0164. Core section 9.3 says of "PUT and PATCH requests on resource URIs" that they have "no default impact on the
associated linkset resource", and only the PUT was tested. **283 server tests** (207 MUST, 58 SHOULD, 18 MAY); what they cover of the
catalog does not change, and the format stays 0.25.0.

**`core/linksets#linkset-unchanged-by-content-patch`** (MUST) is `linkset-unchanged-by-content-update` with a JSON Patch of a JSON resource, the
one patch every server supports. The three points Erich has to review in D-0164 hold here in the same way: the PATCH has to succeed, the test
does not apply where the server manages `license` itself, and "no impact" is checked by the two license links.

**A test of its own, not further steps of the first.** Servers handle the two methods in different code, and the report then names the one
that is wrong; and a text resource, which the first test has, cannot take a JSON Patch.

**Twins:** `CONTENT_PATCH_ADDS_LINKS` and `CONTENT_PATCH_CLEARS_LINKS`, which leave a PUT right, so that this test alone finds them.

**Not tested:** a combined update by PATCH, whose links are "a partial update" to the linkset. The draft does not say what a `Link` header takes
away, or replaces, in one. No target server has been tried with the test yet.

### D-0172 — eight tests of `core/` that a server obeying the drafts could fail (approved)
2026-12-24. All 116 MUST tests of `core/` were read against the drafts for this one fault. 13 findings held; these eight needed no change of
the format. The other five do, and are in `TODO.md` with those that ask for a decision. **284 server tests** (207 MUST, 59 SHOULD, 18 MAY); what they
cover of the catalog does not change, and the format stays 0.25.0.

- **`create-server-managed-links-protected`** takes a refusal of the create too: a client's attempt to modify the `linkset` link "MUST be rejected as such by the
  server" (core 8.1.1). Where the server refuses it, nothing is left to read back, and the rest does not apply.
- **`deleteDataResource-unauthorized`** takes 404, which core 9.4 allows. It no longer looks for the challenge, which `createDataResource-unauthorized`
  and `updateDataResource-unauthorized` check, where 401 is the only answer.
- **`contained-resource-format-after-replace`** does not apply where the server refuses a PUT of another media type (core 9.3, RFC 9110 section 9.3.4).
- **`move-notification`** wanted a Move with `origin` and `target`. Both are OPTIONAL (core 10.2.2), and that a move is announced as one Move is a SHOULD
  (9.5). The MUST test now asks that a Move names no other container than the two, and does not apply where none arrives. **New,
  `move-announced-as-one-activity`** (SHOULD): a Move arrives, and no Delete.
- **`subscription-after-revocation-refused`, `notification-stops-after-revocation`** and the SHOULD beside them do not apply where the server refuses the grant or has no
  DELETE for it, which the access draft only recommends.
- **`discovery-move-capability`** lets `appliesTo` name other types: core 5.1.3.1 gives its two with "such as".
- **Moves of data resources** are asked only of a storage whose `MoveResource` covers them, in twelve tests: `appliesTo` may be `["Container"]`. It takes a step, since
  `prereqs.advertises` cannot say "`DataResource`, or no `appliesTo`". And `move-container-refused-without-container-support` looks at every `MoveResource`, not the first that fits.
- **`authz-token-exchange-missing-resource`** takes `invalid_target` too: RFC 8707 section 2 has it for a resource that is "missing".

**How it is tested.** A new `Choice` is something the drafts allow and the reference does not do: ten of the storage, one of the authorization server.
`LegalChoicesSelfTest` runs the definitions each bears on, and all of `core/` against those that go together; no MUST may fail. Against the definitions as they were, every one
of the findings above failed there. It is the opposite of the twins, and the next findings can use it.

**Twin:** `MOVE_NAMES_CONTAINERS_REVERSED` for `move-notification`; `MOVE_NOT_ANNOUNCED` is now for the new SHOULD.

**For Erich to review:**
1. **A server that refuses the forged link gets "inapplicable",** not "passed", though it does what 8.1.1 says. A pass would take a test of its own for the answer.
2. **A server that never sends a Move** no longer fails a MUST, but the new SHOULD. Core 10.2.3 has "MUST support" for Move and 9.5 "SHOULD describe ... with a single Move";
   read together, the MUST leaves it no duty that a test could see.
3. **A misspelt type in `appliesTo`** now passes, since a type of the storage's own cannot be told from it.
4. **`deleteDataResource-unauthorized` mirrors a test of lws-test-suite** that wants 401. The two now differ.

### D-0173 — format 0.26.0: five things a server may do, which the format did not let it (format approved, tests proposed)
2026-12-24. The five findings of D-0172's reading that needed a change of the format. Erich approved it as drafted the same day. Each failed a server that obeys the drafts, or, where a refusal was
expected, passed it for the wrong reason. **284 server tests**, as before; what they cover of the catalog does not change.

- **Weak entity tags.** `ifMatch: current` sent a weak tag as it was, and `If-Match` never holds with one (RFC 9110 section 13.1.1), so every such write was
  answered 412. It now sends no `If-Match` then, and neither does the engine's own cleanup. The three `conditional-*-stale-if-match-412` tests make their first write with `current` and keep the
  old tag for the second, so they apply to weak tags too. `conditional-get-stale-validator-200` applies to strong ones only: a weak tag may stay as it is
  through a change (section 8.8.1).
- **`captureIri`** binds a URL that a header or a JSON body gives, resolved against the request URL. `capture` bound it as written, and a relative reference
  was then resolved against the target's base URL, or compared with an absolute one: `move-new-identifier-response` failed the draft's own example (core 9.5). 33 captures in six files use it. It is an operator
  of its own, since `capture` also binds tokens and dates, which must stay as they are.
- **The links of a 201 are the new resource's**, whether they have no `anchor` or one that names it (RFC 8288 section 3.2). Those with the anchor were dropped.
- **Another realm.** A notification service may be a protected resource with a realm of its own, and must then refuse the storage's token (OAuth Profile 5.2.6.2). The engine does what a
  client does: from the 401's challenge it gets the identity a token for that realm, and sends the request once more.
- **Clock skew.** Where the harness cannot mint an expired token it holds a real one, and sent it 60 s after its `exp`. The profile allows a skew and gives no bound (5.2.6.2). It now asks the
  storage every 10 s until the token is refused, for 330 s at most. A storage without a skew is waited for less than before.

**How it is tested.** Six more `Choice`s, at least one for each finding. Against the format and the engine as they were, `LegalChoicesSelfTest` failed on the first four. The skew shows
only where the harness has no signing key, which no self-test ran without. The new `CredentialsSelfTest` does, with exchanged and with static tokens, and it failed there too. `RealmsTest` has what a server may
answer to a token for its realm. No target server has been tried with the format yet.

**What Erich was asked,** and approved as drafted:
1. **Only the storage's own authorization server.** Where the other realm names another, the tests do not apply, and the report says which realm. The run's credentials are for the one.
2. **A static token** is for the storage, so on such a target the tests of the service do not apply. Before, they failed.
3. **The second try is made even where a 4xx is expected.** Otherwise a faulty token would be refused for its realm, and the test of its fault would pass untried.
4. **330 seconds** is a bound the drafts do not have: five minutes, a common default, and a margin for the clocks. A storage with a longer skew still fails.
5. **A link on a 201 that is anchored at the container** is now the container's and is ignored, where the engine took it for the new resource's.
6. **A server with weak tags only** passes the tests of a stale `If-Match`, since no weak tag holds there. That it would also refuse the current one is RFC 9110's rule, and no finding.

### D-0174 — things a server may do, which the tests of `access/`, `auth/`, `index/` and `notifications/webhook` did not let it (approved, but for its first review point)
2026-12-24. The other 91 MUST tests were read as those of `core/` were (D-0172): 12 findings that need no change of the format, four that do, and five for Erich to decide.
This entry has the twelve, and what Erich decided on the five by approving what was suggested. **285 server tests** (207 MUST, 60 SHOULD, 18 MAY); the format stays 0.26.0. They cover
270 of the 298 requirements that bind a server, one fewer.

**Grants**
- **A refusal.** No draft has a storage grant what it is asked. A step that makes a grant is now a precondition. In `access-grant-create`, `access-grant-left-operands-accepted` and the two MAY tests of extensions, where
  it is the subject, the engine makes a plain grant first, and they do not apply where that is refused. The same holds for bob's access request, for bob's subscription in `webhook-subscription-listed`, and for the DELETE of a grant, which is only RECOMMENDED.
- **The ODRL profile.** Eight more tests that send an ODRL policy apply only where the service's `conformsTo` has the profile, as five did already.
- **`uid`.** Every policy a test sends has one: "A Policy MUST have one uid" (ODRL model 2.1).
- **Time.** No draft says when a grant takes effect. In 25 tests the steps that need the access now wait for it, for 30 seconds at most (a search, 60). Where a grant must *not* give access, that is checked
  after a later grant was seen to work, so that a slow grant does not pass the test untried.
- **A window that has closed** may be refused, since the grant can never apply. `access-grant-constraints-all-satisfied` has one that opens in 2998.
- **What a server could complete** (Erich): `access-grant-incomplete-refused` no longer asks for a refusal where the grant's `type`, `storage`, a policy's `type` or the `assigner` is missing, or where the optional `inbox` is no URI. It
  keeps the steps without `access`, `permission`, `action`, `assignee` or `target`, and those with a wrong value.
- **`isAnyOf`** (Erich) is no longer needed for `format` and `purpose`: the profile names the operands a server supports and no operators.

**Index**
- **`type-search-too-complex`** does not read the 422 as JSON. **`type-search-extension-format-filtered`** takes an answer without `totalItems`.
- **An item's `type`** need not have the declared type (`type-search-by-type`, `type-search-next-page`), as D-0090 had it for one test.
- **The type index** is read on all its pages, 20 at most. Its lag is the server's own to choose, so the MUST tests apply once alice's index lists the type; what is left is authorization, where the draft allows no
  lag. **New, `type-index-reflects-create`** (SHOULD): the type is listed within a minute.
- **A page that is gone.** Between two pages of the type index another test's types may be deleted, and the next page be a 404. "Clients SHOULD restart" (index 7.2), so `type-search-content-types-identical` tries that step again for ten seconds.
- **`type-search-relations-not-enumerated`** uses `license`, since a client may not set `describedby`. It now looks for the relation as a value, not anywhere in the description.
- **An altered page link** (Erich) may be a 400 too: the server never issued it.

**The rest**
- **Authentication suites.** Where an authorization server does not list the subject token types it takes, the three positive tests of the CID and OpenID suites do not apply: the list is OPTIONAL, and so is each suite.
- **The harness's credentials** say they are a minute old, since the server's clock may be behind; the harness's OpenID Provider lists RS256; and a subject's `service` has an `id`.
- **A cancelled subscription** (Erich) may take 30 seconds to go.
- **What an authorization server has to accept** (Erich): the tests stay as they are, with ES256, unregistered agents, and a fragment as `kid`. The questions go to the working group; `TODO.md` has them.

**Left for the next format,** `TODO.md` 123, 132, 138, 141 and 143: the `uid` of the grants the engine makes itself and the `iat` of the access tokens it signs, both written out in `EXECUTION.md`; `Vary: Authorization` as a mark against
reuse, since no expectation can say "one header or the other"; a subscription's expiry, which needs a date an hour from now; and
reading a paged result from the start again when a page of it is gone.

**How it is tested.** 15 more `Choice`s of the storage and four of the authorization server. `LegalChoicesSelfTest` failed on every one with the definitions and the harness as they were. Its second
test now runs every definition, not only `core/`, against all choices that go together.

**Twins:** `TYPE_INDEX_FOR_THE_OWNER_ONLY` for `type-index-lists-readable-types`, since `TYPE_INDEX_EMPTY` is now for the new SHOULD; `GRANT_ASSIGNEE_NOT_REQUIRED` in place of `GRANT_ASSIGNER_NOT_REQUIRED`; and
`access-request-create` is failed by `GRANT_READ_BACK_INCOMPLETE`, since a refused request is no fault any more (`ACCESS_REQUESTS_REFUSED` is gone).

No target server has been tried with the changed tests yet.

**For Erich to review:**
1. **30 seconds for a grant** is a bound the drafts do not have. A storage that needs longer fails, as with a delivery (`TODO.md` 116).
2. **A request without a Location.** Where bob's access request is answered 201 without one, `access-request-create` does not apply, because the test must know what to delete. For grants the fault is found.
3. **An unlisted suite is not tested.** An authorization server that has the CID or the OpenID suite and does not say so (it SHOULD) is no longer asked for it.
4. **`access-inbox-uri` has no server test any more,** only a client rule. No draft says what a server does with an inbox that is no URI.
5. **A type index that never lists a declared type** fails the new SHOULD and no MUST, since the draft allows a lag and gives it no bound.

### D-0175 — format 0.27.0: nine more things a server may do, which the format did not let it (format approved, tests proposed)
2026-12-24. The findings of `TODO.md` 123, 132 to 136, 138, 141 and 143, from the readings of D-0172 and D-0174, which needed a change of the format. Erich approved it as drafted the same day. Each failed a server that obeys the drafts, or left it
untested. The definitions stay 285, and no requirement gains or loses a test.

**New in the format**
- **`asArray: true`** on a JSON expectation takes a value that is no array for a collection of one, before `some`, `every`, `none` or `count` reads it. The drafts say "a collection of one or more", and compaction with the LWS
  context writes one member bare. `access-grant-create` and `access-grant-document-shape` use it for `access`, `permission` and `action`.
- **`anyOf`** among `otherHeaders` holds if one of its expectations does. `type-index-not-shared` and `type-search-not-shared` take `Vary: Authorization` (or `*`) as well as `Cache-Control: private` or `no-store`, which the draft
  gives as examples (index 8; Erich, D-0174).
- **`${dateTime+N}`** is an `xsd:dateTime` relative to now. `webhook-subscription-expires-supported` asks for an hour, not for the year 2999 (Erich, D-0174).

**What the engine does otherwise**
- **Its own grants have a `uid`,** as the tests' have since D-0174. A storage that validates policies refused them, and what rested on them did not apply.
- **Its access tokens say they are a minute old.** They still live 300 s, so 240 are left, and one with less than 30 s left is replaced. A fault identity's is not, since the test is about that token.
- **Webhook signatures** (webhook section 5 allows any algorithm of RFC 9421 and any verification method of CID 1.0). The engine now knows P-384, Multikeys of Ed25519, P-256 and P-384, and the RSA algorithm a JWK names. It looks at up to ten
  signatures, since a gateway may add its own (RFC 9421 section 4.3), and looks for the key on all of the target's `origins`. What it cannot establish is null, no longer false, and where that decides a test it is *cantTell*, as with a JWT (D-0148).
- **`http` subjects.** An authorization server has to take `https` subjects (OAuth Profile 5.2.4). Where the fixture host is at `http` and the credential is refused, the test does not apply.
- **An access token without a `kid`** is checked with each key of the JWKS that is not for encryption. A key there that the engine cannot read makes the test *cantTell*, where it counted as missing.
- **A page that is gone** (404 or 410) makes a GET or QUERY step read the result from the start again, twice at most: "Clients SHOULD restart" (index 7.2). The ten seconds of polling that D-0174 gave
  `type-search-content-types-identical` are gone.

**How it is tested.** Six more `Choice`s of the storage and two of the authorization server; `CLOCK_BEHIND` now covers the storage and the tokens issued, and with `POLICIES_WITHOUT_UID_REFUSED` the tests that rest on the engine's grants pass.
With the definitions and the engine of 0.26.0, `LegalChoicesSelfTest` failed on every one of these ten. `HttpSignaturesTest`, `PagedStepsTest`, `RealmsTest` and `EnginePartsTest` have what no deployment shows: the kinds of key, a result
that is always gone, and the age of a token. The schema has five more negative controls. No target server has been tried with the format yet.

**What Erich was asked,** and approved as drafted:
1. **Unknown is not wrong.** A storage that signs with an algorithm the engine does not know gets *cantTell* on `webhook-signature-verifies`, so a run with it is no evidence that the storage signs rightly.
2. **A refused `http` subject** makes the positive tests inapplicable, whatever the server refused it for: the harness cannot tell, so a real fault shows only with a fixture host at `https`.
   An example is the server that keeps the JWKS of the harness's OpenID Provider (D-0166): it *failed* `authn-oidc-valid-id-token` in a second run, which is now *inapplicable*. On a
   server that refuses every `http` subject the negative tests still pass; the positive test is what shows that they mean something.
3. **Two restarts** is a bound the draft does not have. A result whose next page is still gone after them fails.
4. **240 seconds** is what is left of the engine's tokens. A storage whose clock is ahead by more than that refuses them, where it could have been 300.
5. **`Vary: *`** counts as a mark against reuse too, since no cache can reuse such a response without asking the server.
6. **An hour** for a subscription's expiry is no rule of the draft either. A server whose longest is shorter still fails.

### D-0176 — what a comment quotes is looked for in the document it is from (proposed)
2026-12-24. The readings of D-0172 and D-0174 found quotations that the drafts no longer have (`TODO.md` 120). Of the 278 quotations of four words or more in the definitions, ten were not in their document. What the tests ask
does not change: each comment now quotes the sentence that says it today. One comment also said that no operation moves a resource, which has not been so since core had section 9.5.

`tools/definitions/quotations.py` keeps every quotation, and the document it was found in, in `quotations.json`. `check.py` compares the two offline, as its twelfth check, so that a quotation nobody has looked up fails it. `--refresh`
looks for all of them in the published documents (an editor's draft as W3C renders it, D-0066), and the weekly `Spec drift` job runs that. The clauses of the catalog were checked already, but a comment may quote any other sentence.

Case, punctuation and references do not count, and shorter quotations are not looked at. Three that quote an earlier draft on purpose are listed in the script.

### D-0177 — a MUST only where the text has one, the OAuth Profile's tests in a module of their own, and the reviews (approved, the new tests proposed)
2026-12-24. Erich asked for recommendations on the open decisions, with the specification's text to rule in the end, and approved them. Two of the four main ones, `TODO.md` 115 and 117, and most of the smaller ones need no change of the
format and are here; the others (116, 118, the `access` area and `decoyStorage`) are drafted as format 0.28.0. **291 server tests** (205 MUST, 68 SHOULD, 18 MAY; were 285: 207, 60, 18), which cover 270 of the 298 requirements that bind a server, as before.

**The rule.** Core 2.3 holds a server to the "MUST" statements. A sentence without a keyword is worth a test, but not a failed run: its test is a SHOULD.

**A stale `If-Match`** (115). RFC 9110 section 13.1.1 has a server evaluate `If-Match`, and it "MUST NOT perform the requested method if the condition evaluates to false"; the 412 it "MAY" send. Core 9.3 has a MUST for 412 only for a linkset.
- **New, MUST:** `conditional-put-stale-if-match-writes-nothing`, `conditional-patch-stale-if-match-writes-nothing` and `conditional-delete-stale-if-match-deletes-nothing`, whatever the answer is.
- `conditional-put-stale-if-match-412` is a SHOULD now, as those for PATCH and DELETE were. `linkset-conditional-412` stays a MUST.
- Core 9.2 and 9.4 have conditional requests as a SHOULD, so these could be read the other way. HTTP leaves no choice, and an LWS server is an HTTP server (core 2.3); `FEEDBACK.md` 2 has the contradiction.

**Sentences without a keyword** (117)
- **Subscriptions.** `notification-delivered-in-subcontainer` and `notification-scope-data-resource-only` (core 10.3.2), and `subscription-missing-type-refused`, `subscription-unadvertised-type-refused` and `subscription-missing-topic-refused` (10.3.1, which binds
  the request), are SHOULDs. That an unreadable topic is refused stays a MUST (10.3.3).
- **A request without a token** has to be refused, with any 4xx: `createDataResource-unauthorized` and `updateDataResource-unauthorized`. **New, SHOULD:** `anonymous-requests-answered-401`. A 401 must have a conforming challenge, which
  `getContainer-private-unauthorized`, `discovery-unauthorized-response-headers`, the two tests of protected resource metadata and `notification-service-challenge` check; where the server refuses with another status, that part does not
  apply. **New, MUST:** `anonymous-write-challenge`, for the challenge of a POST and a PUT, which the two tests above had looked for.
- **A valid token without permission** has to be refused, with any 4xx, in twelve tests. **New, SHOULD:** `authz-denial-answered-403-or-404`. For DELETE core 9.4 has a MUST for the status, and its tests stay as they were. `authz-issued-token-accepted-by-storage` took any 401 for a token called invalid;
  now it takes one whose `error` says so, which the profile asks of a 401 for a failed validation (5.2.6.2).
- **`grant_types_supported`** may be left out of the metadata. Where it is there, it has to list token exchange.

**The LWS OAuth Profile's tests** are in `oauth/`: `core/storage_authorization` is now `oauth/storage_authorization` and `core/authorization_server` is `oauth/authorization_server`. Their names stay, but **their ids change**, so `touchstone diff` shows them as removed and
added against an older run, and `--module core` no longer runs them. It is what D-0127 did for the access tests.

**Decided against**
- **A test that a move into another storage may be refused** (D-0118, D-0123): a server MAY refuse it, so no server can fail.
- **`allowKinds`** for an error without a status in a drive, and **media variables** in a drive's arguments (D-0116): nothing needs them yet.

**An empty `links`** in the driver protocol's `update` asks for a combined update without links, which is what every adapter does with it. `driver/PROTOCOL.md` says so now; the protocol does not change.

**The seeds.** `patch-json-patch-baseline` (D-0086) is Approved. The other successor of that decision, `linkset-accept-patch-json-patch`, left the catalog with the draft of 15 December (D-0130), so there was nothing to approve.

**The reviews.** Erich accepted the review points of D-0086, D-0087 (format 0.12.0), D-0089 to D-0093 (format 0.13.0), D-0100, D-0101, D-0111, D-0115 to D-0117, D-0122, D-0126, D-0128, D-0130, D-0133, D-0136, D-0162 to D-0167, D-0170 to D-0172 and D-0174, and with them the formats 0.14.0, 0.15.0, 0.17.0 to
0.22.0 and 0.24.0. The one exception is D-0174's first point, the 30 seconds for a grant, which format 0.28.0 changes. The points about levels and limits were read against the drafts for this; the older ones were not read again.

**How it is tested.** Three more `Choice`s of the storage (`ONLY_CONTAINERS_CHALLENGE`, `DENIALS_ANSWERED_401`, `STALE_WRITES_ANSWERED_409`) and one of the authorization server (`METADATA_WITHOUT_GRANT_TYPES`): each misses a SHOULD at most. The run with every choice at once may now fail
the SHOULDs that a choice in it is known to miss, and it found the fault in `authz-issued-token-accepted-by-storage`. A new twin, `WRITES_WITHOUT_CHALLENGE`. No target server has been tried with the changed tests yet.

### D-0178 — format 0.28.0: what no specification gives a time for, clients that authenticate, and an area for access (approved)
2026-12-24. The rest of the recommendations that Erich approved (D-0177), those that change the format: `TODO.md` 116 and 118, the client rules' `access` area (D-0127) and the role `decoyStorage` (D-0124). **Erich approved the format and the three review points below as drafted** (2026-12-24). 291 server tests and 60 client rules, as before; no test
or rule is new, and no level changes.

**1. A time that is the harness's** (116). Neither the core draft nor the access draft says how long a delivery may take, or a grant before it works. A test that waited 30 seconds failed a server that batches; Factoidal's did (D-0112).
- A `poll` may have `otherwise: cantTell`. When its time runs out the test is *cantTell* and not *failed*. A MUST that ends so still leaves the target non-conformant, since the server has not shown that it does it.
- 34 steps have it: those that wait for a delivery, and for a grant's first effect. Such a step now asks for the sign alone. What a delivery or a shared resource has to be like is in the step after it, so a wrong one still *fails*.
- Without it stay: a subscription that has delivered once and then stops, contents that a collection's grant does not reach though the container works, a revocation, which a 200 or 204 says is done, a cancelled subscription, and the index tests, whose draft lets an index be late and which wait 60 seconds.
- The target property `poll.within` has every polled step wait longer, never shorter.
- **What this gives up:** a few tests, such as `notification-delivered-update`, ask for the arrival and nothing else, so they now pass or are *cantTell*, and no longer *fail*. This replaces the first point of D-0174.

**2. A token endpoint that wants its clients to authenticate** (118), which RFC 8693 section 2.1 leaves to it and the profile does not mention (`FEEDBACK.md` 16).
- The properties `client.id` and `client.auth` name a client, and the environment variable `TOUCHSTONE_CLIENT_SECRET` has its secret. The harness then authenticates each request to the token endpoint, its own too. The secret goes to the target's origins only, as alice's token does; the
  authorization server's is often another, and `origins` can name it.
- A test that is answered `invalid_client` is *inapplicable*. That holds for a test that expects a refusal too, which such a server passed for the wrong reason.
- **A server that answers `invalid_client` to a bad subject token is not excused:** RFC 8693 section 2.2.2 has `invalid_request` for it. To tell the two apart the engine asks once, with a token exchange that has nothing but its grant type.

**3. Client rules.** The 14 rules on access requests and grants are in `clients/access.yamlld`, in an area of their own, `access`, so **their ids change** from `clients/core#…` to `clients/access#…`. A session that names its areas and wants them has to name this one; one that names none has them all. A
condition may name `decoyStorage`. Nothing a session records has that role since D-0130; this only has the schema agree with `OBSERVATION.md` section 4.2.

**How it is tested.** `PolledStepsTest` and `TokenClientTest`, new. Two `Choice`s of the storage deliver, or let a grant work, after 45 seconds: the 34 tests they bear on are *cantTell* or inapplicable, and none fails. One of the authorization server, `CLIENTS_AUTHENTICATE`, leaves its tests inapplicable
without a client, and with one, by either method, they pass; the run with every choice at once now authenticates. A twin, `SUBJECT_BLAMED_ON_THE_CLIENT`, still fails. Nine twins that never deliver, or never let a grant work, are held to *cantTell*. No target server has been tried with it.

**Review points,** each kept as drafted
1. Whether the first effect of a grant should be *cantTell* too, and not only a delivery. An accepted grant that never works is a graver fault, and it looks the same.
2. The secret is sent only where `origins` says. The alternative is to trust the token endpoint that the storage's own metadata names, which needs one setting less.
3. The new ids of the 14 client rules.

### D-0179 — servers that are allowed but unlikely, and refusals for another reason (approved)
2026-12-24. The small findings of the two readings (`TODO.md` 119 and 142). 36 tests change what they send or expect; the format, the levels and the number of tests (291) stay. **Erich approved it as drafted, with its review point** (2026-12-24).

**Tests that failed, or did not apply to, a server that obeys every MUST**
- **Pages.** A server may split any listing, and the drafts do not say that an entry is on one page only or that every page has one. Six tests of `core/` and `oauth/` and five of `index/` that want, or rule out, more than one entry now read all pages. `pagination-next-page` and
  `type-search-next-page` ask that the pages hold all five entries between them, in place of a second page that has entries and not the first one. `pagination-single-page` follows a next link, which has to lead to a page.
- **A linkset whose first link context is not the resource's.** Twelve tests patch a link by its place, `/linkset/0/…`. They now read first that the resource's own context is there, as the tests of moves did, and do not apply where it is not.
- **403** will do for the linkset and the description of a resource that is gone. The resource itself is still 404 or 410.
- **The storage root's linkset** may be closed to alice, the length in a `Content-Range` may be `*`, and a server may refuse the storage's own URL as an inbox (`subscription-create` then does not apply; the delivery tests have the harness's).
- **An agent who may read nothing** may be refused a search. In `type-search-content-types-identical` and `type-search-revoked-not-shown` bob may now read something else throughout.
- **did:key subjects without JWTs.** Two tests asked the metadata for did:key alone; they now ask for the JWT type too, as the others did.

**Refusals for another reason.** A server that wants every change to be conditional answers 428, which passed any test that takes a 4xx. `patch-json-patch-atomic`, `linkset-up-not-redirected`, `linkset-patch-stays-linkset` and the PUT of `access-grant-authenticated-agent` now send the current entity tag.
So does the DELETE of `type-search-reflects-delete`, which failed such a server. Bob's writes to what he may not read stay without one, since he cannot ask for it.

**Kept as they were, against the entry**
- **Plain Turtle for a request with the profile** (`container-lws-profile-turtle`). Core 11.1.2: "If the server selects such a media type, the response MUST conform to the LWS profile, and its Content-Type MUST include the same profile parameter", and it "MUST NOT select such a media type" if it cannot. The media types it
  speaks of are listed just before, Turtle among them, so a server without the profile in Turtle has to select another.
- **A single value where the draft says "a set"** (`service`, `capability`, `conformsTo`, `appliesTo`). The same section writes "a string or a set of strings" where one value may stand alone. `asArray` stays with the access drafts, whose words are "a collection of one or more".

**Left for the next change of the format** (D-0180): a create refused for its `rel="type"` link, and the `resource` of a token request.

**How it is tested.** Ten more `Choice`s of the storage and one of the authorization server (`NO_JWT_CREDENTIALS`). With the definitions as they were, each of them failed at least one test; now none does. Every test's outcome was also compared, choice by choice, with that against the plain reference, which found
`type-search-reflects-delete`, `pagination-single-page` and a precondition that read one page only. Three twins that break something and want conditions too (`CONDITIONAL_ONLY`) hold the tests to finding the fault behind a 428. No target server has been tried with it.

**Review point,** kept as drafted. The access token's `sub` still has to be the subject identifier of the credential. The OAuth Profile asks for "a URI identifying the agent" and does not say that it is the same one (`FEEDBACK.md` 18), so a server that names agents by URIs of its own fails `authz-token-exchange-valid` and the suites' tests of a valid
credential. The harness cannot tell such a URI from another agent's, and an access token for the wrong agent is the graver fault. The alternative was to have the tests not apply where `sub` is another URI. The five target servers that issued a token to `authz-token-exchange-valid` all keep the credential's URI (D-0181).

### D-0180 — format 0.29.0: links a storage does not take, and a resource that is there for the whole run (approved)
2026-12-24. The two cases D-0179 left for a change of the format (`TODO.md` 142). **Erich approved the format as drafted** (2026-12-24). `EXECUTION.md` and the schema's `$id` change, the rest of the schema, the context and the vocabulary do not. 291 server tests, as before.

- **A prerequisite refused for its links** (section 4.3, item 3). Core 8.1.2: "server implementations MAY restrict the use of other target URIs" of `type`. A storage that answers such a create with 4xx left 26 index tests at *cantTell*, which counts against it. The engine now sends the create once more without its `Link` header.
  If that is answered 201, the links are what the storage refused, and the test is *inapplicable*. If not, the create itself fails, and the test stays *cantTell*. The rule holds for a 4xx to any `linkHeaders`, but not for a 429 or a 5xx.
  - *Not chosen:* taking every 4xx to such a create for a refusal of its links. It needs no second request, but a storage that refuses creates for a reason of its own would then have 26 tests that do not apply, and nothing said against it.
- **`as.*` from the run root** (section 3). With a static token for alice, the engine first needed the 401 in some test, and took `${as.resource}` from that test's container. Every token request of the run then named it, also after it was deleted. An authorization server that looks the resource up refuses that with `invalid_target`, for one that is "unknown" (RFC 8707 section 2).
  The run root is there until the end. A run in which alice's token is exchanged or minted already used the target's base URL, which the document now says.
- **A test D-0179 missed.** `contained-resource-extra-types-are-uris` (MAY) declared a type in its first step, and failed a storage that refuses it. The create is a prerequisite now.

**How it is tested.** `Choice`s `OTHER_TYPES_REFUSED` and `OTHER_TYPES_LEFT_OUT` of the storage; the second fails nothing but the SHOULD that types come from links. `RESOURCES_LOOKED_UP` of the authorization server, with a static token and one test at a time in `CredentialsSelfTest`: the engine as it was failed two MUST tests there.
`RefusedLinksTest` has the engine's rule, with the cases that stay *cantTell*. No target server has been tried with it.

### D-0181 — the target servers with format 0.29.0, and runs that stop every server (proposed)
2026-12-24. The first run of all the target servers since 19 December, when the format was 0.22.0: with Touchstone `06b5e91`, and the servers at the versions they had then. No definition changes.

| Target | Passed | Failed | cantTell | Inapplicable | MUST failed or cantTell | On 19 December |
|---|---|---|---|---|---|---|
| Halcyon | 264 | 1 | 0 | 26 | 0 | 0 |
| lws-drupal | 271 | 1 | 0 | 19 | 0 | 0 |
| lws-server | 267 | 1 | 0 | 23 | 0 | 0 |
| sparq-lws-core | 145 | 15 | 0 | 131 | 14 | 19 |
| SAI-JS | 67 | 15 | 3 | 206 | 16 | 15 |
| Factoidal | 197 | 40 | 0 | 54 | 28 | 39 |
| lwsd | 99 | 50 | 0 | 142 | 46 | 50 |
| Community Solid Server | 98 | 48 | 11 | 134 | 51 | 55 |

- **No test that a server passed on 19 December fails, or stopped applying.** The three conformant servers fail one SHOULD, `move-preserves-identifier`, as before.
- **New tests found faults:** a plain PUT erases the links of the linkset (`linkset-unchanged-by-content-update`: the Community Solid Server, SAI-JS), a stale `If-Match` does not stop the DELETE of a container (lwsd), and an ID Token that is not for the client is accepted (`authn-oidc-audience-excludes-client`: sparq-lws-core, Factoidal).
- **Tests that failed before and do not apply now:** those of access grants and requests, where the server advertises no such service that conforms to the ODRL profile, and those that need a subject at an `https` URI, which these targets' fixture host has not.
- **Factoidal's 415 for a subscription** makes `subscription-create` inapplicable since D-0179; eleven MUST tests still fail for it.

**One run at a time.** The first try had three sets of servers at once. Each syncs its writes, the disk did not keep up, and 155 tests of Halcyon, lws-server and Factoidal ended *cantTell* with requests of 30 seconds and more. One after another, none did. A build beside a run of Factoidal alone cost it 8 verdicts as well. `targetservers/README.md` says so.

**Every server is stopped.** Factoidal is in a compose profile, and `docker compose down` leaves out a service whose profile is not named. So `run-all.sh` and `interop-all.sh` left it running, with its data, for the next run under the same project name to start with. A container of 15 December was still there. Both name every profile now, and so does the command that `--keep` prints.

### D-0182 — the servers and clients Touchstone tests, at their latest versions (24 December), and lws-drupal on Drupal 11.5.1
2026-12-24. Erich asked for every server and client Touchstone tests to be at its latest version, and for the image of lws-drupal to have the latest Drupal. Each pin against its upstream that evening:

| | Pinned before | Now |
|---|---|---|
| Halcyon (Java, `master`) | `12fa214` | `0c2bbe0`: HDF5's media type, in BeakGraph |
| lws-server (`master`) | `b7ae53a` | `6984292`: nothing is left of deleted resources, and a connection closed after a refusal says so |
| sparq (`main`) | `63b8861` | `1225eed`: 39 commits; its LWS crate's storage description, snapshots and restore |
| SAI-JS (`main`) | `e99a2e2` | `effad82`: documentation and journeys; its fork of the Community Solid Server is still `ed92249` |
| lws-client (clients image, lws-drupal) | `c84506d` | `9d532c4`: the Rust client's token requests and moves, arguments an adapter does not know, PHP's checks |
| Drupal, in lws-drupal's image | 11.4.9 | 11.5.1, PHP 8.4 |
| MariaDB, lws-drupal's database | 11.8.6 | 11.8.10 |

Unchanged, being the latest: lws-drupal (`8590416`), the Community Solid Server (PR #126 `ed404e9`), Factoidal's server and client (0.42.0), SAI-JS's client libraries (1.0.0) and lwsd (`v0.0.7`, its newest tag and npm version; its branch still has only the two untagged fixes D-0120 named).

**Not Drupal 12.** The newest Drupal is 12.0.1, of 16 December. lws-drupal asks for `^11.3`, so Composer does not install it there. In a trial, with that widened in a copy of lws-drupal, the image built (Drush 15.0.0 needs the unreleased 4.x of `chi-teck/drupal-code-generator` beside Drupal 12) but the site was never installed: Drush 15 runs no commands itself and points to
Drupal's own `dr`, and both our `entrypoint.sh` and lws-drupal's commands (`lws:storage:create`, `lws:key:rotate`) are Drush's. Whether the modules work on Drupal 12 is not known. It is lws-drupal's to support first (`TODO.md`).

**Halcyon in Rust is not among the targets.** vulcan has run `ebremer/Halcyon` since 16 December; the target `halcyon` is Halcyon-java. The other repository is not public, so an image that is built from source by anyone cannot have it yet (`TODO.md`).

**Servers** (`run-all.sh`, run `20261225T004418Z`, format 0.29.0, 291 tests): lws-drupal 271/1/0/19, lws-server 267/1/0/23, Halcyon 264/1/0/26, sparq-lws-core 145/15/0/131, SAI-JS 67/15/3/206 (passed, failed, cantTell, inapplicable). Test for test the same as D-0181's.

**Interop** (`interop-all.sh --factoidal-client --sai-client`, run `20261225T010513Z-interop`): 34 of 104 work, every cell as in D-0137. Factoidal's step for access documents ends *unsupported* where it ended *failed*, since its adapter says so now.

**Clients** (`touchstone drive` in the clients image, with a second origin, 60 rules): nine lws-client languages 59/0/1, Factoidal 40/2/18 and SAI-JS 1/0/59, rule for rule as in D-0137. The Rust client and the component built from it had 27/1/32: they keep a token that has just replaced a refused one for 10 s, and the drives have tokens refused faster than that. D-0183 has the driver's answer to it.

**Seen running for the first time** (D-0157): with the Drupal 12 image `run-all.sh` had a real server that does not answer. It said so, gave no verdict and ended with 2. It was the only target of that run, so leaving one out and going on with the others is still to be seen.

### D-0183 — a driven client starts afresh after its token was refused (approved)
2026-12-24. lws-client's Rust client, and the component built from it, went from 59 rules passed to 27, with one failed and 32 not tried (D-0182). Three drives (`client-token-after-discovery-checks`, `client-token-after-metadata-check`, `client-token-after-metadata-origin-check`) arm `tokenExpired`: the session refuses the client's token, for good. The drives follow one another within a second or two.
Since lws-client `39782b1` the Rust client replaces a refused token at once, but keeps the replacement if that is refused within 10 s, so that what is not permitted does not cost a token request each time. After the second refusal it went on with a refused token, and each drive that followed ended at its first create.

**The client may do that.** No text we know of in the drafts says when a client asks for another token. So the harness must not depend on it.

**The rule.** The driver configures the client again after a drive whose task arms `tokenExpired`, as it does after a drive that has a `configure` step, and before every drive for a client that only takes a token. `configure` replaces the client and drops its token (`driver/PROTOCOL.md`). What a client does about its first refused token is still judged in each of the three drives.
- *Not chosen:* a pause of 10 s before each of the three. It would fit this client only, and cost every client half a minute.
- *Not chosen:* a session that takes a refused token again. A refused token stays refused at a real server, and `client-token-*` depend on the client getting a new one.

**Erich approved it as drafted** (2026-12-24): one clause of `OBSERVATION.md` section 12, *Running*, step 3, which was frozen at Gate D. No format, schema, rule or protocol changes.

**How it is tested.** The reference client can keep a replaced token for a given time (`RefAdapter`); with ten minutes it passes every rule in `DriverSelfTest`, and does not without the change. Against the real clients, in the clients image: all eleven lws-client languages 59/0/1, and Factoidal and SAI-JS as before.

### D-0184 — lws-drupal on Drupal 11.5.1 answers some writes with 500, and loses some it reports as done
2026-12-25. D-0182 has lws-drupal on Drupal 11.5.1 with every test as before. That was one run. On vulcan, with the same commit, four of five runs had one to five answers of 500, in different tests each time, one or more of them a MUST; the 14 runs kept from there with Drupal 11.4 or earlier had none. On this computer each of 5 runs, each with a new site, had 2 to 6 as well (2 of the 5 were conformant all the same), so neither vulcan nor the site's upgrade is the cause.

**The cause.** With every failed query logged, each of the 4 failures of the last run followed error 1213 (a deadlock) of a write to `cache_entity` in the same request. The database then rolls the whole transaction back. Drupal 11.4.9's `DatabaseBackend` passed that error on, and lws-drupal ran the operation again (`StorageManager::transactional`).
11.5.1's `setMultiple`, `deleteMultiple` and `invalidateMultiple` catch every exception, and repeat the query, which then succeeds outside any transaction. lws-drupal goes on without one until `addPostTransactionCallback` throws. By the code, what it writes in between stays, although the operation failed.
MariaDB's `Innodb_deadlocks` stayed at 0 throughout, so it does not show this.

**It also loses writes, which Touchstone did not show.** When the deadlock comes after the last callback, as in the update of the quota that ends a write, nothing throws, and the operation is reported as done. In a stress test of lws-drupal's own code, with 12 writers for a minute, 2,026 of 24,598 operations
(1,020 creates, 969 replacements, 37 deletes) were reported as done and were not in the database, one for each deadlock in the cache. Touchstone tests one resource at a time, mostly, and would show this only as a resource that is missing later.

**The fix** is in lws-drupal's `main` (`64ca385`), which the pin now names. The same stress test lost none of 23,096 operations, and 6 runs of Touchstone against it, each with a new site, had 31 deadlocks, no 500, and were all conformant. So were 5 runs of the pinned version, built from GitHub: 271 passed, 1 failed (a SHOULD), 0 cantTell, 19 inapplicable each time, and no 500.

**What it means here.** The tests were right to fail: the server answered 500. The pin stays on Drupal 11.5.1, as Erich asked for the latest. D-0182's one run was not enough to show this, as the failures move from test to test.

### D-0185 — lws-drupal on Drupal 12, and no longer on Drupal 11
2026-12-25. Erich asked for the Drupal 11 version to go, as its support ends soon, and chose to have lws-drupal ported to Drupal 12 first. (11.3, the oldest the modules took, has had no support since 11 December 2026; 11.4 has it until April 2027, 11.5 until August.)

**lws-drupal** asks for Drupal `^12` and PHP 8.5 from `9e67244` on; `64ca385` is its last version for Drupal 11. Drush 15, the only Drush for Drupal 12, has no `drush` command and does not find modules' commands, so lws-drupal's 30 are commands of Drupal's own console, `dr`, with the names and arguments they had. Its `DESIGN.md` §10 has the rest.

**The image** is `drupal:12.0.1-php8.5-fpm-trixie`:
- `entrypoint.sh` uses `dr`. Drush stays, at 15.0.0, for the two commands it adds: `updatedb` and `config:set`. It needs `chi-teck/drupal-code-generator` for Symfony 8, which has no release yet, so that is pinned to a commit (`CODE_GENERATOR_REF`).
- `dr install` makes only sites on SQLite, so `install-site.php` installs the site into MariaDB with Drupal's own installer. It leaves a finished site alone, starts an install of its own that was interrupted again, and refuses any other database that has tables, which Drush emptied.
- The database updates run before anything else asks the site a question, so that a site an earlier image made is upgraded at its first start.

**Seen.** With the image built from lws-drupal's branch, 3 runs of Touchstone, each with a new site, gave what Drupal 11.5.1 gives: 271 passed, 1 failed (a SHOULD, `core/moving#move-preserves-identifier`), 0 cantTell, 19 inapplicable, conformant, and no 500 or 503. So did a run against a site that the 11.5.1 image had made and been tested on, after the new image took over its volumes: Drupal's updates ran without an error, and the storage and the signing key stayed. So did 3 runs of the pinned version, built from GitHub, each with a new site. lws-client's eleven clients all work against it (`interop-all.sh`), as before.
A second or third full run on one site within the hour can end in *cantTell*: lws-drupal takes 60 subscription requests an hour from one agent, and answers 429 to more. That is not new.

**What stays.** Drupal 12.0.1's database cache hides deadlocks as 11.5's does (D-0184), so lws-drupal keeps its own: in a stress test of 25 seconds with 12 writers, 1,315 of 9,533 operations reported as done were lost without it, and none of 6,539 with it.

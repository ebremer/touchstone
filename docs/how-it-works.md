---
title: How it works
nav_order: 3
description: "Touchstone's architecture, what happens during a run, isolation, identities, outcomes and the self-test loop."
---

# How it works
{: .no_toc }

1. TOC
{:toc}

## The pieces

Touchstone is a Java 21 Maven project with seven modules, plus the data they operate on.

| Path | What it holds |
|---|---|
| `harness-core` | The engine: catalog loading, the definitions loader and lint, the engine that runs them, identities and credentials, and every report writer. It has no Spring dependency, so every front end can use it. |
| `harness-fixtures` | Servers Touchstone controls: the reference LWS server, the reference authorization server, and broken twins of both; and a scripted reference client with broken twins of its own, for the client rules, and the reference adapter that drives them. |
| `harness-clients` | The client-session service, for testing LWS clients: each session is a reference storage and authorization server of its own, with every request recorded and judged against the client rules ([CLIENT-TESTING.md]({% include src.html path="CLIENT-TESTING.md" %})). |
| `harness-driver` | The client driver: it drives an LWS client through a client session, through an adapter its developers write to [`touchstone-driver/1`]({% include src.html path="driver/PROTOCOL.md" %}) ([Let Touchstone drive your client](testing-a-client.md#let-touchstone-drive-your-client)). |
| `harness-traces` | Sends what the other modules describe of their work as OpenTelemetry [traces](traces.md), when whoever starts them asks for it. |
| `harness-cli` | The `touchstone` command (`run`, `coverage`, `diff`, `drive`, `driver check`), built as one runnable jar. |
| `harness-mcp` | A Model Context Protocol server over the same engine, for AI agents; started on stdio, it also drives registered clients. |
| `catalog/` | The requirements catalog: one Turtle file per specification document. |
| `driver/` | The driver protocol and its schema, starter kits for adapters in ten languages, and the adapters Touchstone keeps for clients (Factoidal's and SAI-JS's). |
| `definitions/` | The tests: [YAML-LD definitions](definitions.md), format 0.28.0, and the contract that says how to run them; and the client rules, judged by client sessions ([`OBSERVATION.md`]({% include src.html path="definitions/OBSERVATION.md" %})). |
| `tools/` | Python and Node scripts that check the definitions, extract clauses from a draft, and detect drift. |
| `targets.yaml` | The registry of servers Touchstone is allowed to test. |

## One engine, three front ends

The command line, CI and the MCP server are three ways into the same engine. None of
them has its own execution logic, so a test behaves the same way whichever one runs it.

```mermaid
flowchart LR
    subgraph inputs[Inputs]
        CAT[catalog/*.ttl]
        DEF[definitions/lws10/**/*.yamlld]
        REG[targets.yaml]
    end
    subgraph fronts[Front ends]
        CLI[touchstone CLI]
        CI[Docker image and GitHub Action]
        MCP[MCP server]
    end
    CORE[harness-core engine]
    SUT[(LWS server under test and its authorization server)]
    FIX[Fixture host]
    OUT[Report bundle in runs/]
    CI --> CLI
    CLI --> CORE
    MCP --> CORE
    CAT --> CORE
    DEF --> CORE
    REG --> CORE
    CORE -->|HTTP| SUT
    CORE --- FIX
    SUT -.->|dereferences| FIX
    CORE --> OUT
```

## Anatomy of a run

The contract for every step below is
[`definitions/EXECUTION.md`]({% include src.html path="definitions/EXECUTION.md" %}).

```mermaid
sequenceDiagram
    participant F as Front end
    participant E as Engine
    participant S as Server under test
    F->>E: run target id and selection
    E->>E: load, validate, expand and lint the definitions
    opt target registered by its storage
        E->>S: GET storage URL (Accept application/cid)
        S-->>E: 200 storage description
        E->>E: base URL = serviceEndpoint of the StorageRoot service
    end
    E->>S: POST base URL as alice (create run root)
    S-->>E: 201 Location
    par each test, up to 16 at once
        E->>S: POST run root as alice (create test container)
        S-->>E: 201 Location
        E->>S: create prerequisites, grant access
        loop each step, in order
            E->>S: request built from templates, as the step's identity
            S-->>E: response
            E->>E: check expectations in order, capture values
        end
        E->>S: DELETE what the test created
    end
    E->>S: DELETE run root (Depth infinity, If-Match)
    E->>F: results and report bundle
```

1. **Load and check.** Every definition is parsed as YAML 1.2, validated against the JSON
   Schema, expanded as JSON-LD in safe mode, and linted: names unique, variables bound,
   identities known, no example hosts, and every requirement IRI in the catalog. Any
   failure stops the run with exit code `2` before a request is sent.
2. **Resolve the target.** The target id is looked up in `targets.yaml`. The URL comes
   only from there.
3. **Find the storage root,** for a target registered by its storage URL rather than a base
   URL. The engine starts where a client that knows only the storage starts: it GETs the
   storage description (`Accept: application/cid, application/lws+cid;q=0.5`, anonymously, then as alice if that
   draws a 401) and takes the `serviceEndpoint` of its `StorageRoot` service as the base URL.
   Without one there is no run (exit code `2`).
4. **Create the run root.** The engine POSTs to the target's base URL as alice, with
   `Link: <https://www.w3.org/ns/lws#Container>; rel="type"`. Every test works inside this
   container. If it cannot be created, there is no run and no verdict (exit code `2`).
5. **Run the tests,** in parallel on virtual threads, 16 at a time unless the target sets
   `parallelism`. For each test the engine:
   - makes it inapplicable, without sending anything, if the target lacks a capability
     the test or one of its identities requires;
   - creates the test's own container, `${test.container}`;
   - creates its prerequisites and grants the access they declare;
   - runs its steps in order: fills in the templates, adds the identity's credentials,
     sends the request (no redirects, a 30-second timeout, and no retries unless the
     server refuses it for now with 429 or 503 and a `Retry-After`), and checks the
     expectations in the order the contract fixes;
   - stops at the first failed expectation: `failed`, or `inapplicable` in a precondition
     step.
6. **Clean up.** Each test deletes what it created, grants included, then its container.
   The run root goes last, with `Depth: infinity` and `If-Match`; when a server refuses a
   recursive delete (a MAY), the engine deletes bottom-up. Cleanup never changes an
   outcome; a warning names anything left behind.
7. **Report.** Results are written, in the order the tests were selected, as a
   [report bundle](reports.md).

A run that was given an OTLP endpoint also describes all of this as it goes, as an OpenTelemetry
[trace](traces.md): the run, its tests, their steps and every request. Without one, the engine records none of it.

## Isolation

- **No test depends on another.** There is no ordering between tests, and a test never
  reads anything another test created.
- **Each test owns a container.** A test creates what it needs inside
  `${test.container}`, so parallel tests cannot collide.
- **Steps are sequential.** Inside a test, steps run in order and pass values forward
  with `capture`, for example the `Location` of a resource the test just created, or, for a URL
  that a header or a JSON body may give as a relative reference, with `captureIri`.
- **No retries.** A server that fails intermittently has a real defect, and Touchstone
  reports it as one. The exception is a server that says it is limiting requests, or briefly
  unavailable: a 429 or 503 with a `Retry-After` of at most 30 s is waited out, at most three
  times, and one that is not ends the test `cantTell`, since the server never answered the
  request ([429 and 503](troubleshooting.md#the-server-answered-429-or-503)). And a 401 that
  names another realm than the token is for gets one more try, with a token for that realm
  ([Authentication](auth.md#a-service-in-a-realm-of-its-own)).

## Identities

Definitions never contain credentials. They name identities from
`definitions/lws10/identities.yamlld`: `anonymous`, `alice` (the storage owner, and the
default), `bob`, fault identities such as `alice-expired`, and the subject credentials of
the authentication suites. A step acts as its own `as`, else the test's, else alice.

Where alice's and bob's access tokens come from depends on the target:

1. **Minted by the harness,** when the target declares `HarnessIssuedTokens` and gives the
   authorization server's signing key.
2. **Exchanged** at the authorization server, when the target gives the identity a
   did:key: the engine presents a CID-suite credential for that DID subject.
3. **Static,** from `token.<name>` or the environment variable `TOUCHSTONE_TOKEN_<NAME>`.
4. **None,** on a target that does not enforce authentication.

A fault identity is its basis with one defect. The signature faults (a corrupted
signature, `alg: none`, an unknown key, HS256 keyed with the public key) are derived from any
real token; the others need the signing key. [Authentication](auth.md) and [Targets and credentials](targets.md) cover
the details.

## Capabilities

Some things a server cannot reveal about itself: whether it enforces authentication at
all, whether the harness holds its authorization server's key, whether it can reach the
harness's fixture host, whether it trusts the harness's SAML identity provider. A target
declares these as capabilities (`Authentication`, `HarnessIssuedTokens`,
`ReachableFixtures`, `SamlTrust`), and a test that needs one the target lacks is
inapplicable. An optional feature the server can reveal, such as an access grant service,
is discovered instead, and its absence makes the tests that need it inapplicable too.

## Outcomes

| Outcome | Meaning | EARL outcome |
|---|---|---|
| `passed` | Every step passed. | `earl:passed` |
| `failed` | An expectation failed outside a precondition. This is a finding about the server, even when the same response also left a value uncaptured: a refused create has no `Location`, and the refusal is the finding. | `earl:failed` |
| `inapplicable` | A capability, identity, service or precondition the test needs is absent. | `earl:inapplicable` |
| `cantTell` | The harness could not decide: a transport error, a timeout, a delivery or a grant that did not come in the time it waits, a failed prerequisite, a 429 or 503 that waiting did not get past, or a variable that could not be resolved for any other reason. | `earl:cantTell` |

Each test has one level, and only MUST tests decide conformance. [Reports and
verdicts](reports.md) explains how outcomes become a verdict.

## Reference servers and the self-test loop

A test suite needs testing too. Touchstone checks that each test passes against a server
that does the right thing, and fails against one that does not. `harness-fixtures`
provides both.

- **`RefLwsServer`** is an in-memory LWS server on embedded Jetty that follows the 19
  October 2026 Working Draft: containers, data resources, conditional requests, byte
  ranges, linksets, moves, the storage description, protected resource metadata, access
  grants, access requests and webhook notifications. It has
  three modes:
  - `OPEN`: no authentication;
  - `SECURED`: validates access tokens against the reference authorization server, answers
    `401` with a challenge for a missing or invalid token and `403` for a valid agent
    without access, and honours grants;
  - `BROKEN`: claims to protect resources but never challenges or refuses.

  It can also set traps: behaviour the drafts allow but a client must not assume away. Page
  and linkset URLs are opaque, resource URLs do not nest under their container's, binary
  resources refuse PUT, a PUT never makes a combined update, decoys in the root, one linking
  its challenge to a storage on another origin, one naming metadata for another resource and, on a
  service with a second origin, one naming metadata on that origin, only data resources move, and the index lags
  behind writes. Client sessions set them all; the server self-test sets them once, to
  prove they are legal. Other legal choices can be set one at a time: moves that give a
  resource a new identifier and leave a 301 behind, longer pages, batched notifications, a
  type search that also takes SPARQL, and sixteen more (`Choice`), such as refusing a create that
  names a linkset of the client's own, where the reference ignores the link.

  It can be broken on purpose, too. Each of its 183 defects (`Defect`) is one thing the drafts
  forbid, such as ignoring a stale `If-Match`, never listing what was created, or deleting
  half of a container when the agent may delete only half. With one defect injected, it is a
  broken twin.
- **`RefAuthorizationServer`** publishes RFC 8414 metadata and a JWKS, and exchanges
  CID (HTTPS and did:key subjects), OpenID Connect and SAML subject tokens for access
  tokens (RFC 8693), validating each the way its suite says. Its broken twin exchanges anything,
  and 14 more defects each break one thing, such as minting tokens for the wrong audience.
- **`ReferenceScenario`** wires them together and says how the harness is configured for
  them.

`./mvnw verify` runs the loop in `DefinitionsSelfTest`:

- against the secured deployment, all 291 definitions run, and every one passes except ten
  that are inapplicable: the single-page pagination test, because the reference splits that
  container into pages; the two move tests for a storage that moves less than the reference,
  which moves data resources and containers and keeps their URIs; the five for a storage
  that gives moved resources new URIs; the one for a storage that batches notifications; and the one for a storage that
  exposes metadata in its listings;
- against the same deployment with every trap set, the same holds, except that the two tests that
  need a combined update, which one trap takes away, and the move tests that need containers
  to move or URIs to be kept are inapplicable: a MUST definition that failed there would assume
  something the drafts leave open. One SHOULD fails, and the run is still conformant: the trap
  that moves only data resources does not say whether it keeps their URIs;
- against a deployment that gives moved resources new URIs, every definition passes except the
  ones that need URIs kept, and the SHOULD that they be kept fails; against one that batches notifications, every one passes that passes
  against the secured deployment, and the batching test too; against one with eight-member pages,
  the single-page pagination test passes;
- against an open storage, which moves nothing, exactly the tests that need authentication,
  the fixture host or a MoveResource capability are inapplicable, as is the single-page
  pagination test;
- against the broken authorization server, 30 of the 31 negative tests of the three
  authentication suites fail, and so does the unknown-storage test;
- against the broken storage, its 32 access-control tests fail;
- against a storage that leaks notifications, the two delivery-authorization tests and the
  signature test fail.

`BrokenTwinsSelfTest` covers the rest. Each of its 200 twins is the reference with one defect, or
a legal variant of it that does not do what a SHOULD asks, and the definitions aimed at that defect must fail against it. They run 24 twins at a time, in
about 70 seconds. The test also checks that every server definition is aimed at by some twin, here
or above, so a new definition needs a twin that fails it. Why each twin failed each definition is
written to `harness-fixtures/target/broken-twins.txt`.

`LegalChoicesSelfTest` is its opposite. It runs the definitions against a storage and an
authorization server that do what the drafts allow and the reference does not, one choice at a
time and then, against every definition, together, and no MUST definition may fail. A twin shows that a definition catches
what is forbidden; this shows that it lets through what is allowed.

`CredentialsSelfTest` runs some of them as they run against a server whose authorization server's key the harness
does not have: with tokens it exchanges a did:key credential for, and with static ones.

`ClientRulesSelfTest` does the same for the client rules. In client sessions of their own,
`RefLwsClient`, a scripted client that does what the rules ask and starts every task, passes all
60. Each of its 61 broken twins gets one thing wrong and fails exactly the rules aimed at it.
`DriverSelfTest` drives the same client and twins through the reference adapter, with the same
result.

Each broken twin fails exactly the tests that exist to catch it, which is what shows those
tests can fail.

## Tracking the draft

The catalog records, for every requirement, the dated Working Draft it came from and a
hash of the clause's exact text. `tools/extractor/check_drift.py` re-extracts a newer
draft and fails when a catalogued clause has changed or disappeared, so a moved
specification shows up as a failing check rather than as silently stale tests. See
[Requirements catalog](catalog.md).

## JSON-LD contexts are never fetched

The engine expands the definitions with their own two contexts, and parses JSON-LD
responses, when it compares negotiated representations, with an offline document loader.
The response contexts Touchstone understands are bundled with it: the LWS context, as the
Working Group publishes it with the draft's vocabulary, unmodified, and the CID context. A response that names any other context
cannot be parsed rather than triggering a network fetch. The context IRI comes from the
server's response, which is untrusted input. And `https://www.w3.org/ns/lws/v1` is not yet
published, so a verdict must not depend on fetching it.

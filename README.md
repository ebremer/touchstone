# Touchstone

Conformance test harness for the W3C **Linked Web Storage (LWS)** protocol family.
Touchstone plays the client role against an LWS server (the system under test):
it fires HTTP requests and asserts on responses, and it runs controlled identity
fixtures (a throwaway OpenID Provider, a SAML identity provider, self-signed key material,
hosted agent identity documents) so credential failure paths can be tested
deterministically.

**Status: Phases 0–6 complete, running the YAML-LD definitions; for clients, phases C0–C8 of
[CLIENT-TESTING.md](CLIENT-TESTING.md) are built, all but C6's pilot.** The tests are 285
YAML-LD definitions (`definitions/`, format 0.27.0, D-0175; 0.24.0 and 0.17.0 to 0.22.0 await review, DECISIONS.md) that mirror
and extend the LWS test group's JSON-LD suite, follow the specifications as of **18 December
2026** (the 18 December core Working Draft, the LWS OAuth Profile, and the access requests
and grants and their ODRL profile), and cover
the core protocol, the OAuth profile, access requests and grants, all three current authentication suites (OpenID
Connect, CID with HTTPS and did:key subjects, SAML), the webhook notification suite and the
search and type index services end to end. The engine that runs them implements
`definitions/EXECUTION.md` (D-0054); the YAML manifests it replaced are retired (D-0055).
Every build runs all 285 against a reference deployment, a storage server and an
authorization server, and against broken twins of both: every definition fails against
at least one twin that gets wrong what it tests (D-0117). Touchstone ships as a **Docker
image + GitHub Action**, so a third-party LWS server gets a conformance report by adding
one workflow file (`docs/distribution.md`). The LWS server implementations it is run
against are in **`targetservers/`**, each built from source into a container, and one
script tests them all on one machine with nothing but Docker (D-0094 to D-0096). The
**requirements catalog** spans all four current spec modules, the LWS OAuth Profile, the
webhook notification suite, the search and type index services and the access requests and grants
(349 requirements, drift-hashed), baselined on the 18 December 2026 core Working Draft, the 3
December 2026 OpenID Connect Working Draft, the 16 November 2026 CID and SAML suites, and the
editor's drafts as of 18 December 2026 (D-0057, D-0086, D-0100, D-0111, D-0115, D-0127, D-0130, D-0133).

Touchstone tests **LWS clients** too. A client session plays every server a client talks to,
and judges each request the client sends against 60 client rules. A person or the client's own
tests drive the client, or `touchstone drive` does, through an adapter that speaks
`touchstone-driver/1` (D-0103 to D-0108).

Three consumers, CLI, CI and MCP, over one engine: templates and derived variables,
prerequisites and access grants, RFC 8288 links and RFC 9110 challenges, JSON pointer,
JWT and content-negotiation expectations, per-test isolation, EARL + HTML + Markdown + PDF
+ JSON + JUnit reports with run diff, OpenTelemetry traces over OTLP
([docs/traces.md](docs/traces.md)), and a Spring AI **MCP server** (streamable HTTP +
stdio) exposing the harness as tools. On stdio it also drives a client, for a client developer
working with an AI agent ([docs/mcp-client-development.md](docs/mcp-client-development.md)).

Read `DESIGN.md` (build brief and decision record), `DECISIONS.md` (deviation log),
and `CLAUDE.md` (session ground rules) before working on this repo.

## Modules

| Path | What |
|---|---|
| `harness-core` | catalog, the definitions loader and lint, the engine, identities and credentials, reporting — no Spring |
| `harness-fixtures` | reference LWS server (open/secured/broken), reference authorization server (and its broken twin), the reference deployment the self-test loop runs against |
| `harness-clients` | client-session service for testing LWS clients ([CLIENT-TESTING.md](CLIENT-TESTING.md)): a reference storage and authorization server per session, every request recorded; `java -jar harness-clients/target/touchstone-clients.jar` |
| `harness-driver` | the client driver ([harness-driver/README.md](harness-driver/README.md)): drives an LWS client through a client session, through an adapter that speaks `touchstone-driver/1` ([driver/PROTOCOL.md](driver/PROTOCOL.md)) — no Spring |
| `harness-traces` | sends runs, drives and client sessions as OpenTelemetry traces over OTLP ([docs/traces.md](docs/traces.md)); the other modules only describe them, through `opentelemetry-api` |
| `harness-cli` | picocli front end (`run`, `coverage`, `diff`, `drive`, `driver check`) |
| `harness-mcp` | Spring AI MCP server over the core engine, with read-only tools over a client session; on stdio, also the tools that drive a client |
| `catalog/` | requirements catalog (Turtle), 9 spec modules, versioned per spec draft |
| `driver/` | the driver protocol `touchstone-driver/1` and its schema, starter kits for adapters in ten languages (`kits/`) and the failing clients that test them (`kit-tests/`), and the adapters Touchstone keeps for clients (`adapters/`: Factoidal's and SAI-JS's) |
| `adapters.yaml` | the registered client adapters and client-session services that `touchstone drive` and the MCP driving tools may use |
| `definitions/` | the tests: YAML-LD definitions (format 0.27.0), their execution contract and schema, and the client rules (`lws10/clients/`, `OBSERVATION.md`); mirror and extend lws-test-suite, and export to its JSON-LD (D-0047, D-0051, D-0053) |
| `tools/` | catalog extraction and spec-drift tooling (`extractor/`); checks and generators for `definitions/` (`definitions/`); the driver protocol's schema generator and checks (`driver/`) |
| `targetservers/` | the LWS server implementations Touchstone is run against, each built from source into a container behind one router; `run-all.sh`, which tests them all, and `interop-all.sh`, which tests every lws-client against every one ([targetservers/README.md](targetservers/README.md)) |
| `FEEDBACK.md` | errors and gaps found in the LWS drafts themselves, for the working group |
| `docs/` | documentation site, published with GitHub Pages (Jekyll, just-the-docs): usage, architecture, CLI, reports, MCP, test authoring and distribution |

## Build

```
./mvnw -B verify
java -jar harness-cli/target/touchstone.jar --version
```

Requires JDK 21+.

## Run the conformance suite locally

```
./mvnw -q clean install -DskipTests                     # once, so -pl invocations resolve siblings
./mvnw -q -pl harness-fixtures exec:java -Dexec.args=4711   # terminal 1: reference LWS server
java -jar harness-cli/target/touchstone.jar run --target ref
java -jar harness-cli/target/touchstone.jar coverage
```

Against the open reference server the authentication tests are inapplicable. To run every
definition, start the secured reference deployment instead (`SecuredRefScenarioMain`; see
`docs/getting-started.md`).

Targets are pre-registered in `targets.yaml` (DESIGN.md §7.1) — commands accept
only target ids, never URLs.

## Run it against every known LWS server

With Docker (and its compose plugin) and nothing else, no JDK needed:

```
targetservers/run-all.sh                # or: targetservers/run-all.sh css lwsd
```

It builds the harness and every server implementation in `targetservers/` (Halcyon,
lws-server, sparq-lws-core, the Community Solid Server, lws-drupal, lwsd, Factoidal and SAI-JS) from source,
starts them on a private Docker network with keys and a fixture host made for the run, tests
each, and writes the reports, `summary.md` and a requirements matrix to
`targetservers/runs/<UTC time>/`. See `targetservers/README.md`.

`targetservers/interop-all.sh` does the same for clients: it drives each of the eleven
[lws-client](https://github.com/ebremer/lws-client) libraries through one scenario against
each of those servers, and writes which combinations work (D-0097).

## Test an LWS client

```
java -jar harness-clients/target/touchstone-clients.jar --port 18090 \
    --definitions definitions --catalog catalog --allow-private-inboxes   # terminal 1: a local client-session service
java -jar harness-cli/target/touchstone.jar driver check -- node adapter.mjs   # does an adapter speak touchstone-driver/1?
java -jar harness-cli/target/touchstone.jar drive --client my-client          # drive a client registered in adapters.yaml
```

A session's page and API let a person, or the client's own tests, drive the client instead
([harness-clients/README.md](harness-clients/README.md)). An adapter starts from a kit in
`driver/kits/`. The local service is plain http, which the protocol leaves to the client: lws-client's
adapters allow it when their environment sets `LWS_DRIVER_INSECURE_HTTP=1`, which an `adapters.yaml`
entry gives with `environment:`. An AI agent drives a client through the MCP server's stdio profile
([docs/mcp-client-development.md](docs/mcp-client-development.md)).

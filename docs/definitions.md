---
title: YAML-LD definitions
nav_order: 12
description: "The YAML-LD test format: it mirrors and extends the LWS test group's JSON-LD suite and is designed to be contributed back."
---

# YAML-LD test definitions
{: .no_toc }

{: .important }
**Format version 0.18.0 (2026-12-01), proposed and awaiting review, as is 0.17.0 of the same day; 0.16.0 was frozen at Gate D on 2026-10-29; 0.15.0 and 0.14.0 await review; 0.11.0 was frozen on 2026-10-05.** These are the tests `touchstone run`
executes; 0.8.0 added client rules, which client sessions judge instead (`definitions/OBSERVATION.md`), and 0.16.0 gave them a `drive`, the steps Touchstone's client driver runs so a rule is tried (section 12 there). 0.17.0 follows the drafts of 30 November 2026, whose containers are JSON-LD in the LWS profile, by letting `rdfIsomorphicWith` name a media type with its profile. 0.18.0 names the media types the LWS drafts define, `${media.lws}`, `${media.storageDescription}` and `${media.typeQuery}`, so a draft that renames one changes one row of the execution contract rather than the tests. The engine that runs them implements the format's execution contract, and all 221
run against the reference deployment in every build.

1. TOC
{:toc}

## Why a second format

The LWS test group is building `lws-contrib/lws-test-suite`, a suite of JSON-LD test
manifests intended to become the authoritative LWS test suite. Touchstone's definitions
serve that effort in three ways:

1. **They mirror it.** Each of its 27 tests has a counterpart. Where one of its tests
   contradicts the current draft, the counterpart follows the draft. For example, DELETE
   expects `204`, discovery uses `rel="https://www.w3.org/ns/lws#storage"` and
   `application/cid`, and a container is read as JSON-LD in the LWS profile.
2. **They go further.** There are 284 definitions (207 MUST, 59 SHOULD, 18 MAY). They cover
   storage discovery, containers, data resources, conditional requests, linksets, moving
   resources between containers, pagination,
   the access-token negative matrix, the authorization server, access grants, notification
   discovery and the webhook notification suite, the search and type index services, and the
   OpenID Connect, CID and SAML suites. The CID tests cover HTTPS and
   did:key subjects; W3C discontinued the separate did:key suite on 29 September 2026.
3. **They can be contributed back.** YAML-LD is JSON-LD written in YAML, so converting a
   definition to JSON-LD is mechanical and loses nothing. Nothing has been contributed
   yet; that will be a separate, deliberate step.

## Layout

```text
definitions/
  README.md                 why the definitions exist, authoring rules, validation, export
  EXECUTION.md              the contract an engine must implement
  OBSERVATION.md            the contract for judging client rules, and for driving them
  COVERAGE.md               mapping to lws-test-suite and to the retired manifests, test by test
  COMPARISON.md             this format against lws-test-suite's, and why it is stronger
  schema/
    definitions.schema.json JSON Schema (2020-12) for manifests and the identity registry
  lws10/                    laid out like lws-test-suite's lws10/, so export is file for file
    context.jsonld          the JSON-LD context, proposed as lws-test-suite's successor
    touchstone.jsonld       Touchstone-only terms (catalog links, traceability), dropped on export
    vocab.yamlld            RDFS definitions of every term
    identities.yamlld       abstract identities and how their credentials are made
    manifest.yamlld         the root manifest, which includes the modules below
    core/                   discovery, containers, data_resources, conditional_requests, linksets,
                            moving, pagination, storage_authorization, authorization_server,
                            notifications
    auth/                   oidc, cid, saml
    access/                 access requests and grants; odrl/, the ODRL Access Profile
    index/                  the search and type index services
    notifications/webhook/  the webhook notification suite
    clients/                client rules, which client sessions judge
    fixtures/               request and expected-body files
```

## A definition

A test that is one exchange is written as one, the way lws-test-suite writes its tests:

```yaml
  - id: "#getContainer-private-unauthorized"
    type: NegativeTest
    name: getContainer-private-unauthorized
    level: MUST
    source: [https://w3c.github.io/lws-protocol/lws10-oauth/#authorization-server-discovery]
    traits: [Get, Container, Private, Authn]
    requires: [Authentication]
    as: anonymous
    request:
      method: GET
      url: "${test.container}"
    response:
      statusCode: 401
      authenticationChallenge:
        wwwAuthenticate: Bearer
        params:
          - paramName: resource_metadata
            matches: '^https?://'
            sameOrigin: "${test.container}"
```

What a test needs but does not examine is declared, and the engine creates it. A flow of
several exchanges uses `steps`:

```yaml
  - id: "#deleteDataResource"
    type: ValidationTest
    level: MUST
    ...
    prereqs:
      hierarchy:
        - dataResource: created          # the server picks the URI; it becomes ${created}
          contentType: text/plain
          body: short-lived resource
    steps:
      - label: delete it
        request: {method: DELETE, url: "${created}", ifMatch: current}
        response: {statusCode: 204}
      - label: it is gone
        request: {method: GET, url: "${created}"}
        response: {statusCode: [404, 410]}
```

A prerequisite can also carry access, such as `authorization: {read: [anonymous]}`, which the
engine grants through the storage's access grant service.

The terms are lws-test-suite's wherever their meaning is the same: `request`,
`response`, `method`, `url`, `contentType`, `statusCode`, `linkHeaders`,
`authenticationChallenge`, `prereqs`, `hierarchy`, `authorization`, `traits`, `status`,
`source`, and others. The additions are the ones its reviewers asked for, or that its tests
needed but could not express:

- ordered `steps` with captured values, for tests that need more than one exchange;
- templates such as `${test.container}` in place of fixed hosts and paths;
- explicit matching: JSON pointers with `some`/`every`/`none`, parsed authentication
  challenges, content-negotiation equivalence, and JWT claims;
- exactly one `level` per test, so a SHOULD check can never decide conformance;
- `precondition` steps and `requires`, so an optional feature is recorded as
  inapplicable instead of failed;
- abstract identities instead of embedded credentials.

## Compared with lws-test-suite

Format 0.2.0 merges lws-test-suite's design into this one. It keeps that suite's
vocabulary, its one-request tests and its declared prerequisites. It fixes what stops those
tests running against a real server or makes them contradict the draft. Measured on
lws-test-suite's current files:

| lws-test-suite today | The merged format |
|---|---|
| 21 of 27 tests name example hosts such as `storage.example`, and 13 share the path `/alice/notes/` | Every server-chosen URL is a variable; each test has its own container; the checks reject example hosts |
| Access modes `write`, `append` and `control`, which the LWS draft does not define; `Role-Authenticated` cannot be expressed in the draft | The draft's four actions; grants to identities, carried out through the access grant service |
| No rules for comparing content types, links, bodies or challenges | Every comparison defined, with challenges parsed per RFC 9110 |
| One request per test, so no test can check a delete took effect | One request when that suffices, `steps` for flows |
| 7 tests carry credential placeholders like `<expired-token>` | Named identities whose valid and broken credentials the harness makes |
| No test declares a level; every `source` is an undated editor's draft | One level per test; dated sources whose anchors are checked |
| A nonexistent `mf:` namespace, an `@vocab` fallback, `Location` resolved against the manifest | Real namespaces, no fallback, strict JSON-LD; `Location` captured |
| No validation; its YAML and JSON-LD copies disagree | Six automated checks, negative controls, and an export trial |

The full comparison, with both formats side by side and what would change in
lws-test-suite's files, is [COMPARISON.md]({% include src.html path="definitions/COMPARISON.md" %}).

## How Touchstone runs them

The engine in `harness-core` implements
[`definitions/EXECUTION.md`]({% include src.html path="definitions/EXECUTION.md" %}): it
loads, validates, expands and lints the definitions, then runs them with the identities,
prerequisites and expectations the contract defines. The CLI, the MCP server, the Docker
image and the GitHub Action all run the definitions through it. [How it
works](how-it-works.md) follows a run step by step.

Every build runs all 284 against the reference deployment, where 274 pass and ten are
inapplicable: the single-page pagination test (the reference splits that container into
pages), the two move tests for a storage that moves fewer kinds of resource than the
reference does, the five for a storage that gives moved resources new URIs, the one for a
storage that batches notifications, and the one for a storage that exposes metadata in its listings. Other
deployments run those instead. Every test is aimed at by at least one broken twin, the
reference with one defect or a legal variant of it that does not do what a SHOULD asks, and
fails against it. Other variants do what the drafts allow and the reference does not, and no
MUST test may fail against those.

The definitions replaced the YAML test manifests Touchstone ran before, which followed the
21 August 2026 draft. 30 of those 33 tests have a successor among the definitions. The
other three have none: `core/put-unconditional-428` tested a requirement the September draft
removed, `core/create-in-missing-container-404` one that the 9 November draft left without a
keyword, and `core/patch-merge-patch-baseline` the JSON Merge Patch baseline that the 5 October
draft replaced with JSON Patch. [COVERAGE.md]({% include src.html path="definitions/COVERAGE.md" %}), table 2,
maps each to its successor.

## Validating the definitions

The definitions are data, so they are checked as data:

1. YAML 1.2 Core Schema parsing, which YAML-LD requires, plus a check that a YAML 1.1
   reading gives the same result;
2. JSON Schema validation against `schema/definitions.schema.json`, in strict mode;
3. JSON-LD `toRDF` of every document with an offline loader, in safe mode, so a dropped
   term is an error;
4. a lint: names are unique, variables are bound, identities exist, catalog IRIs exist,
   `source` anchors resolve, fixtures exist, no executable value names an example host, and
   no media type the LWS drafts define is written out where its `${media.*}` variable belongs;
5. the vocabulary defines exactly the context's terms;
6. `COVERAGE.md` regenerates without changes.

All six pass for version 0.18.0, as does the JSON-LD export trial below. One command runs
them all, and CI runs it on every push and pull request; it also checks the driver protocol's
schema and the starter kits. The engine applies the same
checks, bar the anchor and lws-test-suite ones, before every run:

```sh
cd tools/definitions && npm ci && pip install -r requirements.txt
python check.py              # add --write to regenerate vocab.yamlld, COVERAGE.md and the driver protocol's schema
```

See [tools/definitions/README.md]({% include src.html path="tools/definitions/README.md" %})
for what each check does, and for the lws-test-suite checkout that two of them read.

## Exporting to JSON-LD

Export is mechanical:

1. Parse each `.yamlld` file.
2. Remove `touchstone.jsonld` from every `@context`, together with the four keys it
   defines: `requirements`, `mirrors`, `supersedes` and `note`.
3. Rewrite every `include` from `.yamlld` to `.jsonld`.
4. Write each document as JSON, at the same relative path, with a `.jsonld` extension.

The result must convert to RDF using only `context.jsonld`. Its graph must equal the
YAML-LD graph minus the Touchstone-only triples. The export trial, which `check.py` runs,
produces identical canonical RDF for every document.

## Read more

- [definitions/COMPARISON.md]({% include src.html path="definitions/COMPARISON.md" %}): the
  format against lws-test-suite's, side by side, with the evidence
- [definitions/README.md]({% include src.html path="definitions/README.md" %}): authoring
  rules, open questions for the working group, and what is not defined yet
- [definitions/EXECUTION.md]({% include src.html path="definitions/EXECUTION.md" %}): the
  engine contract, covering variables, matching, identities, outcomes and reporting
- [definitions/COVERAGE.md]({% include src.html path="definitions/COVERAGE.md" %}): every
  test, mapped to lws-test-suite and to the manifests it replaced
- [The definitions tree]({% include src.html path="definitions" kind="tree" %}) on GitHub

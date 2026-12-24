# LWS test definitions (YAML-LD)

**Status: format version 0.29.0 (2026-12-24, DECISIONS.md D-0180), approved by Erich;
0.28.0 (D-0178), the same day, was too;
0.27.0 (D-0175), the same day, was too;
0.26.0 (D-0173), the same day, was too;
0.25.0 (2026-12-23, D-0169) was too;
he approved 0.24.0 (D-0166), 0.17.0 to 0.22.0 (D-0115, D-0116, D-0122, D-0128, D-0130, D-0133),
0.15.0 (D-0101) and 0.14.0 (D-0100) on 2026-12-24 (D-0177); 0.23.0 (D-0163) was approved the day
before; 0.16.0 (D-0104, D-0105) was frozen at Gate D, and 0.11.0 on 2026-10-05 (D-0083).** The
context, vocabulary, schema and `EXECUTION.md` are fixed: changing any of them bumps the
schema `$id` (see "Format version"). The tests themselves are content, not format, and
every test is `status: Proposed`.

0.2.0 (D-0053) merged this format with the best of lws-test-suite's own; 0.3.0 changed
only how a did:key subject's credential is made, since W3C discontinued the did:key suite;
0.4.0 added what testing notification delivery needs (a polled step, a per-test inbox); 0.5.0
records delivery signatures and admits editor's-draft sources; 0.6.0 adds the QUERY method and Link headers on prerequisites; 0.7.0 lets a test script
its inbox's answers; 0.8.0 adds client rules, which judge the requests an LWS client sends
(`OBSERVATION.md`); 0.9.0 gives client rules tasks and faults; 0.10.0 lets them judge a
client's token requests and credentials; 0.11.0, the notifications its inbox receives; 0.12.0, the
SAML assertions it presents; 0.13.0 gives the documents a run mints URLs of the run's own; 0.14.0
follows the 19 October 2026 drafts, whose 401s name protected resource metadata (RFC 9728) and
whose containers can be asked for in the LWS profile, which is RDF isomorphic to
application/lws+json; 0.15.0 calls an agent's identifier `cidUrl`, its LWS name, where the
earlier formats said `webid`; 0.16.0 gives a client rule a `drive`, the steps Touchstone's client
driver runs so the rule is tried (`OBSERVATION.md` section 12); 0.17.0 follows the drafts of 30
November 2026, whose containers are JSON-LD in the LWS profile, by letting `rdfIsomorphicWith`
name a media type with its profile; 0.18.0 names the media types the LWS drafts define,
`${media.lws}` and its kind, so that a draft renaming one changes one row of `EXECUTION.md`
rather than hundreds of tests. A test that is one
request and one response is written as exactly that, and the state a test needs is
declared in `prereqs` instead of scripted. `COMPARISON.md` sets out, with evidence from
its files, why the merged format is the stronger design.

These are Touchstone's test definitions for the Linked Web Storage Protocol 1.0 and its
three authentication suites (OpenID Connect, SAML 2.0 and Controlled Identifiers), written in [YAML-LD](https://www.w3.org/TR/yaml-ld/). They
exist for three reasons:

1. **Mirror lws-test-suite.** The LWS test group's suite (`lws-contrib/lws-test-suite`) is
   standardizing on JSON-LD test manifests and is meant to become the authoritative suite.
   Every one of its 27 tests has a counterpart here. Where one of its tests contradicts
   the current draft, the counterpart is corrected rather than copied (COVERAGE.md,
   table 1).
2. **Go further than it.** There are 291 definitions against its 27, covering the
   authorization server, access grants, conditional requests, linksets, moving resources
   between containers, byte ranges, pagination, the access-token negative matrix, notifications (discovery and the webhook
   suite), the search and type index services, and the OpenID Connect, CID (HTTPS and
   did:key subjects) and SAML suites.
3. **Flow back as JSON-LD.** YAML-LD is JSON-LD in YAML syntax, so exporting these
   definitions for contribution is a mechanical conversion (see "Export"). Nothing is
   contributed yet; that is a later, deliberate step.

`touchstone run` executes them. Its engine (`harness-core`, D-0054) implements
`EXECUTION.md`, and every build runs all 291 against the reference deployment in
`harness-fixtures` and against its broken twins.

## Layout

```
definitions/
  README.md                 this file
  EXECUTION.md              the contract an engine must implement (variables, matching, outcomes)
  OBSERVATION.md            the contract for judging client rules, and for driving them (section 12)
  COMPARISON.md             this format against lws-test-suite's: what was merged, and why it is stronger
  COVERAGE.md               generated: lws-test-suite and retired-manifest mapping, every test and client rule by module
  schema/
    definitions.schema.json JSON Schema (2020-12) for manifests and the identity registry
  lws10/                    mirrors lws-test-suite's lws10/ tree, so export is file-for-file
    context.jsonld          the test vocabulary's JSON-LD context (proposed for lws-test-suite)
    touchstone.jsonld       touchstone-only terms (catalog links, traceability); dropped on export
    vocab.yamlld            RDFS definitions of every lwst: term
    identities.yamlld       the abstract identities tests name, and how their credentials are made
    manifest.yamlld         root manifest; includes the modules below
    core/                   discovery, containers, data_resources, conditional_requests, linksets,
                            moving, pagination, notifications
    oauth/                  the LWS OAuth Profile: storage_authorization, authorization_server
    auth/                   oidc, cid, saml — one manifest per authentication suite
    access/                 access requests and grants; odrl/, the ODRL Access Profile
    index/                  the search and type index services
    notifications/webhook/  the webhook notification suite
    clients/                client rules (OBSERVATION.md); the root manifest does not include them
    fixtures/               request and expected-body fixtures (byte-exact; .gitattributes keeps LF)
```

Directory and file names use underscores, as lws-test-suite does (its 8fa9cc4: some
frameworks reject hyphens in embedded resource names). Test names keep lws-test-suite's
spelling for mirrored tests and use kebab-case for new ones.

## A test, briefly

A test that is one exchange is written as one: `request` and `response` directly on the
test, which is lws-test-suite's shape.

```yaml
  - id: "#getContainer-private-unauthorized"   # IRI fragment; always "#" + name
    type: NegativeTest                          # the point is a refusal
    name: getContainer-private-unauthorized
    label: An anonymous request for a protected container is refused with 401 and a conforming challenge
    status: Proposed
    level: MUST                 # one level per test; SHOULD/MAY checks get their own test
    source:                     # dated spec snapshot + anchor (or an RFC section)
      - https://w3c.github.io/lws-protocol/lws10-oauth/#authorization-server-discovery
    traits: [Get, Container, Private, Authn]
    requires: [Authentication]  # on an open target the test is inapplicable, not failed
    as: anonymous               # who sends the request; never a credential
    request:
      method: GET
      url: "${test.container}"
      accept: "${media.lws}"
    response:
      statusCode: 401
      authenticationChallenge:  # parsed per RFC 9110: any order, token or quoted values
        wwwAuthenticate: Bearer
        params:
          - paramName: resource_metadata  # RFC 9728: the resource's protected resource metadata
            matches: '^https?://'
            sameOrigin: "${test.container}"
```

What a test needs but does not examine is declared, and the engine creates it (EXECUTION.md
section 4.3). Ordered `steps` are for flows, such as a delete followed by checks of its
effect:

```yaml
  - id: "#deleteDataResource"
    ...
    prereqs:
      hierarchy:
        - dataResource: created        # the server picks the URI; it becomes ${created}
          contentType: text/plain
          body: short-lived resource
          # authorization: {read: [anonymous]} would also make it public, by access grant
    steps:
      - label: delete it
        request: {method: DELETE, url: "${created}", ifMatch: current}
        response: {statusCode: 204}
      - label: it is gone
        request: {method: GET, url: "${created}"}
        response: {statusCode: [404, 410]}
```

The term names are lws-test-suite's wherever their meaning holds: `request`, `response`,
`method`, `url`, `contentType`, `linkHeaders`/`rel`/`href`/`mediaType`,
`otherHeaders`/`headerName`/`headerValue`, `body`/`bodyURL`, `statusCode`,
`authenticationChallenge`/`wwwAuthenticate`/`asUri`/`realm`, `prereqs`/`hierarchy`/
`authorization`, `traits`, `status`, `source`, `name`, `entries` and `include`. Its two
shapes are kept too: the one-exchange test and declared prerequisites. The additions are
what its reviewers asked for (w3c/lws-protocol PR #145) and what its tests needed but
could not say:
- ordered `steps` with `capture`d values;
- a template language;
- explicit matching (`json` pointers with `some`/`every`/`none`, parsed challenges,
  `connegEquivalent`, `jwt`);
- one `level` per test;
- `precondition` steps and `requires` capabilities, so optional features are inapplicable
  rather than failed;
- abstract identities in place of credentials.

## Authoring rules

1. **YAML-LD as the W3C draft defines it.** UTF-8, one YAML document per file, extension
   `.yamlld`. No anchors, aliases, tags or tabs.
2. **The portable subset.** Every file must read identically under the YAML 1.2 Core
   Schema (which YAML-LD requires) and under YAML 1.1 (which many libraries still
   implement). Quote:
   - templates: `"${test.container}"`;
   - `"@context"`, and ids that start with `#`;
   - anything that would otherwise become a number, boolean, null or date: `"0123456789"`,
     `"47"`, `yes`, `on`, `2026-09-21`.

   Put regular expressions in single quotes.
3. **Names.** `id` is `#` + `name`, and `name` is unique across the whole suite.
4. **Levels.** Exactly one `level` per test. A SHOULD or MAY check never sits inside a
   MUST test: a missing `Vary` header must not make a server non-conformant.
5. **Sources.** Every `source` is a dated snapshot URL with an anchor that exists in that
   snapshot, or an RFC section.
6. **Discover, never assume.** Created URIs come from `Location`, linksets from
   `rel="linkset"`, the storage from `rel="…lws#storage"`, and the authorization server
   from the 401 challenge. The draft defines no `Slug`, no `.meta` convention and no
   token endpoint path. A URL that a header or a JSON body gives is captured with
   `captureIri`, since it may be a relative reference (format 0.26.0).
   A member the drafts call a collection may hold one value written bare, so an
   expectation that reads it says `asArray: true` (format 0.27.0).
7. **Isolation.** A test creates what it needs inside `${test.container}` and depends on
   no other test.
8. **Conditional writes.** A write that could meet a server requiring conditional
   requests sends `ifMatch: current`, because the draft lets a server demand one. Send a
   captured tag only once a step has shown that it is strong.
9. **Negative tests prove the refusal.** After the 4xx, the test checks the refused
   request had no effect.
10. **Optional features never fail a server.** A feature the draft makes optional is
    gated with a `precondition` step, a `${service.*}` variable, or `requires`. A
    precondition that applies a test because the storage description lacks something
    first checks that the document is one (`/type` has `Storage`, D-0125).
11. **Catalog citations.** `requirements` cites a catalog IRI only when its clause still
    holds in the snapshot the test's `source` names. Otherwise, add a `note` explaining
    why it is not cited.
12. **One exchange, one request.** A test that sends one request uses `request` and
    `response` directly. `steps` are for flows.
13. **Declare what the test does not examine.** A resource a test needs goes in
    `prereqs`, and the access it needs goes in `authorization`. Create it in a step only
    when creation is the point, in which case the test's `traits` include `Post`. A failed
    step is a finding; a failed prerequisite is not.
14. **No example hosts.** `storage.example` and its kind can never match a live server.
    Executable values use templates and discovered URLs, and the lint rejects the rest.
15. **Name the LWS media types.** A media type the LWS drafts define, such as JSON-LD in the
    LWS profile or a storage description's, is written as its variable (`EXECUTION.md` section
    3): `accept: "${media.lws}"`, never the media type itself. The drafts rename them (the 23
    November 2026 core draft renamed two), and a rename should change one row of that table.
    A value may build on one, as `"image/png, ${media.lws};q=0.1"` does. The lint rejects an
    `accept`, `contentType` or `rdfIsomorphicWith` that writes one out, and warns of a
    response's `contentType: application/ld+json`, the essence of `${media.lws}`. Media types
    other specifications define (`application/json`, `text/turtle` and the like) are written
    as they are, and client rules, which have no variables, write them all out (since 0.18.0).
16. **Declare what the storage must advertise.** A test that applies only where the storage
    description advertises a service or a capability says so in `prereqs.advertises`
    (`EXECUTION.md` section 4.3), not in a precondition step:
    `advertises: {service: [{type: NotificationService, subscriptionType: WebhookSubscription}]}`.
    An item is a type, or a type and one more member's value. The engine reads the description
    once per run, the way such steps read it, and decides before anything is created for the
    test. The lint rejects a precondition step that asks only that much of the description. A
    check it cannot declare (one of two types, an absence, the description's own headers)
    stays a step (since 0.20.0).
17. **A grant is the storage's to refuse, and may take a moment.** No draft has a storage grant
    what it is asked, or says when a grant takes effect. So a step that makes one is a
    `precondition`, or, where making it is the subject, comes after a `prereqs` grant that shows
    the storage makes any; a step that needs the access waits for it with `poll`; and a refusal
    that a grant must leave in place is checked after another grant has been seen to work.
    Every policy has a `uid`, which ODRL requires (D-0174).

## Validating

The definitions are data, so the checks are data checks. `tools/definitions/check.py` runs
them all, and CI runs it on every push and pull request (`tools/definitions/README.md`):
1. YAML 1.2 Core Schema parse, and equivalence with a YAML 1.1 reading (rule 2 above).
2. JSON Schema validation against `schema/definitions.schema.json` in strict mode.
3. JSON-LD `toRDF` of every document with an offline loader, in safe mode, where a
   dropped term is an error.
4. The lint of EXECUTION.md section 2.5:
   - names are unique;
   - each test has steps or the short form, not both;
   - variables are bound, by a prerequisite or an earlier capture;
   - identities exist, and grants name agents other than alice;
   - no executable value names an example host;
   - every `${media.*}` is one of `EXECUTION.md` section 3, and no `accept`, `contentType` or
     `rdfIsomorphicWith` writes one of those media types out (rule 15);
   - catalog IRIs exist and none has drifted;
   - every catalog requirement names the roles it binds, and every test that cites
     requirements cites one binding a server or an authorization server; a negative test
     may instead rest on the clause of the client or identity provider whose message it
     forges (D-0076);
   - `source` anchors resolve;
   - fixtures exist;
   - client rules pass the checks of `OBSERVATION.md` section 2, and their drives those of
     section 12, against the frozen driver protocol.
5. `vocab.yamlld` defines exactly the `lwst:` terms of `context.jsonld`.
6. `COVERAGE.md` regenerates without a diff.
7. Every quotation in a comment was found in the specification it is from (`tools/definitions/quotations.json`).

The same command also checks the driver protocol's schema (`driver/protocol.schema.json`,
D-0104) and that every starter kit names every operation (D-0107).

For 0.2.0 (D-0053) all six passed:
- 16 documents and 5,933 triples;
- 101 tests with no lint errors, and all 20 schema negative controls rejected;
- all 27 lws-test-suite tests accounted for;
- 32 of the 33 retired `manifests/` tests superseded; the other tested a clause the draft dropped.

The move from 0.1.0 was mechanical, and checked:
- 30 tests took the short form, 25 declare prerequisites, and 13 use the challenge
  shorthand.
- Every test, desugared back into 0.1.0 steps, equals its 0.1.0 text. The exception is
  `getContainer-public-read`, rewritten by hand to declare its public container as
  lws-test-suite's `getContainer` does.
- The JSON-LD export trial still produces identical graphs for all 16 documents.

The same run also performs the JSON-LD export trial of the next section. For `COVERAGE.md`
and the `mirrors` check it reads a pinned lws-test-suite checkout.

## Export to lws-test-suite (JSON-LD)

When contributing, the conversion is mechanical and loses no meaning:

1. Parse each `lws10/**/*.yamlld` with a YAML 1.2 Core Schema parser.
2. Remove `touchstone.jsonld` from every `@context`. Remove the keys it defines:
   `requirements`, `mirrors`, `supersedes` and `note`.
3. Rewrite each `include` value from `.yamlld` to `.jsonld`.
4. Write the result as UTF-8, LF, 2-space indented JSON, at the same relative path with
   the extension `.jsonld`. Copy `context.jsonld`, `fixtures/`, and
   `vocab.yamlld`/`identities.yamlld` (converted the same way).
5. Check the result: JSON-LD `toRDF` with only `context.jsonld` must succeed in safe
   mode, and the graph must equal the YAML-LD graph minus the `touchstone:` triples.

Test names are the stable key between the two syntaxes: an IRI differs only in the file
extension, and a result maps to `<manifest path without extension>#<name>`.

Contributing is also a vocabulary proposal. Adopting these files changes
lws-test-suite's context in ways its test group must agree to:
- the real `mf:` namespace;
- `rdft:approval` status values;
- `dcterms:source`;
- `steps`;
- templates in place of fixed hosts;
- named media types (`${media.lws}`) in place of the media types written out;
- no `@vocab` fallback;
- `location` as a capture rather than an IRI resolved against the manifest;
- prerequisites that name resources instead of placing them, with the draft's four
  access actions instead of `write`, `append` and `control`;
- challenge values as expectations rather than fixed IRIs.

`COMPARISON.md` gives the reason for each.

## Relationship to the rest of Touchstone

- **The engine.** `harness-core` runs these definitions for every front end: the CLI, the
  MCP server, the Docker image and the GitHub Action (D-0054). It refuses a set of
  definitions that fails the checks of `EXECUTION.md` section 2 before sending anything.
- **The reference deployment.** `harness-fixtures` holds a reference storage server and a
  reference authorization server that follow the 19 October draft. Against them all
  definitions pass except three that do not apply: `pagination-single-page`, since the reference
  splits the test container into pages (D-0062), and the move tests for a storage that moves
  less than the reference does, which run against its trapped and open variants instead
  (D-0100). Against their broken twins, the tests that exist to catch each defect fail.
- **The retired manifests.** The YAML test manifests Touchstone ran before (schema 1-1-0,
  following the 21 August draft) were retired when the engine replaced them (D-0055).
  COVERAGE.md table 2 maps each to its successor; `supersedes` names them, and
  `tools/definitions/retired-manifests.txt` keeps their ids.
- **`catalog/`** is baselined on the same 9 November 2026 core and SAML drafts and 15 October
  2026 OpenID Connect and CID suites as the definitions (D-0057, D-0086, D-0100, D-0111).

## Open questions

These affect how tests are written, and are worth raising with the WG:

1. **Storage link on 401 responses.** Section 6.1.2 requires it on all GET/HEAD
   responses, but the section 9.2 notes made it a SHOULD on 401s. Settled by the 19 October
   draft: section 5.2.1 makes it a MUST, and the definitions test it as one.
2. **`/.well-known/lws-configuration` for an authorization server whose issuer has a
   path.** RFC 8414 inserts the well-known segment before the path; the draft says "a
   URL with the path /.well-known/lws-configuration". The definitions follow RFC 8414,
   as the draft cites it.
3. **Conditional requests.** The draft says SHOULD, while RFC 9110 makes evaluating a
   received precondition a MUST for any origin server. The definitions test the
   positive 304 as SHOULD, and "never a 304 for a non-matching validator" and "a stale
   If-Match never writes" as MUST.
4. **Patching linksets.** Since the 5 October draft a linkset takes JSON Patch, which can
   add one link without replacing the rest (JSON Merge Patch replaced the whole `linkset`
   array). Servers still MAY restrict links, and how that combines with the MUST to support
   PATCH is unclear, so the happy path is tested as SHOULD. A patch addresses the first
   link context object, `/linkset/0`, as the resource's own, which the draft implies but
   does not say; the 19 October draft's move examples do the same, and its up link as the
   first target, `/linkset/0/up/0`. A move test whose linkset is laid out otherwise does
   not apply.
5. **Grant scope.** Does an access grant on a container reach its members? The
   public-read tests target each resource directly.
6. **CID suite `kid`.** Is it a fragment or a full verification-method IRI? The
   identities use the fragment, as the draft's example does.
7. **The LWS JSON-LD context.** `https://www.w3.org/ns/lws/v1` still returns 404. The
   Working Group's CI builds the context from the LWS vocabulary, and the engine bundles
   that build (w3c/lws-protocol 9a08ff6, D-0100) to read a container as RDF for
   `rdfIsomorphicWith`. Other assertions read responses as sent, with JSON pointers.
8. **The `lwst:` namespace.** `https://www.w3.org/ns/lws-tests/v1#` (lws-test-suite's
   choice) is not published and needs W3C allocation. The context is the only place to
   change it.
9. **Token issuance policy.** The did:key tests assume an authorization server issues
   tokens to any validly authenticated agent for a storage it knows, and leaves access
   to the storage's policy. A server that only serves pre-registered agents needs the
   target to pin the did:key (EXECUTION.md 5.3).

## Not yet defined

- **Notification delivery to a server without a reachable fixture host.** Delivery is defined
  (D-0065, format 0.4.0) through the per-test inbox, which the target must be able to reach
  (ReachableFixtures). Signature checks on deliveries are in the webhook notification suite
  (`notifications/webhook`).
- **Pagination thresholds.** Pagination is defined (D-0062), but only for a server that
  paginates a five-member container: the format cannot read a page size from the target
  or create members in bulk, so a server with a larger threshold is inapplicable.
  Deferred to a later format version: a target-declared page size.
- **Access notifications** (section 11.6). The grant-created notification is possible through
  the per-test inbox, but the draft does not say how a grant is associated with the access
  request whose inbox it names, nor where the storage controller's inbox is for request-created. The access-profile
  constraints are defined (D-0060, D-0063), except how a request states its purpose: the draft
  does not say, so purpose can be tested only as accepted.
- **Optional behaviours:** `Prefer: set-linkset` (optional) and `lws#PreferLinkRelations`
  (MAY), whose syntax for naming relations the draft leaves open, so only that a read carrying it
  is answered is tested (`prefer-link-relations-tolerated`, D-0124). (RFC 9457 problem details are
  `error-problem-details`.)
- **Key rotation mid-session.** It needs the harness to control the authorization
  server's keys during a run, which a definition cannot ask for, so it stays a
  fixture-level test in `harness-fixtures`.

## Format version

Format version 0.29.0 (2026-12-24, D-0180, approved by Erich) makes a test inapplicable, where it was *cantTell*, when the
storage refuses to create a prerequisite with its `linkHeaders` and creates it without them; and derives `as.*`
from the run root, which outlasts a test's container (`EXECUTION.md` sections 3 and 4.3). The schema has a new `$id`
and is otherwise the same. No older definition changes meaning.

Format version 0.28.0 (2026-12-24, D-0178, approved by Erich) adds `otherwise: cantTell` to a `poll`, for what no
specification gives a time for, a delivery and the effect of a grant; the target property `poll.within`,
which has every polled step wait longer; and the properties `client.id` and `client.auth`, with which the
harness authenticates at a token endpoint that wants it. Without them a test that such an endpoint keeps
from its subject is inapplicable (`EXECUTION.md` sections 4.4 and 5.5). Client rules have the area `access`,
and their conditions may name the role `decoyStorage`. No older definition changes meaning.

Format version 0.27.0 (2026-12-24, D-0175, approved by Erich) adds `asArray`, which takes a
lone JSON value for a collection of one; `anyOf` among a response's `otherHeaders`, of which one has to
hold; and the variable `dateTime`, a date relative to now. The engine no longer fails a server, or
leaves it untested, for six other things: a policy without a `uid`, a clock that is behind, a webhook
signature of a kind the engine does not know or beside another one, `http` subjects, access tokens without a
`kid`, and a page that is gone while a result is read (`EXECUTION.md` sections 3 to 5 and 7). No older definition
changes meaning.

Format version 0.26.0 (2026-12-24, D-0173, approved by Erich) adds `captureIri`, which binds a URL
that a header or a JSON body gives, resolved against the request URL, and no longer fails a server for four
other things the specifications leave to it: weak entity tags, links of a 201 that say whose they are,
a notification service in a realm of its own, and a clock skew of more than a minute (`EXECUTION.md` sections
5.2, 6 and 7). A definition that captured a URL with `capture` now says `captureIri`; no other older
definition changes meaning.

Format version 0.25.0 (2026-12-23, D-0169, approved by Erich) adds the faults
`HmacWithPublicKeyDer` and `HmacWithPublicKeyJwk`, which differ from `HmacWithPublicKey` in the form of
the key that the MAC is keyed with, and lets an access token have all three (`EXECUTION.md` sections 5.2
and 5.3). No older definition changes meaning.

Format version 0.24.0 (2026-12-23, D-0166) lets a target pin the key the
harness OpenID Provider signs with, which is otherwise new in every run (`EXECUTION.md` section
5.3). It is a target's setting, so no definition changes, and nothing changes for a target without it.

Format version 0.23.0 (2026-12-23, D-0163, approved by Erich) adds the fault `HmacWithPublicKey`: a JWT
credential whose `alg` is HS256 and whose MAC is keyed with the identity's public key
(`EXECUTION.md` section 5.3). No older definition changes meaning.

Format version 0.22.0 (2026-12-19, D-0133) adds two roles to those a
client rule's conditions may name: `unknownService`, the endpoint of the service of a type no
specification defines that a session's storage description lists, and `protectedResourceMetadata`,
which `OBSERVATION.md` has had since 0.14.0 and the schema left out. It changes nothing for a
server test, and no older definition changes meaning.

Format version 0.21.0 (2026-12-15, D-0130) adds the variable
`${as.realm}`, the realm of the 401's challenge, which an access token's `aud` must include, and
makes `${as.resource}` the URI that drew the 401, the token request's resource (LWS OAuth Profile
of 15 December 2026; `EXECUTION.md` section 3).

Format version 0.20.0 (2026-12-07, D-0128) adds `prereqs.advertises`:
the services and capabilities the storage description must advertise for a test to apply, each
by its type and optionally one more member's value (`EXECUTION.md` section 4.3). The engine reads
the description once per run, as alice with `application/cid` alone, the way the precondition
steps it replaces read it, and decides before anything is created for the test. 99 such steps in
96 tests became declarations; six checks it cannot express stay steps. `prereqs` no longer needs
a `hierarchy`. The lint rejects a precondition step that only asks what a declaration can say
(authoring rule 16). No older definition changes meaning.

Format version 0.19.0 (2026-12-01, D-0122) gives a JSON expectation
number bounds: `minimum` and `maximum`, inclusive, on the selected number, and `minus`, a second
pointer into the same document whose number is subtracted first (`EXECUTION.md` section 7,
item 8). `authz-access-token-short-lived` uses it to judge an access token's lifetime from its
own claims, `exp` less `iat`, where it read the token response's `expires_in` before. The
operators apply wherever JSON expectations do: a response's `json`, a `jwt`'s header and claims,
and a client rule's `credential` and `form`. No older definition changes meaning.

Format version 0.18.0 (2026-12-01, D-0116) names the media types the
LWS specifications define for themselves: `${media.lws}`, JSON-LD in the LWS profile;
`${media.storageDescription}`, `application/cid`; and `${media.typeQuery}`, the Type Search
Service's query format (`EXECUTION.md` section 3). A request's `accept` and `contentType`, a
prerequisite's `contentType`, and a response's `contentType` and `rdfIsomorphicWith` become
templates; on a response, only a media variable may stand in place of a media type, and
`contentType` still compares essences. The drafts of 23 November 2026 renamed two of these types,
and Touchstone rewrote about 260 lines across 20 files to follow (D-0115); a later rename changes
one row of that table and the engine. The definitions name the three wherever they wrote them out
(rule 15), 351 lines. No older definition changes meaning, since none wrote `${` in those values.
Client rules are unchanged: their conditions have no variables, and a drive's arguments keep the
variables of `OBSERVATION.md` section 12.

Format version 0.17.0 (2026-12-01, D-0115) follows the LWS drafts of 30 November
2026. A container's media type there is `application/ld+json` with the LWS profile, and a
representation in another RDF media type conforms to the profile if it is RDF isomorphic to that
one, so a response's `rdfIsomorphicWith` may name a media type with parameters, such as
`application/ld+json; profile="https://www.w3.org/ns/lws/v1"` (`EXECUTION.md` section 7.11). Nothing
else in the format changes.

Format version 0.16.0 (2026-10-29, frozen at Gate D, D-0104) gives a client rule `drive`: the steps
Touchstone's client driver runs through a client's adapter so the rule is tried, with the
operations of the driver protocol ([`driver/PROTOCOL.md`](../driver/PROTOCOL.md)), the start of the
rule's task, and pauses (`OBSERVATION.md` section 12). A drive asserts nothing, and plays a careful
application: its writes carry an `If-Match` from a read (D-0108). The lints check a drive against
the frozen protocol. Nothing in server tests changes.

Format version 0.15.0 (2026-10-26, D-0101) changes only names, and nothing an
older definition or target relies on. The LWS drafts never say "WebID": an agent's identifier is
a URI the OpenID suite dereferences to a controlled identifier document, a CID URL. An identity's
template is now `cidUrl`, a template reads `${identity.<name>.cidUrl}` and `${self.cidUrl}`, and a
target sets `cidUrl.<name>` or `TOUCHSTONE_CID_URL_<NAME>`. Every name 0.14.0 used, spelled
`webid`, still works; an identity may carry `cidUrl` or `webid`, not both.

Format version 0.14.0 (2026-10-19, D-0100) follows the LWS drafts of 19 October
2026, and is the first that changes what an older definition relies on. A 401's challenge names
the requested resource's protected resource metadata (RFC 9728) and links to the storage a token
is for, where it named the authorization server (`as_uri`) and a `realm`: `${as.uri}` is now read
from the protected resource metadata, and `${as.resource}`, the storage the 401 links to, replaces
`${as.realm}` (`EXECUTION.md` section 3). The engine still reads the old challenge from a server
that sends it, so the rest of a run goes ahead. It adds `sameOrigin` to parameter and JSON
expectations (sections 7.6 and 7.8), for the discovery checks of lws10-core section 5.2.3, and a
response's `rdfIsomorphicWith` (section 7.11), for the LWS profile. For client rules,
`discoveryValid` replaces `realmContainsRequest` (`OBSERVATION.md` section 4.10).

Format version 0.13.0 (2026-10-08, D-0091) adds one thing and changes nothing a
0.12.0 definition relies on: the variable `run.id`, the run's identifier (`EXECUTION.md` section
3). The identity registry puts it in the CID URLs of the CID identities, whose documents carry a
key made for the run, so each run's documents have URLs of their own and a verifier's cached copy
of an earlier run's never stands for them (section 5.3). It also has the engine wait out a 429 or
503 as its `Retry-After` asks, and end the test *cantTell* rather than *failed* when waiting does
not get the request answered (section 4.5): a rate limit is legitimate behaviour, not
non-conformance. And a step may say `pages`, the most pages of a paged result to read through
`rel="next"`, so that its `json` expectations judge every item whatever the server's page size
(section 4.6).

Format version 0.12.0 (2026-10-07, D-0087) adds one value, for client rules only,
and changes nothing a 0.11.0 definition relies on: the `credentialSource` `samlIdentityProvider`,
for a token request presenting an assertion the session's SAML identity provider issued
(`OBSERVATION.md` section 4.9).

Format version 0.11.0 (2026-10-05, D-0083) adds, for client rules only, what judging a client's
inbox needs, and changes nothing a 0.10.0 definition relies on:
- deliveries: the notifications the session sends an inbox, and the inbox's answers, recorded as
  exchanges with the role `delivery` (`OBSERVATION.md` section 3);
- the conditions `deliverySignature`, genuine or the forgery a delivery carries, and
  `inboxShared`, whether a subscription request reuses an inbox;
- four forgery faults, and the role `keyDocument` for the document one of them names;
- a task that arms a fault may select its trials by `observe` alone, without `after`.

Format version 0.10.0 (2026-10-05, D-0082) adds, for client rules only, what judging a client's
authentication needs, and changes nothing a 0.9.0 definition relies on:
- the session's OpenID Provider and identity documents as servers, with their roles;
- what the recorder knows of a token request (`OBSERVATION.md` sections 4.9 and 4.10): where its
  credential came from, the credential's header and claims, whether its audience names the
  authorization server, whether its `sub`, `iss` and `client_id` agree, and whether the realm
  asked for contains the URL a 401 refused;
- the conditions `form`, on a form body's parameters, and `credential`;
- the fault `tokenExpired`.

Format version 0.9.0 (2026-10-05, D-0081) adds three things to client rules and changes nothing
a 0.8.0 definition relies on: a rule's `task`, which the developer starts so the rule can be
tried, and which may `arm` a fault (`OBSERVATION.md` section 6); and the conditions `repeat` and
`containerEmpty` (sections 4.6 and 4.7).

Format version 0.8.0 (2026-10-05, D-0079, frozen at Gate C) adds a third kind of entry and
changes nothing a 0.7.0 definition relies on. An `ObservationTest` is a client rule: it judges
the exchanges an LWS client sends to a client session (`CLIENT-TESTING.md`), by two conditions
on one exchange, `observe` and `expect`. `OBSERVATION.md` is its contract. Client rules live
under `lws10/clients/`, which the server root manifest does not include.

Format version 0.7.0 (2026-10-02, D-0070) adds one thing and changes nothing a 0.6.0
definition relies on: a PUT of `{"respond": [...]}` to `${test.inbox}` scripts the statuses
the inbox answers the following deliveries with, and each delivery record gains `status`
(`EXECUTION.md` section 5.4). It is what testing a webhook server's retry and deactivation
needs.

Format version 0.6.0 (2026-10-02, D-0067) adds two things and changes nothing a 0.5.0
definition relies on: a request may be a `QUERY` (RFC 10008), the method the Type Search
Service of `lws10-index` is reached by (`EXECUTION.md` section 6); and a data-resource
prerequisite may carry `linkHeaders`, sent when it is created (section 4.3).

Format version 0.5.0 (2026-10-02, D-0066) adds two things and changes nothing a 0.4.0
definition relies on: the inbox record gains `signature` and `contentDigest`, what the fixture
host finds in a delivery's HTTP Message Signature (RFC 9421) and Content-Digest (RFC 9530)
(`EXECUTION.md` section 5.4); and the schema admits an editor's draft that W3C has not
published (`https://w3c.github.io/lws-protocol/lws10-…/`) as a `source` or `specification`.

Format version 0.4.0 (2026-10-02, D-0065) adds three things and changes nothing a 0.3.0
definition relies on: a step may `poll` until its expectations hold (`EXECUTION.md` section
4.4), the variable `test.inbox` names a per-test inbox (section 3), and the fixture host
records what servers POST to it (section 5.4). Together they let a test subscribe to
notifications and check what is delivered.

Format version 0.3.0 (2026-09-30, D-0058) replaces the did:key credential of
`EXECUTION.md` section 5.3 with a CID-suite credential for a DID subject. Nothing else
changed. Format version 0.2.0 was frozen on 2026-09-23 after review (D-0053), the analogue of
Gate 2 (D-0013). The freeze covers `context.jsonld`, `vocab.yamlld`,
`schema/definitions.schema.json` and `EXECUTION.md`, and accepts the three defaults that
D-0051 left open:

1. Access that the storage's grant service cannot set up goes through the target's
   provisioning adapter. When neither can set it up, the test is inapplicable
   (`EXECUTION.md` section 4.3).
2. The short form is pure shorthand for a test of one step (section 4.2).
3. Literal values are allowed, but the lint rejects RFC 2606 and RFC 6761 example hosts
   in executable values (section 2.5).

A later change to any of the four files bumps the schema `$id` and needs a DECISIONS.md
entry. Adding, correcting or retiring a test is content, not format, and needs neither.

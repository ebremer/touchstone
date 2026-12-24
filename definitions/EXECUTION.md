# Executing the LWS test definitions

**Status: format 0.29.0 (2026-12-24, DECISIONS.md D-0180, approved by Erich); 0.28.0 the same day, D-0178, approved by Erich; 0.27.0 the same day, D-0175, approved by Erich; 0.26.0 the same day, D-0173, approved by Erich; 0.25.0 on 2026-12-23, D-0169, approved by Erich; 0.24.0 the same day, D-0166, approved 2026-12-24; 0.23.0 the same day, D-0163; 0.22.0 on 2026-12-19, D-0133, approved 2026-12-24; 0.21.0 on 2026-12-15, D-0130, approved 2026-12-24; 0.20.0 on 2026-12-07, D-0128, approved 2026-12-24; 0.19.0 on 2026-12-01, D-0122, approved 2026-12-24; 0.18.0 the same day, D-0116, approved 2026-12-24; 0.17.0 the same day, D-0115, approved 2026-12-24; 0.16.0 frozen on 2026-10-29, D-0104; 0.15.0 on 2026-10-26, D-0101, approved 2026-12-24; 0.14.0 on 2026-10-19, D-0100, approved 2026-12-24; 0.13.0 on 2026-10-08, D-0091; 0.12.0 on 2026-10-07, D-0087; 0.11.0 on 2026-10-05, D-0083; 0.10.0 the same day, D-0082; 0.9.0 the same day, D-0081; 0.8.0 the same day, D-0079; 0.7.0 on 2026-10-02, D-0070; 0.6.0, 0.5.0 and 0.4.0 were
frozen the same day, D-0067, D-0066 and D-0065; 0.3.0 on 2026-09-30, D-0058; 0.2.0 on
2026-09-23, D-0053.** This is the contract an engine that runs `definitions/` must implement.
0.8.0 added client rules, which `OBSERVATION.md` governs, 0.9.0 gave them tasks and faults, and
0.10.0 let them judge token requests, 0.11.0 the notifications a client's inbox receives, and
0.12.0 the assertions of a session's SAML identity provider, and 0.16.0 gave them a drive
(`OBSERVATION.md` section 12), and 0.22.0 two more roles to name; none changes anything in this document.
0.23.0 adds the fault HmacWithPublicKey (section 5.3). No older definition changes meaning.
0.24.0 lets a target pin the key of the harness OpenID Provider (section 5.3). No definition changes.
0.25.0 adds the faults HmacWithPublicKeyDer and HmacWithPublicKeyJwk, and gives all three of the kind to
an access token too (sections 5.2 and 5.3). No older definition changes meaning.
0.26.0 no longer fails a server for five things the specifications leave to it. A weak entity tag is not
sent in `If-Match` (section 6, item 3). `captureIri` binds a URL that a header or a JSON body gives as a
relative reference (section 7, items 5 and 8). The links of a 201 are the new resource's (section 7, item
4). A resource in a realm of its own gets a token for that realm (section 5.2). An expired token is given
the storage's clock skew where the harness cannot mint one (section 5.2). A definition that captured a URL
with `capture` now says `captureIri`; no other older definition changes meaning.
0.27.0 no longer fails a server, or leaves it untested, for nine more. The engine's own grants have a `uid`
(section 4.3). A paged result is read again when a page of it is gone (section 4.6). The access tokens the engine
signs say that they are a minute old, and one that runs out is replaced (section 5.2). A refused `http` subject is no
finding (section 5.3). What the fixture host cannot establish about a delivery's signature is *cantTell*, and it knows
more keys and algorithms (section 5.4). One of several header expectations may do, with `anyOf` (section 7, item 5). A
collection of one may be written bare, with `asArray` (section 7, item 8). An access token without a `kid` is checked
with each key (section 7, item 9). `dateTime+N` is a date relative to now (section 3). No older definition changes
meaning.
0.28.0 lets a polled step say that the test is *cantTell* when its time runs out, `otherwise: cantTell`, and a target
have every polled step wait longer (section 4.4). A token endpoint that wants its clients to authenticate makes a test
inapplicable, and a target can name a client (section 5.5). `OBSERVATION.md` has the area `access` and lets a condition name
the role `decoyStorage`. No older definition changes meaning.
0.29.0 makes a test inapplicable where the storage does not take the links a prerequisite is created with (section 4.3,
item 3), and derives `as.*` from the run root and not from a test's container, which is gone when that test is over
(section 3). No older definition changes meaning.
0.20.0 lets a test declare what the storage description must advertise for it to apply,
`prereqs.advertises` (section 4.3), where it wrote a precondition step that read the description.
No older definition changes meaning.
0.21.0 follows the LWS OAuth Profile of 15 December 2026, whose challenge names a realm, the
access token's audience, and whose token request names the URI that drew the 401: it adds
`${as.realm}`, and `${as.resource}` becomes that URI where it was the storage (section 3). A
definition that compared an access token's `aud` with `${as.resource}` now compares it with
`${as.realm}`; against a target whose challenge has no realm the two are the storage, as before.
0.19.0 gives a `json` expectation number bounds, `minimum` and `maximum`, and `minus`, which
subtracts another value of the same document first (section 7, item 8), so that a definition
can compare an access token's `exp` with its `iat`. No older definition changes meaning.
0.18.0 names the media types the LWS specifications define for themselves, which change with the
drafts: `${media.lws}`, `${media.storageDescription}` and `${media.typeQuery}` (section 3). A
request's `accept` and `contentType`, a prerequisite's `contentType`, and a response's
`contentType` and `rdfIsomorphicWith` are templates, so a definition names such a type and a draft
that renames it changes one row of section 3, not the definitions. No older definition changes
meaning: none wrote `${` in those values.
0.17.0 follows the LWS drafts of 30 November 2026, where a container's media type is
`application/ld+json` with the LWS profile, `application/ld+json; profile="https://www.w3.org/ns/lws/v1"`,
and a representation in another RDF media type conforms to the profile if it is isomorphic to
that one: a response's `rdfIsomorphicWith` may therefore name a media type with parameters, such
as the profile (section 7.11). The engine reads containers and storage descriptions for its own
purposes in the drafts' new media types, `application/cid` for a description, with their
predecessors at a lower weight (sections 3 and 4.1). Nothing else changes, and no older
definition changes meaning.
0.14.0 follows the LWS drafts of 19 October 2026, and is the first format to change what an
older definition relies on: a 401's challenge now names protected resource metadata (RFC 9728)
instead of the authorization server and a realm, so `${as.uri}` is derived from that metadata,
`${as.resource}`, the storage the 401 links to, replaces `${as.realm}` (section 3), and the engine
falls back to the old challenge for a server that still sends it. It adds `sameOrigin` to
parameter and JSON expectations (sections 7.6 and 7.8), a response's `rdfIsomorphicWith`
(section 7.11), and, for client rules, `discoveryValid` in place of `realmContainsRequest`
(OBSERVATION.md section 4.10).
0.15.0 names an agent's identifier by its LWS term, the CID URL: an identity's template is
`cidUrl`, the variables are `identity.<name>.cidUrl` and `self.cidUrl`, and a target sets
`cidUrl.<name>` (section 5.2). The names 0.14.0 used, all spelled `webid`, still work, so no
older definition or target changes meaning.
0.13.0 adds the variable `run.id` (section 3), so that a document the fixture host mints for a run
is served at a URL of the run's own (section 5.3), has the engine wait out a 429 or 503 as its
`Retry-After` asks rather than judge it (section 4.5), and lets a step read a paged result whole
with `pages` (section 4.6). It changes nothing a 0.12.0 definition relies on.
0.7.0 adds one thing and changes nothing a 0.6.0 definition relies on: a test can script the
statuses its inbox answers deliveries with, and each delivery record says which it got
(section 5.4), so a server's retry and deactivation can be observed. 0.6.0 added two things
and changed nothing a 0.5.0 definition relies on: a request may use `QUERY` (RFC 10008), which
the Type Search Service is reached by (section 6), and a data-resource prerequisite may carry
`linkHeaders`, sent on the POST that creates it (section 4.3), so it can declare its types the
way the Type Index draft says servers SHOULD read them. 0.5.0 added two things and changed nothing a
0.4.0 definition relies on: the inbox record carries what the fixture host finds in a
delivery's HTTP Message Signature and Content-Digest (section 5.4), and a `source` or
`specification` may name an editor's draft W3C has not published (schema). 0.4.0 added what
testing notification delivery needs: a step may `poll` (section 4.4), the variable
`test.inbox` names a per-test inbox (section 3), and the fixture host records what is POSTed
to it (section 5.4). 0.3.0 differed from 0.2.0 only in section 5.3: W3C discontinued the did:key
authentication suite, so a did:key subject is now a CID-suite credential. 0.2.0 merged two strengths of lws-test-suite's format into it: the
one-exchange short form and declared prerequisites (`COMPARISON.md`). It is written for that engine's authors, human or AI: where a definition
relies on a behaviour, the behaviour is specified here, and an engine that does something
else is wrong even if every test it runs passes. `README.md` explains why the
definitions exist, `vocab.yamlld` gives the RDF meaning of each term, and
`schema/definitions.schema.json` gives their syntax.

Key words MUST, SHOULD and MAY in this document are about the engine, not about the
server under test.

## 1. Scope

The engine plays the client. It loads definitions, provisions a run root on a registered
target, runs each test's steps against the target's storage server and authorization
server, and reports an outcome per test. Everything a test asserts is in its definition.
The engine adds no assertions and softens none.

## 2. Loading definitions

1. **YAML.** Parse every `.yamlld` file as YAML 1.2 with the Core Schema, as YAML-LD
   requires. Use a YAML 1.2 parser (for Java, snakeyaml-engine), not a YAML 1.1 one:
   SnakeYAML 1.x and jackson-dataformat-yaml turn `yes`/`on` into booleans and
   `2026-09-21` into a date. The definitions are written so that YAML 1.1 and 1.2 read
   them identically, which CI checks (README.md, "Authoring rules"), but the engine
   must not depend on that. Reject a file with more than one YAML document, duplicate
   keys, tags, or anchors/aliases.
2. **Schema.** Validate the parsed JSON against `schema/definitions.schema.json`. An
   invalid document stops the run before any request is sent.
3. **JSON-LD.** Expand each document with a document loader that serves only the
   repository's own `context.jsonld` and `touchstone.jsonld`. It must never touch the
   network (the same rule as DECISIONS.md D-0026). Expansion in safe mode (a dropped key
   is an error) is a second typo guard. The executor itself may work on the JSON form,
   whose shape the schema fixes. The RDF form supplies test IRIs and the
   `touchstone:verifies` links for EARL.
4. **Traversal.** Start at `lws10/manifest.yamlld`. Visit its `include`s depth-first,
   in order, then its `entries` in order. The identity registry is
   `lws10/identities.yamlld`.
5. **Lint.** Before a run starts, refuse (exit code 2, as for an uncatalogued
   requirement in D-0039) any set of definitions that fails a check:
   - every test `name` is unique across all manifests, and `id` is `#` + `name`;
   - every test has either `steps`, or both `request` and `response` (the short form),
     never both;
   - every prerequisite variable is new, and an entry's `in` names an earlier container
     entry;
   - every `authorization` assignee is `anonymous` or a StorageAccessToken identity other
     than alice, and a test that grants access `requires` Authentication;
   - no value in `prereqs`, `steps`, `request` or `response` names an example host
     (RFC 2606 and RFC 6761: `example`, `*.example`, `example.com`, `example.net`,
     `example.org`). Such a value can never match a live server.
   - every `${...}` in a step, or in a prerequisite's `contentType`, `body` or `bodyJSON`, is a
     built-in, media, derived or identity variable, or was bound by a prerequisite or captured by
     an earlier step. A `media.*` name is one of section 3's. A `jwt` block may also use captures
     made in its own step;
   - no `capture` stands inside `some`, `every` or `none` (section 7, item 8);
   - every `as:` names a registered NoCredential or StorageAccessToken identity;
   - every `credential.<name>` names a SubjectCredential identity whose capabilities
     the test's `requires` includes;
   - every `bodyURL` resolves to a file;
   - every `requirements` IRI is in the loaded catalog.

A test's identity is `<manifest path without extension>#<name>` (for example
`core/containers#getContainer`). That is the same in YAML-LD and in the exported
JSON-LD, and it is what maps a Touchstone result to an lws-test-suite test.

## 3. Templates and variables

A template is a string in which `${expression}` is replaced by a value. It is plain
substitution: nothing is percent-encoded, escaped or trimmed. Templates occur in
`url`, `href`, `headerValue`, `ifMatch`, `body`, `paramValue`, `equalsIri`, `differsFrom`,
`token`, `jwks`, the identity templates, and every string inside `bodyJSON`,
`bodyForm`, `equals` and `hasValue`; and, since 0.18.0, in `accept`, `contentType` and
`rdfIsomorphicWith`. On a response, `contentType` and `rdfIsomorphicWith` are a media type or
exactly one media variable (the schema allows no other template there).

```
expression := name ( "." name )*          e.g. test.container, identity.bob.cidUrl, created
            | ( "now" | "dateTime" ) ( ("+" | "-") digits )?
name       := [A-Za-z][A-Za-z0-9_-]*
```

**JSON values.** Inside a JSON value (`bodyJSON`, `equals`, `hasValue`, identity
templates), a string that is exactly one expression takes the expression's JSON
value. `"${now+300}"` becomes a number (such as 1790000300), and `"${self.publicJwk}"`
becomes an object. Anywhere else the value is converted to a string.

**Variables.**

| Variable | Value |
|---|---|
| `target.baseUrl` | The container the run root is created in (section 4.1): the `baseUrl` the target is registered with in `targets.yaml`, or, for a target registered by its `storage`, the storage root its storage description names. |
| `run.root` | The run root container (section 4.1). |
| `run.id` | The run's identifier, as reports name the run (since 0.13.0). It is made of RFC 3986 unreserved characters, so it can stand in a URL as it is, and no other run has it: a URL built from it names nothing an earlier run published (section 5.3). |
| `test.container` | The test's own container (section 4.2): empty when step 1 runs. |
| `uuid` | A fresh random UUID, lower case, each time it is evaluated. |
| `now`, `now+N`, `now-N` | Current time in whole seconds since the epoch, offset by N seconds. |
| `dateTime`, `dateTime+N`, `dateTime-N` | The same instants as a string, an `xsd:dateTime` in UTC with whole seconds, such as `2026-12-24T17:00:00Z` (since 0.27.0). |
| `media.lws` | `application/ld+json; profile="https://www.w3.org/ns/lws/v1"`: JSON-LD in the LWS profile, the media type of a container representation, a subscription request and response, a webhook delivery, the access services' JSON-LD and the index services' default response (lws10-core section 10.1; since 0.18.0). |
| `media.storageDescription` | `application/cid`: a storage description's media type, CID 1.0's own (lws10-core, "Storage Description Resource"; since 0.18.0). |
| `media.typeQuery` | `application/lws-query+json`: the Type Search Service's baseline query format (lws10-index; since 0.18.0). |
| `storage` | Derived: the target of the `Link` whose rel is `https://www.w3.org/ns/lws#storage` on a GET of `${test.container}` as alice with `Accept: application/ld+json; profile="https://www.w3.org/ns/lws/v1", application/lws+json;q=0.5`, resolved against that URL. (The second media type is the LWS profile's predecessor, for a target on a draft before 23 November 2026, since 0.17.0.) |
| `as.resource` | Derived (since 0.14.0, in place of `as.realm`; since 0.21.0 the requested URI): from an anonymous GET of `${run.root}` (since 0.29.0; `${test.container}` before), which must answer 401 with a `Bearer` challenge carrying `resource_metadata` and `realm`: the URL of that GET, which is the `resource` of a token request (LWS OAuth Profile section 5.2.5.1, since 15 December 2026). |
| `as.realm` | Derived (since 0.21.0): the `realm` of that challenge, an absolute URI, the realm URI of the requested resource, which an access token's `aud` must include (LWS OAuth Profile sections 5.2.1 and 5.2.5.2). |
| | *A challenge of the drafts from 19 October to 14 December 2026,* with `resource_metadata` but no `realm`, is still read, so that a server that has not followed the profile of 15 December can be tested: `as.resource` and `as.realm` are then both the target of the 401's `Link` whose rel is `https://www.w3.org/ns/lws#storage`, resolved against the request URL, as those drafts had it (D-0130). The tests of the realm fail such a server. |
| `as.uri` | Derived: the first string in `authorization_servers` of the JSON document at the challenge's `resource_metadata`, resolved against the request URL and fetched anonymously with `Accept: application/json` (RFC 9728, lws10-core section 5.2.2). |
| | *A challenge of the drafts before 19 October 2026,* a `Bearer` challenge without `resource_metadata` but with `as_uri` and `realm`, is still read, so that a server that has not followed the new draft can be tested: `as.uri` is then its `as_uri` and `as.resource` and `as.realm` its `realm` (D-0100). The tests of the challenge itself fail such a server. |
| `as.metadataUrl` | Derived from `as.uri` by RFC 8414 section 3.1: insert `/.well-known/lws-configuration` between the authority and the path. `https://as.example` gives `https://as.example/.well-known/lws-configuration`; `https://as.example/tenant` gives `https://as.example/.well-known/lws-configuration/tenant` (README.md, "Open questions"). |
| `as.issuer`, `as.tokenEndpoint`, `as.jwksUri` | Derived: members `issuer`, `token_endpoint`, `jwks_uri` of the JSON document at `as.metadataUrl`, fetched anonymously with `Accept: application/json`. |
| `service.<Type>` | Derived: the `serviceEndpoint`, resolved against `${storage}`, of the first entry of the storage description's `service` array whose `type` has the value `<Type>`. The description is fetched as alice with `Accept: application/cid, application/lws+cid;q=0.5` (`application/cid` since 0.17.0, its predecessor at a lower weight). |
| `identity.<name>.cidUrl` | The identity's CID URL, its agent IRI (section 5). `identity.<name>.webid`, its name before 0.15.0, is the same value. |
| `credential.<name>` | The subject credential minted for a SubjectCredential identity (section 5.3). |
| `fixtures.baseUrl` | The harness fixture host as the target reaches it; from target configuration, ending in `/`. Defined only when the target declares ReachableFixtures. |
| `test.inbox` | This test's inbox on the fixture host (section 5.4): `${fixtures.baseUrl}inbox/` followed by a fresh `${uuid}` and `/`, the same for every use within one test. Defined only when the target declares ReachableFixtures. |
| `self.cidUrl`, `self.kid`, `self.publicJwk` | Inside identity templates only: the identity being minted. `self.webid`, the name before 0.15.0, is `self.cidUrl`. |
| *captured* | Bound by a prerequisite entry (section 4.3), or by `capture` in an earlier step of the same test, or earlier in the same step for `jwt`. Names match `^[a-z][A-Za-z0-9]*$`. A capture never rebinds a name. |

The run root is what `as.*` is derived from because it is there for as long as the run is. The values are kept
for the run, and `${as.resource}` is sent in token requests to its end; an authorization server may refuse one for a
resource that is not there (RFC 8707 section 2: `invalid_target`, for one that is "unknown"). Where a value is needed before
there is a run root, for the token alice creates it with, the GET is of `${target.baseUrl}`, or of the storage while that is
not known either.

Derived variables are computed on first use and cached. `storage`, `as.*` and the
storage description are cached per run; the rest per test. `run.id` is fixed for the run.

**Media types (since 0.18.0).** The `media.*` variables are the media types the LWS
specifications define or choose for themselves, as the drafts this format follows spell them.
They change with the drafts, so a definition names them rather than writing them out (README.md,
authoring rule 15): a draft that renames one changes its row above and the engine, and no
definition. A value may also build on one, as `image/png, ${media.lws};q=0.1` does. Media types
registered for other specifications, such as `application/json`, `application/linkset+json`,
`application/json-patch+json`, `application/problem+json` and `text/turtle`, are written as they
are. On a response, `contentType` compares essences (section 7, item 2), so `${media.lws}` there
expects `application/ld+json`; a test about the profile parameter checks the `Content-Type` header
itself (D-0115). The engine's own reads (section 4.1 and the `storage` and `service.<Type>` rows)
ask for the same types, with their predecessors at a lower weight.

**Unresolvable variables.** When a variable cannot be resolved, the test's outcome depends on why:

- *inapplicable*:
  - `service.*`, when the storage advertises no such service;
  - `as.*`, when the anonymous probe is not a 401, i.e. the target does not enforce authentication;
  - `identity.*` and `credential.*`, when the identity cannot be produced for this target (section 5);
  - `fixtures.baseUrl` and `test.inbox`, when the target does not declare it.
- *cantTell*, with the failure named: every other case, such as a missing `lws#storage` link, protected resource metadata without `authorization_servers`, metadata without `token_endpoint`, or a capture that never happened. The tests that own those behaviours report the failure itself.

## 4. Running a test

### 4.1 The run

A target is registered in `targets.yaml` either by a `baseUrl`, a container in the storage, or by
its `storage`, the storage's URL (D-0099). For a target registered by its storage, the engine
first finds the storage root, as a client that knows only the storage does (LWS Core,
"Storage Description Resource"): it GETs the storage URL with `Accept: application/cid,
application/lws+cid;q=0.5` (the media type of the drafts since 23 November 2026, and its
predecessor),
anonymously, and again as alice if that answers 401. The answer must be 200 with a JSON object
whose `service` array has an entry whose `type` is `StorageRoot`; the `serviceEndpoint` of the
first such entry, resolved against the storage URL, must be an http or https URL, and becomes
`${target.baseUrl}`. Otherwise the run stops with exit code 2, naming what was missing; no test
was run. Whether the description conforms in every other respect is for the tests to say.

Before any test, the engine creates the run root. It POSTs to `${target.baseUrl}` as
alice with `Link: <https://www.w3.org/ns/lws#Container>; rel="type"`, with no body and no
Content-Type. The result is `${run.root}`. The engine MAY also send a `Slug` header, as
an unstandardised hint that makes run roots recognisable. That is operations, not
conformance (D-0040). If creation fails, or the `Location` cannot be a new container (section
10), the run stops with exit code 2; no test was run.

A run can be ended before all its tests have, as when the program that runs it is told to exit
(D-0149). No further test is started. A test that is running sends no new request, except to clean
up; a request already under way is given a few seconds to end, since a create that is cut off may
leave a resource nobody knows of. Each test that had not ended is *cantTell*, whatever it had come
to. A test that had ended and was cleaning up keeps its outcome. Clean-up is as section 10 has it.

### 4.2 A test

1. **Capabilities.** If the target lacks a capability the test `requires`, or one the
   identities it uses require, the outcome is *inapplicable*, no request is sent, and
   the report names the missing capability.
2. **Test container.** POST to `${run.root}` as alice, in the same way as the run root.
   The Location becomes `${test.container}`. A failure is *cantTell*, and so is a `Location`
   that cannot be a new container (section 10).
3. **Prerequisites**, if the test declares any (section 4.3).
4. **Steps** run strictly in order, each fully evaluated before the next is sent. The
   first failing expectation ends the test:
   - In a step marked `precondition: true`, the outcome is *inapplicable*, citing the
     step label.
   - In any other step, the outcome is *failed*, citing the step, the expectation, and
     the expected and actual values. This holds even when the same response also leaves a
     capture unmade: a refused create has no Location, and the failed expectation is the
     finding (D-0049).
5. If every step passes, the outcome is *passed*.
6. **Cleanup** runs whatever the outcome (section 10).

**Short form.** A test that has `request` and `response` directly on it, instead of
`steps`, is a test of exactly one step, labelled with the test's `label`. Its identity is
the test's `as`, else alice. There is no other difference.

Tests are independent and MAY run in parallel. Within a test nothing runs in parallel
except the fetches of one `connegEquivalent`. Every request has a 30 s timeout, unless
the target configuration sets another, and it covers the exchange: a response that is not
complete by then, body included, is a timeout. A response body larger than the engine reads
(16 MiB, unless the target configuration sets another limit) is not read to its end; the engine
then has no answer to judge, as after a transport error, and the test is *cantTell* (D-0143).
Redirects are never followed: a 3xx is the
response under test. Nothing is retried, except a step that polls (section 4.4), a request
the server refuses for now with 429 or 503 (section 4.5), and one that is in another realm than
its token (section 5.2).

### 4.3 Prerequisites

`prereqs.advertises` (since 0.20.0) declares what the storage description must advertise for
the test to apply. The engine checks it first, after the test container is created and before
any `hierarchy` entry:

- It reads `${storage}` as alice with `Accept: ${media.storageDescription}` alone, with no
  fallback media type, once per run (the result is kept, as a derived variable's is). If the
  answer is not 200, or its body is not a JSON object, the storage advertises nothing. A 429 or
  503 still there after waiting (section 4.5) is no answer: what the storage advertises is then
  unknown, and the test is *cantTell* (D-0144).
- Each item under `service` is advertised when the description's `service` member is an array
  with an element whose `type` has the item's value; under `capability`, likewise in
  `capability`. An item that is an object names its type in `type` and one more member, which
  the element's member of that name must also have. "Has" is `hasValue`'s (section 7, item 8):
  equal to the value, or an array with an element equal to it.
- If any item is not advertised, the test is *inapplicable*, naming the first such item;
  nothing else is sent for it, and its container is deleted (section 10).

This is what a precondition step reading the description with `${media.storageDescription}`
did: it reads the same document and judges it the same way, refusals included (section 4.5). A
transport failure is *cantTell*.

`prereqs.hierarchy` declares the resources a test needs before its first step, and the
access to grant on them. The engine realises them, so the test's steps are only the
exchanges it examines. Entries are processed in order, always as alice:

1. **Parent.** The parent is `${<in>}` when `in` is given, else `${test.container}`.
2. **Absent entry.** With `absent: true`, nothing is created: the variable is bound to
   the parent's URI followed by `touchstone-absent-` and a fresh `${uuid}`, plus a
   trailing `/` for a container. Nothing can exist there, since the parent is new.
3. **Create.** POST to the parent:
   - `container`: with `Link: <https://www.w3.org/ns/lws#Container>; rel="type"`, no
     body and no Content-Type;
   - `dataResource`: with `Content-Type` from `contentType` (a template since 0.18.0), the body from `body`,
     `bodyURL` or `bodyJSON` as in section 6, and, when the entry has `linkHeaders`
     (since 0.6.0), a `Link` built from them as in section 6.

   The response must be 201 with a `Location`, which, resolved against the request URL,
   is bound to the variable that `container` or `dataResource` names. Anything else, a
   `Location` that cannot be a new resource (section 10) included,
   ends the test as *cantTell*, naming the entry. Creation is what other tests examine;
   here it is setup, and a setup failure is not a finding.

   *Links the storage does not take (since 0.29.0).* A server may restrict the links a client gives a
   resource: of further `type` targets, lws10-core section 8.1.2 says that "server implementations MAY
   restrict the use of other target URIs". So when a create that has `linkHeaders` is answered with a 4xx
   other than 429, the engine sends it once more, as it was but without the `Link` header. If the answer is
   201, the links are what the storage refused, and the test is *inapplicable*, naming the entry. If it is
   anything else, the test is *cantTell*, as above. What the second request created is in the test's
   container and is deleted with it.
4. **Grant.** For `authorization`, the engine groups the actions by assignee, in the
   order read, modify, create, delete. For each assignee it POSTs to
   `${service.AccessGrantService}` with Content-Type
   `application/ld+json; profile="https://www.w3.org/ns/lws/v1"` (`application/lws+json` before
   0.17.0):

   ```json
   {"@context": ["https://www.w3.org/ns/lws/v1", "https://www.w3.org/ns/lws/odrl/v1"],
    "type": ["AccessGrant"], "storage": "${storage}",
    "access": [{"type": ["Agreement"], "uid": "urn:uuid:${uuid}",
                "profile": "https://www.w3.org/TR/lws10-odrl-profile/",
                "permission": [{"action": ["<actions>"], "assigner": "${identity.alice.cidUrl}",
                                "assignee": "<assignee>", "target": "<the entry's URI>"}]}]}
   ```

   The policy is an ODRL Agreement of the LWS ODRL Access Profile (D-0130), and has a `uid` since 0.27.0: "A Policy
   MUST have one uid" (ODRL Information Model section 2.1). Before the profile
   of 15 December 2026 it was `{"type": ["AccessPolicy"], "action": ..., "assignee": ...,
   "target": {"type": "StorageResource", "value": [...]}}`. The target is the entry's URI, a
   single Storage Resource, which for a container does not cover what it contains.

   The assignee is `http://xmlns.com/foaf/0.1/Agent` for `anonymous`, and
   `${identity.<name>.cidUrl}` for any other identity. A 201 with a `Location` registers
   the grant for cleanup (section 10).

   When the storage advertises no access grant service, the engine asks the target's
   provisioning adapter to grant the same access out of band, as lws-test-suite leaves
   to its harness. When neither can, or the CID URL cannot be produced, or the service
   answers anything but 201, the test is *inapplicable*, naming the entry. Public access
   is a MAY (WD section 11.3.3), and whom to grant access to is the target's policy.

Prerequisite resources live inside `${test.container}` and are deleted with it. alice
creates them, so she needs no grant. The actions are the draft's four (WD section
11.3.2); there is no `write`, `append` or `control`.

### 4.4 Polling

A step with `poll: {within: W, every: E}` (whole seconds, 1 ≤ E ≤ W ≤ 120) waits for a
state the server reaches asynchronously, such as a notification arriving in
`${test.inbox}`. Since 0.28.0 a target can have every polled step wait longer, a precondition's too: with
its property `poll.within`, in whole seconds, W is the larger of the two.

1. Build and send the request, and evaluate the response, as for any step.
2. If every expectation passes, the step passes, and its captures and cleanup registrations
   are those of that attempt.
3. Otherwise, if less than W seconds have passed since the first attempt was sent, wait E
   seconds and go back to 1. Before each new attempt, undo every capture the failed
   attempt bound and every cleanup it registered: only the attempt that is judged leaves
   anything behind.
4. When W has passed, the last attempt is judged as in section 4.2 item 4: *failed*, or
   *inapplicable* in a precondition step. If the step's `poll` has `otherwise: cantTell` (since
   0.28.0, and not on a precondition step), the test is *cantTell* instead of *failed*, and the
   reason names the expectation that did not hold and the time waited.

`otherwise: cantTell` is for a step that waits for the first sign of something no specification
gives a time for: that a notification is delivered, or that a grant takes effect. W is then the
harness's own limit, and a server that takes longer has broken no rule. A MUST test that ends
*cantTell* still leaves the target non-conformant (section 9): the server has not shown that it
does it. Such a step asks for nothing more than the sign. What the delivery or the shared resource
must be like is for the next step, which has no `otherwise`, so that something wrong *fails*. A step that
waits for a second effect of a grant or a subscription that has worked once has no `otherwise`.

A transport error ends the step at once, as for any step (*cantTell*). A 429 or 503 that
waiting does not overcome (section 4.5) counts as an attempt whose expectations do not hold
yet; if it is still the answer when W has passed, the test is *cantTell*. Polling waits for
something to appear; it cannot prove that something never will. A test that needs an
absence polls for a later event that would have to follow it, then asserts the absence
with `none` (section 7, item 8).

### 4.5 429 and 503 (since 0.13.0)

A server may refuse a request for now: `429 Too Many Requests` when a client has sent too many
(RFC 6585 section 4), `503 Service Unavailable` when it cannot handle one at present (RFC 9110
section 15.6.4). Either may say when to come back with `Retry-After`. Neither is a finding: the
request was not answered, so it is no evidence either way. The engine therefore:

1. Sends a request, and if the answer is a 429 or 503, reads its `Retry-After`: delta-seconds,
   or an HTTP-date in any of the three forms RFC 9110 section 5.6.7 makes a recipient accept,
   counted from now and rounded up to whole seconds (zero for a date already past).
2. If that is at most the wait cap, 30 s unless the target sets `retryAfter.maxWait`, it waits
   that long and sends the request again, unchanged, at most 3 times unless the target sets
   `retryAfter.retries`. Each answer is treated the same way.
3. Stops when an answer is neither 429 nor 503, or carries no `Retry-After` (or one that is
   neither form), or asks for longer than the cap, or the retries are spent.

For a step, the answer it stops at is judged as in section 4.2, with these exceptions:
- A step whose `statusCode` names the status itself, as an integer (`429`, `[400, 503]`), is
  judged on the first answer as it came, without waiting: the refusal is what it tests. A class
  such as `"4xx"` does not name it, so such a step is waited for like any other.
- When the answer stopped at is still a 429 or 503 that the `statusCode` does not accept, the
  test is *cantTell*, naming the status and why the engine stopped, even in a precondition
  step. A polled step instead treats it as an attempt that does not hold yet (section 4.4).
- When the `statusCode` accepts it by its class (a `"4xx"` step and a 429), it is judged as it
  came.

Every attempt sent again appears in the step's record with the refusal that caused it. The same
waiting applies to every other request the engine sends: provisioning, prerequisites, derived
variables, token exchanges, `connegEquivalent` and `rdfIsomorphicWith` fetches and cleanup. One still refused there makes
the test *cantTell*, never *inapplicable*: an anonymous probe answered 429 does not show that a
target enforces no authentication, nor a grant service answering 503 that it cannot grant.

### 4.6 Paged results (since 0.13.0)

A step with `pages: M` (2 ≤ M ≤ 20) judges a paged result whole, whatever the server's page
size. Results such as a search's are "paginated according to the standard LWS pagination
model", with page URIs in `Link` headers that are dereferenced to retrieve the next pages.

1. Build and send the request as for any step (sections 4.2 and 4.5). Its response is page 1.
2. If page 1 is a 200 whose body is a JSON object with an `items` array, read on: while the
   last page read has a `Link` whose rel is `next` (parsed as in section 7, item 4, against that
   page's URL) and fewer than M pages have been read, GET its target as the step's identity, with
   the step's `accept`, if any, as `Accept`, and nothing else. A 429 or 503 is waited out as in
   section 4.5. A next page the identity cannot be sent to (section 5.2) is not read, and ends
   the test *cantTell*.
3. Evaluate the step's expectations against page 1, as for any step, except `json`: it reads page
   1's JSON object with its `items` replaced by the items of every page read, in order. An item's
   `id` from a later page is first resolved against that page's URL, since `equalsIri` resolves
   against the step's request URL. So `some`, `every` and `none` on `/items` judge every item.
4. The step fails, or makes the test inapplicable if it is a precondition, when a later page does
   not answer 200 with a JSON object whose `items` is an array, or when a `next` link names a page
   already read. Page M linking yet another page, or a page still refused after waiting, ends the
   test *cantTell*: the step cannot judge a result it has not read.
5. When a later page answers 404 or 410, the result may have changed since page 1 was read, and "Clients SHOULD
   restart" (lws10-index section 7.2). So the engine starts again from item 1, twice at most, before item 4 applies
   (since 0.27.0), if the step's method is GET or QUERY. What was read before stays in the step's record.
6. In a polled step, every attempt reads the pages again; a failure in step 4 is an attempt that
   does not hold yet (section 4.4).

Every page after the first appears in the step's record as an exchange of its own.

## 5. Identities and credentials

The registry is `lws10/identities.yamlld`. A step's identity is its own `as`, else the
test's `as`, else `alice`. Prerequisites are always created, and access granted, as alice
(section 4.3).

### 5.1 NoCredential

`anonymous` sends no Authorization header.

### 5.2 StorageAccessToken

Requests made as the identity carry `Authorization: Bearer <access token>`. Where the
token comes from depends on the target configuration:

1. **HarnessIssuedTokens.** The harness is the storage's authorization server, as in the
   touchstone reference scenario. It mints an RFC 9068 JWT:
   - header: `typ at+jwt`, alg `RS256` or `ES256`, `kid` of its current key;
   - claims: `iss ${as.issuer}`, `aud [${as.realm}]` (since 0.21.0; `${as.resource}` before), `sub` the identity's CID URL,
     `client_id` the harness client, `iat now-60`, `exp now+240` (since 0.27.0; `now` and `now+300` before), and a
     fresh `jti`. The storage's clock may be behind the harness's, and no draft has it allow for that.
2. **Configured subject credential.** Otherwise, if the target configuration gives the
   identity a subject credential (for example a did:key private JWK), the engine exchanges
   it at `${as.tokenEndpoint}` exactly as the token-exchange tests do.
3. **Static token.** Otherwise `token.<name>` from the target's properties, or the
   environment variable `TOUCHSTONE_TOKEN_<NAME>` (upper case, `-` becomes `_`).
4. **Open target.** On a target that does not enforce authentication, alice and bob
   send nothing.

A test keeps an identity's token until 30 s before its `exp` and then gets another (since 0.27.0), from items 1 and 2,
since a test may run longer than a token lasts. A fault identity's token is not replaced.

`identity.alice.cidUrl` and `identity.bob.cidUrl` come from the target configuration
(`cidUrl.<name>` property or `TOUCHSTONE_CID_URL_<NAME>`). The names before 0.15.0,
`webid.<name>` and `TOUCHSTONE_WEBID_<NAME>`, still count when the new ones are unset.

A **fault identity** starts from its basis identity's token and applies its `fault`
exactly as `vocab.yamlld` defines it.
- **Derivable from a real token:** SignatureCorrupted, AlgNone and UnknownKeyId need no
  signing key.
- **Need the AS's public key:** HmacWithPublicKey, HmacWithPublicKeyDer and HmacWithPublicKeyJwk
  (since 0.25.0, section 5.3) are derived from a real token too. The key is the one the storage would
  verify that token with: in the JWKS at `${as.jwksUri}`, fetched anonymously, the key named by the
  token's `kid`, or, if it has none, the only key or the first that verifies the token (since 0.27.0). Without a `jwks_uri` or such a key, or
  where it is a symmetric one, the identity cannot be produced.
- **Need the AS signing key:** every other fault needs HarnessIssuedTokens.
- **Expired** has a fallback: without that capability, the engine holds a real token
  until its `exp` has passed, provided that is at most 600 s away. The LWS OAuth Profile checks time
  "subject to an allowable clock skew between systems", without a bound, so the engine then (since
  0.26.0) sends a GET of `${test.container}` with the token, or of the resource whose realm it is for,
  every 10 s until the answer is a 401, and at most until 330 s after its `exp`: a skew of five minutes,
  and a margin for the clocks. A storage that still takes the token then is judged on that.

An identity that cannot be produced makes the test *inapplicable*.

**Another realm** (since 0.26.0, D-0173). An access token is for one realm, the protection space whose URI
its `aud` includes (LWS OAuth Profile sections 5.2.5 and 5.2.6), and a target may have more than one: its
notification service, say, may be a protected resource of its own. A client learns that from the 401, and
gets a token for the realm it names. So does the engine. When a request made as an identity, with a token,
is answered 401 with a `Bearer` challenge that carries `realm` and `resource_metadata`, and no such challenge
names the realm the token is for (`${as.realm}` at first), then:

1. The protected resource metadata at `resource_metadata` must name `${as.uri}` among its
   `authorization_servers`, since the run's credentials are for that server. If it does not, the test is
   *inapplicable*, naming the realm; if it cannot be read, *cantTell*.
2. The engine gets the identity a token for that realm: one it mints has it as its `aud`; a subject
   credential is exchanged with `resource` the URL that answered the 401, and a token whose `aud` lacks the
   realm is not presented (section 5.2.3 there), which makes the test *inapplicable*. So does a static token,
   which is for the storage. A fault identity's token for the realm has its fault.
3. It sends the request again, once. That answer is the one judged, and the 401 stays in the step's
   record.

This is so whatever `statusCode` the step expects: refused because it is for another realm, a faulty token
would pass a test of its fault without having been put to it. Which realm a URL is in is remembered for the
run, so later requests there carry the right token at once. A 401 that names the token's own realm, or none,
is judged as it came, and so is one to a request without a token.

**Where an identity acts** (D-0139). Every identity but `anonymous` acts on the target's origins
only: that of the URL the target is registered by, that of the storage root its description
names (section 4.1), and those the target's `origins` property lists. Most URLs a test uses are
the server's own words (a `Location`, a `Link`, a service endpoint), and one that names another
server must not send alice's token there. No request is sent to such a URL as an identity, nor
with an `Authorization` of the definition's own, and the test is *cantTell*, naming the URL.

### 5.3 SubjectCredential

`${credential.<name>}` is minted when first used in a test, with its audience taken from
`${as.issuer}`. It is the exact string presented as `subject_token`.

- **cid, HTTPS subject** (an identity with a `cidUrl`). A P-256 key pair per run.
  - `self.kid` is a fresh short identifier, and `self.publicJwk` is the public JWK,
    carrying that kid and `alg ES256`.
  - The harness serves the rendered `identityDocument` at the identity's CID URL as
    `application/ld+json`.
  - The document carries the run's key, so its URL is the run's too: the registry's cidUrl
    templates for these identities contain `${run.id}` (since 0.13.0). A verifier may cache a
    controlled identifier document, and a cached copy from an earlier run, at the same URL,
    would name a key the current credential is not signed with.
  - The JWS header `kid` is `self.kid`, and the document's verification method id is
    `${self.cidUrl}#${self.kid}`.
- **cid, DID subject** (an identity with no `cidUrl`). A P-256 key pair per run, unless
  the target pins one (for an authorization server that only issues tokens to
  pre-registered agents). DID documents extend controlled identifier documents, so the
  CID suite validates them as it does any other (CID suite section 1).
  - `self.cidUrl` is the did:key identifier: `did:key:z` + base58btc(varint 0x1200 ‖
    compressed point).
  - `self.kid` is that identifier's multibase value, the part after `did:key:`, so
    `${self.cidUrl}#${self.kid}` is the one verification method of the DID document the
    did:key method derives.
  - Nothing is hosted: the verifier derives the document from the identifier.
- In both cases the credential is a compact JWS built from the identity's
  `credentialHeader` and `credentialClaims` templates, signed ES256.
- **oidc.** The harness runs an OpenID Provider at `${fixtures.baseUrl}op`.
  - It serves OpenID Connect Discovery at `…/op/.well-known/openid-configuration` and a
    JWKS at the `jwks_uri` that document names.
  - It serves the subject's `identityDocument` at `${identity.oidc.cidUrl}`.
  - The ID Token is built from the templates and signed ES256 by the provider's key.
  - Its issuer stays at that URL from run to run, because a deployment may list it as a
    trusted issuer. Its signing key is new each run, under a new `kid`, at the same JWKS URL:
    a verifier that caches the JWKS finds the key by fetching it again when it meets a `kid`
    it does not know, as OpenID Connect Core section 10.1.1 describes key rotation. The
    subject's document names the provider and carries no key, so it keeps its URL too.
  - Unless the target pins that key (since 0.24.0), for a verifier that does not fetch the JWKS
    again, or that is given the provider's key as configuration. The pinned key is a P-256 private
    JWK, and the provider signs with it in every run. Its `kid` is the JWK's own, else its RFC 7638
    thumbprint, so the JWKS is the same every run. The rogue provider's key (below) is never pinned.
- **saml.** The harness IdP issues a `saml:Assertion` from the `samlAssertion` fields.
  Instants are xsd:dateTime in UTC. It is signed with enveloped XML-DSig using the
  identity's algorithm, and the serialized Assertion is base64url-encoded.

A **fault identity** mints its basis credential with its `fault` applied, re-signing
where the fault says "validly signed". UntrustedIssuer is minted by a second provider at
`${fixtures.baseUrl}rogue-op`, which serves its own discovery and JWKS but is named by no
identity document.

**A subject at `http`** (since 0.27.0). The CID URLs above are under `${fixtures.baseUrl}`, which may be an `http` URL on
a target of one's own. An authorization server "MUST support the https subject identifier type" (LWS OAuth Profile
section 5.2.4), and no draft has it take an `http` one. So when a step sends a credential of a subject whose CID URL is
an `http` URL, expects another status than a 4xx, and is answered 4xx, the test is *inapplicable*, naming the URL. A
server that takes the credential is judged as any other.

**HmacWithPublicKey** (since 0.23.0) makes the credential a verifier accepts if it lets the token's
`alg` choose how the key is used. It applies to a JWT credential, and since 0.25.0 to an access token
(section 5.2). The basis token's `alg` becomes `HS256`, every other header member and the claims stay
as they are, and the third part is the HMAC with SHA-256 (RFC 7518 section 3.2) of the first two. Its
key is the octets of this text: the public key of the pair that signs the basis token, as a
SubjectPublicKeyInfo, in the textual encoding of RFC 7468 section 13, with the label `PUBLIC KEY`,
base64 lines of 64 characters, and a line feed after every line, the last one too. An elliptic curve
key has a named curve and an uncompressed point. That is what `openssl pkey -pubout` writes. The key is
public, so such a credential proves nothing.

A verifier is fooled only by the form in which it holds the key itself, so two more faults (since
0.25.0) differ from this one in the MAC's key alone:

- **HmacWithPublicKeyDer:** the octets that the base64 lines above encode, the DER
  SubjectPublicKeyInfo.
- **HmacWithPublicKeyJwk:** the UTF-8 text of the JWK that gives the public key in the document a
  verifier reads it from: the subject's controlled identifier document, the OpenID Provider's JWKS or
  the authorization server's. Every member is in it, those that are not key parameters too, in that
  document's order, and there is no whitespace outside a string, as `JSON.stringify` writes the parsed
  JWK. It does not apply to a did:key subject, whose key no document gives as a JWK.

### 5.4 The inbox

For a target that declares ReachableFixtures, the fixture host also serves one inbox per
running test, at `${test.inbox}`: the URL a test gives a server as a notification
delivery target.

- **POST** to the inbox URL is recorded and answered `202 Accepted` with no body, or with
  the status the test scripted (below). Only the inboxes of tests that are running are open;
  any other path under `inbox/` is `404`. A body over 1 MiB is answered `413` and not
  recorded, and once an inbox holds 100 deliveries further ones are answered `429`.
- **PUT** to the inbox URL with a JSON body `{"respond": [s1, s2, ...]}` scripts the
  deliveries that follow (since 0.7.0): the next is answered `s1`, the one after `s2`, and
  so on, the last status answering every later delivery. Statuses are integers from 200 to
  599, at most 10 of them; anything else is `400`, and a PUT to an inbox that is not open is
  `404`. The answer is `204`. A scripted delivery is recorded like any other. Tests send
  this PUT as `anonymous`, before giving the server the inbox.
- **GET** returns the record as `application/json`:

  ```json
  {"deliveries": [{"method": "POST", "contentType": "application/ld+json; profile=\"https://www.w3.org/ns/lws/v1\"",
                   "headers": {"content-type": ["application/ld+json; profile=\"https://www.w3.org/ns/lws/v1\""], "...": ["..."]},
                   "body": {"type": "Notification", "...": "..."},
                   "activities": [{"type": ["Create"], "...": "..."}],
                   "status": 202, "receivedAt": "2026-10-02T14:00:00Z"}]}
  ```

  - `deliveries` lists what arrived, oldest first.
  - `headers` maps each header name, in lower case, to its field lines in order.
    `Authorization`, `Cookie` and `Proxy-Authorization` values are replaced by
    `[redacted]` (section 10).
  - `body` is the request body parsed as JSON. A body that does not parse is kept as a
    string.
  - `activities` is the body's `activity` as an array: the value itself when the server
    sent an array (a batched notification), a one-element array when it sent an object, and
    `[]` when the body has no `activity`. It spares a test from depending on whether a
    server batches, which the notification data model leaves to the server.
  - `status` is the status the inbox answered the delivery with (since 0.7.0).
  - `contentDigest` is what the fixture host found in the `Content-Digest` header (RFC
    9530): `present`, the `algorithms` named, and `valid`, true when every `sha-256` or
    `sha-512` digest given matches the body and at least one was given (null when absent).
  - `signature` is what it found in `Signature-Input` and `Signature` (RFC 9421) for one of the labels present in
    both. A sender may add signatures of its own (section 4.3 there), so the host looks at the first ten labels (at
    the first only, before 0.27.0) and records, in this order of preference: one that verifies; one it cannot decide
    on; one whose key it found; the first.
    - `present`, `label`, the names of the `covered` components in order, and the `created`,
      `keyid` and `alg` parameters (null when absent);
    - `keyResolved`, `keyInAuthentication` and `storageDescriptionIdMatches`: the keyid, a URL
      with a fragment, is split at the `#`; the part before it is fetched anonymously as the
      storage description (`Accept: application/cid, application/lws+cid;q=0.5,
      application/ld+json;q=0.4, application/json;q=0.3`). These say whether its `verificationMethod` has an `id` equal
      to the keyid or its fragment, whether `authentication` references that method, and
      whether the document's top-level `id` equals the URL fetched. Only a URL on the target's own host, or on one of
      its origins (section 5.2, since 0.27.0), is fetched (section 10);
    - `verified`: the signature base is rebuilt (RFC 9421 section 2.5) with `@method`,
      `@scheme`, `@authority`, `@path`, `@target-uri`, `@request-target` and `@query` taken from `${test.inbox}`
      as the server was given it (not from the request as a proxy in front of the fixture host
      delivered it), header components from the request, and `@signature-params` verbatim. It
      is then verified with the method's key, a `publicKeyJwk` or, since 0.27.0, a `publicKeyMultibase` (Ed25519,
      P-256 or P-384), under `alg`: `ecdsa-p256-sha256`, `ecdsa-p384-sha384`, `ed25519`, `rsa-pss-sha512` or
      `rsa-v1_5-sha256`. Without `alg`, the key says which: the JWK's `alg`, whose JWS algorithms RFC 9421 section
      3.3.7 allows, else its type and curve, and an RSA key that does not say may be for either of the two;
    - `reason`: why `verified` is not true, or null.

    A fact that the host cannot establish is null (since 0.27.0), and `reason` says why: the draft allows any algorithm
    of RFC 9421 and any verification method of CID 1.0, and the host does not know them all. That is so for another
    algorithm, curve or kind of verification method, a component with parameters, a derived component it does
    not know, a storage description on none of the target's origins, and one that is answered 429 or 503 or not at all.
    When a step reads the record, and its `json` expectations hold or not depending on whether the null facts are
    taken for true, the test is *cantTell*, as for a JWT (section 7, item 9).

  The fixture host records these facts and judges none of them; tests do.
- The record exists while the test runs and is discarded when it ends.

### 5.5 The harness as a client of the token endpoint (since 0.28.0)

RFC 8693 section 2.1 leaves it to an authorization server whether a client has to authenticate for a
token exchange, and the LWS OAuth Profile does not say. The requests meant here are those of a step
whose `method` is POST and whose `url` is `${as.tokenEndpoint}`, and those of section 5.2, item 2.

1. **A client of the target's.** With the target property `client.id`, each such request authenticates
   as that client, unless the step sets `Authorization` itself. The property `client.auth` says how, with a
   method of RFC 7591 section 2: `client_secret_basic`, the default, where the identifier and the secret are
   form-encoded first (RFC 6749 section 2.3.1); `client_secret_post`, which adds `client_id` and
   `client_secret` to a form body; or `none`, which adds `client_id` alone. The secret is in the
   environment variable `TOUCHSTONE_CLIENT_SECRET`; the property `client.secret` is for a throwaway one.
   There is no run with another `client.auth`, or without a secret for a method that needs one. The secret
   is a credential, so it is sent only to the target's origins (section 5.2); the `origins` property
   can name the authorization server's.
2. **A client that is refused.** When such a request is answered 400 or 401 with a JSON object whose
   `error` is `invalid_client`, the refusal may be of the harness and not of what the test is about. The
   engine then asks the token endpoint once a run, as the same client, with a token exchange that has nothing but
   its `grant_type`. If the answer to that is `invalid_client` as well, the test is *inapplicable*, a test that
   expects a refusal too, and the reason says what the target lacks. If it is anything else, the step is judged as
   any other: RFC 8693 section 2.2.2 has `invalid_request` for a subject token that is not valid.

## 6. Building a request

1. **Method.** `method` as written, one of GET, HEAD, POST, PUT, PATCH, DELETE, OPTIONS and
   QUERY (RFC 10008, since 0.6.0). A QUERY carries its body like a POST; it is safe, so a
   QUERY step may be polled.
2. **URL.** Expand the `url` template. A relative reference resolves against
   `${target.baseUrl}`.
3. **Headers.** Send only these:
   - `Accept` from `accept`, and `Content-Type` from `contentType`, each an expanded template
     (since 0.18.0);
   - `If-Match` from `ifMatch`, where the value `current` means the engine first HEADs
     the URL as the same identity and sends the ETag it returns, or no If-Match if there
     is none or, since 0.26.0, if it is a weak one, with which no `If-Match` holds (RFC 9110
     section 13.1.1). A HEAD still answered 429 or 503 after waiting (section 4.5) does not say
     whether there is one: *cantTell* (D-0148);
   - `Link` from `linkHeaders`, with each entry serialized as
     `<href>; rel="rel"[; type="mediaType"]`, joined by `, ` into one field;
   - each `otherHeaders` entry in order;
   - `Authorization` per the identity (section 5), which is a definition error if an
     `otherHeaders` entry also sets it and the identity is not anonymous;
   - plus `Host`, `Content-Length` and `User-Agent: touchstone/<version>`.
4. **Body.** At most one of these:
   - `body`: the expanded template, as UTF-8.
   - `bodyURL`: the fixture file's bytes, unchanged.
   - `bodyJSON`: the expanded value, serialized compactly as UTF-8 JSON; Content-Type
     defaults to `application/json`.
   - `bodyForm`: the expanded members, form-urlencoded in document order; Content-Type
     defaults to `application/x-www-form-urlencoded`.

## 7. Evaluating a response

Expectations are checked in this order; a capture is bound as soon as its expectation
passes:

1. **`statusCode`.** Passes if the status equals any listed integer, or falls in any
   listed class (`"4xx"` means 400–499).
2. **`contentType`.** Compares the response Content-Type's essence (type/subtype, lower
   case, parameters dropped) with the expected value's essence. The expected value is a media
   type or, since 0.18.0, a media variable: `${media.lws}` expects `application/ld+json`, and a
   test about the profile parameter checks the `Content-Type` header with `otherHeaders`.
3. **`location`.** `Location` must be present, and a URI reference (RFC 3986 section 4.1): a
   value that is none fails the expectation. The value, resolved against the request
   URL, is captured. With `cleanup: true` it is also registered for deletion, if it can be a
   new resource (section 10).
4. **`linkHeaders`.** Parse every `Link` field line per RFC 8288 section 3:
   comma-separated link-values, quoted parameters, space-separated relation lists.
   Resolve targets and `anchor`s against the request URL. The links of a response are those of
   one resource: the request URL's, except (since 0.26.0) on a 201 with a `Location`, where they are
   the new resource's, which the `Location` names. A value without an `anchor` is a link of that
   resource; ignore one whose `anchor` names another. For each expectation, a *matching link* is one that:
   - has `rel` among its relation types (registered names compared case-insensitively,
     URIs exactly); and
   - equals `href` after resolution, if `href` is given; and
   - has a `type` parameter equal to `mediaType` (case-insensitive), if `mediaType` is
     given.

   With `absent: true` there must be no matching link; otherwise there must be at least
   one. `capture` binds the first match's resolved target.
5. **`otherHeaders`.** The header name compares case-insensitively. The field lines are
   the header's values in order; the combined value is those lines joined by `, `.
   - `headerValue`: some line or the combined value equals it exactly, after trimming
     outer whitespace.
   - `present: true`: the header is present; `present: false`: it is absent.
   - `differsFrom`: the header is present and no line equals the value.
   - `matches`: the pattern finds a match in some line or in the combined value.
   - `capture`: binds the combined value.
   - `captureIri` (since 0.26.0): the combined value is a URI reference (RFC 3986 section 4.1), and what
     it resolves to against the request URL is bound. A header that is absent, or whose value is no URI
     reference, fails.

   An entry `{anyOf: [...]}` (since 0.27.0) has two or more such expectations, on the same header or on several, and
   passes if one of them does. They capture nothing.
6. **`authenticationChallenge`.** Parse every `WWW-Authenticate` line into challenges
   per RFC 9110 section 11.6.1. auth-params may be tokens or quoted strings (unquote the
   latter), and their order is irrelevant. The expectation passes if some challenge has
   the scheme `wwwAuthenticate` names (case-insensitive) and satisfies every `params`
   entry. `asUri` and `realm` are shorthand for `params` entries naming `as_uri` and
   `realm`, the parameters of the drafts before 19 October 2026, which no definition uses any
   more: a string is the exact value (`paramValue`), and an object carries `present`,
   `matches` or `capture`. Each `params` entry is checked as follows:
   - the name matches case-insensitively;
   - `present: true` means the parameter is there;
   - `paramValue` means its value equals the expanded template;
   - `matches` means the pattern finds a match in its value;
   - `sameOrigin` (since 0.14.0) means its value, resolved against the request URL, has the
     scheme and authority of the expanded template, resolved likewise: schemes and hosts
     compare case-insensitively, an absent port is the scheme's default (443 for https, 80 for
     http), and user information compares exactly.

   Captures come from that challenge.
7. **Body.**
   - `bodyEmpty`: zero bytes of content were received.
   - `bodyMatches`: the body, decoded as UTF-8, contains a match.
   - `bodyURL`: the body's bytes equal the fixture's bytes exactly.
8. **`json`.** Parse the body as JSON; if it does not parse, every `json` expectation
   fails. A body is one JSON text (RFC 8259 section 2), so one with anything but whitespace
   after its value does not parse, and neither does one with a member named twice in one
   object, since its readers would not agree on what it says (section 4 there; D-0146). Each expectation selects a value with its RFC 6901 pointer, and its operators
   are then checked in the order they appear:
   - If the pointer selects nothing, the expectation fails. With `optional: true` it
     passes vacuously instead. `exists: false` passes precisely when nothing is
     selected.
   - `asArray: true` (since 0.27.0): a selected value that is not an array counts as an array with that one element,
     before any operator reads it, wherever it stands in the expectation. JSON-LD writes a collection of one either
     way, and the drafts' "collection of one or more" does not say which.
   - `equals`: deep JSON equality with the expanded value; numbers compare numerically,
     objects ignore member order.
   - `equalsIri`: the selected string, resolved against the request URL, equals the
     expanded value.
   - `sameOrigin` (since 0.14.0): the selected string, resolved against the request URL, has
     the scheme and authority of the expanded value, as in item 6.
   - `hasValue`: the selected value equals the expected value, or is an array
     containing an element equal to it.
   - `matches`: the pattern finds a match in the string. A value that is not a string is
     matched as its compact JSON text.
   - `count`: the array's length, or the object's number of members.
   - `jsonType`: one of string, number, boolean, null, array, object.
   - `minimum`, `maximum` (since 0.19.0): the selected value is a number, at least or at most
     the given one, inclusive. With `minus`, a pointer into the same document (the element,
     inside `some`, `every` or `none`), the number it selects is subtracted first, and both
     must be numbers: `{pointer: /exp, minus: /iat, maximum: 300}` holds when `exp` is at most
     300 more than `iat`. `minus` alone checks nothing; the schema requires a bound beside it.
   - `some`, `every`, `none`: apply the nested expectations to each array element, with
     pointers relative to the element; the selected value must be an array. `some`
     needs one element satisfying all nested expectations; `every` needs all elements to;
     `none` needs no element to.
   - `capture`: binds the selected value (a string as-is, otherwise its compact JSON). Never
     inside `some`, `every` or `none`, where more than one element may match.
   - `captureIri` (since 0.26.0): the selected value is a string and a URI reference, and what it
     resolves to against the request URL, as for `equalsIri`, is bound. Anything else fails. Not inside
     `some`, `every` or `none` either. A URL that a later step uses is captured this way, since a
     server may give it as a relative reference.
9. **`jwt`.** Expand `token` and decode the compact JWS header and payload; a
   malformed token fails.
   - With `jwks`: fetch the JWKS anonymously and select the key named by the header's
     `kid`. A token without one, which RFC 7515 section 4.1.4 allows, may be signed with any key there that is not for
     encryption (since 0.27.0; only the key of a JWKS with one, before). The signature must verify with a key selected,
     and is *cantTell* when it verifies with none and the engine cannot decide on one. A
     header `alg` of `none` always fails. The engine verifies the RSA algorithms of RFC 7518
     (`RS…`, `PS…`), `ES256`, `ES384`, `ES512` and `EdDSA` (RFC 8037); any other asymmetric
     one it cannot decide on, which is *cantTell* (D-0148).
   - Then check the `header` and `claims` expectations as in item 8.
10. **`connegEquivalent`.** Fetch the step's URL once per listed media type, in order,
    as the same identity and with that type as `Accept`.
    - Each response must be 200, with a Content-Type whose essence equals the requested
      type.
    - All bodies must be byte-identical. When they are not, the report says whether
      their JSON-LD graphs are still isomorphic, since "re-serialized" and "different
      content" are different defects (D-0044).
11. **`rdfIsomorphicWith`** (since 0.14.0). Fetch the step's URL again as the same identity,
    with the given media type as `Accept`, as for `connegEquivalent`; since 0.17.0 it may carry
    parameters, such as `profile`, which are sent as given, and since 0.18.0 it may be a media
    variable, such as `${media.lws}`. It must answer 200. Read
    both that response and the step's as RDF datasets, each by the essence of its own
    `Content-Type`: `application/ld+json`, `application/lws+json` and `application/json` as
    JSON-LD 1.1 with the bundled contexts and nothing fetched (D-0026), `text/turtle`,
    `application/trig`, `application/n-triples` and `application/n-quads` in their syntaxes,
    each with the URL it was fetched from as its base. Any other media type, or a body that
    does not parse, fails the expectation. The two datasets must be isomorphic (RDF 1.2
    Concepts, "RDF Dataset Comparison"), blank nodes mapped one to one. This is how lws10-core
    section 11.1.1 says a representation in an RDF media type other than JSON-LD conforms to the
    LWS profile: it is isomorphic to the JSON-LD in the profile.

## 8. Matching rules

- **Regular expressions** use the dialect common to java.util.regex, Python `re` and
  PCRE2.
  - Allowed constructs:
    - literals, `.`, character classes (including `\d`, `\s`, `\w` and their negations);
    - anchors `^` and `$`, and `\b`;
    - groups `(...)` and `(?:...)`, and alternation;
    - the greedy quantifiers `* + ? {m,n}`;
    - lookahead `(?=...)` and `(?!...)`;
    - a leading `(?i)` for case-insensitive matching.
  - Not allowed: lookbehind, backreferences, named groups, lazy or possessive
    quantifiers, and other inline flags. An ECMAScript engine translates the leading
    `(?i)` into the `i` flag.
  - Matching is an unanchored search.
- **IRIs** are resolved by RFC 3986 section 5 and compared as strings after resolution
  (no case or percent-encoding normalization).
- **Media types** compare by essence: type/subtype in lower case, parameters ignored.

## 9. Outcomes, verdict and EARL

| Outcome | When | EARL |
|---|---|---|
| passed | every step passed | `earl:passed` |
| failed | a non-precondition expectation failed | `earl:failed` |
| inapplicable | a capability, identity, service or precondition is absent, or the storage does not take the links of a prerequisite (section 4.3) | `earl:inapplicable` |
| cantTell | the engine could not decide: transport error, timeout, setup failure, a polled step with `otherwise: cantTell` whose time ran out (section 4.4), a 429 or 503 that waiting did not overcome (section 4.5), an unresolvable variable that is not an optional feature, or a run that was ended before the test had (section 4.1) | `earl:cantTell` |
| untested | not run (deselected) | `earl:untested` |

- **Verdict.** The target conforms when no MUST test *failed* and no MUST test ended
  *cantTell*. Failures of SHOULD and MAY tests are advisory. The report lists
  inapplicable MUST tests separately, with their reasons: they are coverage the run did
  not have, not evidence either way.
- **EARL.** Each assertion's `earl:test` is the test's IRI, and the test case carries
  `touchstone:verifies` for each `requirements` IRI (as EarlReport does today).
- **Exit codes** are as in docs/distribution.md: 0 conformant, 1 non-conformant, 2
  harness or definition error.

## 10. Cleanup, redaction and safety

- **At test end.** DELETE every location registered with `cleanup: true`, and every grant
  a prerequisite created, in reverse order, as the identity that created it. Then DELETE `${test.container}` with
  `Depth: infinity` and an `If-Match` as for `ifMatch: current` (section 6, item 3).
- **At run end.** Do the same for `${run.root}`. If the server refuses recursive delete
  (it is a MAY), delete bottom-up by listing. Cleanup failures are logged with the URL
  left behind and never change an outcome (D-0027).
- **Only what the run created** (D-0139). A `Location` can be a new resource only if it is on one
  of the target's origins (section 5.2) and is neither the URL the request was sent to, nor the
  URL the target is registered by, nor `${run.root}`, nor above one of them by its path. Paths
  are compared with their escapes decoded and their dot segments resolved, and a query does not
  tell two URLs apart unless the registered URL has one. Any other `Location` is not deleted. A
  member of a listing is deleted only if it can be a new resource in the same sense and is in
  the container by more than the listing: its path is below the container's, or its own
  `rel="up"` link names the container. What is left is logged.
- **Redaction.** Traces keep method, URL, status and headers. Strip `Authorization`,
  `Cookie`, `Set-Cookie`, `DPoP` and `Proxy-Authorization` values, and every
  `subject_token`, `access_token`, `refresh_token` and `id_token` in bodies, forms and
  query strings, before anything leaves the engine. The same in the values of the other
  headers, where a `Location` or a `Link` may carry a query, and any JWT anywhere, whatever
  it is called. Keep the rest of `WWW-Authenticate`, which is
  the evidence a 401 test exists to capture (D-0044).
- **Untrusted input.** Target responses are untrusted input. JSON-LD contexts named in
  responses are resolved only from the bundled set, never fetched (D-0026). Only
  pre-registered targets are addressed (DESIGN.md 7.1). The fixture host serves only the
  documents section 5's identities define and the inboxes of the tests that are running
  (section 5.4). The only request it makes on its own is the storage-description fetch of
  section 5.4, and only to the target's host or, since 0.27.0, one of its origins.

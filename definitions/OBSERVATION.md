# Judging the LWS client rules

**Status: format 0.28.0 (2026-12-24, DECISIONS.md D-0178, approved by Erich); 0.22.0 on 2026-12-19, D-0133, approved 2026-12-24; 0.19.0 on 2026-12-01, D-0122, approved 2026-12-24; 0.18.0 the same day, D-0116, approved 2026-12-24; 0.17.0 the same day, D-0115, approved 2026-12-24; 0.16.0 frozen on 2026-10-29, D-0104; 0.15.0 on 2026-10-26, D-0101, approved 2026-12-24; 0.14.0 on 2026-10-19, D-0100, approved 2026-12-24; 0.13.0 on 2026-10-08, D-0091; 0.12.0 on 2026-10-07, D-0087; 0.11.0 on 2026-10-05,
D-0083; 0.10.0 the same day, D-0082;
0.9.0 the same day, D-0081; 0.8.0 the same day, D-0079, after Gate C.** 0.9.0 adds tasks and
faults (section 6) and two annotations, `repeat` and `containerEmpty` (sections 4.6 and 4.7).
0.10.0 adds the session's OpenID Provider and identity documents (sections 4.1 and 4.2), what the
recorder knows of a token request (sections 4.9 and 4.10), the conditions `form` and `credential`
(section 5), and the fault `tokenExpired`. 0.11.0 adds deliveries, the notifications the session
sends a client's inbox (sections 3, 4.11 and 4.12), and four forgery faults. 0.12.0 adds the
session's SAML identity provider as a source of credentials (section 4.9). 0.13.0 changes only
server tests (`EXECUTION.md`), as does 0.18.0, whose media variables (`${media.lws}` and the like) a rule's conditions cannot use, since a rule has no variables, and a drive's arguments do not yet (D-0116). 0.19.0's number bounds on a JSON expectation, `minimum`, `maximum` and `minus` (`EXECUTION.md` section 7, item 8), apply to a rule's `credential` and `form` checks as well (D-0122). None of those changes anything an earlier rule relies on. 0.14.0
follows the LWS drafts of 19 October 2026, in which a 401 names protected resource metadata
(RFC 9728) and links to a storage instead of naming a realm: `discoveryValid` replaces
`realmContainsRequest` (section 4.10), the decoy's 401 links to a storage of its own, and the
roles `protectedResourceMetadata` and `decoyStorage` are new (section 4.2). Section 12,
format 0.16.0's `drive`, was frozen at Gate D on 2026-10-29 (D-0104); phase C8.1 implements it.
0.22.0 adds the role `unknownService` (section 4.2), which was `unknown` before, and lets a condition
name the role `protectedResourceMetadata`, which the schema had left out (D-0133). 0.28.0 adds the
area `access` (section 8), for the rules on access requests and grants, which were in `core`, and lets a
condition name the role `decoyStorage`, which the schema had left out too (D-0178). This
is the contract the client service (`harness-clients`) must implement to judge a client's
traffic against the client rules, the `ObservationTest` entries under `lws10/clients/`.
`EXECUTION.md` is the contract for server tests, where Touchstone plays the client. Here the
developer drives their own client against a session ([CLIENT-TESTING.md](../CLIENT-TESTING.md)),
and Touchstone plays the servers and judges what it receives. Where this document cites
`EXECUTION.md`, the rule there applies unchanged.

Key words MUST, SHOULD and MAY in this document are about the client service, not about the
client under test.

## 1. Scope

The service records every exchange of a session (section 3). It annotates each with facts
only the server knows (section 4) and judges it against every rule in scope. A rule selects
exchanges, its *trials*, and states what must hold of each (sections 5 to 7). Some rules need
a task, which the developer starts, and some tasks arm a fault (section 6). Over the
session, a rule's trials decide its outcome (section 8).

Everything a rule asserts is in its definition. The service adds no assertions and softens
none, and a rule's `guidance` is advice that never decides anything.

## 2. Loading rules

1. **Where they live.** The root is `lws10/clients/manifest.yamlld`, traversed as in
   `EXECUTION.md` section 2.4. The server root `lws10/manifest.yamlld` does not include it,
   and no server manifest includes anything under `clients/`. Every entry under `clients/` is
   an `ObservationTest`, and no `ObservationTest` lives anywhere else.
2. **YAML, schema and JSON-LD** are checked as in `EXECUTION.md` sections 2.1 to 2.3, against
   the same schema.
3. **Lint.** The service refuses to start on rules that fail a check. The checks of
   `EXECUTION.md` section 2.5 that apply hold here too:
   - names are unique across all manifests, server and client;
   - `id` is `#` + `name`;
   - no value names an example host;
   - every `requirements` IRI is in the catalog.

   Client rules add four checks:
   - a rule cites at least one requirement that binds a `Client` or a `Receiver`
     (`touchstone:appliesTo`, D-0076), the mirror image of the server-side check;
   - a rule's level is no stronger than the strongest level of the requirements it cites;
   - no value outside a drive's `args` (section 12) contains `${`, because rules have no
     variables;
   - no expectation has `capture`, because nothing passes from one trial to another.

## 3. The exchange

The recorder keeps each request and its answer.

- **The request:** the method, the URL resolved against the session's public origin, the
  header fields in order, and the body. Rules judge the body whole, as the exchange is
  recorded; the traffic log then keeps its first 64 KiB. A body larger than the session's
  request bound (1 MiB) is refused `413` before any server sees it (CLIENT-TESTING.md section
  8.2).
- **The answer:** the status, the header fields, and the first 64 KiB of the body.
- **Its annotations** (section 4).

A rule sees the exchange as the developer sees it in the traffic log, redacted (section 9).
The recorder computes annotations from the request before redaction, so no rule needs a raw
credential.

**A delivery** (since 0.11.0) is the other way round: a notification the session POSTs to an
inbox a client named, in a subscription or an access grant, and the inbox's answer. Its role is
`delivery` and it has no `server`; its URL is the inbox's, `statusCode` is the inbox's status,
and the body judged is the session's. When nothing answered, because the outbound guard refused
the inbox (CLIENT-TESTING.md section 8.3), the connection failed, or the driver's inbox got no
verdict from the client it drives (section 12), its status is 0, which no
`statusCode` matches. The recorder computes for it only `deliverySignature` and `fault`.

Two kinds of exchange stay in the log but are never trials:
- CORS preflights (role `preflight`), which the browser sends rather than the client's code;
- requests refused by a session bound (role `limited`: rate, body size, storage, or how long a
  resource's links may be). No server saw them, except a JSON Patch whose result would go past
  the storage's bounds, and a write that would leave a resource with more links than a response
  can carry: only applying it shows that.

## 4. Annotations

The recorder MUST compute these for every exchange. It reads the session's state as it was
before the exchange, so that an answer never vouches for its own request.

### 4.1 `server`

Which of the session's servers the request addressed:
- `storage`, for a URL under `{base}/s/{sid}/storage/`;
- `authorizationServer`, for one under `{base}/s/{sid}/as/`, or for its RFC 8414 metadata
  URL;
- `openidProvider` (since 0.10.0), for one under `{base}/s/{sid}/op/`;
- `identityHost` (since 0.10.0), for one under `{base}/s/{sid}/id/`, where the identities'
  documents are.

Any other URL of the session has no server, and its role is `unknown`. The session's SAML identity
provider (since 0.12.0) is not a server here: it serves nothing, and the session API, which is not
recorded, hands out its assertions.

### 4.2 `role`

What the request addressed, as the session's server found it:

| Role | Server | What the URL is |
|---|---|---|
| `storageDescription` | storage | the storage description |
| `container` | storage | a container at its own URL, the storage root included |
| `page` | storage | a page of a container's listing |
| `dataResource` | storage | a data resource |
| `linkset` | storage | a resource's linkset |
| `accessGrants`, `accessRequests` | storage | the access grant or access request service's endpoint |
| `accessGrant`, `accessRequest` | storage | a grant or request that service created |
| `subscriptions` | storage | the NotificationService's endpoint |
| `subscription` | storage | a subscription it created |
| `typeIndex`, `typeSearch` | storage | the Type Index Service, the Type Search Service |
| `searchPage` | storage | a page of index or search results |
| `decoy` | storage | any decoy (CLIENT-TESTING.md section 6.1) |
| `decoyStorage` | storage | the description of the storage a decoy's 401 links to: the first decoy's, whose storage root is on another origin (since 0.14.0), or the second's, whose root is on the session's origin. None since D-0130: the decoys' 401s link to the session's own storage, and the vault storages are gone |
| `protectedResourceMetadata` | storage | a resource's protected resource metadata, at the RFC 9728 well-known URL (since 0.14.0) |
| `asMetadata`, `asJwks`, `asToken` | authorizationServer | its metadata, JWKS and token endpoint |
| `opDiscovery`, `opJwks`, `opAuthorize`, `opToken` | openidProvider | its OpenID Connect Discovery document, JWKS, authorization endpoint (with its sign-in form) and token endpoint |
| `identityDocument` | identityHost | an identity's controlled identifier document |
| `keyDocument` | storage | a document under the storage that claims to be its description, which the forgery `forgedForeignKeyDocument` names (since 0.11.0) |
| `delivery` | none | a notification the session sent an inbox (section 3; since 0.11.0) |
| `unknownService` | storage | the endpoint of the service of a type no specification defines that the storage description lists first (the extensions trap, CLIENT-TESTING.md section 6.1), which answers 404 to anyone (since 0.22.0; `unknown` before) |
| `unknown` | any, or none | nothing: no resource and no endpoint |

A role is the server's view, not the client's intent. A URL the client built that names
nothing is `unknown`, and `builtBy` says what it was built from.

### 4.3 `issued`, `builtBy` and `builtFromRole`

**The ledger** holds every URL of the session that the session handed out, without its
fragment, and the first way it was handed out:
- the storage URL, which the session's description gives;
- in an answer:
  - the `Location` and `Content-Location` fields;
  - every `Link` target;
  - a challenge's `resource_metadata` (since 0.14.0), and, from a server behind a proxy that
    still sends one, its `as_uri` and the metadata URL that RFC 8414 section 3.1 derives from it;
  - for each issuer in the `authorization_servers` of protected resource metadata, the metadata
    URL that RFC 8414 section 3.1 derives from it;
  - every absolute `http` or `https` string in a JSON body that the server generated: a
    listing, a page, the storage description, the metadata, a service's answer, an identity
    document, the OpenID Provider's discovery document;
  - for an OpenID Provider an identity document names, the discovery URL that OpenID Connect
    Discovery section 4 derives from its issuer.

URLs are resolved against the request URL and compared as strings, as in `EXECUTION.md`
section 8.

**`issued`** is true when the request URL, without its fragment, was in the ledger before
the request.

**`builtBy`.** For a URL that was not issued, the recorder looks for the issued URL it was
built from. That URL has the same scheme and authority, and is related in one of two ways:
- `query`: it has the same path and a different query, or no query where this one has one;
- `path`: failing that, its path is a proper prefix of this one's ending at a `/`, so the
  built URL extends it; or the two paths are equal up to and including their last `/`, so the
  built URL is a sibling.

Where several URLs qualify, the one with the longest path wins, then the one issued first.
When none does, `builtBy` is absent.

**`builtFromRole`** is the role of the most recent exchange for the URL it was built from. It
is absent when the client never requested that URL.

### 4.4 `presentation`

The set of places the request carried a credential:
- `bearer`: an `Authorization` field with the scheme `Bearer`, compared case-insensitively;
- `otherScheme`: an `Authorization` field with any other scheme;
- `query`: an `access_token` query parameter, or a query parameter whose value is a token
  the session issued;
- `form`: an `access_token` member of an `application/x-www-form-urlencoded` body;
- `otherHeader`: a token the session issued, in any other header field (a cookie, a header of
  the client's own).

The set is `{none}` when there is no credential. The session's tokens are every access token
it handed out, through the session API or its token endpoint. The recorder compares them by
value, in memory.

### 4.5 `methodAdvertised`, `patchFormatAdvertised` and `queryFormatAdvertised`

For every URL, the recorder keeps the last value of `Allow`, `Accept-Patch` and `Accept-Query`
in an answer for that URL with a status of 2xx, 304, 405 or 415. It keeps each field
separately, so an answer without one of them leaves its earlier value in place. Answers to
any identity count.

From those values, as they stood before the request:
- `methodAdvertised`: the request's method is listed in `Allow`. Methods compare
  case-sensitively (RFC 9110 section 9.1).
- `patchFormatAdvertised`: the essence of the request's `Content-Type` is listed in
  `Accept-Patch`.
- `queryFormatAdvertised`: the essence of the request's `Content-Type` is listed in
  `Accept-Query`.

Each is false when the field was never seen for the URL, or when the request has no
`Content-Type`.

### 4.6 `repeat` (since 0.9.0)

For every URL, the recorder keeps the method, the essence of the `Content-Type` and the
SHA-256 of the body of the latest request to it. `repeat` is true when the request has the
same three as the request to the same URL before it. Preflights and requests a bound refused
are left out of this, as they are left out of trials.

### 4.7 `containerEmpty` (since 0.9.0)

True when the request addressed a container, its role being `container`, that had no members
when the request arrived. False for anything else.

### 4.8 `fault`

The fault that fired on the exchange (section 6.2), or none. It appears in the traffic log. A
rule does not name it: a rule's trigger is the answer a fault produces, such as a 503, so a
server that gives the same answer for a reason of its own triggers the rule as well.

### 4.9 The credential of a token request (since 0.10.0)

For a POST to the session's token endpoint (role `asToken`) with an
`application/x-www-form-urlencoded` body, the recorder reads the `subject_token` parameter, the
authentication credential, before redaction. Each of these is absent when the request has no
such body or no `subject_token`:

- **`credentialSource`:** where the credential came from.
  - `openidProvider`: an ID Token the session's OpenID Provider issued, compared by value.
  - `samlIdentityProvider` (since 0.12.0): a SAML 2.0 assertion the session's SAML identity
    provider issued. The token is decoded as base64url, or else as base64, and its bytes compared
    with those of the assertions the provider handed out, so any base64 form of one counts. The
    XML is never parsed.
  - `authorizationServer`: an access token the session issued (section 4.4).
  - `selfIssued`: any other JWT whose `kid` header, or `iss`, `sub` or `client_id` claim, names
    one of the session's identities: its URL, or that URL with a fragment. That is a credential
    the client signed itself, or tried to.
  - `other`: anything else, such as a JWT about a subject outside the session.
- **The credential's header and claims,** when it is a compact JWT: three base64url segments,
  the first two of them JSON objects. The `credential` condition (section 5) judges them. The
  signature is never kept.
- **`audienceIncludesAs`:** the JWT's `aud` claim is the session's authorization server's issuer
  identifier, or an array that contains it. False when `aud` is absent.
- **`identifiersAgree`:** the JWT's `sub`, `iss` and `client_id` claims are the same string.
  False when any is absent or is not a string.

### 4.10 `discoveryValid` (since 0.14.0)

For a token request whose form body has a `resource` parameter. Before it asks for a token, a
client must check what a 401 told it against the URL that drew the 401 (LWS OAuth Profile section
5.2.3): the `resource_metadata` URL has that URL's scheme and authority, and the protected resource
metadata names that URL as its `resource`. If a check fails, it must not ask for a token with what
it was told. And the token's `resource` is that URL (section 5.2.5.1), which the authorization
server maps to its realm.

The recorder keeps, for each URL of the session that drew a 401 with a Bearer challenge naming
protected resource metadata, whether the checks pass for it; and each such 401 that no token request
has answered yet. A token request answers one 401 of the URL its `resource` names, and no other: a
client with several requests in flight draws several, and asks for a token for each in its own time
(D-0145). It knows the protected resource metadata the session serves, which names
the URL requested for every URL but the second decoy's, whose names the storage root (D-0119). The
third decoy's 401 names its metadata on the second origin, so for it the first check alone fails
(D-0126). `discoveryValid` is true when the request's `resource` drew a 401 still unanswered and the
checks pass for it; false when they fail, or when it drew none and some other URL has drawn one since
the previous token request, as for a storage a client still asks a token for, as the drafts before
15 December 2026 had it; and absent when neither did, as when a client renews a token on its own.

From the drafts of 19 October to 14 December 2026 (D-0100 to D-0129) the `resource` was the storage
the 401's `Link` named (rel `https://www.w3.org/ns/lws#storage`), and a third check asked that the
storage description of that storage have a `StorageRoot` on the URL's origin; the recorder then
kept, for each storage a 401 linked to, whether the checks passed for the latest request it was
linked for. The draft of 15 December 2026 dropped the storage, and added a check after the token:
its `aud` includes the challenge's `realm`, which `client-token-aud-includes-realm` judges where the
token would be presented (D-0130).

`realmContainsRequest` (0.10.0 to 0.13.0) judged the check the drafts before 19 October 2026
asked for instead: that the URL was logically contained within the challenge's realm.

### 4.11 `deliverySignature` (since 0.11.0)

For a delivery, how the session made its HTTP Message Signature:
- `genuine`: with the key the storage description publishes, as lws10-notifications-webhook
  section 5 describes;
- `unpublishedKey`, `alteredBody`, `keyidWithoutFragment`, `foreignKeyDocument`: forged, by the
  fault of section 6.2 with the same name after `forged`.

Absent for anything but a delivery.

### 4.12 `inboxShared` (since 0.11.0)

For a POST to the NotificationService whose JSON body has a string `inbox`: whether a
subscription the storage held when the request arrived already delivers to that inbox. Absent for
anything else.

## 5. Conditions

`observe`, `expect` and a trigger's `after` are conditions on one exchange. A condition holds
when every term it has holds. The terms, in the order they are checked:

1. **`server`, `role`, `method`, `builtBy`, `builtFromRole`, `credentialSource`,
   `deliverySignature`:** a value or a list. The annotation, or the request's method, equals a value listed. An absent annotation
   equals nothing.
2. **`statusCode`:** the status the session answered, matched as in `EXECUTION.md` section
   7.1.
3. **`issued`, `methodAdvertised`, `patchFormatAdvertised`, `queryFormatAdvertised`,
   `repeat`, `containerEmpty`, `audienceIncludesAs`, `identifiersAgree`,
   `discoveryValid`, `inboxShared`:** the annotation equals the boolean. An absent annotation equals
   neither `true` nor `false`.
4. **`presentation`:** a value or a list. Every place in the annotation is listed, so
   `presentation: bearer` fails a request that also carried its token in the query string.
5. **`contentType`:** the essence of the request's `Content-Type` equals the value, as in
   `EXECUTION.md` section 7.2. A request without one fails.
6. **`linkHeaders`, `otherHeaders`:** as in `EXECUTION.md` sections 7.4 and 7.5, applied to the
   request's header fields, with link targets resolved against the request URL. Redacted
   fields are seen redacted (section 9).
7. **`bodyMatches`, `json`, `form`:** as in `EXECUTION.md` sections 7.7 and 7.8, applied to the
   request body. `equalsIri` resolves against the request URL. A body that is not JSON fails
   every `json` term. `form` (since 0.10.0) takes `json` expectations and applies them to an
   `application/x-www-form-urlencoded` body seen as a JSON object: each parameter name, decoded,
   with its first value, a string. Any other body fails it. Credentials in it are seen redacted
   (section 9).
8. **`credential`** (since 0.10.0): `header` and `claims`, each a list of `json` expectations, as
   in `EXECUTION.md` section 7.9, applied to the header and claims of the token request's
   credential (section 4.9). A request without a credential that is a JWT fails it.
9. **`anyOf`:** at least one of the listed conditions holds.

A rule has no variables, so every template in it is a literal. Regular expressions are
those of `EXECUTION.md` section 8.

## 6. Selecting trials

The service applies every rule in scope to every exchange, in the order the log numbers
them, as each is recorded.

**Without `after`,** an exchange is a trial when it satisfies `observe`.

**With `after`,** a rule judges "the next X after Y". It keeps a list of open triggers, and
for each exchange, in order:
1. If the exchange satisfies the rest of `observe` and closes an open trigger, it is a trial,
   once, however many triggers it closes. It closes a trigger whose `sameTarget` is set when it
   requests the trigger's URL, fragments ignored, and any other trigger regardless of URL. All
   the triggers it closes close.
2. Then, if the exchange satisfies `after`, it opens a trigger.

So no exchange is the trial of its own trigger, and a trigger yields at most one trial. A
trigger that never meets a matching exchange stays open. It is evidence of nothing.

### 6.1 Tasks (since 0.9.0)

A rule's `task` is something the developer is asked to do so the rule can be tried. Its
`prompt` is what they read. They start it on the session page, or with
`POST {base}/sessions/{sid}/tasks/{rule name}`, and then do what it says with their client.

- **A task without `arm`** stands for the developer's intent, for a rule that needs to know
  what the client meant: a POST without `Link: rel="type"` creates a data resource, legal
  unless a container was meant. Such a rule has no `after`. Each start of its task opens a
  trigger, and the first exchange after it that satisfies `observe` is the trial. A rule like
  this is never tried until its task starts.
- **A task with `arm`** arms that fault when it starts (section 6.2). Such a rule selects its
  trials by `observe` alone, with or without `after`: as above, its trigger being the answer the
  fault produces; or, for a forged notification, the delivery itself, which `deliverySignature`
  describes (since 0.11.0). The task only makes the fault happen on demand.

### 6.2 Faults (since 0.9.0)

A fault fires once, on the next request it applies to, after a task arms it or
`POST {base}/sessions/{sid}/faults/{fault}` does. The first four make the session do something a
server may legally do. The forgeries (since 0.11.0) make it do what an attacker does, which an
inbox must withstand. The exchange a fault fired on carries its name (section 4.8).

| Fault | Applies to | What the session does |
|---|---|---|
| `methodNotAllowed` | a PUT to a linkset that supports PUT | answers 405, with an `Allow` that leaves PUT out, as a server that stopped supporting the optional PUT would |
| `lostCreateResponse` | a POST that creates a resource in a container | creates it, then answers 503 with `Retry-After` and no `Location`, as if the answer had been lost |
| `pageGone` | a request for a page of search results | answers 410, as for a page link that expired |
| `tokenExpired` (since 0.10.0) | a request to the storage with a valid access token, other than to the decoy | answers 401 with the storage's challenge, its `resource_metadata` and `error="invalid_token"`, and refuses that token from then on, as for one that expired or was revoked |
| `forgedUnpublishedKey` (since 0.11.0) | the next notification | signs it with a key the storage description does not publish, its keyid naming the published one |
| `forgedAlteredBody` (since 0.11.0) | the next notification | signs it, then alters its body; the Content-Digest is the signed one |
| `forgedKeyidWithoutFragment` (since 0.11.0) | the next notification | signs it with the published key, its keyid the storage's URL without a fragment |
| `forgedForeignKeyDocument` (since 0.11.0) | the next notification | signs it with the key of a document under the storage whose id is the storage's, not its own URL's, and names that document's key in the keyid |

## 7. Judging a trial

A trial passes when every term of `expect` holds. Otherwise it fails. The evidence is the
first term that failed, in section 5's order: the term, what it expected, and what the
exchange had.

A trial is undecided (*cantTell*) when a term needs something the recorder did not keep. In
format 0.8.0 that cannot happen, since request bodies are kept whole, but the outcome exists
for later terms that need more.

## 8. Outcomes, verdict and EARL

| Outcome | When | EARL |
|---|---|---|
| passed | at least one trial, and every trial passed | `earl:passed` |
| failed | a trial failed. The first is kept as evidence; the rest are counted | `earl:failed` |
| cantTell | no trial failed, and at least one was undecided | `earl:cantTell` |
| untested | no trial yet | `earl:untested` |
| inapplicable | the developer declared the rule's `area` out of scope; or the session cannot judge the rule: a proxy session's (section 11), or, on a service without a second origin, a rule citing `authz-client-resource-metadata-same-origin` (D-0126). The results say which in `inapplicableBecause`: `area`, `proxy` or `origin` | `earl:inapplicable` |

- **Outcomes only get worse** within a session. *Reset* discards trials and open triggers and
  starts again.
- **Verdict.** Only MUST rules decide it. The report says "no MUST failure in N MUST rules
  exercised, of M that apply". It never says plain "conformant", because untested rules are
  coverage the session did not have, not evidence. A MUST rule that failed, or ended
  *cantTell*, rules out a clean verdict, as on the server side (`EXECUTION.md` section 9).
  SHOULD failures are warnings, and MAY rules are information.
- **EARL.** Each assertion has `earl:mode earl:semiAuto`, since a person drives the client and
  the service judges; in a session Touchstone's driver drives, `earl:automatic` (section 12). `earl:test` is the rule's IRI, and the test case carries
  `touchstone:verifies` for each `requirements` IRI. The subject is the client as the developer
  named it, or the session.

## 9. Redaction and safety

- **Rules see redacted exchanges.** `Authorization`, `Cookie`, `DPoP` and
  `Proxy-Authorization` values appear as `[redacted <fingerprint>]`, and so do credentials
  anywhere else:
  - query parameters and the members of form bodies named `access_token`, `refresh_token`,
    `id_token`, `subject_token`, `actor_token`, `client_secret`, `client_assertion`, `code`,
    `code_verifier`, `password` or `assertion`, in every request and in a `Location` header;
  - the same members, and `token` and `device_code`, of any request to a token or sign-in endpoint
    and of its answer, form or JSON, at any depth and whatever the media type says. A request body
    there that is neither a form nor JSON is replaced whole;
  - anywhere else in a URL, a header field or a body: a compact JWT, a base64-encoded SAML
    assertion, and any token of 16 characters or more that a token endpoint issued or an
    `Authorization` field carried.

  In a proxy session (section 11), which cannot always tell the token endpoint, every URL below the
  authorization server's issuer counts as one, and so does any URL that answers a POST with an
  `access_token` and a `token_type`.

  The fingerprint is the first 12 hexadecimal digits of the value's SHA-256, so the same token has
  the same fingerprint wherever it was. Raw values exist only in memory. A credential's JWT header and claims are kept
  (section 4.9), since they are not secret, but its signature is not.
- **Request bodies are untrusted input.** They are parsed with the offline loaders, and no
  JSON-LD context is ever fetched (D-0026). Nothing a client sends reaches a shell, a file path
  or a query language.
- **Judging sends nothing.** Evaluating rules makes no request of any kind.
- **Deliveries go only where CLIENT-TESTING.md section 8.3 allows** (since 0.11.0): https URLs
  whose host resolves to public unicast addresses, checked as the connection is made, never
  redirected, bounded in time, size and number. A refused one is recorded with status 0.
- **The session's authorization server dereferences nothing outside the session** (since
  0.10.0). It validates a credential with the session's identity documents, the session's
  OpenID Provider and, since 0.12.0, the key of the session's SAML identity provider, all read in
  the same process, and refuses any subject, issuer or key elsewhere. No credential a client
  presents can make the service send a request.

## 10. Examples

The token rule. Every storage request with a credential is a trial, and it passes only when
the credential is in an `Authorization: Bearer` field and nowhere else:

```yaml
  - id: "#client-token-in-authorization-header"
    type: ObservationTest
    name: client-token-in-authorization-header
    label: The client presents its access token to the storage in an Authorization Bearer header and nowhere else
    status: Proposed
    level: MUST
    source:
      - https://www.w3.org/TR/2026/WD-lws10-core-20261005/#authorization-token-validation-presentation
      - https://www.rfc-editor.org/rfc/rfc6750#section-2
    traits: [Authz]
    area: core
    requirements:
      - https://example.org/touchstone/req/lws10-oauth/authz-bearer-presentation-rfc6750
    observe:
      server: storage
      presentation: [bearer, otherScheme, query, form, otherHeader]
    expect:
      presentation: bearer
    guidance: >-
      Send the access token as "Authorization: Bearer <token>" and in no other place: not in
      the query string, a form body, a cookie or a header of your own.
```

Page URLs. The page trap makes every page URL an opaque token, so a client that builds one
asks for a URL that was never handed out. `anyOf` lets the trials include those requests,
which the server sees as `unknown`:

```yaml
    observe:
      anyOf:
        - role: page
        - builtBy: query
          builtFromRole: [container, page]
    expect:
      issued: true
```

Methods a linkset advertised. The session's linksets refuse PUT, as the draft allows:

```yaml
    observe:
      role: linkset
      method: PUT
    expect:
      methodAdvertised: true
```

A policy member of an access grant. A term in `observe` keeps a document whose `access` is not
an array from failing this rule as well as the one about `access`:

```yaml
    observe:
      role: [accessRequests, accessGrants]
      method: POST
      json:
        - pointer: /access
          jsonType: array
    expect:
      json:
        - pointer: /access
          every:
            - pointer: /assignee
              jsonType: string
              matches: "^[A-Za-z][A-Za-z0-9+.-]*:"
```

A task for intent. The rule is tried on the first POST into a container after the developer
starts the task:

```yaml
    task:
      prompt: Create a container, in any container you like.
    observe:
      method: POST
      role: container
    expect:
      linkHeaders:
        - rel: type
          href: https://www.w3.org/ns/lws#Container
```

A task that arms a fault. The session creates the resource and then answers 503; the client's
next request to the container is the trial:

```yaml
    task:
      prompt: >-
        Create a data resource. The session will create it and then answer 503, as if the answer
        had been lost.
      arm: lostCreateResponse
    observe:
      server: storage
      after:
        server: storage
        method: POST
        statusCode: 5xx
        sameTarget: true
    expect:
      repeat: false
```

A credential's claims. Only credentials the client signed itself are trials, and the claim
must be a URI:

```yaml
    observe:
      role: asToken
      method: POST
      credentialSource: selfIssued
    expect:
      credential:
        claims:
          - pointer: /sub
            jsonType: string
            matches: "^[A-Za-z][A-Za-z0-9+.-]*:"
```

The discovery checks. Each 401 from the storage opens a trigger, and the client's next token
request naming a resource is the trial. The first decoy's 401 links to a storage whose root is on
another origin, and the second's names protected resource metadata whose resource is not the URL
requested, so a client that does not check asks for a token for the storage one of them links to:

```yaml
    task:
      prompt: >-
        Open the first entry of the storage's root container, then any resource you can read. The
        session answers that request once with 401, as if your access token had expired: get a
        new token and try again.
      arm: tokenExpired
    observe:
      role: asToken
      method: POST
      form:
        - pointer: /resource
          jsonType: string
      after:
        server: storage
        statusCode: 401
    expect:
      discoveryValid: true
```

The next search after a refused format. Each 415 opens a trigger, and the next QUERY to the
same endpoint is the trial:

```yaml
    observe:
      role: typeSearch
      method: QUERY
      after:
        role: typeSearch
        method: QUERY
        statusCode: 415
        sameTarget: true
    expect:
      contentType: application/lws-query+json
```

## 11. Proxy sessions (phase C7)

A proxy session fronts a real server instead of the session's own storage (CLIENT-TESTING.md
section 10). The client's requests go through the service to that server unchanged, and the
answers come back unchanged. The recorder computes the annotations of section 4 as for any
session, with three differences.

**The role is inferred.** The server does not say what a URL is, so the recorder reads it from
what the server has handed out. The first of these that holds decides:

1. The authorization server's metadata URL is `asMetadata`. The `token_endpoint` and `jwks_uri`
   its metadata names are `asToken` and `asJwks`.
2. A `serviceEndpoint` the storage description lists is the service's role:
   - `AccessGrantService` is `accessGrants`, and `AccessRequestService` is `accessRequests`;
   - `NotificationService` is `subscriptions`;
   - `TypeIndexService` is `typeIndex`, and `TypeSearchService` is `typeSearch`. With a query,
     the type search's URL is `searchPage`.

   What a 201 to a POST to one of the first three names in `Location`, or a URL below its
   endpoint, is `accessGrant`, `accessRequest` or `subscription`.
3. A `rel="linkset"` target is `linkset`. A `first`, `next`, `prev` or `last` target is `page`,
   or `searchPage` when the answer that gave it was the type index's or a search's.
4. A client that knows the token endpoint need not read the metadata first, so a POST is to
   `asToken` as well when:
   - it is answered with 2xx and JSON with `access_token` and `token_type` (RFC 6749 section 5.1); or
   - its body is an `application/x-www-form-urlencoded` form whose `grant_type` is token exchange's,
     unless the URL is the storage's own, an earlier answer gave it a role other than `asToken` or
     `unknown`, or this answer is 201, 404, 405 or 410.
5. For a 2xx answer:
   - a POST is to a `container`;
   - an `application/cid` answer, or one in `application/lws+cid`, its media type before the
     drafts of 23 November 2026, is `storageDescription`;
   - a `Link rel="type"` to `lws:Container` or `lws:DataResource` gives `container` or
     `dataResource`;
   - a PUT answered with 201 created a `dataResource`.
6. A 404 or 410 is `unknown`.
7. The storage's own URL is `storageDescription` for a GET or HEAD whose `Accept` names
   `application/cid` or `application/lws+cid`, and `container` otherwise.
8. Otherwise, the role an earlier answer gave the URL; with none, `unknown`.

The server is `authorizationServer` for a URL whose role is, or last was, `asMetadata`, `asJwks` or
`asToken`, and `storage` for any other.

The identity is the `sub` of the access token, if it is a JWT and the server did not answer
401. The proxy reads it without verifying it, since the server has.

**Four faults, injected by the proxy.** The proxy injects them without the server:
- `methodNotAllowed`: a PUT to a linkset whose `Allow` listed PUT is answered with 405, and
  `Allow` without PUT;
- `lostCreateResponse`: a POST to a container is forwarded, and, if the server answers 201, that
  answer is replaced with 503; a POST the server refused created nothing, and leaves the fault armed;
- `pageGone`: a GET of a `searchPage` is answered with 410;
- `tokenExpired`: a storage request carrying a token is answered with 401, the parameters of the
  server's last Bearer challenge (its `resource_metadata`, or the realm and `as_uri` of a server
  still on the drafts before 19 October 2026) and `error="invalid_token"`, and so is every later
  request with that token.

The forgeries need the session's own notification service, so a proxy session has none. A real
server delivers its notifications itself, not through the proxy.

**Some rules are inapplicable.** A rule is inapplicable in a proxy session, whatever the areas,
when any of these holds:
- its `observe` or `expect` uses a term only the session's own servers can compute:
  - `credentialSource`, `credential`, `audienceIncludesAs` or `identifiersAgree`, which need the
    session's provider and identities;
  - `deliverySignature` or `inboxShared`, which need its notification service;
  - `containerEmpty`, which needs its store;
  - `discoveryValid`, which needs to know where the storages a 401 links to have their roots;
- it observes a role only they have: `delivery`, `keyDocument`, `decoy`, `decoyStorage`,
  `identityDocument`, or the OpenID Provider's roles;
- its task arms a fault the proxy cannot inject.

In
the results, such a rule's `inapplicableBecause` is `proxy`; for an area left out it is `area`.
Starting its task is refused with 409.

## 12. Driving a rule (format 0.16.0)

**Frozen on 2026-10-29 at Gate D (DECISIONS.md D-0103, D-0104), together with the driver
protocol, [`driver/PROTOCOL.md`](../driver/PROTOCOL.md).**

A rule may carry `drive`: the steps that make a client do what the rule judges, run by Touchstone's
client driver through the client's adapter (CLIENT-TESTING.md section 14). A drive asserts
nothing. The rule is judged on the session's traffic exactly as when a person drives, and a session
a person drives ignores `drive` altogether.

`drive` sits beside `task`, not inside it: 48 of the 60 rules have no task, and the passive ones
need driving too. A rule with a task starts it from its drive (below).

```yaml
  - id: "#client-combined-update-prefer-set-linkset"
    # ... the rest of the rule, as in lws10/clients/core.yamlld ...
    drive:
      - op: create
        args: {container: "${drive.container}", body: {text: "a note"}, contentType: text/plain, slug: note.txt}
        capture: {note: /location}
      - op: read
        args: {url: "${note}"}
        capture: {etag: /metadata/etag}
      - startTask: true
      - op: update
        args:
          url: "${note}"
          body: {text: "a note, edited with its type"}
          contentType: text/plain
          ifMatch: "${etag}"
          links: [{href: "https://schema.org/NoteDigitalDocument", rel: type}]
```

(The example was `client-no-repeat-after-405-415`'s drive until D-0130 retired that rule.)

**A careful application** (D-0108, a clarification). A thin adapter does exactly what it is told,
so a drive decides what the drafts leave to an application, as a careful one would: every write
carries an `If-Match` from a read, a linkset that does not allow PUT is patched, and after a
refused page the drive searches again. Behaviour inside an operation stays the client's: following
pages, not retrying a lost create, not repeating a refused PUT, and the discovery checks.

**Steps.** Each step is one of:
- **an operation:** `op`, a `touchstone-driver/1` operation other than `shutdown`; `args`, its
  arguments; optionally `capture` and `allowStatus`;
- **`startTask: true`**, which starts the rule's task, arming its fault if it has one (section 6.1).
  Only a rule with a task may have it, at most once. A rule with a task and no `startTask` step
  starts its task before its first step;
- **`waitSeconds`**, an integer from 1 to 10, for the lagging index (CLIENT-TESTING.md section 6.1).

**Templates.** Strings inside `args` are templates, with the syntax and JSON-value rule of
`EXECUTION.md` section 3. This is the only place a rule may contain `${`. The variables are:

| Variable | Value |
|---|---|
| `storage` | the session's storage URL, the only URL a client is given |
| `drive.container` | a container the client created for this rule's drive, in the storage root, before the first step |
| `drive.inbox` | an inbox the driver hosts for the client (`driver/PROTOCOL.md` section 5.2), a URL of this rule's own ending in `/`; every URL under it is an inbox too, so a drive that subscribes twice gives each subscription its own (since D-0105) |
| `service.<Type>` | the `serviceEndpoint` of the first service of type `<Type>` in the storage description the client found in step 2 of *Running*; a drive that names a service the storage does not describe never starts (since D-0105) |
| `identity.<name>.cidUrl` | the agent of the session identity `alice` or `bob` |
| `credential.<name>.privateJwk`, `credential.<name>.kid` | the identity's key and its key id, from the session API, for `configure` with `cid` |
| `credential.<name>.token` | a fresh access token from the session API, for `configure` with `bearer` |
| `credential.<name>.idToken` | an ID Token from the session's OpenID Provider, the driver signing in as the identity |
| `credential.<name>.samlAssertion` | an assertion about the identity from the session's SAML identity provider |
| `uuid` | a fresh random UUID, each time it is evaluated |
| *captured* | bound by `capture` in an earlier step of the same drive |

**Captures.** `capture` maps a name to a JSON Pointer into the step's result. Names match
`^[a-z][A-Za-z0-9]*$`, and a capture never rebinds a name. Captures live for one rule's drive.

**Stopping.** A step that ends in an error stops the drive, unless the error has a `status` that
`allowStatus` lists (an integer, or a class such as `"4xx"`). So does a capture whose pointer
selects nothing. A drive that stops leaves its rule's outcome to the traffic, as always: the
driver notes beside the rule where its drive stopped and why (the step, the error's kind and
status), and the note never decides anything. A drive that needs an operation the client's hello
does not list never starts, and the note says which. A drive during which `verify_notification`
ended in anything but a result or a `verification` error counts as stopped: the client gave no
verdict on that notification, so its delivery has no answer, and no rule is tried by it (D-0147).

**Running.** For a driven session, the driver:
1. starts the client's adapter, takes its hello, and names the session's client under test after
   its `client`;
2. configures the client as alice, with `cid` if its hello lists it, otherwise with `bearer` and a
   token from the session API; and sends `discover_storage` for `storage`;
3. for each rule in scope, in manifest order: configures the client as in 2 again if the previous
   drive reconfigured it or its task armed `tokenExpired` (section 6.2), creates `drive.container` through the client, runs the drive, and waits
   until the session has no notification awaiting an inbox's answer, so that a fault a drive arms
   applies to that drive's own traffic. A client configured with `bearer` is configured again
   before every drive, with a new token: it cannot get one itself, and the session may have
   refused the last (`tokenExpired`, section 6.2);
4. stops the adapter with `shutdown`, and reads the results.

Every exchange of a driven session is judged by every rule, its setup included, so most passive
rules are tried by other rules' traffic and need no drive of their own. The self-test shows that
every rule ends tried (CLIENT-TESTING.md section 14).

**EARL.** A driven session's assertions have `earl:mode earl:automatic`: nobody drives the client
by hand, and Touchstone drives it and judges.

**Lint.** In addition to section 2:
- every `op` is an operation of `driver/protocol.schema.json`, other than `shutdown`, and its
  `args` name only arguments of that operation and every required one;
- `${` appears only in `drive` steps' `args`, and only with the variables above or names captured
  by an earlier step;
- `startTask` appears only in a rule with a task, at most once;
- `waitSeconds` is from 1 to 10.

A proxy session (section 11) is not driven in format 0.16.0: the session's identities and
credentials do not exist on the real server behind it.

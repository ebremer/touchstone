# Alignment with other LWS test efforts

What Touchstone has taken from other LWS test suites, what it has not, and why. Decisions are
recorded in `DECISIONS.md`; this file collects them in one place, with examples.

## LWS.net's step templates (branch `langsamu/abstract-dsl`)

### What was compared

LWS.net is a .NET test runner for LWS (lws-contrib/LWS.net). On its branch `langsamu/abstract-dsl`
(head `8dada4b`, 15 November 2026) tests are written in Turtle, and `templates.ttl` adds **step
templates**: a request written once with blanks, which a test fills in. Touchstone compared that
model with its own on 2026-12-01 (D-0116) and again on 2026-12-07. The branch has no pull request
and has not changed since 15 November, and LWS.net's `main` branch has no templates.

### The idea in one example

Here is one step, "a PUT with a stale entity tag is refused", in each.

LWS.net calls its `PutResourceIfMatch` template and fills in four blanks (20 lines). The check
that the answer is 412 is not here; it is at the end of the test.

```turtle
_:conditionalPutTextResourceStaleIfMatchStatus
    a :PutResourceIfMatch ;
    :stepName "Conditional put text resource stale If-Match status" ;
    :argument [
        :parameterName "target" ;
        :value _:textResource ;
    ] ;
    :argument [
        :parameterName "etag" ;
        :value [ :single [ :variable "etag" ] ] ;
    ] ;
    :argument [
        :parameterName "contentType" ;
        :value "text/plain" ;
    ] ;
    :argument [
        :parameterName "body" ;
        :value "third content, must not land" ;
    ] ;
.
```

Touchstone writes the request directly, with the check beside it (9 lines):

```yaml
- label: the same validator, now stale, is refused
  request:
    method: PUT
    url: "${created}"
    contentType: text/plain
    body: third content, must not land
    ifMatch: "${stale}"
  response:
    statusCode: 412
```

A template saves writing when a request would otherwise be long. Touchstone's requests are
already short, because the format has a field for each common header (`contentType`, `accept`,
`ifMatch`) instead of a generic header list. That is the main reason most of the model was not
taken.

### How to read the status column

- **Adopted**: now part of Touchstone's test format.
- **Declined (D-0116)**: decided on 2026-12-01 and recorded in `DECISIONS.md`.
- **Declined (proposed)**: reasoning written on 2026-12-07; Erich has not reviewed it yet.
- **Open**: a question for Erich.

### Summary

| # | What LWS.net has | Status | Why, in short |
|---|---|---|---|
| 1 | Each media type written once, inside a template | **Adopted** (format 0.18.0) | When the drafts renamed two media types, Touchstone had to edit about 260 lines. Now a rename is one line. |
| 2 | Step templates: a request written once and filled in by each test | Declined (D-0116) | In this model a template call is longer than the step it replaces (20 lines against 9). |
| 3 | Template parameters: a blank with a name, a "required" flag and a default | Declined (D-0116) | Minor. The real request exists only after the template is filled in, so checks that read the test file cannot see it. |
| 4 | Filling in templates by rewriting the test when it loads | Declined (D-0116) | What runs is a generated copy; the request that is sent is not written anywhere in the file. |
| 5 | Every template added to every test file | Declined (D-0116) | Minor. A test file does not say which templates it uses, so it cannot be read on its own. |
| 6 | Templates that create a container or a resource (`CreateContainer`, `CreateResource`) | Declined (D-0116) | Touchstone declares what a test needs before it starts (`prereqs`), and the engine creates it. |
| 7 | A template that reads the storage description (`ReadStorageDescription`) | Declined (D-0116) | The engine already reads it, and a test just names what it needs, such as `${service.TypeSearchService}`. |
| 8 | Templates for conditional writes (`PutResourceIfMatch`, `PatchResourceIfMatch`, `DeleteResourceIfMatch`) | Declined (proposed) | Touchstone has an `ifMatch:` field; `ifMatch: current` even fetches the tag for you. |
| 9 | Templates for a plain delete or patch (`DeleteResource`, `PatchResource`) | Declined (proposed) | The step is already 3 to 5 lines; there is nothing to shorten. |
| 10 | Templates that read a container or a linkset (`ReadContainer`, `ReadLinkset`) | Declined (proposed) | Already short in Touchstone. The one useful part, the media type, was taken (row 1). |
| 11 | Steps only collect values; the test makes one check at the end | Declined (proposed) | Touchstone checks every step, so a report says which step failed, and a test can be "not applicable" instead of "failed". |
| 12 | Small functions for computing values (`single`, `count`, `resolve`, `form`, `greaterThan`) | Declined (proposed) | Touchstone has named checks that say what is expected, such as `bodyMatches`. |
| 13 | Request headers written as name/value pairs | Declined (proposed) | Touchstone's named header fields are shorter and can be checked. |
| 14 | Reuse of steps that many tests repeat | **Adopted** (format 0.20.0, D-0128, awaiting review) | Touchstone does repeat steps, mainly checks for optional features. They cannot simply be deleted, because they decide what happens on servers built to older drafts. A short declaration, `prereqs.advertises`, checked before a test sets anything up, keeps their rules in one place and makes results consistent. |

### Details

**1. Media types in one place (adopted).** Before format 0.18.0 every test wrote a media type out
in full:

```yaml
accept: 'application/ld+json; profile="https://www.w3.org/ns/lws/v1"'
```

When the drafts of 23 November renamed `application/lws+json` and `application/lws+cid`, about
260 lines across 20 files had to change (D-0115). In LWS.net the media type sits in one template,
so it would have been one edit. Touchstone took that idea, but not the templates. A test now
writes a variable:

```yaml
accept: "${media.lws}"
```

There are three of these: `${media.lws}`, `${media.storageDescription}` and `${media.typeQuery}`.
Their values are in one table in `definitions/EXECUTION.md` section 3 and in `MediaTypes.java`, and
the CI lint rejects a test that writes one of them out. Only the media types the LWS drafts define
get a variable. Types defined elsewhere (`application/json`, `text/turtle`, and so on) are stable,
so they stay written out. D-0116's four review points are still open.

**2. Step templates (declined).** See the example above. In this model a template call is a list
of named arguments, each a block of three or four lines, so the call is longer than the step it
replaces. A template would pay off only if requests were long, and Touchstone's are not.

**3. Template parameters (declined, minor).** A parameter is just a name, a "required" flag and a
default. LWS.net's loader does catch a misspelt or missing argument. The concern is that the request
the test will send exists only after the template is filled in. Touchstone's checks read the test
file as written. The JSON Schema rejects unknown fields and malformed `${…}`, and the lint rejects
any `${name}` that no earlier step saved. With templates, those checks would see only argument
names and values, not the request.

**4. Rewriting the test at load time (declined).** When LWS.net loads a test file, it replaces
each template call with a filled-in copy of the template. It then deletes the templates and the
arguments. So the request actually sent is not written anywhere: to know it, you fill in the
template in your head or read the trace. The step keeps its name, so a failure can still be traced
to the call. In Touchstone, the request in the file is the request sent.

**5. Every template in every file (declined, minor).** LWS.net adds all of `templates.ttl` to
every test file it loads; there is no import line. A reader cannot tell from a file which
templates it depends on, and a change to a template silently changes every file that uses it.

**6 and 7. Setup templates (declined).** Creating a container or a resource is setup, and
Touchstone declares setup instead of writing it as steps:

```yaml
prereqs:
  hierarchy:
    - dataResource: created
      contentType: text/plain
      body: original content
```

The engine also creates a fresh container for each test (`${test.container}`). It reads the
storage description itself: `${storage}` is the storage, and `${service.TypeSearchService}` is that
service's address. A test that names a service the server does not offer is reported "not
applicable".

**8 to 10. The other templates (declined, proposed).** Each one is a single Touchstone step that is
already short:

| LWS.net template | Touchstone |
|---|---|
| `PutResourceIfMatch`, `PatchResourceIfMatch`, `DeleteResourceIfMatch` | a step with `ifMatch: "${tag}"`, or `ifMatch: current` to have the engine fetch the current tag first |
| `DeleteResource`, `PatchResource` | a step with `method: DELETE` or `method: PATCH` |
| `ReadContainer`, `ReadLinkset` | a step with `accept:` and a `json:` check that saves the value it finds |

**11. One check at the end of a test (declined, proposed).** In LWS.net a step sends a request and
saves values; nothing is checked until the test's single assertion at the end. In Touchstone every
step checks its own response, and the first check that fails ends the test and is named in the
report. That difference shows in LWS.net's copy of Touchstone's tests (`touchstone.ttl` on the same
branch). Touchstone's single test `conditional-put-stale-if-match-412` became three tests there.
Each one runs the same six or seven steps and checks one thing at the end:

- `conditionalPutStaleIfMatchReturns412` checks that the stale PUT got 412;
- `conditionalPutStaleIfMatchKeepsResourceReturns200` checks that a GET afterwards got 200;
- `conditionalPutStaleIfMatchLeavesResourceUntouched` checks that the body is still "second content".

Checking every step also gives a third outcome. A step marked `precondition: true` checks that the
server offers an optional feature. If it does not, the test is reported "not applicable" instead of
"failed", so a server is not blamed for leaving out something optional. LWS.net's model has no
such marker. Touchstone's self-test against deliberately broken servers relies on that
distinction.

**12. Functions for computing values (declined, proposed).** LWS.net computes values and then
compares them:

```turtle
:assert [ :that [ :variable "body" ] ; :matches [ :constant "^second content$" ] ] ;
```

Touchstone names the check directly:

```yaml
bodyMatches: '^second content$'
```

Its other named checks (for example "some item in this JSON list has this type", `equalsIri`,
`minimum`/`maximum`) cover what LWS.net's functions are used for.

**13. Headers as name/value pairs (declined, proposed).** LWS.net writes every header the same
way:

```turtle
:headers [ :key "If-Match" ; :value p:etag ] ;
```

Touchstone has a field for each common header (`ifMatch: "${stale}"`), and `otherHeaders` for the
rest. Because the engine knows what each field means, it can offer things like `ifMatch: current`
and `${media.lws}`, and the schema can check them.

**14. Steps that many tests repeat (open).** Templates do address a real problem, and Touchstone
has it in one place. Of the 820 steps in its 229 server tests, 274 repeat another step word for
word, about 3,500 of 11,400 lines. Most are checks that the server offers an optional feature. This
one appears 89 times, with different service names:

```yaml
- label: the storage offers a Type Search Service (otherwise this test does not apply)
  precondition: true
  request:
    method: GET
    url: "${storage}"
    accept: "${media.storageDescription}"
  response:
    statusCode: 200
    json:
      - pointer: /service
        some:
          - pointer: /type
            hasValue: TypeSearchService
```

There are also 31 similar checks of the authorization server's metadata. The counts were measured
on 2026-12-07 and are approximate.

*Why the checks cannot just be deleted.* At first sight 43 of them, all in the type index tests,
look redundant (they sit in 41 tests). Those tests later use `${service.TypeSearchService}` or
`${service.TypeIndexService}`, and the engine already reports "not applicable" when the storage
description names no such service. Deleting them was considered on 2026-12-07 and dropped, because
the check and the engine read the storage description differently:

- The check asks for `application/cid` only, and any answer other than a storage description that
  names the service makes the test "not applicable".
- The engine asks for `application/cid, application/lws+cid;q=0.5` (it also accepts the media type
  used before the 23 November drafts). If the read fails, the result is "can't tell", which counts
  against a MUST.

On a server that serves its description as `application/cid`, both give the same result. On the
three target servers that do not, they differ (from the runs of 2026-12-01):

| Server | What the check gets | Today | Without the check |
|---|---|---|---|
| Community Solid Server | 501 | 37 of the 41 tests "not applicable" (the other 4 already "can't tell") | those 37 also "can't tell", repeating a failure the discovery tests already report |
| sparq-lws | 406 | all 41 "not applicable" | the engine's fallback may reach its older description; the tests would then run, or stay "not applicable" |
| lwsd 0.0.7 | its root container, which names no services | all 41 "not applicable" | the engine's fallback gets its older description; the tests would run if it names the index services |

D-0125 already chose the first column on purpose. It left these servers' tests "not applicable"
rather than testing them against features the drafts have since changed. So the checks carry a
decision, not just repetition.

*What could replace them.* A template would shorten each check but still leave a step in every
test. A short declaration would fit better, for example:

```yaml
prereqs:
  advertises:
    service: [{type: NotificationService, subscriptionType: WebhookSubscription}]
```

The engine would make the check itself, by the check's rules, not by `${service.*}`'s: ask for
`application/cid` only, and treat a server whose description cannot be read that way as offering
nothing. The existing `requires` field cannot do this: it lists what a target's configuration says
it supports (`targets.yaml`), not what the server itself advertises.

*Would it fit?* All 105 checks of the storage description were sorted on 2026-12-07. They sit in
101 tests, and every one comes before any other step of its test, so a declaration checked before
the test starts would do the same job.

| What the check asks | Checks | Declaration? |
|---|---|---|
| a service or capability of a type | 56 | yes |
| the same, plus one property value (`subscriptionType`, `conformsTo`, `appliesTo`, `preservesIdentifier`) | 43 | yes, if one property is allowed |
| one of two service types (a regular expression) | 2 | no, stays a step |
| the storage description's own headers (`Vary`) | 2 | no, those tests are about the description |
| that something is absent (the two tests D-0125 fixed) | 2 | no, stays a step |

*Why it is worth more than the lines it saves (about 1,200).*

1. **The rules would be written once.** Each of the 99 checks carries the same two rules: ask for
   `application/cid`, and treat anything other than a storage description as offering nothing.
   D-0125 found one copy of 105 wrong. Kept in the engine, they cannot drift apart.
2. **Results would be consistent.** Today a test sets itself up before its check runs. When the
   setup needs a service itself, as granting bob access does through the access grant service, a
   server without a readable description fails during setup and the test ends "can't tell". So on
   the Community Solid Server 4 type index tests end "can't tell" while 37 others end "not
   applicable" for the same cause. Checked first, all of them would be "not applicable", as D-0125
   intends.
3. **Tests that do not apply would set nothing up.** Today each one creates its test container
   and its setup resources before it finds out. On the Community Solid Server, sparq-lws and lwsd
   that is about 80 tests each. (As drafted, the container is still created, because `${storage}`
   is found from it, and is deleted at the end as always; no setup resource or grant is made.)
4. **The drafts keep moving the storage description.** The 3 December draft moved the access
   services out of core. One function in the engine is easier to follow than 99 copies.

*Costs and limits.*

- It is a format change (0.20.0): schema, engine, lint, a vocabulary term, and about 99 tests
  converted.
- A few results on real servers change, all from "can't tell" to "not applicable" (point 2). The
  decision would list them.
- On export to lws-test-suite the declaration goes as it is, a term of the vocabulary Touchstone
  proposes there, like `precondition` and `poll`. (This page first said it would be written back as
  the step it replaces. The export carries every term but Touchstone's own, and proves that nothing
  else is lost, and lws-test-suite already declares a test's prerequisites; so the declaration
  travels with them.)
- It must stay small: a type, plus at most one property value. Anything more would grow into the
  kind of language row 2 declines. The 6 checks that do not fit stay as steps. The 31 checks of the
  authorization server's metadata read another document by other rules, and are left for later.

*Adopted* on 2026-12-07 as format 0.20.0 (D-0128, merged, its review points open), after the re-baseline on
the drafts of 3 December: 99 checks in 96 tests became declarations, and the 6 that do not fit stay
steps. D-0128 records the runs against the three servers before and after.

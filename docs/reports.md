---
title: Reports and verdicts
nav_order: 6
description: "The files a run writes, what each is for, and how Touchstone decides whether a server conforms."
---

# Reports and verdicts
{: .no_toc }

1. TOC
{:toc}

## The report bundle

Every run writes one directory, `<report-dir>/<stamp>-<runId>/`. The stamp is the run's
start time in UTC, written in ISO 8601 basic form, for example
`2026-10-29T224839Z-bdeb9fbe`. Listing the directory therefore shows runs in the order
they happened. The format has no colons, so the name is valid on every filesystem,
Windows included.

| File | Contents |
|---|---|
| `run.json` | **The evidence.** Every test with its level, every step, every expectation with expected and actual values, and every HTTP exchange, redacted. `touchstone diff` and the MCP server read runs back from this file. |
| `report.json` | **The finding**, as data: run totals, coverage per level, the requirement matrix with a result per requirement, and each test's level, outcome and detail. Dashboards and CI gates read this file. |
| `report.html` | The finding as a web page. Each test links to the requirements it verifies, and each requirement links to its section of the specification. |
| `report.md` | The same page as Markdown, for pull requests, issues, wikis and terminals. Every requirement in the matrix links to its clause. |
| `report.pdf` | The same report as a printable document. |
| `earl.ttl` | [W3C EARL](https://www.w3.org/TR/EARL10-Schema/) in Turtle, one assertion per test. |
| `junit.xml` | JUnit XML, one test case per test, for CI systems to display. |

The four `report.*` files are rendered from one model, so they always agree on the
verdict.

Each file is written on its own. If one cannot be, the others still are, and the run says which
one is missing and why; its verdict and exit code stay as they are. A report can hold what the
server sent, and not every format has a way to write every character: `junit.xml` shows `�` for a
control character that XML does not allow, and `report.pdf` a space or `?` for one its fonts do not have.
`run.json` keeps them as they were.

The bundle does not say when each request was sent or how long it took. For that, send the run as a
[trace](traces.md).

## The verdict

Every test has exactly one level, and the verdict is the one
[`definitions/EXECUTION.md`]({% include src.html path="definitions/EXECUTION.md" %}),
section 9, defines:

> A target **conforms** when no **MUST** test failed and no MUST test ended **cantTell**.

A failed SHOULD or MAY test is advisory: it is reported, and counted, but it does not
change the verdict. An inapplicable test never counts against the server. An inapplicable
MUST test is coverage the run did not have, not evidence either way, so the reports count
those separately.

The same verdict decides `touchstone run`'s exit code, the `conformant` flag of the MCP
`get_run` tool, and `run.conformant` in `report.json`: a run is either conformant
everywhere or nowhere.

The requirement matrix assigns each catalogued requirement one result:

| Result | Meaning |
|---|---|
| `PASS` | At least one test that cites it passed, and none failed or ended cantTell. |
| `FAIL` | A test that cites it failed or ended cantTell. |
| `INAPPLICABLE` | Every test that cites it was inapplicable. |
| `UNCOVERED` | No test cites it yet. |

The matrix is about requirements and the verdict is about tests, so the two can read
differently: a SHOULD test that fails marks the requirements it cites as `FAIL` without
changing the verdict.

## Outcomes

| Outcome | EARL outcome | Meaning |
|---|---|---|
| `passed` | `earl:passed` | Every step passed. |
| `failed` | `earl:failed` | An expectation failed outside a precondition. |
| `cantTell` | `earl:cantTell` | The harness could not decide: a transport error, a timeout, a delivery or a grant that did not come in the time it waits, a failed prerequisite, a 429 or 503 that waiting did not get past. |
| `inapplicable` | `earl:inapplicable` | A capability, identity, service or precondition the test needs is absent. |

Run records written before the YAML-LD engine used `ERROR` and `SKIPPED`; they still load,
as `cantTell` and `inapplicable`, and count as MUST tests since they had no level.

## EARL

`earl.ttl` is the format W3C working groups use to collect implementation reports. Each
test is recorded as an `earl:Assertion`, with:

- `earl:subject`: the target's base URL;
- `earl:test`: the test's IRI,
  `https://example.org/touchstone/test/lws10/<manifest path>#<name>`. That is the IRI the
  test's JSON-LD gives it, and it is the same whether the definition is read as YAML-LD or
  as its JSON-LD export. The test case carries its label as `dcterms:title`, and links to
  the catalog requirements it covers through `touchstone:verifies`;
- `earl:assertedBy`: the harness, with its name and version;
- `earl:result`: the outcome and the run's start time, and, for a test that did not pass, why
  (`earl:info`).

This assertion and test case are taken from a real run against the broken twin:

```turtle
[ a                earl:Assertion;
  earl:assertedBy  <https://example.org/touchstone/harness>;
  earl:mode        earl:automatic;
  earl:result      [ a             earl:TestResult;
                     dcterms:date  "2026-10-29T22:48:39.449070875Z"^^<http://www.w3.org/2001/XMLSchema#dateTime>;
                     earl:info     "oauth/storage_authorization#getContainer-private-unauthorized - failed [MUST] (1863 ms)\n  step 'an anonymous GET of the test container is refused':\n    FAILED status code\n      expected: 4xx\n      actual:   200\n    exchange: GET http://localhost:4712/touchstone-run-bdeb9fbe/getcontainer-private-unauthorized/ -> 200\n    response body: {\"@context\":\"https://www.w3.org/ns/lws/v1\",\"id\":\"http://localhost:4712/touchstone-run-bdeb9fbe/getcontainer-private-unauthorized/\",\"type\":\"Container\",\"totalItems\":0,\"items\":[]}";
                     earl:outcome  earl:failed
                   ];
  earl:subject     <http://localhost:4712/>;
  earl:test        <https://example.org/touchstone/test/lws10/oauth/storage_authorization#getContainer-private-unauthorized>
] .

<https://example.org/touchstone/test/lws10/oauth/storage_authorization#getContainer-private-unauthorized>
        a                    earl:TestCase;
        dcterms:title        "An anonymous request for a protected container is refused, and a 401 has a conforming challenge";
        touchstone:verifies  <https://example.org/touchstone/req/lws10-oauth/authz-client-resource-metadata-same-origin> ,
                             <https://example.org/touchstone/req/lws10-oauth/authz-401-www-authenticate-challenge> .
```

{: .note }
The `https://example.org/touchstone/` namespace is a placeholder until the vocabulary has
a permanent home. Every file declares it in one place, so moving it is a prefix change.

## Redaction

Everything a run records is redacted when it is recorded, before any report or tool sees
it:

- **Headers:** the values of `Authorization`, `Proxy-Authorization`, `Cookie`,
  `Set-Cookie`, `DPoP`, `DPoP-Nonce`, `X-API-Key`, `API-Key`, `Authentication-Info` and
  `Proxy-Authenticate` are replaced with `[REDACTED]`. In every other header, a credential in a
  URL's query, such as `?access_token=` in a `Location`, and any JWT are. The rest of
  `WWW-Authenticate` is kept: it is
  the evidence a 401 test exists to capture.
- **Credential parameters** are replaced wherever they appear: as a JSON member, a form
  field or a query parameter. The names covered are `access_token`, `refresh_token`,
  `id_token`, `subject_token`, `actor_token`, `requested_token`, `client_secret`,
  `client_assertion`, `assertion`, `code`, `device_code`, `password` and `token`.
- **JWTs** are replaced wherever they appear, whatever they are called, by their shape.
- **Expectations** on a credential, such as a check that `/access_token` is a string,
  record that the check held, never the value checked.
- **Bodies** are truncated after 2,048 characters.

This redaction is a floor, not a guarantee. A server that returns a secret under a
non-standard name, in a form that is not a JWT, will not have it caught. Treat run bundles
from real deployments as sensitive. `runs/` is ignored by Git in this repository.

## Comparing runs

`touchstone diff` (and the MCP `diff_runs` tool) compares two runs by test id:

- a **regression** is a test that passed before and now fails or ends cantTell;
- a **fix** is a test that failed or ended cantTell before and now passes;
- every other change, such as a pass that became inapplicable, is listed as an **other
  outcome change**;
- tests present in only one of the two runs are listed as **added** or **removed**.

Only regressions set a non-zero exit code.

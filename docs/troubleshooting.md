---
title: Troubleshooting
nav_order: 14
description: "Common errors, what they mean, and what to do about them."
---

# Troubleshooting
{: .no_toc }

1. TOC
{:toc}

This page is about server runs. For client sessions and drives, see
[Testing a client](testing-a-client.md#troubleshooting).

## The run refuses to start (exit code 2)

Exit code `2` means there is no verdict: nothing about the server was concluded, and no
report bundle was written. The reason is printed on standard error.

| Message | Cause and fix |
|---|---|
| `target registry not found: targets.yaml` | The CLI resolves paths against the working directory. Run it from the repository root, or pass `--targets <file>`. |
| `cannot read the target registry: ...` | The registry is not valid YAML. The lines after it say where. |
| `unknown target 'x' (registered: [...])` | The id is not in the registry. Add the server to `targets.yaml`; see [Targets and credentials](targets.md). |
| `no test matches 'x'; try all, a module (core, auth, access, index, notifications), a manifest (...) or a test id` | `--module` takes `all`, a module, a manifest path, or a test's id or name. The message lists the manifests. |
| `no definitions at ... (expected lws10/manifest.yamlld)` | `--definitions` must name the `definitions/` directory. Run from the repository root, or pass the path. |
| `... violates the definitions schema:` | The next lines name the file and the property. Misspelt keys are the usual cause, because the schema allows no extra properties. |
| `the definitions fail the lint (EXECUTION.md section 2.5):` | The next lines name each test and its defect: a requirement IRI the catalog does not hold, an unbound variable, an example host, an unknown identity. |
| `the definitions are written in format ..., but this engine implements ...` | The definitions and the engine are from different format versions. Use the definitions that came with the harness. |
| `cannot run against target 'x': target 'x': its oidc.opKey is a private P-256 JWK, and the value given is not one` | The key pinned for the harness's OpenID Provider cannot be used: it is not a JWK, or is a public key, or one of another type or curve. The message does not repeat the value. Correct it, or leave the property out. |
| `cannot run against target 'x': cannot find the storage root: ...` | The target is registered by its `storage`, and the storage description could not be read, or names no `StorageRoot` service. The message gives the request and what came back. Check the storage URL, or register the target by a `baseUrl` instead. |
| `cannot run against target 'x': cannot create the run root: POST ... as alice failed: java.net.ConnectException` | Nothing is listening at `baseUrl`. Check that the server is running, and that the URL, including the trailing slash, is right. |
| `cannot run against target 'x': cannot create the run root: POST ... as alice answered 401 ..., not 201` | alice has no credential the server accepts. Supply her token as `TOUCHSTONE_TOKEN_ALICE`. |
| `cannot run against target 'x': cannot create the run root: POST ... answered 201 with Location ..., which cannot be the new container: ...` | The server's `Location` names another server, or the container the request was sent to, or one above it. The harness deletes its run root at the end, so it does not take such a URL for it. Usually the server builds its URLs from a wrong base URL. If the server really spans several origins, list them in the target's `origins` property. |
| `cannot run against target 'x': cannot create the run root as alice: no credential for alice ...` | The target declares `Authentication` but gives alice no token. Set `TOUCHSTONE_TOKEN_ALICE`, or declare `HarnessIssuedTokens` with `as.signingKey`. |

A stack trace with exit code `2` is a harness bug. Please report it.

## Many tests are inapplicable

`inapplicable` is not a failure: the test needs something this target does not have, and
the report says what. The usual reasons:

- `the target does not declare Authentication` (or another capability): declare it in the
  target's `capabilities` once the deployment provides it; see
  [Authentication](auth.md#capabilities).
- `precondition '...' does not hold`: the server does not offer an optional feature the
  test is about, such as notifications.
- `the storage description at ... advertises no AccessGrantService`: the tests that need
  access granted cannot set it up.
- `no credential for bob ...` or `no CID URL for bob ...`: supply
  `TOUCHSTONE_TOKEN_BOB`, and `cidUrl.bob` for tests that grant bob access.

An inapplicable MUST test does not make a server non-conformant, but it is coverage the run
did not have, and the report lists it.

## A test ends `cantTell` rather than `failed`

`cantTell` means the harness could not decide. Common causes:

- `cannot create the test container: ...` or `prerequisite: create x: POST ... answered
  N, not 201`: setting up the test failed. The tests about creating resources report that
  failure themselves. If the server refuses only the links the resource was to be created with,
  as it may refuse types of the client's own, the test is `inapplicable` instead.
- A transport error or timeout: the connection failed, or a response was not complete after 30
  seconds (the target property `timeout` changes it). Nothing is retried.
- `the response body is larger than the 16 MiB the engine reads`: the target property `maxBody`
  changes the limit.
- `the server answered 429 Too Many Requests ...` or `... 503 Service Unavailable ...`: see
  the next section.
- `${storage}: GET ... as alice answered N with no Link whose rel is
  https://www.w3.org/ns/lws#storage`: a variable derived from the server could not be
  derived. The discovery tests report the missing link as a failure.

A MUST test that ends `cantTell` makes the run non-conformant: a server cannot be declared
conformant on evidence the harness could not gather.

## The OpenID tests fail in the second run only

`authn-oidc-valid-id-token` passes in one run and fails in the next, soon after. The harness's OpenID
Provider has a new signing key in every run, at the same JWKS URL. A server that keeps the JWKS
it read in the first run, and does not fetch it again for a `kid` it does not know, cannot check the
second run's ID Token. OpenID Connect describes fetching it again, so that is what to look at first.
If the server is meant to work that way, set the target property `oidc.opKey`; see
[Authentication](auth.md#against-a-third-party-server).

## The server answered 429 or 503

A `429 Too Many Requests` is a server's rate limit: per agent, per address, or per kind of
request such as subscriptions or token exchanges. A `503 Service Unavailable` says it cannot
answer for now. Neither is non-conformance, so Touchstone does not report it as a failure.

- **With `Retry-After`** of at most 30 seconds, the harness waits as asked and sends the request
  again, up to three times. The report keeps each refused attempt as a step of its own, labelled
  with the refusal, so you can see what the wait cost. When the request is then answered, the
  test is judged on that answer as usual.
- **Without `Retry-After`**, with a longer one, or still refused after the retries, the test
  ends `cantTell`, and the reason names the status and why the harness stopped. A polled step
  just tries again at its next attempt, and ends `cantTell` only if the refusal is still the
  answer when its time is up.
- **A test says "not within 30 s".** It waited for a delivery or for a grant to work, and neither came. No
  specification gives a time for these, so the test ends `cantTell` and does not fail, but a MUST that ends
  so still leaves the target non-conformant. If the server is only slow, set the target's `poll.within` to
  more seconds than it takes.
- **A test is inapplicable because "the token endpoint … answers invalid_client".** The authorization
  server exchanges tokens only for clients it knows. Register one there, and set `client.id` and
  `TOUCHSTONE_CLIENT_SECRET` ([Targets](targets.md#properties)).
- A step that expects 429 or 503 itself, by number, is judged on it as it came.

The target properties `retryAfter.maxWait` (seconds) and `retryAfter.retries` change the
limits; see [Targets](targets.md). A server with a limit that a full run outlasts, such as a
handful of subscriptions per agent per hour, will still end tests `cantTell`: let its window pass
between runs, raise the limit on a test deployment, or run fewer modules at a time.
A MUST test that ends `cantTell` still makes the run non-conformant, as any evidence the harness
could not gather does.

## A warning says something was left behind

The warning, on standard error, names what could not be deleted:

```text
run 9da51679: http://.../touchstone-run-9da51679/ left on the target: it could not be deleted
```

Each test deletes its own container, with a recursive `DELETE` (`Depth: infinity`), which
the draft makes optional. When a server refuses it, the harness deletes the container's
members one by one, and warns only if that fails too. The run's results are unaffected.
Delete the container by hand, or ignore it.

## The traces do not arrive

A run or a drive given an OTLP endpoint ([Traces](traces.md)) ends with one line that begins `traces:`. Nothing in it
bears on the verdict. The MCP server and the client-session service say the same things in their logs.

| What you see | Cause and fix |
|---|---|
| no `traces:` line | The run had no endpoint. Pass `--otlp-endpoint`, or check that `OTEL_EXPORTER_OTLP_ENDPOINT` reaches the harness: `sudo` drops it, and `docker run` needs `-e`. `OTEL_SDK_DISABLED=true` and `OTEL_TRACES_EXPORTER=none` turn it off. |
| `... spans not sent to ...: it could not be reached: the connection failed` | Nothing answers there from where the harness runs. In a container, `localhost` is the container itself; see [In Docker and in CI](traces.md#in-docker-and-in-ci). |
| `... spans not sent to ...: it answered HTTP 404` | The URL is not an OTLP endpoint. `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT` is used as it is and needs its `/v1/traces`. The port is the one that takes OTLP over HTTP, 4318 by convention; Tempo's 3200 and Grafana's 3000 are for reading. |
| `... spans not sent to ...: it answered HTTP 401` (or `403`) | The endpoint wants credentials. Give them in `OTEL_EXPORTER_OTLP_HEADERS`. |
| `... they were not all sent within 30 s` | The endpoint is too slow for what was left when the run ended. The rest of the trace is there. |
| `cannot send traces: the OTLP endpoint must be an http or https URL, not localhost:4318` | Write the scheme: `http://localhost:4318`. |
| `... The environment asks for OTLP as grpc, and Touchstone sends it as http/protobuf, by convention to port 4318` | The endpoint in the environment is probably one for gRPC, port 4317, set for other programs. Give the run the HTTP one, with `--otlp-endpoint`. |
| `--propagate-trace needs an OTLP endpoint ...` | The option adds to a trace that is sent. Give it an endpoint, or leave it out. |
| in a server's log: `traces are not being sent to ...` | As above, by the reason it gives. The endpoint is tried again every minute, and `traces are sent to ... again` says when it answers. |
| in a server's log: `no traces are sent: ...` | The settings cannot work, and the reason says why. The MCP server runs without traces; the client-session service does not start. |
| the client-session service sends nothing, and `OTEL_EXPORTER_OTLP_ENDPOINT` is set | On purpose: it takes `--otlp-endpoint` ([Client sessions](traces.md#client-sessions)). |
| the drive's trace has no requests of the client in it | The client-session service sends them, to the endpoint it was started with, and the last when the session ends. The public one sends none. |
| the spans were sent, and Grafana finds no such trace | Look again after a few seconds, with a time range that covers the run, and in the tenant the run wrote to. |

The messages that begin `cannot send traces`, and the one about `--propagate-trace`, stop the command before it
starts (exit code 2); with the others it has run as usual.

## A conneg test reports different RDF

`rdfIsomorphicWith` fetches the URL again as JSON-LD in the LWS profile
(`application/ld+json; profile="https://www.w3.org/ns/lws/v1"`) and wants the two
representations to encode the same RDF, each read by its own `Content-Type` (JSON-LD,
Turtle, TriG, N-Triples or N-Quads). When they differ, the report says "not isomorphic",
how many quads each holds, and a quad one has that the other lacks. Touchstone parses
JSON-LD offline, and knows only the LWS and CID contexts; a response naming any other
context cannot be compared. This is deliberate; see
[Security model](security.md#3-responses-from-the-server-under-test-are-untrusted).

## An MCP client gets no answer over stdio

Everything the server writes to standard output must be a protocol message, so its logs
go to `touchstone-mcp.log` in the working directory, not to the terminal. Look there
first. Give the server absolute `--touchstone.*` paths too: the client, not you, chooses
its working directory. See [MCP server](mcp.md#over-stdio).

## A change to the code does not seem to take effect

The CLI jar is shaded in place, and an incremental build can shade the previous jar
again, keeping its old classes. Build with `clean`: `./mvnw clean install`, and check the
artifact rather than the source.

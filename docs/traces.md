---
title: Traces
nav_order: 6.5
description: "Send runs, drives and client sessions as OpenTelemetry traces to Grafana Tempo or any other OTLP backend: how to turn it on, what a trace shows, and how to search it."
---

# Traces
{: .no_toc }

1. TOC
{:toc}

`touchstone run` can send a run as an [OpenTelemetry](https://opentelemetry.io/) trace, over OTLP, to
Grafana Tempo, Jaeger, an OpenTelemetry Collector or anything else that takes it. The
[report bundle](reports.md) says what a run found. Its trace says when each thing happened and how
long it took, test by test and request by request, in a place where many runs can be searched
together. Use it to see:

- which request a slow test spends its time on;
- what a failed test sent, in order, and which check did not hold;
- how the same test goes against two servers, or before and after a change;
- what the server itself was doing at the time, if it [sends traces too](#join-the-servers-own-trace).

It is off until you give an endpoint, and it never changes a verdict.

This page is about `touchstone run` first. The [MCP server's runs](#the-mcp-server) are the same traces.
[`touchstone drive`](#a-client-that-is-driven) and the [client-session service](#client-sessions) send
traces of their own.

## Try it

**1. Start something that takes traces.** If you have no Tempo, Grafana publishes one image with Tempo
and Grafana in it, meant for development:

```sh
docker run --rm -p 127.0.0.1:3000:3000 -p 127.0.0.1:4318:4318 grafana/otel-lgtm
```

Port 4318 takes the traces and port 3000 is Grafana. The command keeps both to this machine, since the
password is known to everyone and port 4318 asks for none. The traces are gone when the container stops.

**2. Run Touchstone with the endpoint.** Against the [open reference server](getting-started.md#run-against-the-open-reference-server), for example:

```sh
java -jar harness-cli/target/touchstone.jar run --target ref --module core/containers \
  --otlp-endpoint http://localhost:4318
```

The run goes as usual, and ends with one more line, which names its trace:

```text
traces: 291 spans sent to http://localhost:4318/v1/traces (trace 5fb267a0ffb2d1a105065934c429e82a)
```

**3. Open it.** In Grafana, <http://localhost:3000>, sign in (`admin`, `admin`), choose **Explore** and
the Tempo data source, and paste the trace id.

## Turn it on

`--otlp-endpoint` takes the base URL of an OTLP endpoint, with its `http://` or `https://`; `/v1/traces` is
added to it. Without the option, `run` and `drive` read the environment, as every OpenTelemetry program does, so
a machine or a CI job can have it on for every run:

| Variable | Meaning |
|---|---|
| `OTEL_EXPORTER_OTLP_ENDPOINT` | The same base URL. `--otlp-endpoint` wins over it. |
| `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT` | The URL for traces alone, used as it is, so with its `/v1/traces`. |
| `OTEL_EXPORTER_OTLP_HEADERS` | Headers for the endpoint, such as `Authorization=Basic%20...` for a hosted one, or `X-Scope-OrgID=team-a` for a Tempo with tenants. Keep credentials here: there is no option for them, so that they stay off the command line. |
| `OTEL_SERVICE_NAME` | The service the trace is under; `touchstone` by default. |
| `OTEL_RESOURCE_ATTRIBUTES` | More about where the run happened, such as `deployment.environment.name=ci,vcs.ref.head.revision=abc123`. |
| `OTEL_SDK_DISABLED=true`, `OTEL_TRACES_EXPORTER=none` | Keep it off although the environment names an endpoint. `--otlp-endpoint` wins over these too. |

Touchstone always sends OTLP as protobuf over HTTP, port 4318 by convention, and never over gRPC, port
4317. `OTEL_EXPORTER_OTLP_PROTOCOL` does not change that, so a machine that sets it to `grpc` for other
programs needs nothing more than an endpoint that takes HTTP.

**If the endpoint is down or refuses the spans,** the run goes on. Its reports and its exit code are
what they would have been, and one line on standard error says how many spans were not sent and why.
Settings that cannot work stop the run before it starts, with exit code 2.
[Troubleshooting](troubleshooting.md#the-traces-do-not-arrive) lists the messages.

### On another machine

The endpoint has to be reachable from where the harness runs, which is often not where you look at
traces. For a run on another host, an SSH tunnel lends it your Tempo, and the run uses
`http://localhost:4318` there:

```sh
ssh -R 4318:localhost:4318 user@harness-host
```

A lasting Tempo belongs behind TLS and authentication: anyone who reaches its OTLP port can write to it.

### In Docker and in CI

The [Docker image](distribution.md#docker-image) takes the same option and the same variables. Inside the
container, `localhost` is the container:

```sh
# Docker Desktop: the host has a name
docker run --rm ... -e OTEL_EXPORTER_OTLP_ENDPOINT=http://host.docker.internal:4318 touchstone-harness run ...
# Linux: share the host's network
docker run --rm --network host ... -e OTEL_EXPORTER_OTLP_ENDPOINT=http://localhost:4318 touchstone-harness run ...
```

The [GitHub Action](distribution.md#github-action) hands the harness whichever `OTEL_*` variables the step
has, by name, so their values stay out of the log:

<!-- {% raw %} -->
```yaml
      - uses: ebremer/touchstone/.github/actions/lws-conformance@master
        env:
          OTEL_EXPORTER_OTLP_ENDPOINT: https://tempo.example.org
          OTEL_EXPORTER_OTLP_HEADERS: Authorization=Basic%20${{ secrets.TEMPO_BASIC_AUTH }}
          OTEL_RESOURCE_ATTRIBUTES: deployment.environment.name=ci,vcs.ref.head.revision=${{ github.sha }}
        with:
          target-url: http://localhost:3000/
```
<!-- {% endraw %} -->

It runs the harness on the runner's network, so `http://localhost:4318` is a service of the job itself.

## What a trace shows

A run is one trace. Under it are its tests; under each test, what the engine set up, the test's steps
and its clean-up; and under those, every request sent. This is the whole of a run of one test:

```text
touchstone run my-server                                                              385 ms
├─ POST                                                        creates the run root   231 ms
├─ core/containers#getContainer                                                        77 ms
│  ├─ set up                                                                            6 ms
│  │  └─ POST                                        creates the test's container       6 ms
│  ├─ Reading a container returns its listing with an ETag and the required links      54 ms
│  │  ├─ GET
│  │  └─ GET
│  └─ clean up                                                                         14 ms
│     ├─ HEAD
│     └─ DELETE
├─ HEAD
└─ DELETE                                                      deletes the run root
```

A step is named by its label in the definition. Requests the engine makes on the way are there too, such
as the one that finds the storage for a step that names `${storage}`, the ones that get a token, and each
attempt of a step that polls or was asked to wait. Tests run in parallel, so their spans overlap.

**A failed test** is an error, and so is the step that failed it, which carries the check that did not
hold. The same test, against a server that sends no `ETag`:

```text
core/containers#getContainer                    ERROR  header ETag present: expected present, got absent
   touchstone.test.level = MUST
   touchstone.test.outcome = failed
└─ Reading a container returns its listing ...  ERROR  header ETag present: expected present, got absent
      touchstone.check = header ETag present
      touchstone.expected = present
      touchstone.actual = absent
```

A `4xx` is no error by itself, as it would be in most traces: many tests ask for a refusal, and the step
above the request says what was expected. Nor is a test that does not apply. What is an error: a test
that failed or could not tell, the step that decided it, a request nobody answered, and a run that is
not conformant.

### Attributes

| Span | Attribute | Value |
|---|---|---|
| run | `touchstone.target.id`, `touchstone.target.url` | the target, and the container the run worked in |
| | `touchstone.run.id` | the run's id, as in the name of its report directory |
| | `touchstone.run.tests` | how many tests were selected |
| | `touchstone.run.passed`, `.failed`, `.cantTell`, `.inapplicable` | how many ended so |
| | `touchstone.run.conformant` | the [verdict](reports.md#the-verdict), `true` or `false` |
| test | `touchstone.test.id`, `touchstone.test.label` | as in the reports |
| | `touchstone.test.level` | `MUST`, `SHOULD` or `MAY` |
| | `touchstone.test.outcome` | `passed`, `failed`, `cantTell` or `inapplicable` |
| | `touchstone.test.reason` | why, when it could not tell or did not apply |
| | `touchstone.test.requirements` | the IRIs of the requirements it verifies |
| set up, step | `touchstone.step.outcome` | `passed`, or the outcome it ended the test with |
| | `touchstone.check`, `touchstone.expected`, `touchstone.actual` | the check that did not hold |
| | `touchstone.step.error` | what went wrong, when it was not a check |
| request | `http.request.method`, `url.full`, `server.address`, `server.port`, `http.request.body.size`, `http.response.status_code`, `http.response.body.size` | OpenTelemetry's names for an HTTP client's request |
| | `error.type` | the exception, when no answer came |

Every span also has the resource's attributes: `service.name` (`touchstone`), `service.version`, and
what `OTEL_RESOURCE_ATTRIBUTES` adds.

## Search runs

In Grafana's Explore, with Tempo's [TraceQL](https://grafana.com/docs/tempo/latest/traceql/):

| To find | Query |
|---|---|
| MUST tests that failed, in any run | `{ span.touchstone.test.level = "MUST" && span.touchstone.test.outcome = "failed" }` |
| failed tests of one target | `{ span.touchstone.target.id = "my-server" } >> { span.touchstone.test.outcome = "failed" }` |
| one test, in every run | `{ span.touchstone.test.id = "core/containers#getContainer" }` |
| checks on an `ETag` that failed | `{ span.touchstone.check =~ ".*ETag.*" }` |
| slow requests | `{ resource.service.name = "touchstone" && span.http.request.method != nil && duration > 500ms }` |
| runs that were not conformant | `{ span.touchstone.run.conformant = false }` |

The target is an attribute of the run and the outcome one of the tests beneath it, hence the `>>`, which
finds spans below another.

## Join the server's own trace

A server that sends traces itself can continue Touchstone's, so that a failed test leads to what the
server was doing for that very request:

```sh
touchstone run --target my-server --otlp-endpoint http://localhost:4318 --propagate-trace
```

Every request to the target then carries a W3C [`traceparent`](https://www.w3.org/TR/trace-context/)
header naming its span. The server has to honour it, as OpenTelemetry's own instrumentations do by default, and to send its
spans to the same backend.

It is an option because it adds to what the target is sent: without it, the requests are exactly those
[`EXECUTION.md`]({% include src.html path="definitions/EXECUTION.md" %}) describes. Like `User-Agent`,
the header is not in the requests the reports show. It needs an endpoint: the server's spans would
otherwise hang from a trace nobody has.

## A client that is driven

[`touchstone drive`](cli.md#touchstone-drive) takes the same `--otlp-endpoint` and the same environment, and ends
with the same line:

```sh
touchstone drive --client my-client --otlp-endpoint http://localhost:4318
```

A drive is one trace. Under it are the setting up of the client and the drive of each rule, and under those
every operation the client was asked for. When the client-session service [sends its traces](#client-sessions) to
the same place, the session is in the trace too, with every request the client made. Here is one rule, with
what the driver asked on top and what the client sent below:

```text
touchstone drive My LWS client
├─ set up
│  ├─ configure
│  ├─ discover_storage
│  └─ client session MSqOoWhmahPL3vv8                                  sent by the service
│     ├─ GET                                                           each request of the client
│     ├─ PUT            ERROR  client-put-conditional: ...
│     └─ ...
└─ client-put-conditional
   ├─ create_container
   ├─ create_data_resource
   ├─ read
   ├─ update
   └─ wait for deliveries
```

The driver names its trace to the service when it starts the session, and only then: the client is told
nothing of it, and what it sends is what it would have sent. A rule's drive says how the driving went. How the client
did is on its requests, on the session and on the drive as a whole.

An error is: a drive that failed a MUST rule or tested nothing, a rule's drive that stopped, and an operation
that ended in an error the drive did not expect. An operation that is there to fail, such as reading what was deleted, is none.

| Span | Attribute | Value |
|---|---|---|
| drive | `touchstone.client.name`, `touchstone.client.version` | what the client's adapter says of it |
| | `touchstone.session.id` | the client session |
| | `touchstone.drive.passed`, `.failed`, `.cantTell`, `.untested`, `.inapplicable` | how many rules ended so |
| | `touchstone.rules.failed` | the names of the rules it failed |
| rule | `touchstone.rule.name`, `.label`, `.level`, `.requirements` | as in the results |
| | `touchstone.drive.status` | `completed`, `stopped` or `not started` |
| | `touchstone.drive.step`, `touchstone.drive.reason` | where it stopped, and why it stopped or did not start |
| operation | `touchstone.operation` | its name in the [driver protocol]({% include src.html path="driver/PROTOCOL.md" %}) |
| | `touchstone.operation.error`, `.error.status` | the kind of error the client reported, and the HTTP status behind it |

`OTEL_*` variables are not handed on to the client's adapter, since they may hold the credential for your
endpoint. Give an adapter its own under `environment` in `adapters.yaml`.

## Client sessions

The [client-session service](testing-a-client.md) can send every session as a trace, each request of the client and
each notification it was sent under it. Its operator turns that on when starting it:

```sh
java -jar harness-clients/target/touchstone-clients.jar --port 18090 --otlp-endpoint http://localhost:4318
```

Here the option is the only way. A session is otherwise gone when it ends, and developers are promised
so. A trace may stay, so an endpoint that happens to be in the environment does not turn it on. When it is
on, the service's pages say so, and the session API answers `"traced": true`. The other `OTEL_*` variables
count as usual. The service name is `touchstone-clients` by default.

A session that ends, by its developer, by its time or because the service stops, ends its trace. A session
started by a driver that sends traces is part of the drive's.

| Span | Attribute | Value |
|---|---|---|
| session | `touchstone.session.id`, `.driven`, `.areas`, `.proxy` | the session, whether it is driven, the areas in scope, and the server a proxy session fronts |
| | `touchstone.client.name`, `touchstone.client.version` | the client, as its developer named it |
| | `touchstone.session.passed`, `.failed`, `.cantTell`, `.untested`, `.inapplicable` | how many rules ended so |
| | `touchstone.session.exchanges` | how many requests and notifications there were |
| request, notification | `http.request.method`, `url.full`, `http.response.status_code`, the body sizes and so on | as above. Of a notification's inbox only the host and port are given, since its address can be all it takes to write to it. |
| | `touchstone.exchange.seq` | its number in the session's traffic log |
| | `touchstone.exchange.server`, `.role`, `.identity`, `.fault`, `.limit` | as in the log: which of the session's servers it addressed and what there, who sent it, the fault that was injected, and the bound that refused it |
| | `touchstone.rules.passed`, `.failed`, `.cantTell` | the rules it was a trial of |

An error is: a request that failed a rule, a notification its inbox did not answer, and a session with a MUST
rule that failed or could not be decided. To find what a client did wrong:
`{ span.touchstone.client.name = "My LWS client" } >> { span.touchstone.rules.failed != nil }`.

## The MCP server

The [MCP server](mcp.md) sends each run of `start_run` and `run_one` as the trace `touchstone run` would, and
over stdio each client it drives as one of `touchstone drive`. It does so when the environment it is started in
names an endpoint. No tool can turn it on, or say where traces go. In an MCP client's
[configuration](mcp.md), that is one more member of the server's entry:

```json
"env": { "OTEL_EXPORTER_OTLP_ENDPOINT": "http://localhost:4318" }
```

The server's log names each run's trace, and `touchstone.run.id` finds it by the run's id. The trace of a driven
client lasts until the client is stopped, or the server is, and has no counts of rules: the session has them.

## When a server keeps running

The MCP server and the client-session service have no end at which to say what was not sent, so their logs do:
one line when an endpoint has refused two batches in a row, and one when it takes them again. In between it is tried
once a minute, and the spans of that time are lost. Nothing else is affected.

An MCP server with settings that cannot work logs an error and runs without traces. The client-session
service, which was asked for them by name, does not start (exit code 2).

## What a trace never holds

Headers and bodies are left out, and so are the arguments and results of a client's operations, so no token, cookie or
credential is in them to leak. URLs, and the texts
taken from results, go through the same [redaction](reports.md#redaction) as the reports, and are
truncated like them. What a server answered can still appear where a check on it failed, as it does in
the reports, so send traces only where you would put a report.

## What sends no traces

`touchstone driver check` and `targetservers/run-all.sh` send none. Touchstone sends traces only: no metrics and
no logs.

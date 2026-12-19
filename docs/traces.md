---
title: Traces
nav_order: 6.5
description: "Send a run as an OpenTelemetry trace over OTLP to Grafana Tempo or any other backend, and what the trace holds."
---

# Traces
{: .no_toc }

1. TOC
{:toc}

`touchstone run` can send a run as an [OpenTelemetry](https://opentelemetry.io/) trace over OTLP, to
Grafana Tempo, Jaeger, an OpenTelemetry Collector or anything else that takes it. The
[report bundle](reports.md) says what a run found. Its trace says when each thing happened and how
long it took, test by test and request by request, in a place where runs can be searched together.

It is off until you give an endpoint. Client sessions, `touchstone drive` and the MCP server send no
traces.

## Turn it on

```sh
touchstone run --target my-server --otlp-endpoint http://localhost:4318
```

The run ends with one more line, which names the trace:

```text
traces: 3120 spans sent to http://localhost:4318/v1/traces (trace 6cf6dc023d54334a5894351d445ad92b)
```

Without the option, `run` reads the environment, as every OpenTelemetry program does:

| Variable | Meaning |
|---|---|
| `OTEL_EXPORTER_OTLP_ENDPOINT` | The endpoint, such as `http://localhost:4318`. `/v1/traces` is added. `--otlp-endpoint` wins over it. |
| `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT` | The same for traces alone, used as it is. |
| `OTEL_EXPORTER_OTLP_HEADERS` | Headers to send the endpoint, such as `Authorization=Basic%20...` for a hosted one. Keep credentials here, not on the command line. |
| `OTEL_SERVICE_NAME` | The service the trace is under; `touchstone` by default. |
| `OTEL_RESOURCE_ATTRIBUTES` | More about where the run happened, such as `deployment.environment.name=ci`. |
| `OTEL_SDK_DISABLED`, `OTEL_TRACES_EXPORTER=none` | Keep it off although the environment names an endpoint. |

Touchstone speaks OTLP over HTTP (protobuf), port 4318 by convention, not gRPC on 4317.

**An endpoint cannot change a verdict.** If it is down or refuses the spans, the run goes on, its
reports and its exit code are what they would have been, and one line on standard error says how many
spans were not sent and why. An endpoint that is no `http` or `https` URL stops the run before it
starts (exit code 2).

## If you have no Tempo yet

Grafana publishes one image with Tempo and Grafana in it, meant for development:

```sh
docker run --rm -p 127.0.0.1:3000:3000 -p 127.0.0.1:4318:4318 grafana/otel-lgtm
```

Open <http://localhost:3000>, sign in (`admin`, `admin`), choose **Explore** and the Tempo data source,
and paste the trace id the run printed. The traces are gone when the container stops.

The command keeps both ports to this machine, since the password is known to everyone and port 4318
asks for none. The machine the harness runs on must reach the endpoint: for a run on another host, tunnel
to it (`ssh -R 4318:localhost:4318 <host>`), or put a lasting Tempo behind TLS and authentication.

## What a trace holds

```text
touchstone run my-server
├─ POST                                     the run root
├─ core/containers#getContainer             one per test
│  ├─ set up                                its container and prerequisites
│  │  └─ POST
│  ├─ GET as alice answers 200 ...          one per step, by its label
│  │  └─ GET                                one per request: retries, polls and pages too
│  └─ clean up
└─ DELETE
```

Tests run in parallel, so their spans overlap.

| Span | Attributes |
|---|---|
| run | `touchstone.run.id`, `.tests`, `.passed`, `.failed`, `.cantTell`, `.inapplicable`, `.conformant`; `touchstone.target.id`, `.url` |
| test | `touchstone.test.id`, `.label`, `.level`, `.outcome`, `.reason`, `.requirements` (the requirement IRIs) |
| step | `touchstone.step.outcome`, `.error`; for a check that did not hold, `touchstone.check`, `touchstone.expected`, `touchstone.actual` |
| request | OpenTelemetry's HTTP client attributes: `http.request.method`, `url.full`, `server.address`, `server.port`, `http.response.status_code`, the body sizes; `error.type` when no answer came |

A span's status is an error where Touchstone found one: a test that failed or could not tell, the step
that decided it, a request nobody answered. A `4xx` is not an error by itself, since many tests ask
for a refusal; the step above it says what was expected. A test that does not apply is not one either.

In Tempo, with TraceQL:

```text
{ span.touchstone.test.level = "MUST" && span.touchstone.test.outcome = "failed" }
{ span.touchstone.target.id = "my-server" } >> { span.touchstone.test.outcome = "failed" }
{ resource.service.name = "touchstone" && span.http.request.method = "PATCH" && duration > 500ms }
```

**What it never holds.** Headers and bodies are left out, so no token, cookie or credential is in them
to leak. URLs and the texts taken from results go through the same [redaction](reports.md#redaction) as
the reports, and are truncated like them. What a server answered can still appear where a check on it
failed, as in the reports: send traces where you would put a report.

## Join the server's own trace

A server that traces itself can continue Touchstone's trace, so that a failed test leads to what the
server was doing at the time:

```sh
touchstone run --target my-server --otlp-endpoint http://localhost:4318 --propagate-trace
```

Every request to the target then carries a W3C [`traceparent`](https://www.w3.org/TR/trace-context/)
header naming its span. The server has to send its own spans to the same backend. This is an option
because it adds to what the target is sent: without it, the requests are exactly those
[`EXECUTION.md`]({% include src.html path="definitions/EXECUTION.md" %}) describes. Like `User-Agent`,
the header is not in the requests the reports show.

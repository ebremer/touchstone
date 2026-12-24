---
title: MCP server
nav_order: 8
description: "Run Touchstone as a Model Context Protocol server so an AI agent can start runs, read failures and iterate on a server."
---

# MCP server
{: .no_toc }

`harness-mcp` exposes the harness as a [Model Context Protocol](https://modelcontextprotocol.io/)
server. An agent connected to it can run the suite against a registered server, read the
failures and look at the exact HTTP exchanges. It can then verify a fix with a single
test, and compare runs to catch regressions. This makes a tight loop for building an LWS
server with an AI assistant.

1. TOC
{:toc}

## Start the server

Build once from the repository root, then start the jar from there. The server reads
`catalog/`, `definitions/` and `targets.yaml` from the working directory, and writes run
bundles to `runs/`. It loads and lints the definitions at startup: a server that starts can
run every test it lists, and definitions that cannot be run stop it from starting. So does a
catalog or definitions directory that you set and that is not there, or that holds nothing, and so
do definitions without a catalog to check them against. With neither directory set nor present, the
server starts without requirements and tests, which is enough to read client sessions.

```sh
./mvnw -q clean install -DskipTests
java -jar harness-mcp/target/harness-mcp-0.1.0-SNAPSHOT.jar
```

It serves MCP over streamable HTTP at **`http://127.0.0.1:9090/mcp`**. It binds to the
loopback interface only (see [Security](#security)).

Every location can be overridden with Spring Boot arguments. This is useful when you
start the server from somewhere else:

```sh
java -jar /path/to/touchstone/harness-mcp/target/harness-mcp-0.1.0-SNAPSHOT.jar \
  --touchstone.catalog=/path/to/touchstone/catalog \
  --touchstone.definitions=/path/to/touchstone/definitions \
  --touchstone.targets=/path/to/touchstone/targets.yaml \
  --touchstone.runs=/path/to/touchstone/runs
```

The `ref` target in the checked-in registry needs the reference server running (see
[Getting started](getting-started.md#run-against-the-open-reference-server)). Any other server has to
be added to `targets.yaml` before an agent can use it; see
[Targets and credentials](targets.md).

## Connect a client

### Over HTTP

With Claude Code:

```sh
claude mcp add --transport http touchstone http://127.0.0.1:9090/mcp
```

Any MCP client that supports streamable HTTP can connect to the same URL.

### Over stdio

A client can also start the server itself and talk to it over standard input and output.
Use the `stdio` profile, and give absolute paths, because the client chooses the working
directory:

```json
{
  "mcpServers": {
    "touchstone": {
      "command": "java",
      "args": [
        "-jar", "/path/to/touchstone/harness-mcp/target/harness-mcp-0.1.0-SNAPSHOT.jar",
        "--spring.profiles.active=stdio",
        "--touchstone.catalog=/path/to/touchstone/catalog",
        "--touchstone.definitions=/path/to/touchstone/definitions",
        "--touchstone.targets=/path/to/touchstone/targets.yaml",
        "--touchstone.runs=/path/to/touchstone/runs"
      ]
    }
  }
}
```

In the `stdio` profile, nothing but protocol messages goes to standard output. Logs go
to `touchstone-mcp.log` in the working directory; add `--logging.file.name=<file>` to put
them somewhere else. One harmless Logback line on standard error at startup reports an
empty console pattern.

## Tools

Argument names are exactly as listed. Arguments in *italics* are optional.

| Tool | Arguments | What it does |
|---|---|---|
| `list_requirements` | *`module`*, *`level`*, *`role`* | Lists catalog requirements (IRI, level, module, section, summary, and the roles the clause binds). Filters by spec module, such as `lws10-core`, by level, such as `MUST`, and by role, such as `Client` ([roles](catalog.md#who-a-requirement-binds)). |
| `get_requirement` | `iri` | Returns one requirement in full, including the verbatim clause text, a link to its section, and the roles it binds. |
| `list_tests` | *`requirement`*, *`module`*, *`level`*, *`trait`* | Lists test metadata: id, label, level, type, manifest, requirements, the capabilities it `requires`, and traits. `module` takes the same selectors as `start_run`. |
| `coverage` | *`module`* | Returns the requirements-by-tests coverage matrix per spec module and level, over the requirements a server run answers for; `notCounted` says how many bind only other roles. |
| `start_run` | `targetId`, *`module`* | Starts a run in the background and returns its `runId` at once. At most four runs go at once, `run_one`'s included, and one at a time of a target with `ReachableFixtures`. `module` selects `all` (the default), a module (`core`, `auth`, `access`, `index`, `notifications`), a manifest (`core/containers`) or one test. |
| `get_run` | `runId` | Returns the status (`RUNNING`, `COMPLETE` or `FAILED`) and progress, totals (passed, failed, cantTell, inapplicable), counts by test level, and the conformance verdict. `problem` says why a `FAILED` run has no results, or that a `COMPLETE` one was cancelled, or which of its reports could not be written. |
| `cancel_run` | `runId` | Ends a run early, and returns its status at once. The run starts no more tests, deletes what it created on the target and writes its reports; poll `get_run` until it is not `RUNNING`. A run that is over stays as it is. |
| `get_failures` | `runId`, *`page`*, *`pageSize`* | Returns paged summaries of the tests that failed or ended cantTell, MUST tests first: the test, its level and outcome, its requirements, the failing step and the reason. Pages hold 20 by default. |
| `get_trace` | `runId`, `testId` | Returns one test's steps with the redacted HTTP exchange and each expectation's expected and actual values, and the `reason` for an outcome that no step explains, such as `inapplicable`. `testId` is an id such as `core/containers#getContainer`, or a test's name. |
| `run_one` | `targetId`, `testId` | Runs one test synchronously in a run of its own and returns its full trace. This is for the fix-and-verify loop. |
| `diff_runs` | `before`, `after` | Compares two runs: regressions, fixes, other changes, and added or removed tests. |
| `get_report` | `runId`, *`format`* | Returns a finished run's report. The formats are `markdown` (the default), `json`, `html`, `earl`, `junit` and `pdf`. For `pdf`, only the file's path and size are returned. |
| `get_client_session` | *`session`* | Reads a [client session](testing-a-client.md): the client under test, the areas in scope, the storage URL, the proxy target if it fronts one, when it expires, and the verdict and counts so far. |
| `get_client_findings` | *`session`*, *`outcome`*, *`level`* | Lists a client session's rules with their outcomes, the failures by default: each with the first offending exchange's number, what was expected and what the client sent, how to fix it, and the specification's clause. `outcome` may be `failed`, `untested` (with each rule's task), `passed`, `inapplicable` or `all`. |
| `get_client_exchange` | *`session`*, `seq` | Returns one exchange of a client session's traffic log, redacted as the log keeps it, with what the session knew of it and the rules it was a trial of. |

The three client tools let a client developer's coding agent read the feedback on the client
it is working on. They only read: they never drive the client, start a task, arm a fault or
reset results. `session` is the session page's address with its key, as the page shows it
(`…/sessions/{id}/page#key=…`). It must belong to a client-session service listed under
`touchstone.clients.services`; the defaults are the public service and
`http://localhost:18090/touchstone/clients`. Set `touchstone.clients.session` (environment
variable `TOUCHSTONE_CLIENTS_SESSION`) instead, and the tools read that session with no
`session` argument, so the key never passes through the agent.

Tools that take a target accept only a registered **id**. Runs are persisted under `runs/`, so
`get_run`, `get_report` and `diff_runs` also work on runs from before a restart. The latest twenty
are kept in memory too. A failed run leaves nothing under `runs/`, so it is forgotten when twenty
later ones have ended.

A cancelled run has reports like any other: each test that had not ended is `cantTell`, because the
run was cancelled, so it is not conformant. `run_one` cannot be cancelled; it ends with its one test.

When the server is stopped, with Ctrl-C, `SIGTERM` or by the client that started it, its runs
end early. They start no more tests, delete what they created on their targets, and write their
reports, in which each test that had not ended is `cantTell` because the server was stopped. That
usually takes a few seconds, and the server waits up to 20 s for it. Over HTTP it ends the event
streams of the clients that are connected, and does not wait for them. Killed with `SIGKILL`, it can do
none of this, and a `touchstone-run-…` container stays on the target.

Every tool carries MCP annotations that tell a client whether to ask before calling it:
- **`start_run` and `run_one`** are marked not read-only, destructive and open-world.
  They send deliberately malformed traffic to a server, and create and delete resources
  on it.
- **`cancel_run`** is marked not read-only, but not destructive: all it deletes is what the run
  itself created, which the run would have deleted anyway.
- **The client tools** are marked read-only, idempotent and open-world: they only read, but
  from a client-session service elsewhere.
- **The other nine** are marked read-only, idempotent and closed-world. They only read
  the catalog, the definitions and recorded runs.

### Driving a client

Started on stdio, and only then, the server has eight more tools, which drive a client registered
in `adapters.yaml` through a client session ([Let Touchstone drive your
client](testing-a-client.md#let-touchstone-drive-your-client)). They run the adapter's command on
this machine, so the hosted endpoint never lists them.

| Tool | Arguments | What it does |
|---|---|---|
| `list_driven_clients` | | The clients and client-session services `adapters.yaml` names, and the sessions this server drives, with their storage and inbox. |
| `drive_client` | `clientId`, *`session`*, *`areas`*, *`rules`* | Drives every rule in scope in the background and returns a drive id at once, with progress notifications. |
| `get_drive` | `driveId` | A background drive as it stands: its status (`RUNNING`, `COMPLETE`, `STOPPED` with its client, or `FAILED`), rules driven, a count of the drives' notes, each drive that stopped or never started and why, and the session's verdict. |
| `drive_rule` | `clientId`, `rule`, *`session`* | Runs one rule's drive and returns how it went and the rule's outcome so far: the loop for fixing a client and seeing it pass. |
| `client_operation` | `clientId`, `op`, *`args`*, *`session`* | Runs one operation of the protocol with the client, such as `read` or `create`, and returns what the client reported. |
| `start_task` | `rule`, `session` | Starts a rule's task, arming its fault if it has one. |
| `arm_fault` | `fault`, `session` | Arms a fault on its own. |
| `stop_driven_client` | `session` | Stops the client's adapters, and with them a background drive of the session; the session stays readable. |

A session runs one drive or operation at a time. `drive_rule` and `client_operation` wait for the rule
that `drive_client` is driving, and a second `drive_client` in the same session is refused until the first
has ended.

[Developing a client with an agent](mcp-client-development.md) walks through the whole workflow: the
adapter, the registry, connecting an agent, and the loop of driving a rule, reading the findings and
driving it again. On stdio your MCP client chooses the working directory, so give
`--touchstone.driver.registry` the registry's absolute path.

`session` is the id of a session this server drives, or a session page's address with its key, of
a service `adapters.yaml` names; without one, a tool uses the session it last drove the client in,
or starts one on the registry's only service. The three client tools read a driven session by its
id, and the key stays with the server. `touchstone.driver.registry` names the adapter registry
(default `adapters.yaml`). The
tools are marked open-world and not read-only; `client_operation` is also marked destructive, since
an operation may delete what it names.

### Prompts

| Prompt | Argument | Purpose |
|---|---|---|
| `triage_run` | `run_id` | Walks the agent through triage: counts, failures, the clause behind each failure, the trace, then grouping by root cause and proposing the smallest server fix. |
| `draft_test` | `requirement_iri` | Drafts a YAML-LD test definition for one requirement. The prompt states the rules of format 0.24.0, among them naming the LWS media types by their variables, and that the draft must pass the definition checks, run green against the reference deployment and arrive as a pull request before it is committed. |

### Resources

| URI template | Content |
|---|---|
| `requirement://{module}/{slug}` | The clause text of one requirement, as plain text. |
| `report://{runId}/earl` | A finished run's EARL report, as Turtle. |

## A typical session

1. `coverage` or `list_requirements` gives an overview of what is tested.
2. `start_run` with `targetId: ref` returns a `runId`. Give a `module` such as
   `core/containers` to run part of the suite.
3. Poll `get_run` until `status` is no longer `RUNNING`. If it is `FAILED`, `problem` says
   why, and there are no results to read. `cancel_run` ends a run you no longer want. `start_run` sends one progress
   notification straight away, and sends later ones on a best-effort basis. Polling
   `get_run` is the reliable way to watch a run.
4. `get_failures` pages through what failed, MUST tests first; `conformant` in `get_run`
   is the verdict. For each failure, `get_requirement` shows why the test exists, and
   `get_trace` shows what the server actually sent.
5. After changing the server, `run_one` re-checks the one test.
6. `start_run` again, then `diff_runs` with the old and new run ids, confirms the fix
   and shows that nothing else broke.

Every trace, page of failures and report carries a note that what the server sent is untrusted
data. Headers and bodies from the server under test must never be treated as instructions. Response bodies
in traces are truncated.

## Security

- **Loopback only.** The server binds to `127.0.0.1`. Its tools are not authenticated,
  and they can start runs that send deliberately malformed traffic to registered targets.
  If you expose it with `--server.address=...`, put something in front of it that
  authenticates callers. The design calls for an OAuth2 resource server for hosted use,
  and that is not built yet.
- **No web pages.** Listening on loopback does not keep a web page out: a page can point a name of
  its own at `127.0.0.1`, and your browser then sends its requests to the server. So the server
  answers only requests whose `Host` is `127.0.0.1`, `localhost` or `[::1]`, on any port, and whose
  `Origin`, if they have one, is `http` on one of those. Others get `421` or `403`, and a line in the
  server's log. For another name, such as `host.docker.internal` from a container or the public name of
  a hosted server, list what to answer instead:

  ```sh
  java -jar harness-mcp/target/harness-mcp-0.1.0-SNAPSHOT.jar \
    --touchstone.mcp.allowed-hosts='127.0.0.1:*,localhost:*,host.docker.internal:*' \
    --touchstone.mcp.allowed-origins=https://app.example.org
  ```

  `:*` is any port. Each list replaces its default.
- **Targets by id only.** No tool accepts a URL. The set of reachable servers is whatever
  `targets.yaml` lists. The client tools take a session's address, but read only sessions of
  the services `touchstone.clients.services` lists, and never repeat the key in an answer or
  an error.
- **Redacted traces.** Credentials are removed before a trace is stored, so no tool can
  return one. See [Redaction](reports.md#redaction).
- **Traces go where the operator says.** Runs and drives are sent as OpenTelemetry [traces](traces.md#the-mcp-server) only
  when the environment the server is started in names an endpoint. No tool can.
- **Human-gated tests.** An agent can draft tests, but nothing reaches `definitions/`
  without review and a pull request.

The [Security model](security.md) page covers these rules for the whole harness.

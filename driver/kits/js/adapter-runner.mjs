// The protocol, so that your adapter is only your client (driver/PROTOCOL.md sections 2 and 3): it
// writes the hello, reads one request a line from stdin, calls the method of LwsDriverAdapter for its
// operation, and writes one response a line to stdout. stdout carries protocol lines only: log to
// stderr. Once this module is loaded, console.log, console.info and console.debug go there too.
//
//   import { serve } from "./adapter-runner.mjs";
//   serve(new MyAdapter());
//
// Copy it as it is: it follows touchstone-driver/1, and nothing in it is particular to a client.

import { AdapterError, LwsDriverAdapter, OPERATIONS } from "./lws-driver-adapter.mjs";

export const PROTOCOL = "touchstone-driver/1";

/**
 * The arguments of each operation. An argument it lacks is unsupported (section 8), unless it is null,
 * which is absent (section 4).
 */
const ARGUMENTS = new Map([
  ["configure", ["auth", "userAgent", "timeoutSeconds"]],
  ["discover_storage", ["url"]],
  ["head", ["url"]],
  ["read", ["url", "accept", "ifNoneMatch", "rangeStart", "rangeEnd"]],
  ["list_container", ["url", "limit"]],
  ["create", ["container", "body", "contentType", "slug", "types", "links"]],
  ["create_container", ["parent", "slug"]],
  ["update", ["url", "body", "contentType", "ifMatch", "ifNoneMatch", "links"]],
  ["patch", ["url", "patch", "ifMatch"]],
  ["delete", ["url", "recursive", "ifMatch"]],
  ["read_linkset", ["url"]],
  ["update_linkset", ["linksetUrl", "linkset", "ifMatch"]],
  ["patch_linkset", ["linksetUrl", "patch", "ifMatch"]],
  ["move", ["url", "destination", "ifMatch"]],
  ["request_access", ["serviceUrl", "request"]],
  ["get_access_request", ["url"]],
  ["list_access_requests", ["serviceUrl", "limit"]],
  ["cancel_access_request", ["url"]],
  ["grant_access", ["serviceUrl", "grant"]],
  ["get_access_grant", ["url"]],
  ["list_access_grants", ["serviceUrl", "limit"]],
  ["revoke_access_grant", ["url"]],
  ["subscribe", ["serviceUrl", "topics", "inbox", "expires"]],
  ["list_subscriptions", ["serviceUrl", "limit"]],
  ["get_subscription", ["url"]],
  ["unsubscribe", ["url"]],
  ["verify_notification", ["method", "url", "headers", "bodyBase64", "trustedStorages"]],
  ["list_types", ["serviceUrl", "limit"]],
  ["search", ["serviceUrl", "query", "limit"]],
]);

// Whatever the adapter or its client logs goes to stderr, which the driver keeps as the adapter's log.
for (const name of ["log", "info", "debug", "dirxml"]) {
  console[name] = console.error;
}
console.dir = (item) => console.error(item);

/**
 * Serves the driver on stdin and stdout until end of input or shutdown, then exits with status 0,
 * or with 1 when stdin or stdout breaks. It exits even when your client still holds a connection open.
 */
export async function serve(adapter) {
  // What your client throws or rejects where no operation awaits it, such as in a promise it left
  // floating, would end the process: log it, and keep running.
  for (const event of ["unhandledRejection", "uncaughtException"]) {
    process.on(event, (e) => console.error(`${event}:`, e));
  }
  try {
    await write(hello(adapter));
    for await (const line of linesOf(process.stdin)) {
      if (line.trim() === "") {
        continue;
      }
      const { response, shutdown } = await respond(adapter, line);
      await write(response);
      if (shutdown) {
        break;
      }
    }
  } catch (e) {
    console.error(e);
    process.exit(1);
  }
  process.exit(0);
}

/**
 * The lines of a stream, which end in "\n" and nothing else (section 2). Node's readline ends one at
 * U+2028 and U+2029 too, from Node 24 on, and a JSON string may hold both.
 */
async function* linesOf(input) {
  let parts = [];
  for await (const chunk of input) {
    let start = 0;
    for (let end = chunk.indexOf(0x0a); end !== -1; end = chunk.indexOf(0x0a, start)) {
      parts.push(chunk.subarray(start, end));
      yield Buffer.concat(parts).toString("utf8");
      parts = [];
      start = end + 1;
    }
    parts.push(chunk.subarray(start));
  }
  yield Buffer.concat(parts).toString("utf8");
}

/** The hello: the client, its authentication, and every operation the adapter implements. */
export function hello(adapter) {
  const info = adapter.clientInfo();
  const client = { name: info.name };
  if (info.version) {
    client.version = info.version;
  }
  if (info.homepage) {
    client.homepage = info.homepage;
  }
  const operations = [];
  for (const [op, method] of OPERATIONS) {
    if (implemented(adapter, method)) {
      operations.push(op);
    }
  }
  return {
    hello: {
      protocol: PROTOCOL,
      client,
      language: "javascript",
      auth: [...new Set(adapter.authKinds())],
      operations,
    },
  };
}

/** Whether the adapter's class implements a method itself, rather than leaving LwsDriverAdapter's default. */
function implemented(adapter, method) {
  return typeof adapter[method] === "function" && adapter[method] !== LwsDriverAdapter.prototype[method];
}

/** The response to one request line, and whether it was shutdown. */
async function respond(adapter, line) {
  let request;
  try {
    request = JSON.parse(line);
  } catch {
    request = undefined;
  }
  if (request === null || typeof request !== "object" || Array.isArray(request)) {
    return { response: failure(null, AdapterError.invalidArguments("a request is a JSON object")), shutdown: false };
  }
  const id = request.id ?? null;
  const op = request.op;
  if (op === "shutdown") {
    return { response: { id, ok: true, result: {} }, shutdown: true };
  }
  try {
    const method = typeof op === "string" ? OPERATIONS.get(op) : undefined;
    if (method === undefined || typeof adapter[method] !== "function") {
      throw AdapterError.unsupported(String(op));
    }
    const args = request.args ?? {};
    if (typeof args !== "object" || Array.isArray(args)) {
      throw AdapterError.invalidArguments("args is a JSON object");
    }
    for (const [name, value] of Object.entries(args)) {
      // Refused, rather than ignored in silence.
      if (value !== null && !ARGUMENTS.get(op).includes(name)) {
        throw AdapterError.unsupported(`the argument ${name} of ${op}`);
      }
    }
    const result = (await adapter[method](args)) ?? {};
    if (typeof result !== "object" || Array.isArray(result)) {
      throw new TypeError(`${method} returned ${JSON.stringify(result)}, not an object`);
    }
    return { response: { id, ok: true, result }, shutdown: false };
  } catch (e) {
    return { response: failure(id, e), shutdown: false };
  }
}

function failure(id, e) {
  if (e instanceof AdapterError) {
    const error = { kind: e.kind };
    if (e.status !== null) {
      error.status = e.status;
    }
    error.message = e.message || e.kind;
    if (e.problem) {
      error.problem = e.problem;
    }
    return { id, ok: false, error };
  }
  // A bug in the adapter or the client: report it, and keep running.
  console.error(e);
  return { id, ok: false, error: { kind: "internal", message: String(e) } };
}

function write(message) {
  let line;
  try {
    line = JSON.stringify(message);
  } catch (e) {
    // A result that cannot be serialized (a BigInt, a cycle) is a bug: report it.
    line = JSON.stringify(failure(message.id ?? null, new Error(`the result is not JSON: ${e.message}`)));
  }
  return new Promise((resolve, reject) => {
    process.stdout.write(`${line}\n`, (error) => (error ? reject(error) : resolve()));
  });
}

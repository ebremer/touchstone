// The touchstone-driver/1 adapter for SAI-JS's LWS client libraries (driver/PROTOCOL.md; README.md here; D-0132).
//
// SAI-JS (github.com/hackers4peace/sai-js, https://sai.js.org/) implements Solid Application Interoperability. Its
// LWS client side is two npm libraries: @hackers4peace/sai-utils, with LWS discovery (the lws#storage link, the
// storage description as application/lws+cid, its StorageRoot), 401 challenge parsing and createLwsFetch, a fetch
// that answers a 401 with a token for the storage its challenge's realm names; and @hackers4peace/sai-auth, whose
// createLwsAuthFetch gets that token the SAI way: an ID-JAG from the user's own authorization server (the "UAS",
// the credential's issuer), exchanged at the storage's authorization server. Neither library has LWS operations of
// its own: SAI applications send their requests through that fetch. So, unlike lws-client's and Factoidal's
// adapters, this one writes each operation's request itself, plainly, the way the LWS drafts describe it, and the
// part of the client under test is SAI's: how it signs in (or does not), how it finds a storage, what it sends to
// an authorization server. Operations SAI has no LWS form for (access requests and grants as LWS documents, webhook
// subscriptions, notification verification, the type index and search, moves) are unsupported, so the rules that
// need them stay untested.
//
// Authentication: "none" uses the plain fetch; "bearer" sends the token it is given; "cid" builds SAI's
// self-issued credential, signed as the agent with the agent's key, and SAI's createLwsAuthFetch with it. SAI's
// credential names the user's authorization server as its issuer, and LWS has no such server: the issuer is the
// agent, and sai-auth looks for the agent's token endpoint at <agent>/.well-known/lws-configuration, as it would
// for a UAS. Against a storage that challenges, that is where sign-in ends.
//
//   npm ci && node adapter.mjs

import { createPrivateKey, randomUUID, sign as signBytes } from "node:crypto";
import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

import { createDpopKeyPair, createLwsAuthFetch, createSelfIssuedCredential } from "@hackers4peace/sai-auth";
import {
  LWS_CONTAINER_LINK,
  discoverLwsStorage,
  fetchLwsStorageDescription,
  storageRootFromDescription,
} from "@hackers4peace/sai-utils";

import { AdapterError, LwsDriverAdapter } from "../../kits/js/lws-driver-adapter.mjs";
import { serve } from "../../kits/js/adapter-runner.mjs";

function packageVersion(name) {
  try {
    const here = dirname(fileURLToPath(import.meta.url));
    return JSON.parse(readFileSync(join(here, "node_modules", ...name.split("/"), "package.json"), "utf8")).version;
  } catch {
    return undefined;
  }
}

const VERSION = packageVersion("@hackers4peace/sai-auth");

/** Response bodies that are text (section 4). */
function textual(contentType) {
  const type = (contentType ?? "").split(";")[0].trim().toLowerCase();
  return type.startsWith("text/") || ["application/json", "application/xml"].includes(type)
    || type.endsWith("+json") || type.endsWith("+xml");
}

/** A request body (section 4) as bytes, and the content type it implies. */
function bodyOf(body, contentType) {
  if (typeof body.text === "string") {
    return { bytes: new TextEncoder().encode(body.text), contentType };
  }
  if (typeof body.base64 === "string") {
    return { bytes: new Uint8Array(Buffer.from(body.base64, "base64")), contentType };
  }
  if ("json" in body) {
    return { bytes: new TextEncoder().encode(JSON.stringify(body.json)), contentType: contentType ?? "application/json" };
  }
  throw AdapterError.invalidArguments("a body has text, base64 or json");
}

/** The Link header field's values: href, rel and the other parameters. */
function parseLinks(header, base) {
  const links = [];
  if (!header) {
    return links;
  }
  const value = /<([^>]*)>((?:\s*;\s*[^;,=\s]+(?:\s*=\s*(?:"(?:[^"\\]|\\.)*"|[^;,\s]*))?)*)/g;
  let m;
  while ((m = value.exec(header)) !== null) {
    let href;
    try {
      href = new URL(m[1], base).href;
    } catch {
      continue;
    }
    const params = {};
    const param = /;\s*([^;,=\s]+)(?:\s*=\s*(?:"((?:[^"\\]|\\.)*)"|([^;,\s]*)))?/g;
    let p;
    while ((p = param.exec(m[2])) !== null) {
      params[p[1].toLowerCase()] = p[2] ?? p[3] ?? "";
    }
    const rels = (params.rel ?? "").split(/\s+/).filter(Boolean);
    delete params.rel;
    for (const rel of rels) {
      links.push({ href, rel, ...(Object.keys(params).length ? { params } : {}) });
    }
  }
  return links;
}

/** Metadata (section 4.1): what a response's headers say. */
function metadataOf(response) {
  const h = response.headers;
  const links = parseLinks(h.get("link"), response.url);
  const metadata = {
    url: response.url,
    status: response.status,
    links,
    types: links.filter((l) => l.rel === "type").map((l) => l.href),
    allow: (h.get("allow") ?? "").split(",").map((s) => s.trim()).filter(Boolean),
    acceptPatch: (h.get("accept-patch") ?? "").split(",").map((s) => s.trim()).filter(Boolean),
  };
  for (const [name, member] of [["etag", "etag"], ["last-modified", "lastModified"], ["content-type", "contentType"]]) {
    if (h.get(name) != null) {
      metadata[member] = h.get(name);
    }
  }
  if (h.get("content-length") != null && /^\d+$/.test(h.get("content-length"))) {
    metadata.contentLength = Number(h.get("content-length"));
  }
  return metadata;
}

/** Whether an exception of Node's fetch is no response, or not the whole of one: section 4.2's transport. */
function noResponse(e) {
  return e?.name === "TimeoutError" || (e instanceof TypeError && /^(fetch failed|terminated)$/i.test(e.message));
}

/** What `read`, a method of the response's body, gives. The body may stall or stop after the headers came. */
async function whole(url, read) {
  try {
    return await read();
  } catch (e) {
    throw noResponse(e) ? AdapterError.transport(`${url}: the response stopped: ${e.cause?.code ?? e.message}`) : e;
  }
}

/** The JSON document a response carries, which breaks the specification when it is none. */
async function document(response, url) {
  const text = await whole(url, () => response.text());
  try {
    return JSON.parse(text);
  } catch {
    throw new AdapterError("protocol", `${url}: the response is not JSON`);
  }
}

/** A response that is not a success, as the protocol's http error. */
async function failure(response, what) {
  let message = `${what}: ${response.status}`;
  let problem;
  try {
    const text = await response.text();
    if ((response.headers.get("content-type") ?? "").includes("problem+json")) {
      const parsed = JSON.parse(text);
      problem = parsed !== null && typeof parsed === "object" && !Array.isArray(parsed) ? parsed : undefined;
      message += ` ${problem?.title ?? ""}${problem?.detail ? `: ${problem.detail}` : ""}`;
    } else if (text) {
      message += ` ${text.slice(0, 200)}`;
    }
  } catch {
    // the status says enough
  }
  return AdapterError.http(response.status, message.trim(), problem);
}

/** A write's precondition headers. */
function preconditions(headers, { ifMatch, ifNoneMatch }) {
  if (ifMatch != null) {
    headers["If-Match"] = ifMatch;
  }
  if (ifNoneMatch != null) {
    headers["If-None-Match"] = ifNoneMatch;
  }
}

/** Link header values for the types and links a create asks for. */
function linkValues(types, links) {
  const values = [];
  for (const type of types ?? []) {
    values.push(`<${type}>; rel="type"`);
  }
  for (const link of links ?? []) {
    values.push(`<${link.href}>; rel="${link.rel}"`);
  }
  return values;
}

const LWS_JSON_LD = 'application/ld+json; profile="https://www.w3.org/ns/lws/v1"';

class SaiAdapter extends LwsDriverAdapter {
  /** The fetch every request goes through: plain, with a bearer token, or SAI's createLwsAuthFetch. */
  #fetch = fetch;
  /** Whether that is SAI's fetch, which obtains tokens. */
  #signsIn = false;
  #userAgent = null;
  #timeout = null;

  clientInfo() {
    return { name: "SAI-JS LWS client (sai-auth, sai-utils)", version: VERSION, homepage: "https://github.com/hackers4peace/sai-js" };
  }

  authKinds() {
    return ["none", "bearer", "cid"];
  }

  async configure(args) {
    this.#userAgent = args.userAgent ?? null;
    this.#timeout = args.timeoutSeconds ?? null;
    const wire = this.#wire();
    const auth = args.auth;
    this.#signsIn = auth?.type === "cid";
    switch (auth?.type) {
      case "none":
        this.#fetch = wire;
        return {};
      case "bearer":
        this.#fetch = (input, init = {}) => {
          const headers = new Headers(init.headers ?? (input instanceof Request ? input.headers : undefined));
          headers.set("authorization", `Bearer ${auth.token}`);
          return wire(input, { ...init, headers });
        };
        return {};
      case "cid": {
        const kid = auth.kid ?? auth.privateJwk?.kid;
        if (typeof kid !== "string") {
          throw AdapterError.invalidArguments("cid needs a kid, as an argument or in the private JWK");
        }
        const key = createPrivateKey({ key: auth.privateJwk, format: "jwk" });
        const credential = createSelfIssuedCredential({
          // SAI's issuer is the user's authorization server; LWS has none, so it is the agent (README.md).
          issuer: auth.agent,
          subject: auth.agent,
          clientId: auth.agent,
          dpopKeyPair: await createDpopKeyPair(),
          sign: async (claims) => selfIssued(claims, key, kid, auth.privateJwk),
        });
        this.#fetch = createLwsAuthFetch({ credential, fetch: wire });
        return { agent: auth.agent };
      }
      default:
        throw AdapterError.unsupported(`authentication ${auth?.type}`);
    }
  }

  /** Node's fetch, with the user agent and timeout configure asked for. */
  #wire() {
    const userAgent = this.#userAgent;
    const timeout = this.#timeout;
    return (input, init = {}) => {
      const request = new Request(input, init);
      if (userAgent != null && !request.headers.has("user-agent")) {
        request.headers.set("user-agent", userAgent);
      }
      return fetch(request, timeout != null ? { signal: AbortSignal.timeout(timeout * 1000) } : {});
    };
  }

  /** One request through the client's fetch; what fails before a response is authentication or transport. */
  async #send(url, init = {}) {
    try {
      return await this.#fetch(url, { redirect: "manual", ...init });
    } catch (e) {
      if (e instanceof AdapterError) {
        throw e;
      }
      if (noResponse(e)) {
        throw AdapterError.transport(`${init.method ?? "GET"} ${url}: ${e.cause?.code ?? e.message}`);
      }
      if (!this.#signsIn) {
        throw e; // no credential is obtained, so it is a bug, or a request that cannot be made
      }
      // createLwsAuthFetch throws when a token cannot be had: discovery of an authorization server, the
      // ID-JAG request, the token exchange.
      throw new AdapterError("authentication", `${init.method ?? "GET"} ${url}: ${e?.message ?? e}`);
    }
  }

  // ---- core ----

  async discoverStorage(args) {
    let storage;
    let description;
    try {
      storage = await discoverLwsStorage(args.url, (u, i) => this.#send(u, i));
      if (!storage) {
        throw new AdapterError("protocol", `${args.url} names no storage (no Link whose rel is https://www.w3.org/ns/lws#storage)`);
      }
      storage = new URL(storage, args.url).href;
      description = await fetchLwsStorageDescription(storage, (u, i) => this.#send(u, i));
    } catch (e) {
      throw e instanceof AdapterError ? e : new AdapterError("protocol", String(e?.message ?? e));
    }
    if (!description) {
      throw new AdapterError("protocol", `${storage} answers no storage description as application/lws+cid`);
    }
    // A service is reported with its endpoint (section 4.1). One without is in the document, which is in raw.
    const services = [].concat(description.service ?? []).filter((s) => typeof s?.serviceEndpoint === "string").map((s) => ({
      ...(typeof s.id === "string" ? { id: s.id } : {}),
      types: [].concat(s.type ?? []).filter((t) => typeof t === "string"),
      serviceEndpoint: new URL(s.serviceEndpoint, storage).href,
    }));
    const root = storageRootFromDescription(description);
    return {
      id: typeof description.id === "string" ? description.id : storage,
      ...(root ? { storageRoot: new URL(root, storage).href } : {}),
      services,
      raw: description,
    };
  }

  async head(args) {
    const response = await this.#send(args.url, { method: "HEAD" });
    if (!response.ok) {
      throw await failure(response, `HEAD ${args.url}`);
    }
    return metadataOf(response);
  }

  async read(args) {
    const headers = {};
    if (args.accept != null) {
      headers.Accept = args.accept;
    }
    if (args.ifNoneMatch != null) {
      headers["If-None-Match"] = args.ifNoneMatch;
    }
    if (args.rangeStart != null || args.rangeEnd != null) {
      headers.Range = `bytes=${args.rangeStart ?? ""}-${args.rangeEnd ?? ""}`;
    }
    const response = await this.#send(args.url, { headers });
    if (response.status === 304) {
      return { metadata: metadataOf(response), notModified: true };
    }
    if (!response.ok) {
      throw await failure(response, `GET ${args.url}`);
    }
    const bytes = Buffer.from(await whole(args.url, () => response.arrayBuffer()));
    const body = textual(response.headers.get("content-type")) ? { text: bytes.toString("utf8") } : { base64: bytes.toString("base64") };
    return { metadata: metadataOf(response), notModified: false, body };
  }

  async listContainer(args) {
    const limit = args.limit ?? 1000;
    const items = [];
    const seen = new Set();
    let page = args.url;
    let truncated = false;
    while (page && !seen.has(page)) {
      seen.add(page);
      const response = await this.#send(page, { headers: { Accept: LWS_JSON_LD } });
      if (!response.ok) {
        throw await failure(response, `GET ${page}`);
      }
      const doc = await document(response, page);
      for (const item of [].concat(doc?.items ?? [])) {
        if (item && typeof item.id === "string") {
          if (items.length >= limit) {
            truncated = true;
            break;
          }
          items.push({ ...item, id: new URL(item.id, page).href, types: [].concat(item.type ?? []) });
        }
      }
      if (truncated) {
        break;
      }
      const next = parseLinks(response.headers.get("link"), page).find((l) => l.rel === "next");
      page = next?.href;
    }
    return { items, truncated };
  }

  async #post(container, headers, bytes, what) {
    const response = await this.#send(container, { method: "POST", headers, ...(bytes ? { body: bytes } : {}) });
    if (response.status !== 201) {
      throw await failure(response, `${what} in ${container}`);
    }
    const location = response.headers.get("location");
    if (!location) {
      throw new AdapterError("protocol", `${what} in ${container}: 201 without a Location`);
    }
    return { location: new URL(location, container).href, metadata: metadataOf(response) };
  }

  create(args) {
    const headers = {};
    let bytes;
    if (args.body != null) {
      const body = bodyOf(args.body, args.contentType ?? undefined);
      bytes = body.bytes;
      if (body.contentType) {
        headers["Content-Type"] = body.contentType;
      }
    } else if (args.contentType != null) {
      headers["Content-Type"] = args.contentType;
    }
    if (args.slug != null) {
      headers.Slug = args.slug;
    }
    const links = linkValues(args.types, args.links);
    if (links.length) {
      headers.Link = links.join(", ");
    }
    return this.#post(args.container, headers, bytes, "create");
  }

  createContainer(args) {
    // SAI's own constant for a container create (sai-utils LWS_CONTAINER_LINK).
    const headers = { Link: LWS_CONTAINER_LINK };
    if (args.slug != null) {
      headers.Slug = args.slug;
    }
    return this.#post(args.parent, headers, undefined, "create_container");
  }

  async #write(method, url, headers, bytes) {
    const response = await this.#send(url, { method, headers, body: bytes });
    if (!response.ok) {
      throw await failure(response, `${method} ${url}`);
    }
    const metadata = metadataOf(response);
    return { status: response.status, ...(metadata.etag ? { etag: metadata.etag } : {}), metadata };
  }

  update(args) {
    if (args.links != null) {
      throw AdapterError.unsupported("update with links (a combined update of content and metadata)");
    }
    const { bytes, contentType } = bodyOf(args.body, args.contentType ?? undefined);
    const headers = {};
    if (contentType) {
      headers["Content-Type"] = contentType;
    }
    preconditions(headers, args);
    return this.#write("PUT", args.url, headers, bytes);
  }

  patch(args) {
    const headers = { "Content-Type": "application/json-patch+json" };
    preconditions(headers, { ifMatch: args.ifMatch });
    return this.#write("PATCH", args.url, headers, new TextEncoder().encode(JSON.stringify(args.patch)));
  }

  async delete(args) {
    const headers = {};
    preconditions(headers, { ifMatch: args.ifMatch });
    if (args.recursive) {
      headers.Depth = "infinity";
    }
    const response = await this.#send(args.url, { method: "DELETE", headers });
    if (!response.ok) {
      throw await failure(response, `DELETE ${args.url}`);
    }
    return {};
  }

  async readLinkset(args) {
    const head = await this.#send(args.url, { method: "HEAD" });
    if (!head.ok) {
      throw await failure(head, `HEAD ${args.url}`);
    }
    const link = parseLinks(head.headers.get("link"), args.url).find((l) => l.rel === "linkset");
    if (!link) {
      throw new AdapterError("protocol", `${args.url} names no linkset`);
    }
    const response = await this.#send(link.href, { headers: { Accept: "application/linkset+json" } });
    if (!response.ok) {
      throw await failure(response, `GET ${link.href}`);
    }
    const linkset = await document(response, link.href);
    if (!Array.isArray(linkset?.linkset)) {
      throw new AdapterError("protocol", `${link.href}: the response is no linkset document`);
    }
    const metadata = metadataOf(response);
    return {
      url: link.href,
      ...(metadata.etag ? { etag: metadata.etag } : {}),
      linkset,
      allow: metadata.allow,
      acceptPatch: metadata.acceptPatch,
    };
  }

  updateLinkset(args) {
    const headers = { "Content-Type": "application/linkset+json" };
    preconditions(headers, { ifMatch: args.ifMatch });
    return this.#write("PUT", args.linksetUrl, headers, new TextEncoder().encode(JSON.stringify(args.linkset)));
  }

  patchLinkset(args) {
    const headers = { "Content-Type": "application/json-patch+json" };
    preconditions(headers, { ifMatch: args.ifMatch });
    return this.#write("PATCH", args.linksetUrl, headers, new TextEncoder().encode(JSON.stringify(args.patch)));
  }
}

/**
 * SAI's self-issued credential (sai-auth createSelfIssuedCredential's claims), signed as the agent with its
 * key: an at+jwt with iss, sub, client_id, aud, cnf.jkt, iat, exp and jti, as sai-auth's test stack mints it.
 */
function selfIssued(claims, key, kid, jwk) {
  const ec = jwk.kty === "EC";
  const alg = ec ? ({ "P-256": "ES256", "P-384": "ES384", "P-521": "ES512" })[jwk.crv] : jwk.kty === "OKP" ? "EdDSA" : "RS256";
  if (!alg) {
    throw AdapterError.unsupported(`a ${jwk.kty} ${jwk.crv ?? ""} key`);
  }
  const header = { alg, typ: "at+jwt", kid };
  const payload = {
    iss: claims.issuer,
    sub: claims.subject,
    client_id: claims.clientId,
    aud: claims.audience,
    cnf: { jkt: claims.jkt },
    iat: claims.iat,
    exp: claims.exp,
    jti: claims.jti ?? randomUUID(),
  };
  const encode = (v) => Buffer.from(JSON.stringify(v)).toString("base64url");
  const input = `${encode(header)}.${encode(payload)}`;
  const hash = alg === "EdDSA" ? null : `sha${alg.slice(2)}`;
  const signature = signBytes(hash, Buffer.from(input), ec ? { key, dsaEncoding: "ieee-p1363" } : key);
  return `${input}.${signature.toString("base64url")}`;
}

serve(new SaiAdapter());

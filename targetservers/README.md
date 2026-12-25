# Target servers

LWS server implementations to run Touchstone against, each built from source into a container, all behind one
router. Every target is published at

```
<origin>/targets/<name>/
```

where `<name>` is both the directory here and the compose service. The router finds the container by that name on
the compose network, so a new implementation needs no proxy configuration: a container that keeps the contract
below is reachable as soon as it starts. A second set can be published beside the first under another path segment,
`<origin>/<set>/<name>/` (`LWS_TARGETS_PATH`): the router takes the segment from the request.

| Target | Implementation | Built from (default) | Storage | Authorization server key |
|---|---|---|---|---|
| `halcyon` | Halcyon, module HalcyonLWS | [halcyon-project/Halcyon-java](https://github.com/halcyon-project/Halcyon-java) `master` `0c2bbe0` | `/targets/halcyon/lws/` | in its LWS store (TDB2), not a file |
| `lws-server` | lws-server | [ebremer/lws-server](https://github.com/ebremer/lws-server) `master` `6984292` | `/targets/lws-server/` | `/data/lws-data/keys/oauth-es256.jwk` |
| `sparq-lws` | sparq-lws-core, LWS 1.0 mode, built with the SAML suite (`--features authn-saml`) | [sparq-org/sparq](https://github.com/sparq-org/sparq) `main` `1225eed` | `/targets/sparq-lws/` (in memory) | `/data/as-key.json` |
| `css` | Community Solid Server with LWS | [jeswr/CommunitySolidServer PR #126](https://github.com/jeswr/CommunitySolidServer/pull/126) `ed404e9` | `/targets/css/touchstone/` | `/data/files/.internal/lws/keys/lws-jwks$.json` |
| `lws-drupal` | lws-drupal (Drupal 11.5.1) | [ebremer/lws-drupal](https://github.com/ebremer/lws-drupal) `main` `8590416` | `/targets/lws-drupal/lws/touchstone/` | the newest `/data/private/lws_authz/keys/*.jwk` |
| `lwsd` | lwsd (JavaScriptSolidServer with lwsd's lws plugin) | [linkedwebstorage/lwsd](https://github.com/linkedwebstorage/lwsd) `v0.0.7` `c7fb260` | `/targets/lwsd/` | `/data/as-key.json` |
| `factoidal` | Factoidal, `factoidal lws-serve --authz` (Lean 4 compiled to wasm, in Node.js) | [danbri/factoidal-core](https://github.com/danbri/factoidal-core), as the npm package `@factoidal/core` 0.42.0 (tagged `v0.42.0`) | `/` of its own origin (see below) | a JWK Set: `factoidal authz-keys /data/as --private` |
| `sai` | SAI-JS data server, **anonymous only**: its fork of the Community Solid Server with LWS and SAI's components, with allow-all authorization, data on disk and pods by path (D-0131) | [hackers4peace/sai-js](https://github.com/hackers4peace/sai-js) `main` `effad82`, with [elf-pavlik/CommunitySolidServer](https://github.com/elf-pavlik/CommunitySolidServer) `lws-sai` `ed92249` | `/targets/sai/touchstone/` | none: it takes no credentials |

The key paths are inside each container's `/data` volume. A deployment that lets Touchstone mint its own tokens
(`HarnessIssuedTokens`) reads the key from there, for example with `docker compose exec`.

Factoidal writes root-relative references (`Location: /x/`, `Link: </>; rel="up"`, `</x/.acl>`; 0.18.0 and 0.26.0 did, and the changelogs of 0.34.0 to 0.41.0 name no change to it), which
are right only when its storage is at the root of an origin: behind the router at `/targets/factoidal/` they lose the
prefix, and it answers 404 to a prefixed path, so no `$prefix_mode` helps. `run-all.sh` and `interop-all.sh` test it at
`http://factoidal:8080/` on their network instead (its `touchstone.env`, `TS_URL`; `compose.local.yaml`), and a
deployment needs an origin of its own for it until it takes a base URL with a path (D-0102). It is in the compose
profile `own-origin`, so a plain `docker compose up -d` leaves it out; naming it starts it.

SAI-JS (https://sai.js.org/) implements Solid Application Interoperability. In its own deployment a storage accepts
only ID-JAG subject tokens from SAI's authorization agent (an IETF OAuth draft, not one of the LWS authentication
suites), serves each storage on a subdomain over HTTPS, and keeps its data in Postgres, Fuseki and S3. The `sai` target
runs the same data-server code without any of that: every request is anonymous and allowed (`TS_AUTH=none`, no
capabilities), so Touchstone tests what the server does as a storage, and every test that needs authentication, a
challenge or access control does not apply. It says nothing about SAI's authorization (D-0131).

## Layout

```
compose.yaml        the router and every target, on the network lws-targets
compose.local.yaml  local mode for run-all.sh: each server may fetch from the harness on the private network
compose.interop.yaml  interop mode for interop-all.sh, over local mode: the clients, and the agent that owns the storages
.env.example        the settings compose.yaml reads
run-all.sh          build, start and test them all with Touchstone (see "Testing them all")
interop-all.sh      every lws-client against every target (see "Every client against every server")
router/             nginx: /<set>/<name>/ (/targets/<name>/) to http://<name>:8080
clients/            not a target: the lws-client driver (MCP) with the adapters of its eleven clients, for interop-all.sh
tools/              the scripts' helpers: lws.mjs (keys, tokens, documents, summaries), matrix.py (the requirements
                    matrix), interop.mjs (drives every client through one scenario against every target)
<name>/             one target: Dockerfile, usually an entrypoint.sh that turns the contract's environment into
                    the server's own configuration, and touchstone.env, how run-all.sh tests it
```

## The contract

A target container:

1. **Listens for plain HTTP on port 8080.** TLS ends in front of the router.
2. **Takes its public base URL from `LWS_PUBLIC_URL`**: `<origin>/targets/<name>`, without a trailing slash. Every
   URL it publishes (storage, resources, `Link` and `Location` headers, the storage description, the authorization
   server's metadata) starts with it.
3. **Serves from its own root**, unless its mode says otherwise. The router's `$prefix_mode` map
   (`router/nginx.conf`) gives each target one of three:
   - `strip`, the default: `/targets/<name>` is taken off the request path, and the server answers as if at its
     own root;
   - `keep`, for a server that matches request paths against its base URL (`css`): the path arrives as requested;
   - `whole`, for a server that mounts itself at a path prefix and answers its RFC 8414 URL itself (`lwsd`):
     every path arrives as requested, the metadata URL of item 4 included.

   The prefix is also sent as `X-Forwarded-Prefix`. `Host`, `X-Forwarded-Proto` and `X-Forwarded-Host` carry the
   public host and scheme, and `X-Forwarded-For` the client's address as the outer proxy saw it, so one trusted hop
   is right.
4. **Has its authorization server's issuer at `LWS_PUBLIC_URL`.** RFC 8414 puts the metadata of the issuer
   `<origin>/targets/<name>` at `<origin>/.well-known/lws-configuration/targets/<name>`. The router sends that URL to
   `/.well-known/lws-configuration` of the target's own root (`strip`), to
   `/targets/<name>/.well-known/lws-configuration` (`keep`), or unchanged (`whole`). Since the LWS drafts of
   19 October 2026 a 401 names the protected resource metadata of the resource requested (RFC 9728), at
   `<origin>/.well-known/oauth-protected-resource/targets/<name>/<path>`; the router sends it to
   `/.well-known/oauth-protected-resource/<path>` of the target's own root (`strip`), or unchanged (`keep`, `whole`).
   A target can take that URL in a mode other than its paths': the router's `$resource_metadata_mode`, which is
   `$prefix_mode` unless set, sends `sparq-lws`'s whole, since it strips the prefix from its paths but answers its
   metadata at the public path it advertises.
5. **Gives the storage to `LWS_OWNER`**: the agent, or for lws-server the agents, with full control. Where the
   server records its owner only once, at the storage's first start, changing `LWS_OWNER` later changes nothing.
6. **Keeps its state in `/data`**, a volume, and runs as a user other than root.
   Where the server can be told to trust more certificate authorities, it takes them from `LWS_EXTRA_CA`, a PEM file
   (Halcyon, lws-server and lws-drupal do; run-all.sh uses it for its private fixture host).
7. **Builds from source at a pinned commit**: `ARG <NAME>_REPO` and `ARG <NAME>_REF`, fetched in a stage named
   `source`. (Factoidal is the exception: its wasm module is built by a Lean 4 toolchain and is not in its repository,
   so the stage unpacks the release's npm package, `FACTOIDAL_VERSION`, checked against `FACTOIDAL_INTEGRITY`.) Another commit is a build argument (`HALCYON_REF=… docker compose build halcyon`); a local checkout
   replaces the stage with a named build context:

   ```sh
   docker build --build-context source=../../Halcyon -t lws-targets/halcyon halcyon
   ```

   or, with compose, an override file:

   ```yaml
   services:
     halcyon:
       build:
         additional_contexts:
           source: /path/to/Halcyon
   ```

Each target's `entrypoint.sh` lists the further settings it takes, such as the page size of container listings
(4 by default, so that Touchstone's paging tests apply to small containers).

## Testing them all

With Docker (and its compose plugin) and nothing else:

```sh
git clone https://github.com/ebremer/touchstone && cd touchstone
targetservers/run-all.sh                # or: targetservers/run-all.sh css lwsd
```

`run-all.sh` builds the harness image and every target server from source, starts them on a Docker network of their
own, runs Touchstone against each in turn, and stops them. The results go in `targetservers/runs/<UTC time>/`: each
run's report bundle (HTML, Markdown, JSON, EARL, JUnit) under `reports/`, `summary.md` (a table of the totals and
verdicts) and `matrix.html` (every requirement against every target, as on a published conformance page). It needs
no account, key or public address: everything a run needs is made for it.

- **Local mode.** The servers answer at `http://router:8080/targets/<name>/` on the project's network, and the harness
  runs there too. Its fixture host (the identity documents, OpenID Provider, SAML identity provider and webhook sink
  the tests use) is the service `fixtures` in front of it: `https://fixtures/<name>/`, with a certificate from a CA
  made for the run, for the servers that resolve did:web (whose documents are only ever fetched over HTTPS), and
  `http://fixtures:18080/<name>/` for the others (sparq-lws-core trusts only its built-in roots). `compose.local.yaml`
  tells each server to fetch from that private address, which the servers refuse by default, and the three that use
  HTTPS to trust the run's CA; it changes nothing else.
- **Identities.** Where the harness can read a server's signing key, it mints alice's and bob's access tokens itself
  (`HarnessIssuedTokens`), and the storage belongs to alice as the fixture host serves her. Otherwise (Halcyon,
  lws-server) the storage belongs to a did:key made for the run, and alice and bob exchange did:key credentials for
  their tokens, as any client would. The keys stay in `targetservers/.local/<project>/`.
- **Each target's `touchstone.env`** says where runs go (a container alice creates, when the storage root itself is
  readable anonymously), how alice and bob get their tokens, where the server keeps its key, and its name and language;
  for a server that must be at the root of an origin (Factoidal), `TS_URL` is that origin on the network, and the
  harness goes there instead of through the router.
  `TS_AUTH=none` (the SAI-JS data server) registers a target that takes no credentials: no key, no token, no
  `Authentication` capability; its run root is made anonymously.
  Where runs go in the storage root itself (sparq-lws-core, lws-drupal), `TS_REGISTER=storage` registers the target by
  its storage URL, and Touchstone finds the root in the storage description as a client would; the others are
  registered by the container (`baseUrl`).
- `--keep` leaves the servers running; `--project <name>` runs a second set beside another (a deployment's, say), but
  make one run at a time, on a machine with little else to do: three at once kept one disk so busy that requests timed out,
  and 155 tests ended *cantTell* (D-0181);
  `--module <m>` runs part of the suite; `--no-build` uses the images already built, and `--no-cache` builds them all
  from scratch. Halcyon and lws-server take longest: without a way to mint an expired token,
  the expired-token test waits for a real one to expire.
- **Exit status:** `0` when every target is conformant, `1` when every target was tested and one is not (the
  Community Solid Server, Factoidal, lwsd, the SAI-JS data server and sparq-lws-core, at their pinned versions), and `2` when a target could not be tested. A
  target that does not build, start or take its test data is left out, and `summary.md` says so; the others are still
  tested. The servers stop however the run ends, unless it was given `--keep`.
- **Time and space.** From a fresh clone, with nothing cached, it took 17 minutes on a large cloud VM (D-0096). The
  images take about 5 GB, and building them takes several times that again for base images and build cache.

To add an implementation to the run, give its directory a `touchstone.env` as well, and its switch, if it needs
one, in `compose.local.yaml`.

## Every client against every server

Which LWS clients work with which of these servers, also with Docker and nothing else:

```sh
targetservers/interop-all.sh            # or: targetservers/interop-all.sh css lwsd --languages java,rust
```

`interop-all.sh` builds the target servers and an image of the [lws-client](https://github.com/ebremer/lws-client)
driver, an MCP server, with the adapters of its eleven clients (Java, JavaScript, Python, Go, Rust, C++, C#, Swift,
PHP, Kotlin, and the Rust one as a WebAssembly component; `clients/`, from source at a pinned commit). It starts them
on a network of their own and drives every client through one scenario against every server with
`tools/interop.mjs`: discover the storage, sign in and create a container, create and read a resource, conditional
requests, JSON Patch, the linkset, the container listing, type index and search, notifications, access requests and
grants, and a recursive delete. The results go in `targetservers/runs/<UTC time>-interop/`: `matrix.html` (the clients
against the servers, and each step of each), `summary.md` and `results.json`.

- **One agent.** Every storage belongs to one agent made for the run, whose controlled identifier document the service
  `fixtures` serves at `https://fixtures/interop/agent` or `http://fixtures:18080/interop/agent`, as the target's
  `TS_FIXTURES` says. Each client signs in as that agent the way any client would: a self-signed credential (the CID
  suite), exchanged at the server's authorization server. It works in a container of its own,
  `interop-<language>-<time>` in the target's `TS_BASE`, and deletes it at the end.
- **What counts.** A combination works when every step the server offers passes. A step for a service the storage
  does not advertise (notifications, type search, access requests and grants) is not applicable, and does not count.
- **Exit status:** `0` when every combination works, `1` when one does not, `2` when the run could not be made, or
  not against every target: one that does not build, start or answer is left out, and `summary.md` says so.
- **Time.** The scenario takes a few minutes for all 88 combinations, the servers' starting a few more. The clients
  image took 3½ minutes to build on a large cloud VM with nothing cached (eleven toolchains).
- `--keep`, `--no-build`, `--no-cache` and `--project` (default `lws-local-interop`) are as for `run-all.sh`.
- `--client-source <dir>` builds the clients from a local lws-client checkout instead of the commit
  `clients/Dockerfile` pins, for a change to lws-client that is not pushed yet.
- The clients speak `touchstone-driver/1` (`driver/PROTOCOL.md`) since lws-client `ff51462` (D-0108). The targets'
  authorization servers are on plain HTTP on the compose network, so the driver runs with
  `LWS_DRIVER_INSECURE_HTTP=1`, which its adapters pass to the clients.

`tools/interop.mjs` also runs against a deployment: its configuration, described at the top of the file, names the
driver, the agent's key and each target, wherever they are. A set of targets for it can run beside the set Touchstone
tests: `LWS_TARGETS_PATH` publishes it under another path segment (a second compose project, with its own
`LWS_TARGETS_BIND` and `LWS_TARGETS_NETWORK`), and every `*_OWNER` is the agent, whose document is then served at a
public URL.

## Running them

```sh
cp .env.example .env     # then set LWS_ORIGIN and the owners
docker compose up -d --build
```

The router listens on `LWS_TARGETS_BIND` (`127.0.0.1:8480` by default). Put it behind the TLS proxy of `LWS_ORIGIN`,
passing two prefixes through unchanged; with nginx:

```nginx
location ^~ /targets/ {
    proxy_pass http://127.0.0.1:8480;    # no URI: the request line goes through as the client sent it
    proxy_http_version 1.1;
    proxy_set_header Host              $host;
    proxy_set_header X-Forwarded-Proto $scheme;
    proxy_set_header X-Forwarded-Host  $host;
    proxy_set_header X-Forwarded-For   $remote_addr;
    proxy_set_header Upgrade           $http_upgrade;
    proxy_set_header Connection        $connection_upgrade;
}
location ^~ /.well-known/lws-configuration/targets/ {
    # the same
}
location ^~ /.well-known/oauth-protected-resource/targets/ {
    # the same
}
```

Without the proxy, `LWS_ORIGIN=http://localhost:8480` serves them on this machine, with `LWS_REQUIRE_HTTPS=false`
for lws-server; the servers that fetch identity documents still need to reach those over the network.

The servers fetch agents' identity documents, so Touchstone's fixture host must be reachable from inside the
containers at the URL the run gives it, as from anywhere else.

## Adding an implementation

1. Make a directory `<name>/` with a `Dockerfile` (and an entrypoint) that keeps the contract. `<name>` is lower-case
   letters, digits and hyphens.
2. Add a service `<name>` to `compose.yaml` on the network `lws-targets`, with `LWS_PUBLIC_URL` set to
   `${LWS_ORIGIN}/targets/<name>`, `LWS_OWNER`, and a volume for `/data`. Anything else it needs, such as a
   database, goes on a network of its own that the router is not on, as `lws-drupal-db` does.
3. If it needs its path prefix kept (`keep` or `whole`), add it to `$prefix_mode` in `router/nginx.conf`; if it
   answers its RFC 9728 metadata in another mode than its paths, add it to `$resource_metadata_mode` too. Then
   rebuild the router.
4. `docker compose up -d --build <name>`. It answers at `<origin>/targets/<name>/` at once.
5. Register a Touchstone target for it in your own registry (`targets.yaml`, see
   [the targets documentation](../docs/targets.md)), with `storage` its storage URL when runs may go in the storage
   root, or `baseUrl` a container in its storage that alice may create containers in.

## Testing them with Touchstone

A registry entry for a target whose authorization server key Touchstone may use (`HarnessIssuedTokens`), with the
fixture host at a public URL (`ReachableFixtures`), so that alice is the agent the fixture host serves:

```yaml
targets:
  css:
    baseUrl: https://storage.example/targets/css/touchstone/runs/
    adapter: env
    capabilities: [Authentication, HarnessIssuedTokens, ReachableFixtures]
    properties:
      cidUrl.alice: https://fixtures.example/css/agents/alice
      cidUrl.bob: https://fixtures.example/css/agents/bob
      fixtures.baseUrl: https://fixtures.example/css/
      fixtures.bind: 127.0.0.1:18110
      # as.signingKey: the private JWK, supplied at run time, never written here
```

`LWS_OWNER` for that target is then `https://fixtures.example/css/agents/alice`.

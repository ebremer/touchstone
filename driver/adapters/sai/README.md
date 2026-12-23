# touchstone-driver/1 adapter for SAI-JS's LWS client

[SAI-JS](https://github.com/hackers4peace/sai-js) (<https://sai.js.org/>) implements Solid Application
Interoperability. Its LWS client side is two npm libraries, pinned here at 1.0.0 (`package.json`):

- **`@hackers4peace/sai-utils`**: LWS discovery (`discoverLwsStorage`: the `https://www.w3.org/ns/lws#storage`
  link; `fetchLwsStorageDescription`: the storage description, asked for as `application/lws+cid`;
  `storageRootFromDescription`), 401 challenge parsing (`parseLwsChallenge`: `resource_metadata`, `as_uri`,
  `realm`), and `createLwsFetch`, a fetch that answers a 401 with an access token for the storage its challenge's
  realm names;
- **`@hackers4peace/sai-auth`**: `createLwsAuthFetch`, which gets those tokens the SAI way: an ID-JAG (the IETF
  OAuth Identity Assertion JWT Authorization Grant draft) from the user's own authorization server, the
  credential's issuer, exchanged at the storage's authorization server for an access token.

Neither has operations of its own (create, list, patch a linkset): SAI applications send their requests through
that fetch. So, unlike lws-client's adapters and Factoidal's, **this adapter writes each operation's request
itself**, plainly, as the LWS drafts describe it (a container create with sai-utils' `LWS_CONTAINER_LINK`), and
the part of the client a session judges is SAI's: how it signs in, how it finds a storage and its root, what it
sends to an authorization server. Operations SAI has no LWS form for are `unsupported`, so the rules that need
them stay untested: LWS access requests and grants (SAI's go to its authorization agent), webhook subscriptions
and their verification (SAI subscribes to Solid notification channels), the type index and search, moves, and an
update with links.

Authentication (`configure`): `none` uses Node's fetch; `bearer` adds the token it is given; `cid` builds SAI's
self-issued credential (`createSelfIssuedCredential`: an `at+jwt` with `cnf.jkt`, signed here as the agent with
its key) and `createLwsAuthFetch` with it. SAI's credential names the user's authorization server as its issuer.
LWS has no such server, so the issuer is the agent, and sai-auth looks for the agent's token endpoint at
`<agent>/.well-known/lws-configuration`, as it would for a SAI authorization agent. **Against a storage that
answers 401, sign-in ends there**: every drive through a client session stops at its first operation, with
`authentication: cannot discover the token endpoint of <agent>`. That is SAI's behaviour without its
authorization agent, not the adapter's: since SAI 1.0 an ID-JAG is always asked for (D-0132).

```sh
npm ci
java -jar touchstone.jar driver check -- node adapter.mjs     # 34 of 34
python3 ../../../tools/driver/check_adapter.py -- node adapter.mjs     # what it reports of a storage that answers badly
```

CI runs both (`.github/workflows/driver-kits.yml`).

Register it in `adapters.yaml` (`command: [node, adapter.mjs]`, `directory: driver/adapters/sai`), or give
`targetservers/interop-all.sh` `--sai-client`.

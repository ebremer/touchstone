# Factoidal's LWS client, through touchstone-driver/1

`adapter.mjs` lets Touchstone drive the LWS client of [Factoidal](https://github.com/danbri/factoidal-core)
(Dan Brickley; RDF and LWS written in Lean 4, compiled to one wasm module run by Node.js) through a
client session. It speaks [`touchstone-driver/1`](../../PROTOCOL.md), and is built on the
[JavaScript starter kit](../../kits/js), which it imports from `driver/kits/js`. Touchstone keeps it
because Factoidal's own adapter (`deploy/lws-client-adapter` in its repository) speaks lws-client's
earlier protocol, `lws-driver/1` (D-0109).

The client is the package `@factoidal/core` 0.42.0 (tagged `v0.42.0` in factoidal-core), pinned with
its integrity in `package-lock.json`, the same package as the Factoidal target server
(`targetservers/factoidal`). Its module `@factoidal/core/lws/client` is a socket around a Lean state
machine (`formal/lean4/L4Factoidal/LWS/Client/` there), which chooses and builds every request: the
authorization flow and its discovery checks, preconditions, paging, linksets, and whether a
notification verifies.

## Run it

It needs Node.js 22.12 or later.

```sh
npm ci
java -jar ../../../harness-cli/target/touchstone.jar driver check -- node adapter.mjs
```

`adapters.yaml` registers it as `factoidal`, so, with a client-session service running (see the top
of `adapters.yaml`):

```sh
touchstone drive --client factoidal
```

`FACTOIDAL_CLIENT_MODULE` names another copy of `lws/client.mjs`, a local build of Factoidal's
`npm/factoidal` for one; the version in the hello is read from the `package.json` above it.

Results on 2026-12-23, with 0.42.0, against the local client-session service with a second origin
(`--second-origin`, D-0126), with the rules of the drafts of 18 December 2026 (60 rules):
- `touchstone driver check`: 34 of 34, and `tools/driver/check_adapter.py`: 11 of 11;
- `touchstone drive --client factoidal`: 40 rules passed, two failed, 18 untested. The drafts moved on,
  and the client has not yet:
  - It fails `client-token-after-discovery-checks` (MUST): it asks for a token for the storage and not
    for the URL that drew the 401 (D-0130). The three decoy rules are untested: each judges the token
    request for its decoy, or for a resource, and this client makes neither. It does refuse the second
    and the third decoy.
  - It fails `client-subscription-media-type` (MUST), as below.
  - The 14 `client-access-*` rules are untested: it writes a policy's action, assignee and target on the
    policy itself, and the drafts since 15 December put them in the policy's `permission` (D-0130), which
    it has no way to say. So `request_access` and `grant_access` with one are `unsupported`.
  - `client-query-baseline-after-415` is untested, as below.

Results on 2026-12-02, with 0.41.0, against the local client-session service with a second origin
(`--second-origin`, D-0126), with the rules of the drafts of 30 November 2026 (59 rules):
- `touchstone driver check`: 34 of 34;
- `touchstone drive --client factoidal`: 57 rules passed, one failed, one untested. It fails
  `client-subscription-media-type` (MUST): it still posts a subscription as `application/lws+json`, the
  media type before the 23 November 2026 draft, which now names JSON-LD in the LWS profile. The
  untested one is `client-query-baseline-after-415`, which has no drive (a client that sends only the
  baseline query format never meets the 415). The three decoy rules pass: it refuses the first decoy
  for its storage root's origin, the second for its metadata's resource and the third for its
  metadata's origin (`resourceMetadataOrigin`).

On 2026-12-01, with 0.40.0 and the 54 rules of then, the same: 52 passed, the same one failed and the
same one untested; 0.41.0's changelog names no change to the LWS client.

On 2026-11-11, with 0.35.1 and the rules of the 9 November drafts, it passed 52 rules and failed none.

## What the adapter decides

Nothing about the wire, and nothing about reading a response: the client reports each result in the
shapes of `lws-driver/1` (its `report`), which `touchstone-driver/1` kept, and names each error. The
adapter only:

1. turns each operation into one run of the client (the table below), and a `body` (`text`, `base64`
   or `json`) into bytes;
2. makes the client's error names the protocol's kinds: `AuthenticationError` is `authentication`,
   `ProtocolError` `protocol`, `SignatureVerificationError` `verification`, `TransportError`
   `transport`, and a status-specific error (`NotFoundError`, `ConflictError`, …) is `http` with
   its status. What it could not use in a success is `protocol`: a listing that is not JSON, a linkset
   that is none, a create without a `Location`. A body that stalls or stops is `transport`;
3. cuts a listing or search the client followed to its end at `limit`, and says `truncated`;
4. gives `request_access` and `grant_access` their document's policies as the client's `policies`
   (each with actions, assignee, targets and constraint), and its inbox: the client writes the
   document itself. A policy with a `permission`, the form of the drafts since 15 December 2026, is
   `unsupported`;
5. gives a write's `ifMatch` as the client's `precondition` and `tag`, and its `ifNoneMatch`, `*` or
   entity tags, whole as `ifNoneMatchTags`, alone or with the `If-Match`;
6. gives `subscribe` its `serviceUrl` as the notification service endpoint (`endpoint`): the client
   POSTs the subscription there, with no discovery;
7. gives the client's `fetch` the `userAgent` and `timeoutSeconds` of `configure`, nothing else.

| Operation | The client's operation |
|---|---|
| `discover_storage`, `head`, `read` | `discover`, `head`, `read` |
| `list_container`, `list_subscriptions`, `list_access_requests`, `list_access_grants` | `list`, every page |
| `create`, `create_container` | `create` (`container: true` for a container); `links` as `linkObjects` |
| `update`, `patch`, `delete`, `move` | `update` (`links` as `linkObjects`), `patch`, `delete`, `move` |
| `read_linkset`, `update_linkset`, `patch_linkset` | `readLinkset`, `putLinkset`, `updateLinkset` |
| `request_access`, `grant_access` | `requestAccess`, `grantAccess` |
| `get_access_request`, `get_access_grant` | `getAccess` |
| `cancel_access_request`, `revoke_access_grant` | `delete`, `revokeAccess` |
| `subscribe`, `get_subscription`, `unsubscribe` | `subscribe`, `getSubscription`, `unsubscribe` |
| `verify_notification` | `verifyNotification`; a refused delivery is a `verification` error |
| `list_types`, `search` | `typeIndex`, `search`, at the service endpoint |

## Authentication

| `auth` | The client's session |
|---|---|
| `none` | nothing |
| `bearer` | `bearer`: the token, sent with every request |
| `cid` | `selfIssued`: the client signs its own credentials as the agent with the key (P-256 or Ed25519), and exchanges them |
| `openid` | `idToken`, exchanged |
| `saml` | `subjectToken`, of the type `urn:ietf:params:oauth:token-type:saml2`, exchanged |

`configure` builds a new client each time, so the tokens of the last one go with it.

## What it answers `unsupported`

An access document whose policies have a `permission` (D-0130), which is every one the client rules
send: the client writes the older form alone. Nothing else it lists. Up to 0.18.0 it was a write's `ifNoneMatch` other than `*`, `ifMatch` with
`ifNoneMatch`, and an access document with more than one policy; 0.26.0 sends any `If-None-Match`,
with or without `If-Match`, and writes any number of policies. An access document with none is
`invalidArguments`.

---
title: Authentication suites
nav_order: 11
description: "How Touchstone tests credential handling: harness-owned identity fixtures, the access-token negative matrix, token exchange, and the OpenID Connect, CID and SAML suites."
---

# Authentication suites
{: .no_toc }

1. TOC
{:toc}

## Why the harness owns the identity providers

The interesting authentication tests are the negative ones. Does the server refuse a token
that is expired, signed by the wrong key, meant for another audience, or signed with
`alg: none`? Does the authorization server refuse a credential whose signature does not
verify, or an ID Token from a provider the subject never named? And does the storage answer
`401` with a proper `WWW-Authenticate` challenge? A real identity provider will not mint
broken credentials on request, so Touchstone brings its own, and makes each one with exactly
one defect. The definitions name these as identities (`alice-expired`,
`didkey-bad-signature`, `oidc-untrusted-issuer`); `definitions/lws10/identities.yamlld`
says what each defect is.

## What is tested

| Area | Tests | What they exercise |
|---|---|---|
| Storage authorization (`oauth/storage_authorization`) | 23 | The 401 challenge and the protected resource metadata it names (RFC 9728), the owner's access, a non-owner refused, and the access-token negative matrix: expired, not yet valid, issued in the future, wrong audience, wrong issuer, corrupted signature, unknown key, `alg: none`, and HS256 keyed with the public key. |
| Authorization server (`oauth/authorization_server`) | 11 | RFC 8414 metadata at `/.well-known/lws-configuration`, with the subject token and identifier types it lists, and RFC 8693 token exchange: a valid exchange, an unknown or missing resource, a missing subject token, and the storage accepting the token it issued. |
| Access requests and grants (`access/manifest`) | 11 | The access grant and request services, the grant document and its extensions, an incomplete grant refused, revocation, a grant announced in its inbox, access requests and their cancellation. |
| ODRL Access Profile (`access/odrl/manifest`) | 8 | The policies a grant carries: public and per-agent grants, and constraints, all of which must be satisfied. |
| OpenID Connect (`auth/oidc`) | 9 | Token exchange with an ID Token from the harness's OpenID Provider, which the subject's controlled identifier document names, and eight defects, including a provider the subject never named and HS256 keyed with the provider's public key. |
| Controlled Identifiers (`auth/cid`) | 24 | Two kinds of subject. With an HTTPS subject (`authn-cid-*`): token exchange with a self-issued credential whose key the verifier finds in a CID document the harness hosts, embedded or referenced by id, and ten defects, including HS256 keyed with the public key, a `kid` that names no key, a revoked key and a key another identifier controls. With a did:key subject (`authn-cid-didkey-*`), whose DID document the verifier derives from the identifier: token exchange and eleven defects: signature, `alg: none`, HS256 keyed with the public key, expired, mismatched claims, an audience without the authorization server, no `exp`, no `iat`, no `sub`, no `iss`, no `client_id`. |
| SAML 2.0 (`auth/saml`) | 3 | Token exchange with a signed assertion from the harness identity provider, an altered one, and an unsigned one. |

All of them pass against the secured reference deployment, and the self-test loop shows
that each negative test fails against a broken twin that accepts what it should refuse.

## Capabilities

What a test needs from the deployment, beyond the server itself, is a capability the target
declares. A test that needs one the target lacks is inapplicable.

| Capability | Meaning | The target provides |
|---|---|---|
| `Authentication` | The storage challenges anonymous requests, and alice and bob are distinct authenticated agents. | Tokens for alice and bob (see below), and their CID URLs as `cidUrl.alice` and `cidUrl.bob` when grants name them. |
| `HarnessIssuedTokens` | The storage trusts an authorization server whose signing key the harness holds, so the harness can mint valid tokens with one chosen defect. | `as.signingKey`: the authorization server's private JWK. |
| `ReachableFixtures` | The target can reach the harness's fixture host, which serves the CID and OpenID documents it dereferences. | `fixtures.baseUrl`: the URL the target uses for it, and `fixtures.bind` if the harness must listen elsewhere. |
| `SamlTrust` | The authorization server trusts the harness identity provider's signing key. | `saml.idpKey`: an RSA private JWK, and `saml.idpCertificate` if the trust is by certificate. |

## Where tokens come from

alice and bob send `Authorization: Bearer <token>`, from the first source that applies:

1. **Minted by the harness,** with `HarnessIssuedTokens`: an RFC 9068 access token signed
   with the authorization server's key, for the storage the storage's `401` links to.
2. **Exchanged,** when `didkey.jwk.<name>` gives the identity a P-256 did:key: the engine
   exchanges a CID-suite credential for that DID subject at the token endpoint, exactly as
   the token-exchange tests do.
3. **Static,** from `token.<name>` or `TOUCHSTONE_TOKEN_<NAME>`.
4. **None,** on a target that does not declare `Authentication`.

A fault identity starts from its basis's token. Three faults need no key, so they apply
to any target with real JWTs: a corrupted signature, `alg: none`, and a re-signature by a
key nobody publishes. Three more need only the public key, which the engine reads from the
authorization server's `jwks_uri`: HS256 with a MAC keyed with that key, as PEM, as DER and as
the JWK's text. The others need `HarnessIssuedTokens`, except `Expired`, which
without it waits for a real token to expire, when that is at most ten minutes away, and then for the
storage to refuse it: the drafts allow a clock skew, so it may take the token for up to five and a half minutes more.

The subject credentials of the three suites are minted per test: for CID, a P-256 key
per run behind either a did:key (its DID document derived, nothing hosted) or a document
the harness hosts, ID Tokens from the harness's own
OpenID Provider (and from a rogue one), and SAML assertions signed with enveloped XML
Signature by the JDK's own XML Signature API.

## Run it yourself

The **secured reference deployment** starts the reference authorization server and a
reference storage that trusts it, and writes a target registry that declares all four
capabilities. Build once (`./mvnw -q clean install -DskipTests`), then start it from the
repository root:

```sh
./mvnw -q -pl harness-fixtures exec:java \
  -Dexec.mainClass=com.ebremer.touchstone.fixtures.SecuredRefScenarioMain \
  -Dexec.args=targets-secured.yaml
```

The command writes `targets-secured.yaml` to the repository root; Git ignores that file,
which holds throwaway keys. It prints the two servers' addresses and keeps running. In a
second terminal:

```sh
touchstone run --target secured-ref --targets targets-secured.yaml --module auth
```

```text
[passed      ] MUST   auth/oidc/manifest#authn-oidc-valid-id-token (381 ms)
[passed      ] MUST   auth/oidc/manifest#authn-oidc-expired-id-token (206 ms)
[passed      ] MUST   auth/oidc/manifest#authn-oidc-alg-none (189 ms)
...
[passed      ] MUST   auth/cid/manifest#authn-cid-didkey-valid-credential (300 ms)
...
31 passed, 0 failed, 0 cantTell, 0 inapplicable  (target secured-ref, run 5759ac9a)
conformant: no MUST test failed or ended cantTell
```

Leave out `--module` to run all 291 definitions against it.

Key rotation during a session is tested at fixture level: after the authorization server
retires its signing key, a token that was valid stops validating.

## A service in a realm of its own

A token is for one realm, the URI its `aud` carries, and a notification service may be in another than the
storage's. Its `401` says so. The engine then does what a client does: it gets the identity a token for that realm
and sends the request once more. The report keeps the `401` as a step of its own.

- **Minted** and **exchanged** tokens work. The realm's protected resource metadata must name the storage's
  authorization server, the one the harness has credentials for.
- **Static** tokens are for the storage only, so the tests that need that service are inapplicable, and the
  report names the realm. Give the target a did:key instead (`didkey.jwk.<name>`).

## Against a third-party server

- **Storage authorization.** With real tokens for alice and bob as
  `TOUCHSTONE_TOKEN_ALICE` and `TOUCHSTONE_TOKEN_BOB`, declare `Authentication`. The
  challenge, owner and non-owner tests apply, and so do the three signature faults if the
  tokens are JWTs. The other faults need `HarnessIssuedTokens`, which only a deployment
  whose authorization server shares its key with the harness can declare; the self-test
  loop shows those tests can tell a compliant server from a broken one.
- **Token exchange and did:key subjects.** A did:key needs no trust set up in advance and
  nothing the server must reach, so the authorization server tests and the CID suite's
  did:key-subject tests apply to any server whose metadata lists `did:key` among its
  subject identifier types. They are inapplicable otherwise.
- **CID with an HTTPS subject, and OpenID Connect.** The authorization server must reach the harness's fixture
  host: declare `ReachableFixtures` and set `fixtures.baseUrl` to the harness's address as
  the server sees it. If that is an `http` address and the authorization server refuses the subjects at it, as it
  may, since it has to take `https` ones only, the positive tests are inapplicable. The harness's OpenID Provider has a new signing key in every run, at the
  same JWKS URL. A server that keeps the JWKS and does not fetch it again for a `kid` it does not
  know refuses the valid ID Token of a second run soon after a first. For such a server, or
  one that must be given the provider's key, set `oidc.opKey` to a P-256 private JWK made for the
  purpose. Whoever holds it can sign ID Tokens as the provider, so keep it out of checked-in
  files, and use it only with a server set up for testing.
- **SAML.** The authorization server must trust the harness identity provider: declare
  `SamlTrust`, give its key as `saml.idpKey`, and configure the server to trust it.

[Targets and credentials](targets.md) shows the registry entries.

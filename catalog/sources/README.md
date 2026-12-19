# Spec snapshots (provenance)

Archived, unmodified copies of the spec drafts the catalog is extracted from, plus
the raw extractor output. Kept in-repo so clause-drift checks and catalog review do
not depend on the W3C site, and so every `touchstone:clauseHash` can be re-derived
from a byte-exact source.

One snapshot per module: the draft the catalog is *currently* baselined on. When a
draft moves, the catalog is re-baselined onto the new one and the superseded snapshot
is removed rather than kept alongside — git holds the history, and two snapshots in
this directory would leave it ambiguous which one a hash was derived from. The
2026-09-02 re-baseline (DECISIONS.md D-0037, D-0040, D-0042) retired the 22 June core
WD and the four editor's-draft auth snapshots; the 2026-09-30 one (D-0057) retired the
21 August core and CID WDs; the 2026-10-05 one (D-0086) retired the 21 September core WD;
the 2026-10-19 one (D-0100) retired the 5 October core WD, the 3 August OpenID Connect and
SAML WDs and the 21 September CID WD; the 2026-11-09 one (D-0111) retired the 19 October core
WD and the 15 October SAML WD; the 2026-12-01 one (D-0115) retired the 9 November core and SAML
WDs, the 15 October OpenID Connect and CID WDs, and the renders of 2 October of the webhook and
index editor's drafts, and added the LWS OAuth Profile's; the 2026-12-07 one (D-0127) retired the
23 November core WD, the 16 November OpenID Connect WD and the 1 December render of the LWS OAuth
Profile, and added the LWS Access Requests and Grants' and the LWS ODRL Access Profile's; the
2026-12-15 one (D-0130) retired the 3 December core WD and the 7 December renders of the LWS OAuth
Profile, the LWS Access Requests and Grants and the LWS ODRL Access Profile; the 2026-12-19 one
(D-0133) retired the 15 December core WD and the 1 December render of the webhook suite.

| File | Source | Fetched |
|---|---|---|
| `WD-lws10-core-20261218.html` | https://www.w3.org/TR/2026/WD-lws10-core-20261218/ | 2026-12-19 |
| `WD-lws10-core-20261218.clauses.json` | `tools/extractor/extract_clauses.py` over the above | 2026-12-19 |
| `WD-lws10-core-20261218.curation.json` | human review record: slug + summary per extracted block | 2026-12-19 |
| `WD-lws10-authn-openid-20261203.html` | https://www.w3.org/TR/2026/WD-lws10-authn-openid-20261203/ | 2026-12-07 |
| `WD-lws10-authn-openid-20261203.clauses.json` | `tools/extractor/extract_clauses.py` over the above | 2026-12-07 |
| `WD-lws10-authn-saml-20261116.html` | https://www.w3.org/TR/2026/WD-lws10-authn-saml-20261116/ | 2026-12-01 |
| `WD-lws10-authn-ssi-cid-20261116.html` | https://www.w3.org/TR/2026/WD-lws10-authn-ssi-cid-20261116/ | 2026-12-01 |
| `WD-lws10-authn-*.clauses.json` | `tools/extractor/extract_clauses.py` over the above (byte for byte their predecessors') | 2026-12-01 |
| `ED-lws10-oauth-20261215.html` | https://w3c.github.io/lws-protocol/lws10-oauth/, rendered by https://www.w3.org/publications/spec-generator/ (not published on /TR; normative text = w3c/lws-protocol `44b0657` (#325), 2026-12-15) | 2026-12-15 |
| `ED-lws10-oauth-20261215.clauses.json` | `tools/extractor/extract_clauses.py` over the above | 2026-12-15 |
| `ED-lws10-access-20261215.html` | https://w3c.github.io/lws-protocol/lws10-access/, rendered by https://www.w3.org/publications/spec-generator/ (not published on /TR; normative text = w3c/lws-protocol `c7e94f0` (#324), 2026-12-15) | 2026-12-15 |
| `ED-lws10-access-20261215.clauses.json` | `tools/extractor/extract_clauses.py` over the above | 2026-12-15 |
| `ED-lws10-odrl-profile-20261215.html` | https://w3c.github.io/lws-protocol/lws10-odrl-profile/, rendered by https://www.w3.org/publications/spec-generator/ (not published on /TR; normative text = w3c/lws-protocol `c7e94f0` (#324), 2026-12-15) | 2026-12-15 |
| `ED-lws10-odrl-profile-20261215.clauses.json` | `tools/extractor/extract_clauses.py` over the above | 2026-12-15 |
| `ED-lws10-notifications-webhook-20261219.html` | https://w3c.github.io/lws-protocol/lws10-notifications-webhook/, rendered by https://www.w3.org/publications/spec-generator/ (not published on /TR; normative text = w3c/lws-protocol `e72696c` (#317), 2026-12-18) | 2026-12-19 |
| `ED-lws10-notifications-webhook-20261219.clauses.json` | `tools/extractor/extract_clauses.py` over the above | 2026-12-19 |
| `ED-lws10-index-20261201.html` | https://w3c.github.io/lws-protocol/lws10-index/, rendered by https://www.w3.org/publications/spec-generator/ (not published on /TR; normative text = w3c/lws-protocol `81768d3`, 2026-11-30) | 2026-12-01 |
| `ED-lws10-index-20261201.clauses.json` | `tools/extractor/extract_clauses.py` over the above | 2026-12-01 |

The LWS OAuth Profile, the LWS Access Requests and Grants, the LWS ODRL Access Profile, the webhook suite and the search and type index services have no published version, so each snapshot is the editor's draft rendered by
W3C's own spec generator, which expands the ReSpec macros as publication would (D-0066). An
editor's draft is undated, so the file is named for the day it was rendered.

The auth snapshots are the **published** documents, not the ReSpec source pages the
July extraction used: the source page spells cross-references as `[[!CID-1.0]]` macros,
which is not what the specification says and not what a reader of a report should be
shown (D-0042).

The snapshots are © W3C and redistributed unmodified under the
[W3C Document License](https://www.w3.org/copyright/document-license/).

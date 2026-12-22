# Catalog extraction tooling

Semi-automated pipeline for the requirements catalog (DESIGN.md §5.1): fetch a
spec draft, find BCP 14 keyword clauses, emit candidates for **human review** —
requirements never enter the catalog unreviewed.

## Scripts

- `extract_clauses.py <spec.html> <out.json>` — parses a ReSpec-rendered W3C
  draft and emits one JSON entry per text block that carries `rfc2119` keyword
  markup (section id stack, heading, keywords, normalized text). Its output for
  each baselined draft sits beside that draft's snapshot, as
  `catalog/sources/<draft>.clauses.json`; `catalog/sources/README.md` lists the
  current ones.
- `emit_candidates.py <clauses.json> <curation.json> <catalog.ttl>` — turns the
  extraction plus the human curation file (slug, summary and `appliesTo` per block;
  the review record) into generated catalog entries. Every block must be seeded,
  skipped, or curated; levels derive from the strongest BCP 14 keyword (D-0014).
  `appliesTo` lists the roles the clause binds (D-0076), which only a reviewer can
  tell, so an entry without it stops the emit. Regeneration
  replaces everything below the marker line — never hand-edit generated entries.
- `clause_hash.py --update|--check <catalog.ttl>...` — fills in / verifies the
  `touchstone:clauseHash` drift hashes (rule: DECISIONS.md D-0008). `--check`
  exits non-zero on mismatch.
- `check_drift.py --spec <spec.html> <catalog.ttl>...` — the "spec moved" alarm
  (DESIGN.md §8): re-extracts the given draft and fails (exit 1) if any stored
  clause no longer appears, or if a BCP 14 keyword is in no stored clause: a new
  requirement, in a block of its own or added to one the catalog knows (D-0155).
  Run it against a fresh fetch of the editor's draft to detect churn.
- `check_published.py [--fetch-dir DIR] <catalog.ttl>...` — the scheduled half of
  that alarm: for each catalog, fetches the document's latest version from `/TR/`,
  reports a newer dated version or a change of maturity (a Discontinued Draft, say)
  than the baseline in the catalog's `this-version` header, and runs `check_drift.py`
  against it. An editor's draft that is not on `/TR/` yet has only that check. Exit 1
  when anything moved, 2 when a document could not be fetched or checked. CI
  runs it weekly (`.github/workflows/spec-drift.yml`, D-0057).

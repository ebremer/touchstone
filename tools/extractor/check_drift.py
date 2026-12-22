"""Spec drift alarm: compare the catalog against a (re-)fetched spec draft.

Usage:
    python check_drift.py --spec <spec.html> <catalog.ttl> [...]

Re-extracts normative blocks from the given spec HTML and checks that every
catalog entry's clauseText still appears verbatim (normalized) inside some
block - seed entries may be trimmed sub-sentences, so containment, not
equality, is the criterion. Exits 1 when any stored clause has vanished or
changed ("spec moved" - DESIGN.md paragraph 8).

Exits 1 as well when the draft has a BCP 14 keyword that no catalogued clause
holds: a new MUST is a requirement nothing tests yet, whether it came in a block
of its own or in a sentence added to one the catalog knows. An editor's draft has
no dated version to tell that it moved, so nothing else would. The sentence that
says how to read the keywords, which every document has, is no requirement.

Also checks that every touchstone:section anchor still resolves to an id in the
draft. A clause can survive a re-draft while the section it lived in is renamed
or renumbered, and the section link is what turns "this MUST failed" in a report
into something a reader can act on - a dead anchor is a silent regression in the
one part of the report meant to be followed.
"""
import re
import sys
import unicodedata
from pathlib import Path

from extract_clauses import KW, Spec

ENTRY = re.compile(
    r"^req:([A-Za-z0-9-]+).*?touchstone:clauseText\s+\"\"\"(.*?)\"\"\"",
    re.M | re.S,
)
ANCHOR = re.compile(
    r"^req:([A-Za-z0-9-]+).*?touchstone:section\s+<[^>#]*#([^>]+)>",
    re.M | re.S,
)
# "The key words MUST and MUST NOT in this document are to be interpreted as described in BCP 14 ...",
# and nothing after it: a requirement added to that paragraph is reported.
KEYWORDS_SENTENCE = re.compile(
    r"The key words [A-Z, ]+(?:and [A-Z ]+)?in this document are to be interpreted as described in BCP 14 [^.]*\.?")
SPEC_ID = re.compile(r'\bid="([^"]+)"')


def normalize(text: str) -> str:
    return re.sub(r"\s+", " ", unicodedata.normalize("NFC", text)).strip()


def uncatalogued(block: str, clauses) -> list:
    """The sentences of a block around each keyword that is in no catalogued clause."""
    if KEYWORDS_SENTENCE.fullmatch(block):
        return []
    held = []
    for clause in clauses:
        at = block.find(clause)
        while clause and at >= 0:
            held.append((at, at + len(clause)))
            at = block.find(clause, at + 1)
    found = []
    for keyword in KW.finditer(block):
        if any(start <= keyword.start() and keyword.end() <= end for start, end in held):
            continue
        start = max(block.rfind(mark, 0, keyword.start()) + 2 for mark in (". ", ": ", "; "))
        sentence = block[start if start > 1 else 0:][:160]
        if not found or found[-1] != sentence:
            found.append(sentence)
    return found


def main() -> int:
    args = sys.argv[1:]
    if "--spec" not in args:
        print(__doc__)
        return 2
    spec_path = Path(args[args.index("--spec") + 1])
    ttls = [Path(a) for a in args if a.endswith(".ttl")]

    spec_html = spec_path.read_text(encoding="utf-8")
    parser = Spec()
    parser.feed(spec_html)
    parser.close()
    blocks = [(normalize(b["text"]), b["section"]) for b in parser.out]
    spec_ids = set(SPEC_ID.findall(spec_html))

    stored = []
    anchors = []
    for ttl in ttls:
        source = ttl.read_text(encoding="utf-8")
        stored += [(slug, normalize(text)) for slug, text in ENTRY.findall(source)]
        anchors += ANCHOR.findall(source)

    drifted = [(slug, text) for slug, text in stored
               if not any(text in block_text for block_text, _ in blocks)]
    clauses = {text for _, text in stored}
    new = [(section, sentence) for block_text, section in blocks
           for sentence in uncatalogued(block_text, clauses)]

    dead = [(slug, anchor) for slug, anchor in anchors if anchor not in spec_ids]

    print(f"catalog entries checked: {len(stored)}; spec normative blocks: {len(blocks)}; "
          f"section anchors checked: {len(anchors)}")
    if new:
        print(f"NEW: {len(new)} normative statement(s) the catalog does not have:")
        for sec, text in new:
            print(f"  [{sec}] {text}")
    if dead:
        print(f"DEAD ANCHORS: {len(dead)} catalog entr(ies) link to a section the draft no longer has:")
        for slug, anchor in dead:
            print(f"  req:{slug} -> #{anchor}")
    if drifted:
        print(f"DRIFT: {len(drifted)} catalog clause(s) no longer present in the spec:")
        for slug, text in drifted:
            print(f"  req:{slug}")
            print(f"    {text[:100]}...")
    if drifted or dead or new:
        print("The spec moved - re-extract, re-curate, and deprecate/replace the affected entries.")
        return 1
    print("no drift: every catalog clause still appears in the spec, the spec has no other, "
          "and every section anchor resolves")
    return 0


if __name__ == "__main__":
    sys.exit(main())

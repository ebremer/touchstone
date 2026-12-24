"""Check that what the definitions quote is what the specifications say.

A comment quotes the sentence its test rests on, and the drafts change under it. This keeps the quotations, and the
document each is in, in quotations.json:

    python tools/definitions/quotations.py              check, offline, that quotations.json has every quotation
    python tools/definitions/quotations.py --refresh    look for each in the published documents, and write the file

Refresh it when a comment quotes something new, and when a draft has a new version: a quotation that no document has is
then named, and nothing is written. A quotation is text in double quotes, of four words or more, in a label, comment or
guidance. Three dots stand for what it leaves out. Case, punctuation and references such as [RFC9110] do not count.
"""
import html
import json
import re
import sys
import urllib.error
import urllib.request
from html.parser import HTMLParser

import yaml

from _paths import HERE, LWS10

RECORD = HERE / "quotations.json"
WORDS = 4
QUOTED = re.compile(r'(?<![\w.,;:!?)"])"(?=\S)([^"]+?)(?<=\S)"(?!\w)')
OMISSION = re.compile(r"\s*(?:\.\.\.|\u2026)\s*")
DRAFT = re.compile(r"^https://(www\.w3\.org/TR/20\d\d/WD-lws10-|w3c\.github\.io/lws-protocol/)")
RFC = re.compile(r"\bRFC (\d{3,5})\b")
RFC_URL = "https://www.rfc-editor.org/rfc/rfc"
# An editor's draft fills in its sections where it is read, so W3C renders it, as for check_published.py (D-0066).
EDITORS_DRAFT = "https://w3c.github.io/"
SPEC_GENERATOR = "https://www.w3.org/publications/spec-generator/?type=respec&url="
# Documents that comments quote and no source names.
OTHERS = ["https://www.w3.org/TR/cid-1.0/", "https://www.w3.org/TR/odrl-model/"]
# What an earlier draft said, quoted because it no longer does. No published document is asked for these.
EARLIER = "dropped from the drafts"
DROPPED = {
    "ETags MUST be provided in all GET/HEAD responses",
    "its ETag MUST be updated",
    "MUST be present for DataResources",
}


def normal(text):
    """The words of a text, without what an author may write otherwise than the document does."""
    text = html.unescape(text).replace("\u2019", "'").replace("\u2018", "'")
    text = re.sub(r"\[[A-Za-z0-9 ._-]+\]", " ", text).replace("'", "")
    return re.sub(r"[^a-z0-9]+", " ", text.lower()).strip()


def quotations():
    """(quotation, documents its test names, where) for each in the definitions."""
    out = []

    def walk(node, file, name, documents):
        if isinstance(node, list):
            for x in node:
                walk(x, file, name, documents)
        elif isinstance(node, dict):
            name = node.get("name") or name
            named = [x for k in ("source", "specification") for x in listed(node.get(k))]
            documents = [u.split("#")[0] for u in named] or documents
            for key, value in node.items():
                if key in ("label", "comment", "guidance") and isinstance(value, str):
                    text = " ".join(value.split())
                    rfcs = [RFC_URL + n for n in RFC.findall(text)]
                    for q in QUOTED.findall(text):
                        if len(q.split()) >= WORDS:
                            out.append((q, documents + rfcs, f"{file} {name or 'manifest'}"))
                else:
                    walk(value, file, name, documents)

    for path in sorted(LWS10.rglob("*.yamlld")):
        if path.name != "vocab.yamlld":
            with open(path, encoding="utf-8") as fh:
                walk(yaml.safe_load(fh), path.relative_to(LWS10).as_posix(), None, [])
    return out


def listed(value):
    return [x for x in (value if isinstance(value, list) else [value]) if isinstance(x, str)]


class Text(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.parts, self.skipping = [], 0

    def handle_starttag(self, tag, attrs):
        self.skipping += tag in ("script", "style")

    def handle_endtag(self, tag):
        self.skipping -= tag in ("script", "style") and self.skipping > 0

    def handle_data(self, data):
        if not self.skipping:
            self.parts.append(data)


def fetched(url):
    """The words of a document. An RFC is read as text, without the headers and footers of its pages."""
    rfc = url.startswith(RFC_URL)
    at = url + ".txt" if rfc else SPEC_GENERATOR + url if url.startswith(EDITORS_DRAFT) else url
    req = urllib.request.Request(at, headers={"User-Agent": "touchstone-definitions-checks"})
    with urllib.request.urlopen(req, timeout=180) as resp:
        body = resp.read().decode("utf-8", errors="replace")
    if rfc:
        return normal(re.sub(r"\n[^\n]*\[Page \d+\]\s*\n(?:\f?\s*\n)*(?:\f?RFC \d+ [^\n]*\n)?", "\n", body))
    parser = Text()
    parser.feed(body)
    return normal("".join(parser.parts))


def has(document, quotation):
    """Whether a document has every part of a quotation, one after the other."""
    at = 0
    for part in filter(None, map(normal, OMISSION.split(quotation))):
        found = f" {document} ".find(f" {part} ", at)
        if found < 0:
            return False
        at = found + len(part)
    return True


def refresh(found):
    drafts = sorted({d for _, docs, _ in found for d in docs if DRAFT.match(d)})
    texts, lost, record = {}, [], {}

    def text(url):
        if url not in texts:
            try:
                texts[url] = fetched(url)
                print(f"{len(texts[url].split()):7d} words  {url}")
            except (urllib.error.URLError, TimeoutError) as e:
                sys.exit(f"cannot read {url}: {e}")
        return texts[url]

    for q, docs, where in found:
        home = EARLIER if q in DROPPED else next(
            (d for d in dict.fromkeys(docs + drafts + OTHERS) if d.startswith("http") and has(text(d), q)), None)
        if home is None:
            lost.append(f'{where}: no document has "{q}"')
        else:
            record.setdefault(home, set()).add(q)
    if lost:
        print("\n".join(lost))
        sys.exit(f"{len(lost)} of {len(found)} quotations not found, nothing written")
    with open(RECORD, "w", encoding="utf-8", newline="\n") as fh:
        json.dump({url: sorted(qs) for url, qs in sorted(record.items())}, fh, indent=1, ensure_ascii=False)
        fh.write("\n")
    print(f"wrote {RECORD.name}: {len(found)} quotations of {len(record)} documents")


def check(found):
    recorded = {q for qs in json.loads(RECORD.read_text(encoding="utf-8")).values() for q in qs}
    problems = [f'{where}: "{q}" is not in {RECORD.name}' for q, _, where in found if q not in recorded]
    problems += [f'{RECORD.name}: nothing quotes "{q}" any more' for q in sorted(recorded - {q for q, _, _ in found})]
    print("\n".join(problems + [f"{len(found)} quotations, {len(problems)} problem(s)"]))
    if problems:
        sys.exit("run python tools/definitions/quotations.py --refresh, which looks for them in the documents")


if __name__ == "__main__":
    (refresh if "--refresh" in sys.argv[1:] else check)(quotations())

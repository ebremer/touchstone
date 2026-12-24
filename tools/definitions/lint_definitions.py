"""Check 4 of definitions/README.md, "Validating": the lint of EXECUTION.md section 2.5.

Reads the JSON form of the definitions (build/json/, written by validate_ld.js) and checks
what the schema cannot:
- test names are unique;
- variables are bound, by a prerequisite or an earlier capture;
- identities exist, and grants name agents other than alice;
- catalog IRIs exist and none has drifted;
- every catalog requirement names the roles it binds, and every test that cites requirements
  cites one a server run answers for, a Server or AuthorizationServer one; a negative test may
  instead rest on the clause of the Client or IdentityProvider whose message it forges (D-0076);
- every `source` anchor exists in its dated snapshot (anchors.json);
- fixtures exist, and no executable value names an example host;
- `${media.<name>}` names a media type of EXECUTION.md section 3, and no accept, contentType or
  rdfIsomorphicWith writes one of those media types out (README.md, authoring rule 15);
- no precondition step checks the storage description for what `prereqs.advertises` can declare
  (README.md, authoring rule 16, since 0.20.0);
- `mirrors` and `supersedes` name real lws-test-suite tests and retired manifests/ tests;
- client rules (ObservationTest, OBSERVATION.md section 2) live only under clients/, cite a
  requirement that binds a Client or Receiver, are no stronger than what they cite, and have
  no variables and no captures where they judge;
- a rule's drive (OBSERVATION.md section 12) names operations and arguments of the frozen driver
  protocol, uses only its variables and earlier captures, and starts a task only if it has one.
"""
import glob
import json
import os
import re
import sys
from collections import Counter, defaultdict

import rdflib

from _paths import ANCHORS, EXECUTION, JSON_OUT, LWS10, REPO, lts_manifests, lws_test_suite, retired_manifests

OUT = str(JSON_OUT)
DEF = str(LWS10)
TS = str(REPO)

errors, warnings = [], []
E = errors.append
W = warnings.append

# Section anchors of each dated snapshot a `source` may cite; fetch_anchors.py refreshes them.
anchors = {url: set(ids) for url, ids in json.load(open(ANCHORS, encoding="utf-8")).items()}
# Catalog clauses whose 21 Aug text changed substantively in the 21 Sep draft: never cite.
DRIFTED = {"put-unconditional-rejected-428", "etag-on-get-head-conditional-304",
           "delete-updates-parent-listing-etag", "update-success-new-etag",
           "status-201-etag-link-headers", "linkset-if-match-412-428", "linkset-concurrency-controls"}

g = rdflib.Graph()
for f in glob.glob(os.path.join(TS, "catalog", "*.ttl")):
    g.parse(f, format="turtle")
T = rdflib.Namespace("https://example.org/touchstone/vocab#")
catalog = {str(s) for s in g.subjects(rdflib.RDF.type, T.Requirement)}

# Who each requirement binds (D-0076): one or more of the vocabulary's roles.
vocab = rdflib.Graph().parse(os.path.join(TS, "catalog", "vocab", "touchstone-vocab.ttl"), format="turtle")
ROLES = {str(r).rsplit("#", 1)[1] for r in vocab.subjects(rdflib.RDF.type, T.Role)}
SERVER_SIDE = {"Server", "AuthorizationServer"}
FORGEABLE = {"Client", "IdentityProvider"}
CLIENT_SIDE = {"Client", "Receiver"}
LEVELS = ["MAY", "SHOULD", "MUST"]
req_level = {str(s): str(o) for s, o in g.subject_objects(T.level)}
roles = {}
for s in sorted(catalog):
    rs = {str(o).rsplit("#", 1)[1] for o in g.objects(rdflib.URIRef(s), T.appliesTo)}
    if not rs:
        E(f"catalog: {s} names no role (touchstone:appliesTo)")
    elif not rs <= ROLES:
        E(f"catalog: {s} names unknown roles {sorted(rs - ROLES)}")
    roles[s] = rs

# manifests/ is retired (D-0055); retired-manifests.txt keeps the ids supersedes may name.
ts_manifests = set(retired_manifests())
# `mirrors` is checked against lws-test-suite's own files when a checkout is available.
LTS = lws_test_suite()
lts_tests = None
if LTS is not None:
    lts_tests = {}
    for rel, path in lts_manifests(LTS):
        for e in json.load(open(path, encoding="utf-8"))["@graph"][0]["entries"]:
            lts_tests[f"{rel}#{e['name']}"] = e["name"]

reg = json.load(open(os.path.join(OUT, "identities.json"), encoding="utf-8"))
identities = {i["id"][1:]: i for i in reg["identities"]}
for name, i in identities.items():
    if "basis" in i and i["basis"] not in identities:
        E(f"identities: {name} basis {i['basis']} unknown")
    if "basis" in i and identities[i["basis"]]["kind"] != i["kind"]:
        E(f"identities: {name} kind differs from its basis")

BUILTIN = {"target.baseUrl", "run.root", "run.id", "test.container", "uuid", "now", "dateTime", "storage",
           "as.uri", "as.resource", "as.realm", "as.metadataUrl", "as.issuer", "as.tokenEndpoint", "as.jwksUri", "test.inbox"}
# StorageRoot is the one service every storage description MUST carry (#storage-description-services).
SERVICES = {"StorageRoot", "AccessGrantService", "AccessRequestService", "NotificationService",
            "TypeIndexService", "TypeSearchService"}
VAR = re.compile(r"\$\{([^}]*)\}")

# The media types of EXECUTION.md section 3 (format 0.18.0), read from its table so that the
# lint, the engine (MediaTypes.java, whose test reads the same table) and the contract agree.
MEDIA = dict(re.findall(r"^\| `media\.([A-Za-z][A-Za-z0-9]*)` \| `([^`]+)`", EXECUTION.read_text(encoding="utf-8"), re.M))
if not MEDIA:
    E("EXECUTION.md: section 3 lists no media.* variables; the lint cannot check media types")
MEDIA_BY_VALUE = {v: k for k, v in MEDIA.items()}


def essence(media_type):
    return media_type.split(";", 1)[0].strip().lower()


# A media type written out where its variable belongs: exactly a value of the table. On a response
# contentType, which compares essences, a bare essence of a value with parameters is only a warning,
# since a test may mean JSON-LD in general rather than the LWS profile.
MEDIA_ESSENCES = {essence(v): k for k, v in MEDIA.items() if essence(v) != v}


def literal_media(where, key, value, response=False):
    if not isinstance(value, str) or "${" in value:
        return
    if value in MEDIA_BY_VALUE:
        E(f"{where}: {key} writes {value} out; write \"${{media.{MEDIA_BY_VALUE[value]}}}\" (README.md, authoring rule 15)")
    elif response and value in MEDIA_ESSENCES:
        W(f"{where}: {key} expects {value}, the essence of ${{media.{MEDIA_ESSENCES[value]}}}; write that variable "
          f"unless any {value} will do")
# RFC 2606 / RFC 6761 example domains: a value naming one can never match a live server.
EXAMPLE_HOST = re.compile(r"https?://([^/:?#\"'\s]+)", re.I)


def example_host(host):
    h = host.lower().rstrip(".")
    return h == "example" or h.endswith(".example") or any(
        h == d or h.endswith("." + d) for d in ("example.com", "example.net", "example.org"))


def strings(node):
    if isinstance(node, str):
        yield node
    elif isinstance(node, dict):
        for v in node.values():
            yield from strings(v)
    elif isinstance(node, list):
        for v in node:
            yield from strings(v)


QUANTIFIERS = ("some", "every", "none")


def captures_in_elements(node, elements=False):
    """Whether an expectation on an array's elements has a capture, which the engine never binds."""
    if isinstance(node, dict):
        return elements and ("capture" in node or "captureIri" in node) \
            or any(captures_in_elements(v, elements or k in QUANTIFIERS)
                   for k, v in node.items() if k not in ("bodyJSON", "bodyForm"))
    return isinstance(node, list) and any(captures_in_elements(v, elements) for v in node)


def captures_of(resp):
    caps = []
    def walk(n):
        if isinstance(n, dict):
            caps.extend(n[key] for key in ("capture", "captureIri") if key in n)
            for k, v in n.items():
                if k not in ("bodyJSON", "bodyForm") + QUANTIFIERS:
                    walk(v)
        elif isinstance(n, list):
            for v in n:
                walk(v)
    walk({k: v for k, v in resp.items() if k != "jwt"})
    return caps


# A rule's drive (OBSERVATION.md section 12, format 0.16.0): its operations' arguments are those of
# the frozen driver protocol, and its templates use the drive's variables or earlier captures.
PROTOCOL = json.load(open(os.path.join(TS, "driver", "protocol.schema.json"), encoding="utf-8"))["$defs"]
DRIVE_VARS = {"storage", "drive.container", "drive.inbox", "uuid"}
DRIVE_VAR = re.compile(r"^(identity\.(alice|bob)\.cidUrl|credential\.(alice|bob)\.(privateJwk|kid|token|idToken|samlAssertion)|service\.[A-Za-z]+)$")


def declarable(step):
    """True when a step is a check prereqs.advertises declares (EXECUTION.md section 4.3): a
    precondition that GETs ${storage} as application/cid, expects 200, and asks only that
    /service or /capability have some entry of a type, with at most one more member's value."""
    if set(step) - {"label", "precondition", "request", "response"} or step.get("precondition") is not True:
        return False
    if step.get("request") != {"method": "GET", "url": "${storage}", "accept": "${media.storageDescription}"}:
        return False
    resp = step.get("response") or {}
    if set(resp) != {"statusCode", "json"} or resp["statusCode"] != 200 or not resp["json"]:
        return False
    for e in resp["json"]:
        if set(e) != {"pointer", "some"} or e["pointer"] not in ("/service", "/capability"):
            return False
        types = [x for x in e["some"] if x.get("pointer") == "/type" and set(x) == {"pointer", "hasValue"}]
        others = [x for x in e["some"] if x not in types]
        if len(types) != 1 or len(others) > 1:
            return False
        for x in others:
            keys = set(x) - {"pointer"}
            if not re.fullmatch(r"/[a-z][A-Za-z0-9]*", x.get("pointer", "")) or len(keys) != 1                     or not keys <= {"hasValue", "equals"}:
                return False
    return True


def lint_drive(t, where):
    bound = set()
    started = 0
    for i, step in enumerate(t.get("drive", []), 1):
        sw = f"{where} drive step {i}"
        if "startTask" in step:
            started += 1
            if "task" not in t:
                E(f"{sw}: startTask in a rule without a task")
            elif started > 1:
                E(f"{sw}: the task is started twice")
            continue
        if "op" not in step:
            continue
        args = step.get("args", {})
        spec = PROTOCOL.get(f"args-{step['op']}")
        if spec is None:
            E(f"{sw}: {step['op']} is not an operation of driver/protocol.schema.json")
            continue
        for a in sorted(set(args) - set(spec["properties"])):
            E(f"{sw}: {step['op']} has no argument {a}")
        for a in spec["required"]:
            if a not in args:
                E(f"{sw}: {step['op']} needs the argument {a}")
        for sv in strings(args):
            for v in VAR.findall(sv):
                if v not in DRIVE_VARS and not DRIVE_VAR.match(v) and v not in bound:
                    E(f"{sw}: unbound variable ${{{v}}}")
            for host in EXAMPLE_HOST.findall(sv):
                if example_host(host):
                    E(f"{sw}: names the example host {host}")
        for c in step.get("capture", {}):
            if c in bound or c in DRIVE_VARS or "." in c:
                E(f"{sw}: capture {c} rebinds an existing variable")
            bound.add(c)


names = Counter()
levels = Counter()
per_manifest = {}
mirrored = defaultdict(list)
superseded = defaultdict(list)
cited = Counter()
total = 0
rules = 0
for path in sorted(glob.glob(os.path.join(OUT, "**", "*.json"), recursive=True)):
    rel = os.path.relpath(path, OUT).replace("\\", "/")
    doc = json.load(open(path, encoding="utf-8"))
    if doc.get("type") != "Manifest":
        continue
    src_dir = os.path.dirname(os.path.join(DEF, rel))
    for inc in doc.get("include", []):
        if not os.path.isfile(os.path.join(src_dir, inc)):
            E(f"{rel}: include {inc} does not exist")
    entries = doc.get("entries", [])
    per_manifest[rel] = len(entries)
    for t in entries:
        total += 1
        n = t.get("name", "?")
        where = f"{rel}#{n}"
        names[n] += 1
        levels[t.get("level")] += 1
        if t.get("id") != "#" + n:
            E(f"{where}: id {t.get('id')} != #name")
        for s in t.get("source", []):
            base, _, frag = s.partition("#")
            base += "/" if not base.endswith("/") else ""
            if s.startswith("https://www.rfc-editor.org/rfc/"):
                if not re.match(r"^https://www\.rfc-editor\.org/rfc/rfc\d+#section-[\d.]+$", s):
                    E(f"{where}: malformed RFC source {s}")
            elif base in anchors:
                if frag not in anchors[base]:
                    E(f"{where}: anchor #{frag} not in {base}")
            else:
                E(f"{where}: source {s} is not an RFC or a dated snapshot in anchors.json (run fetch_anchors.py)")
        for r in t.get("requirements", []):
            cited[r] += 1
            if r not in catalog:
                E(f"{where}: requirement {r} not in catalog")
            if r.rsplit("/", 1)[-1] in DRIFTED:
                E(f"{where}: cites drifted requirement {r}")
        bound = set().union(*(roles.get(r, set()) for r in t.get("requirements", [])))
        if (t.get("type") == "ObservationTest") != rel.startswith("clients/"):
            E(f"{where}: client rules, and only they, live under clients/")
        if t.get("type") == "ObservationTest":
            rules += 1
            if not bound & CLIENT_SIDE:
                E(f"{where}: cites no requirement that binds a Client or Receiver (it cites "
                  f"{', '.join(sorted(bound)) or 'no role'})")
            strongest = max((LEVELS.index(req_level[r]) for r in t.get("requirements", []) if r in req_level), default=-1)
            if strongest >= 0 and LEVELS.index(t.get("level")) > strongest:
                E(f"{where}: is {t.get('level')}, stronger than any requirement it cites ({LEVELS[strongest]})")
            for key in ("observe", "expect"):
                for sv in strings(t.get(key, {})):
                    if "${" in sv:
                        E(f"{where}: {key} has {sv}, but client rules have no variables")
                    for host in EXAMPLE_HOST.findall(sv):
                        if example_host(host):
                            E(f"{where}: {key} names the example host {host}, which no live server can match")
                if captures_of(t.get(key, {})):
                    E(f"{where}: {key} captures a value, but nothing passes between trials")
            lint_drive(t, where)
            continue
        if t.get("requirements") and not bound & SERVER_SIDE \
                and not (t.get("type") == "NegativeTest" and bound & FORGEABLE):
            E(f"{where}: no requirement it cites binds a Server or AuthorizationServer (it cites "
              f"{', '.join(sorted(bound)) or 'no role'}); a negative test may rest on a Client or "
              "IdentityProvider clause instead, the party whose message it forges")
        ms = t.get("mirrors", [])
        for m in ([ms] if isinstance(ms, str) else ms):
            if lts_tests is not None and m not in lts_tests:
                E(f"{where}: mirrors unknown lws-test-suite test {m}")
            mirrored[m].append(n)
        for s in t.get("supersedes", []):
            if s not in ts_manifests:
                E(f"{where}: supersedes {s}, which is not a retired manifests/ test")
            superseded[s].append(n)
        test_as = t.get("as")
        reqs = set(t.get("requires", []))
        bound = set()
        uses_as_vars = False
        has_4xx = False
        if ("steps" in t) == ("request" in t):
            E(f"{where}: needs exactly one of steps or request/response")
        steps = t["steps"] if "steps" in t else [{"label": t.get("label"), "request": t.get("request", {}), "response": t.get("response", {})}]
        for k, st in enumerate(steps):
            if t.get("type") != "ObservationTest" and declarable(st):
                E(f"{where} step {k + 1}: checks the storage description for what prereqs.advertises declares; "
                  f"declare it there (README.md, authoring rule 16)")
        # executable values must not name example hosts (requirements, mirrors, labels and comments are prose or touchstone-only)
        for key in ("prereqs", "steps", "request", "response"):
            for sv in strings(t.get(key, {})):
                for host in EXAMPLE_HOST.findall(sv):
                    if example_host(host):
                        E(f"{where}: {key} names the example host {host}, which no live server can match")
        containers = set()
        for j, e in enumerate((t.get("prereqs") or {}).get("hierarchy", [])):
            pw = f"{where} prereq {j + 1}"
            kind = "container" if "container" in e else "dataResource"
            cap = e.get(kind)
            if cap in bound or cap in BUILTIN:
                E(f"{pw}: {kind} {cap} rebinds an existing variable")
            parent = e.get("in")
            if parent is not None and parent not in containers:
                E(f"{pw}: in {parent} is not an earlier container entry")
            if "bodyURL" in e and not os.path.isfile(os.path.join(src_dir, e["bodyURL"])):
                E(f"{pw}: bodyURL missing {e['bodyURL']}")
            literal_media(pw, "contentType", e.get("contentType"))
            for sv in strings({k: v for k, v in e.items() if k in ("contentType", "body", "bodyJSON")}):
                for v in VAR.findall(sv):
                    if v.startswith("media."):
                        if v[len("media."):] not in MEDIA:
                            E(f"{pw}: ${{{v}}} is not a media type of EXECUTION.md section 3")
                    elif not (v in BUILTIN or v in bound):
                        E(f"{pw}: unbound variable ${{{v}}} in content")
            auth = e.get("authorization", {})
            if auth and "Authentication" not in reqs:
                E(f"{pw}: grants access without requires Authentication (grants mean nothing on an open target)")
            for act, whos in auth.items():
                for who in whos:
                    if who not in identities:
                        E(f"{pw}: {act} granted to unknown identity {who}")
                    elif identities[who]["kind"] not in ("NoCredential", "StorageAccessToken") or "fault" in identities[who]:
                        E(f"{pw}: {act} granted to {who}, which is not an agent a grant can name")
                    elif who == "alice":
                        E(f"{pw}: {act} granted to alice, who creates the resource and needs no grant")
            if e.get("absent") is not True and kind == "container":
                containers.add(cap)
            bound.add(cap)
        for i, st in enumerate(steps):
            sw = f"{where} step {i + 1}"
            ident = st.get("as", test_as) or "alice"
            if ident not in identities:
                E(f"{sw}: as {ident} unknown")
            elif identities[ident]["kind"] == "SubjectCredential":
                E(f"{sw}: as {ident} is a SubjectCredential")
            if ident in ("bob",) or ident.startswith("alice-"):
                if "Authentication" not in reqs:
                    E(f"{sw}: uses {ident} without requires Authentication")
            req, resp = st.get("request", {}), st.get("response", {})
            for key in ("accept", "contentType"):
                literal_media(f"{sw} request", key, req.get(key))
            literal_media(f"{sw} response", "contentType", resp.get("contentType"), response=True)
            literal_media(f"{sw} response", "rdfIsomorphicWith", resp.get("rdfIsomorphicWith"))
            hdrs = {h["headerName"].lower() for h in req.get("otherHeaders", [])}
            if "authorization" in hdrs and ident != "anonymous":
                E(f"{sw}: explicit Authorization header needs as: anonymous")
            if "ifMatch" in req and req.get("method") not in ("PUT", "PATCH", "DELETE", "POST"):
                E(f"{sw}: ifMatch on {req.get('method')}")
            if "bodyURL" in req and not os.path.isfile(os.path.join(src_dir, req["bodyURL"])):
                E(f"{sw}: request bodyURL missing {req['bodyURL']}")
            if "bodyURL" in resp and not os.path.isfile(os.path.join(src_dir, resp["bodyURL"])):
                E(f"{sw}: response bodyURL missing {resp['bodyURL']}")
            sc = resp.get("statusCode")
            scs = sc if isinstance(sc, list) else [sc]
            if scs and all((isinstance(x, int) and 400 <= x < 500) or x == "4xx" for x in scs):
                has_4xx = True
            here = set(captures_of(resp))
            if captures_in_elements(resp):
                E(f"{sw}: a capture inside some, every or none is never bound: more than one element may match")
            jwt_scope = bound | here
            for label, scope, node in (("request", bound, req), ("response", bound, {k: v for k, v in resp.items() if k != "jwt"}),
                                       ("jwt", jwt_scope, resp.get("jwt", {}))):
                for s in strings(node):
                    for v in VAR.findall(s):
                        if v in BUILTIN or v in scope or re.fullmatch(r"(now|dateTime)[+-]\d+", v):
                            if v.startswith("as."):
                                uses_as_vars = True
                            continue
                        if v.startswith("media."):
                            if v[len("media."):] not in MEDIA:
                                E(f"{sw}: ${{{v}}} in {label} is not a media type of EXECUTION.md section 3")
                            continue
                        m = re.match(r"^service\.([A-Za-z]+)$", v)
                        if m:
                            if m.group(1) not in SERVICES:
                                E(f"{sw}: unknown service {v}")
                            continue
                        m = re.match(r"^identity\.([a-z0-9-]+)\.(?:cidUrl|webid)$", v)
                        if m:
                            if m.group(1) not in identities:
                                E(f"{sw}: unknown identity in {v}")
                            continue
                        m = re.match(r"^credential\.([a-z0-9-]+)$", v)
                        if m:
                            nm = m.group(1)
                            if nm not in identities:
                                E(f"{sw}: unknown credential identity {v}")
                            elif identities[nm]["kind"] != "SubjectCredential":
                                E(f"{sw}: {v} is not a SubjectCredential")
                            else:
                                need = set(identities[nm].get("requires", [])) | set(identities.get(identities[nm].get("basis", ""), {}).get("requires", []))
                                if not need <= reqs:
                                    E(f"{sw}: {v} needs requires {sorted(need)}")
                            continue
                        E(f"{sw}: unbound variable ${{{v}}} in {label}")
            for c in here:
                if c in bound:
                    E(f"{sw}: capture {c} rebinds an existing variable")
            bound |= here
        if uses_as_vars and "Authentication" not in reqs:
            E(f"{where}: uses ${{as.*}} without requires Authentication")
        if t.get("type") == "NegativeTest" and not has_4xx:
            E(f"{where}: NegativeTest with no step expecting only 4xx")
        if t.get("type") == "ValidationTest" and has_4xx and t.get("level") == "MUST":
            W(f"{where}: ValidationTest with a 4xx-only step (fine if it is a check, not the point)")

for n, c in names.items():
    if c > 1:
        E(f"test name {n} used {c} times")
unmirrored = sorted(set(lts_tests) - set(mirrored)) if lts_tests is not None else None
unsuperseded = sorted(ts_manifests - set(superseded))

print(f"tests: {total} in {len(per_manifest)} manifests, {rules} of them client rules; levels {dict(levels)}")
for m, c in per_manifest.items():
    print(f"   {m:40s} {c}")
print(f"catalog requirements cited: {len(cited)} distinct")
by_role = Counter(r for rs in roles.values() for r in rs)
print("catalog requirements by role: " + ", ".join(f"{r} {by_role[r]}" for r in sorted(ROLES, key=lambda r: -by_role[r])))
if lts_tests is None:
    print("lws-test-suite: no checkout found, so mirrors were not checked (set LWS_TEST_SUITE; see README.md)")
else:
    print(f"lws-test-suite tests mirrored: {len(set(lts_tests) & set(mirrored))}/{len(lts_tests)}; not mirrored: {unmirrored}")
print(f"retired manifests superseded: {len(ts_manifests & set(superseded))}/{len(ts_manifests)}; not superseded: {unsuperseded}")
for w in warnings:
    print("WARN ", w)
for e in errors:
    print("ERROR", e)
print(f"{len(errors)} error(s), {len(warnings)} warning(s)")
sys.exit(1 if errors else 0)

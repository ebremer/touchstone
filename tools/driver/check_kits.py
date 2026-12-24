"""Checks the starter kits in driver/kits/ against the frozen driver protocol (CLIENT-TESTING.md section 14.4).

Every kit has a README.md, and a place for every operation of driver/protocol.schema.json: an entry in each
table its runner reads, one of them with the operation's arguments, and a method of its adapter interface, in
the kit's own case (discover_storage, discoverStorage, DiscoverStorage). So when touchstone-driver/1 gains an
operation or an argument, the check fails until every kit has it: a kit answers an argument it does not know
unsupported (PROTOCOL.md section 8). Each is looked for where it is declared, as a whole name: "read" is no part of "read_linkset", and a
comment does not count. Whether a kit's stub speaks the protocol is what `touchstone driver check` says, and
whether its runner outlives a failing client what check_runner.py says, both in the kits' CI job.

    python tools/driver/check_kits.py
"""
import json
import re
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
KITS = REPO / "driver" / "kits"

# Where each kit declares an operation: a file, and a pattern that finds it there. In a pattern, OP is the
# operation's name in the protocol, CAMEL and PASCAL its name in those cases, METHOD its method in Rust and C++, and
# ARGS its arguments in the schema's order, quoted and separated by commas, with line breaks where a formatter puts them.
# A third member names the operation the place leaves out: configure, which has no default answer.
JAVA = "src/main/java/com/example/lwsdriver/"
KOTLIN = "src/main/kotlin/com/example/lwsdriver/"
DECLARED = {
    "java": [
        (JAVA + "AdapterRunner.java", r'^\s*add\("OP", "CAMEL", LwsDriverAdapter::CAMEL\);'),
        (JAVA + "AdapterRunner.java", r'^\s*Map\.entry\("OP", Set\.of\(ARGS\)\)'),
        (JAVA + "LwsDriverAdapter.java", r"^\s*(default )?JsonNode CAMEL\("),
    ],
    "kotlin": [
        (KOTLIN + "AdapterRunner.kt", r'^\s*"OP" to LwsDriverAdapter::CAMEL,'),
        (KOTLIN + "AdapterRunner.kt", r'^\s*"OP" to setOf\(ARGS\),'),
        (KOTLIN + "LwsDriverAdapter.kt", r"^\s*fun CAMEL\("),
    ],
    "js": [
        ("lws-driver-adapter.mjs", r'^\s*\["OP", "CAMEL"\],'),
        ("adapter-runner.mjs", r'^\s*\["OP", \[ARGS\]\],'),
        ("lws-driver-adapter.mjs", r"^  (async )?CAMEL\(\w*\) \{"),
        ("lws-driver-adapter.d.mts", r'^\s*\| "OP"'),
        ("lws-driver-adapter.d.mts", r"^  (abstract )?CAMEL\("),
    ],
    "python": [
        ("lws_driver_adapter.py", r'^    "OP",'),
        ("adapter_runner.py", r'^    "OP": \[ARGS\],'),
        ("lws_driver_adapter.py", r"^    (async )?def OP\("),
    ],
    "go": [
        ("runner.go", r'^\s*\{"OP", Adapter\.PASCAL\},'),
        ("runner.go", r'^\s*"OP":\s+\{ARGS\},'),
        ("adapter.go", r"^\tPASCAL\("),
        ("unsupported.go", r"^func \(Unsupported\) PASCAL\(", "configure"),
    ],
    "rust": [
        ("src/runner.rs", r'^    "OP",'),
        ("src/runner.rs", r'^\s*"OP" => a\.METHOD\(args\),'),
        ("src/runner.rs", r'^\s*"OP" => &\[ARGS\],'),
        ("src/adapter.rs", r"^\s*fn METHOD\("),
    ],
    "csharp": [
        ("AdapterRunner.cs", r'^\s*\("OP", nameof\(ILwsDriverAdapter\.PASCALAsync\), \(a, args\) => a\.PASCALAsync\(args\)\),'),
        ("AdapterRunner.cs", r'^\s*\["OP"\] = \[ARGS\],'),
        ("ILwsDriverAdapter.cs", r"^\s*Task<JsonObject> PASCALAsync\("),
    ],
    "swift": [
        ("Sources/LwsDriver/LwsDriverAdapter.swift", r'^\s*case CAMEL( = "OP")?$', "configure"),
        ("Sources/LwsDriver/LwsDriverAdapter.swift", r"^    func CAMEL\("),
        ("Sources/LwsDriver/LwsDriverAdapter.swift", r"^    public func CAMEL\(", "configure"),
        ("Sources/LwsDriver/AdapterRunner.swift", r'^\s*"OP": \[ARGS\],'),
        ("Sources/LwsDriver/AdapterRunner.swift", r"^\s*case \.CAMEL: return try await adapter\.CAMEL\(args\)", "configure"),
    ],
    "php": [
        ("src/AdapterRunner.php", r"^\s*'OP' => 'CAMEL',"),
        ("src/AdapterRunner.php", r"^\s*'OP' => \[ARGS\],"),
        ("src/LwsDriverAdapter.php", r"^\s*public function CAMEL\("),
        ("src/AbstractAdapter.php", r"^\s*public function CAMEL\(", "configure"),
    ],
    "cpp": [
        ("include/lwsdriver/adapter_runner.hpp", r'^\s*operation\("OP", &A::METHOD\),'),
        ("src/adapter_runner.cpp", r'^\s*\{"OP", \{ARGS\}\},'),
        ("include/lwsdriver/lws_driver_adapter.hpp", r"^\s*virtual Json METHOD\("),
    ],
}
# Names that are keywords, so the method has another (D-0107).
KEYWORDS = {("rust", "move"): "move_resource", ("cpp", "delete"): "delete_"}


def declared(language, pattern, op, args, text):
    """Whether the file declares the operation where the pattern looks."""
    head, *rest = op.split("_")
    camel = head + "".join(part.capitalize() for part in rest)
    names = {"OP": op, "CAMEL": camel, "PASCAL": camel[0].upper() + camel[1:],
             "METHOD": KEYWORDS.get((language, op), op)}
    quoted = r"\s*" + r",\s*".join("[\"']" + re.escape(arg) + "[\"']" for arg in args) + r",?\s*"
    pattern = re.sub("OP|CAMEL|PASCAL|METHOD|ARGS",
                     lambda m: quoted if m.group() == "ARGS" else re.escape(names[m.group()]), pattern)
    return re.search(pattern, text, re.MULTILINE) is not None


def check(kits, operations):
    """What is wrong with the kits, one line each; operations are the protocol's, each with its arguments."""
    problems = []
    for language, places in DECLARED.items():
        kit = kits / language
        if not kit.is_dir():
            problems.append(f"{language}: no kit at driver/kits/{language}")
            continue
        if not (kit / "README.md").is_file():
            problems.append(f"{language}: no README.md")
        for name, pattern, *but in places:
            if not (kit / name).is_file():
                problems.append(f"{language}: no {name}")
                continue
            text = (kit / name).read_text(encoding="utf-8")
            missing = [op for op in operations if op not in ("shutdown", *but)
                       and not declared(language, pattern, op, operations[op], text)]
            if missing:
                problems.append(f"{language}: {name} has no {', '.join(missing)} (looked for {pattern})")
    extra = sorted(p.name for p in kits.iterdir() if p.is_dir() and p.name not in DECLARED)
    if extra:
        problems.append(f"kits for no listed language: {', '.join(extra)}")
    return problems


def main():
    schema = json.loads((REPO / "driver" / "protocol.schema.json").read_text(encoding="utf-8"))
    operations = {op: list(schema["$defs"][f"args-{op}"].get("properties", {}))
                  for op in schema["$defs"]["operation"]["enum"]}
    problems = check(KITS, operations)
    for p in problems:
        print("ERROR", p)
    print(f"{len(DECLARED)} kits checked against {len(operations)} operations, {len(problems)} problem(s)")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())

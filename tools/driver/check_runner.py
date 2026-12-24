"""Checks that a starter kit's runner outlives a failing client (driver/PROTOCOL.md sections 2 and 3).

`touchstone driver check` runs a kit's stub, whose client never fails. This runs the kit with the adapter of
driver/kit-tests/<language>/ in the stub's place, which does what clients do wrong: it prints to stdout, throws
what no error handler expects, reports errors the protocol does not allow, and returns what JSON cannot say.
Every request must still be answered with one line within the protocol, and nothing else may reach stdout. An
argument the protocol does not define is unsupported, and never reaches the adapter (section 8).

    cp -r driver/kits/python /tmp/kit && cp -r driver/kit-tests/python/. /tmp/kit
    cd /tmp/kit && python /path/to/tools/driver/check_runner.py -- python stub.py

It prints one line per check, and exits with 1 when one fails.
"""
import json
import queue
import subprocess
import sys
import tempfile
import threading

TIMEOUT = 60
# How long the driver waits for the exit after shutdown (section 3).
EXIT = 5
KINDS = {"http", "authentication", "protocol", "verification", "transport", "invalidArguments", "unsupported", "internal"}
URL = "https://storage.example/a"
# Line separators that are no newline: a JSON string holds them unescaped, and a request is still one line.
ECHO = "one\u2028two\u2029three\u0085four"

# Each request, and what the answer must be: ok, a kind of error, or either where languages differ.
REQUESTS = [
    ("configure", {"auth": {"type": "none"}}, {"ok"}, "is configured"),
    ("read", {"url": URL, "accept": ECHO}, {"ok"}, "a client that prints to stdout"),
    ("search", {"serviceUrl": URL, "query": {}}, {"ok", "internal"}, "a failure no operation awaits"),
    ("head", {"url": URL}, {"internal"}, "a failure that is no ordinary exception"),
    ("create", {"container": URL}, {"internal"}, "an error of a kind the protocol does not have"),
    ("update", {"url": URL, "body": {"text": "x"}}, {"internal"}, "an http error with status 0"),
    ("patch", {"url": URL, "patch": []}, {"ok", "internal"}, "a result that is not JSON"),
    ("delete", {"url": URL}, {"ok"}, "a result, or an error, that is nothing"),
    ("delete", {"url": URL, "noSuchArgument": True}, {"unsupported"}, "an argument the protocol does not define"),
    ("delete", {"url": URL, "noSuchArgument": None}, {"ok"}, "such an argument that is null, and so absent"),
    ("list_container", {"url": URL}, {"internal"}, "the client's own exception for a bad argument"),
    ("grant_access", {"serviceUrl": URL, "grant": {}}, {"http"}, "an http error with problem details"),
    ("get_access_grant", {"url": URL}, {"ok"}, "a document that holds null"),
    ("move", {"url": URL, "destination": URL}, {"unsupported"}, "an operation the adapter does not list"),
]
# What two of those have to carry, unchanged: a null inside a document is part of it.
PROBLEM = {"type": "about:blank", "title": "Forbidden", "detail": None}
DOCUMENT = {"id": URL, "expires": None, "access": [{"action": None}]}


def wrong_with(line, request_id):
    """What is wrong with a response line, or None, and the response."""
    try:
        response = json.loads(line, parse_constant=lambda name: (_ for _ in ()).throw(ValueError(name)))
    except ValueError as e:
        return f"not JSON ({e}): {line[:200]!r}", None
    if not isinstance(response, dict) or response.get("id") != request_id:
        return f"no response to request {request_id}: {line[:200]!r}", None
    if response.get("ok") is True:
        return (None if isinstance(response.get("result"), dict) else "a result that is not an object"), response
    error = response.get("error")
    if response.get("ok") is not False or not isinstance(error, dict):
        return "neither a result nor an error", response
    status = error.get("status")
    if error.get("kind") not in KINDS or not isinstance(error.get("message"), str):
        return f"an error the protocol does not allow: {error}", response
    if status is None and error["kind"] == "http" or status is not None and not (type(status) is int and 100 <= status <= 599):
        return f"an error without a valid status: {error}", response
    return None, response


def main():
    if len(sys.argv) < 3 or sys.argv[1] != "--":
        print(__doc__)
        return 2
    failures = 0

    def report(name, problem):
        nonlocal failures
        failures += problem is not None
        print(f"[{'failed' if problem else 'passed'}] {name}" + (f": {problem}" if problem else ""), flush=True)

    with tempfile.TemporaryFile() as log:
        adapter = subprocess.Popen(sys.argv[2:], stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=log)
        lines = queue.Queue()

        def pump():
            for line in iter(adapter.stdout.readline, b""):
                lines.put(line)
            lines.put(None)

        threading.Thread(target=pump, daemon=True).start()

        def answer():
            try:
                line = lines.get(timeout=TIMEOUT)
            except queue.Empty:
                raise EOFError(f"no answer within {TIMEOUT} seconds") from None
            if line is None:
                raise EOFError(f"the adapter ended, with status {adapter.wait(TIMEOUT)}")
            return line.decode("utf-8", "replace")

        strays = []
        try:
            hello = answer()
            report("hello", None if hello.startswith('{"hello"') else repr(hello[:200]))
            for number, (op, args, expected, name) in enumerate(REQUESTS, 1):
                request = json.dumps({"id": number, "op": op, "args": args}, ensure_ascii=False)
                try:
                    adapter.stdin.write(request.encode("utf-8") + b"\n")
                    adapter.stdin.flush()
                except OSError as e:
                    raise EOFError(f"the adapter reads no more ({e}), and ended with status {adapter.wait(TIMEOUT)}") from None
                problem, response = wrong_with(answer(), number)
                if problem is None:
                    outcome = "ok" if response["ok"] else response["error"]["kind"]
                    if outcome not in expected:
                        problem = f"answered {json.dumps(response)[:200]}, not {' or '.join(sorted(expected))}"
                    elif op == "read":
                        strays = response["result"].get("strays", [])
                        text = response["result"].get("body", {}).get("text")
                        problem = None if text == ECHO else f"the argument {ECHO!r} came back as {text!r}"
                    elif op == "grant_access":
                        problem = None if response["error"].get("problem") == PROBLEM else f"answered {response['error']}, without {PROBLEM}"
                    elif op == "get_access_grant":
                        document = response["result"].get("document")
                        problem = None if document == DOCUMENT else f"the document {DOCUMENT} came back as {document}"
                report(f"{op}: {name}", problem)
            adapter.stdin.write(b'{"id": 99, "op": "shutdown", "args": {}}\n')
            adapter.stdin.flush()
            report("shutdown", wrong_with(answer(), 99)[0])
            try:
                status = adapter.wait(EXIT)
            except subprocess.TimeoutExpired:
                raise EOFError(f"it did not exit within {EXIT} seconds of shutdown") from None
            rest = lines.get(timeout=TIMEOUT)
            report("exit, though the client is still busy", None if status == 0 and rest is None
                   else f"status {status}, and then on stdout {rest!r}")
        except (EOFError, OSError, subprocess.TimeoutExpired, queue.Empty) as e:
            report("the adapter keeps running", str(e) or type(e).__name__)
        finally:
            if adapter.poll() is None:
                adapter.kill()
                adapter.wait()
        log.seek(0)
        logged = log.read().decode("utf-8", "replace")
    lost = [stray for stray in strays if stray not in logged]
    report(f"what the client prints is in the log ({len(strays)} ways)",
           "the adapter named none" if not strays else f"missing: {lost}" if lost else None)
    if failures:
        print("--- the adapter's stderr\n" + logged[-4000:])
    print(f"{failures} check(s) failed" if failures else "all checks passed")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())

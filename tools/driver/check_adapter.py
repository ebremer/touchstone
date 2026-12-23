"""Checks what an adapter reports when a storage answers badly (driver/PROTOCOL.md section 4.2).

`touchstone driver check` gives an adapter no storage at all, and a client session's storage keeps to the
specification, so neither shows how an adapter names a response its client cannot use. This starts a storage on
the loopback interface that answers with nonsense, stalls, or hangs up, and runs one operation against each
answer. It is for the adapters Touchstone keeps for a client (driver/adapters/); any other can be checked too.

    python tools/driver/check_adapter.py -- node driver/adapters/sai/adapter.mjs

An operation the adapter does not list is skipped. It prints one line per check, and exits with 1 when one fails.
"""
import http.server
import json
import queue
import subprocess
import sys
import tempfile
import threading

WAIT = 30
LWS = 'application/ld+json; profile="https://www.w3.org/ns/lws/v1"'
STORAGE_REL = "https://www.w3.org/ns/lws#storage"


class Storage(http.server.BaseHTTPRequestHandler):
    """A storage whose every path is one bad answer."""

    protocol_version = "HTTP/1.1"
    stop = threading.Event()

    def log_message(self, *args):
        pass

    def answer(self, status, body=b"", content_type=None, **headers):
        self.send_response(status)
        if content_type:
            self.send_header("Content-Type", content_type)
        for name, value in headers.items():
            self.send_header(name.replace("_", "-"), value)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        if self.command != "HEAD":
            self.wfile.write(body)

    def do_GET(self):
        length = int(self.headers.get("Content-Length") or 0)
        self.rfile.read(length)
        path = self.path
        if path.startswith("/names/"):  # a resource of the storage that /<rest> describes
            self.answer(200, b"x", "text/plain", Link=f'</{path[7:]}>; rel="{STORAGE_REL}", </{path[7:]}>; rel="linkset"')
        elif path == "/not-json" or path == "/not-json/":
            self.answer(200, b"<html>not JSON</html>", LWS)
        elif path == "/no-linkset":
            self.answer(200, b'{"links": []}', "application/linkset+json")
        elif path == "/linkset-not-json":
            self.answer(200, b"<html>not JSON</html>", "application/linkset+json")
        elif path == "/no-endpoint":
            root = f"http://{self.headers['Host']}/root/"
            description = {
                "@context": ["https://www.w3.org/ns/cid/v1", "https://www.w3.org/ns/lws/v1"],
                "id": f"http://{self.headers['Host']}/no-endpoint",
                "type": "Storage",
                "service": [
                    {"id": "#root", "type": "StorageRoot", "serviceEndpoint": root},
                    {"id": "#planned", "type": "https://vendor.example/ns#Planned"},
                ],
            }
            asked = self.headers.get("Accept") or ""
            self.answer(200, json.dumps(description).encode(), "application/lws+cid" if "lws+cid" in asked else "application/cid")
        elif path == "/no-location/":
            self.answer(201)
        elif path == "/missing":
            self.answer(404)
        elif path in ("/stalls", "/hangs-up"):
            self.send_response(200)
            self.send_header("Content-Type", "text/plain")
            self.send_header("Content-Length", "1000")
            self.end_headers()
            if self.command != "HEAD":
                self.wfile.write(b"some of it")
                self.wfile.flush()
                if path == "/stalls":
                    self.stop.wait(WAIT)
            self.close_connection = True
        else:
            self.answer(404)

    do_HEAD = do_POST = do_PUT = do_PATCH = do_DELETE = do_GET


def grant(base):
    """An access request in the form of the drafts since 15 December 2026: each policy has permissions."""
    return {
        "@context": ["https://www.w3.org/ns/lws/v1", "https://www.w3.org/ns/lws/odrl/v1"],
        "type": ["AccessRequest"],
        "storage": base + "/",
        "access": [{"type": ["Request"], "profile": "https://www.w3.org/TR/lws10-odrl-profile/",
                    "permission": [{"action": ["read"], "assignee": base + "/bob", "target": base + "/root/"}]}],
    }


def services_have_endpoints(result):
    wrong = [s for s in result["services"] if not isinstance(s.get("serviceEndpoint"), str) or not isinstance(s.get("types"), list)]
    return f"services the schema refuses: {wrong}" if wrong else None


def checks(base, closed):
    """(what the storage does, op, args, the outcomes allowed, a further check of the result)"""
    return [
        ("a 404", "head", {"url": base + "/missing"}, {"http 404"}, None),
        ("a storage description that is not JSON", "discover_storage", {"url": base + "/names/not-json"}, {"protocol"}, None),
        ("a service without a serviceEndpoint", "discover_storage", {"url": base + "/names/no-endpoint"}, {"ok"}, services_have_endpoints),
        ("a listing that is not JSON", "list_container", {"url": base + "/not-json/"}, {"protocol"}, None),
        ("a linkset that is not JSON", "read_linkset", {"url": base + "/names/linkset-not-json"}, {"protocol"}, None),
        ("a linkset without a linkset member", "read_linkset", {"url": base + "/names/no-linkset"}, {"protocol"}, None),
        ("a 201 without a Location", "create", {"container": base + "/no-location/", "body": {"text": "x"}, "contentType": "text/plain"},
         {"protocol"}, None),
        ("a body that stalls", "read", {"url": base + "/stalls"}, {"transport"}, None),
        ("a body that ends early", "read", {"url": base + "/hangs-up"}, {"transport"}, None),
        ("no server", "read", {"url": closed + "/x"}, {"transport"}, None),
        # The adapter's client writes such a document, or the adapter says that it cannot: the argument is not malformed.
        ("an access request whose policy has permissions", "request_access", {"serviceUrl": base + "/no-location/", "request": grant(base)},
         {"unsupported", "protocol"}, None),
    ]


def main():
    if len(sys.argv) < 3 or sys.argv[1] != "--":
        print(__doc__)
        return 2
    server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Storage)
    server.daemon_threads = True
    threading.Thread(target=server.serve_forever, daemon=True).start()
    base = f"http://127.0.0.1:{server.server_address[1]}"
    free = http.server.HTTPServer(("127.0.0.1", 0), Storage)
    closed = f"http://127.0.0.1:{free.server_address[1]}"
    free.server_close()
    failures = 0
    with tempfile.TemporaryFile() as log:
        adapter = subprocess.Popen(sys.argv[2:], stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=log)
        lines = queue.Queue()
        threading.Thread(target=lambda: [lines.put(line) for line in adapter.stdout] and None or lines.put(None), daemon=True).start()

        def ask(number, op, args):
            adapter.stdin.write(json.dumps({"id": number, "op": op, "args": args}).encode() + b"\n")
            adapter.stdin.flush()
            line = lines.get(timeout=WAIT)
            if line is None:
                raise EOFError(f"the adapter ended, with status {adapter.wait(WAIT)}")
            return json.loads(line)

        try:
            listed = set(json.loads(lines.get(timeout=WAIT))["hello"]["operations"])
            configured = ask(1, "configure", {"auth": {"type": "none"}, "timeoutSeconds": 2})
            if not configured["ok"]:
                raise EOFError(f"configure answered {configured}")
            for number, (name, op, args, allowed, further) in enumerate(checks(base, closed), 2):
                if op not in listed:
                    print(f"[skipped] {op}, {name}: not listed", flush=True)
                    continue
                answer = ask(number, op, args)
                error = answer.get("error") or {}
                outcome = "ok" if answer["ok"] else error["kind"] + (f" {error['status']}" if error["kind"] == "http" else "")
                problem = None if outcome in allowed else f"answered {json.dumps(answer)[:300]}, not {' or '.join(sorted(allowed))}"
                if problem is None and further:
                    problem = further(answer["result"])
                failures += problem is not None
                print(f"[{'failed' if problem else 'passed'}] {op}, {name}: {problem or outcome}", flush=True)
        except (EOFError, OSError, queue.Empty) as e:
            failures += 1
            print(f"[failed] the adapter keeps running: {e or type(e).__name__}")
        finally:
            Storage.stop.set()
            adapter.kill()
            adapter.wait()
        log.seek(0)
        logged = log.read().decode("utf-8", "replace")
    if failures:
        print("--- the adapter's stderr\n" + logged[-4000:])
    print(f"{failures} check(s) failed" if failures else "all checks passed")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())

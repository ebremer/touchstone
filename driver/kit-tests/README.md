# Failing clients for the starter kits

Each directory here replaces the stub of the kit of its name in [`driver/kits/`](../kits) with an
adapter whose client does what clients do wrong. The kit's runner has to outlive it, and keep to
[the protocol](../PROTOCOL.md): `tools/driver/check_runner.py` sends the requests and checks the
answers. The kits' CI job runs it for every kit. These are tests of the kits, not starting points:
copy a kit, never one of these.

| Operation | What the client does | The answer |
|---|---|---|
| `read` | prints to stdout, in every way the kit says it can take | the result, with `accept` back unchanged; what was printed is in the log |
| `search` | fails where no operation awaits it, or ends the program, where the language can | a result, or `internal` |
| `head` | throws what is no ordinary exception: an `Error`, a `CancelledError`, a panic | `internal` |
| `create` | reports an error of a kind the protocol does not have | `internal` |
| `update` | reports `http` with status 0, as for a request that got no response | `internal` |
| `patch` | returns a result that JSON cannot say, such as NaN | `internal`, or the result without it |
| `delete` | returns nothing, or in Go an error that is a nil pointer | `{}` |

To run one, build the kit with its stub replaced, and check it:

```sh
cp -r driver/kits/go /tmp/kit && cp -r driver/kit-tests/go/. /tmp/kit
(cd /tmp/kit && go build -o lws-driver-adapter ./cmd/stub)
python3 tools/driver/check_runner.py -- /tmp/kit/lws-driver-adapter
```

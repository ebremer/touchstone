package lwsdriver

import (
	"bufio"
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"log"
	"os"
	"runtime/debug"
	"slices"
)

// Protocol is the protocol Serve speaks.
const Protocol = "touchstone-driver/1"

// logger writes to stderr: stdout carries protocol lines only.
var logger = log.New(os.Stderr, "lwsdriver: ", log.LstdFlags)

// operation is one operation of the protocol: how Serve calls it.
type operation struct {
	name string
	call func(Adapter, Args) (Result, error)
}

// operations are every operation of section 5 but shutdown, with the method each calls.
var operations = []operation{
	{"configure", Adapter.Configure},
	{"discover_storage", Adapter.DiscoverStorage},
	{"head", Adapter.Head},
	{"read", Adapter.Read},
	{"list_container", Adapter.ListContainer},
	{"create", Adapter.Create},
	{"create_container", Adapter.CreateContainer},
	{"update", Adapter.Update},
	{"patch", Adapter.Patch},
	{"delete", Adapter.Delete},
	{"read_linkset", Adapter.ReadLinkset},
	{"update_linkset", Adapter.UpdateLinkset},
	{"patch_linkset", Adapter.PatchLinkset},
	{"move", Adapter.Move},
	{"request_access", Adapter.RequestAccess},
	{"get_access_request", Adapter.GetAccessRequest},
	{"list_access_requests", Adapter.ListAccessRequests},
	{"cancel_access_request", Adapter.CancelAccessRequest},
	{"grant_access", Adapter.GrantAccess},
	{"get_access_grant", Adapter.GetAccessGrant},
	{"list_access_grants", Adapter.ListAccessGrants},
	{"revoke_access_grant", Adapter.RevokeAccessGrant},
	{"subscribe", Adapter.Subscribe},
	{"list_subscriptions", Adapter.ListSubscriptions},
	{"get_subscription", Adapter.GetSubscription},
	{"unsubscribe", Adapter.Unsubscribe},
	{"verify_notification", Adapter.VerifyNotification},
	{"list_types", Adapter.ListTypes},
	{"search", Adapter.Search},
}

// arguments are the arguments of each operation. An argument it lacks is unsupported (section 8), unless
// it is null, which is absent (section 4).
var arguments = map[string][]string{
	"configure":             {"auth", "userAgent", "timeoutSeconds"},
	"discover_storage":      {"url"},
	"head":                  {"url"},
	"read":                  {"url", "accept", "ifNoneMatch", "rangeStart", "rangeEnd"},
	"list_container":        {"url", "limit"},
	"create":                {"container", "body", "contentType", "slug", "types", "links"},
	"create_container":      {"parent", "slug"},
	"update":                {"url", "body", "contentType", "ifMatch", "ifNoneMatch", "links"},
	"patch":                 {"url", "patch", "ifMatch"},
	"delete":                {"url", "recursive", "ifMatch"},
	"read_linkset":          {"url"},
	"update_linkset":        {"linksetUrl", "linkset", "ifMatch"},
	"patch_linkset":         {"linksetUrl", "patch", "ifMatch"},
	"move":                  {"url", "destination", "ifMatch"},
	"request_access":        {"serviceUrl", "request"},
	"get_access_request":    {"url"},
	"list_access_requests":  {"serviceUrl", "limit"},
	"cancel_access_request": {"url"},
	"grant_access":          {"serviceUrl", "grant"},
	"get_access_grant":      {"url"},
	"list_access_grants":    {"serviceUrl", "limit"},
	"revoke_access_grant":   {"url"},
	"subscribe":             {"serviceUrl", "topics", "inbox", "expires"},
	"list_subscriptions":    {"serviceUrl", "limit"},
	"get_subscription":      {"url"},
	"unsubscribe":           {"url"},
	"verify_notification":   {"method", "url", "headers", "bodyBase64", "trustedStorages"},
	"list_types":            {"serviceUrl", "limit"},
	"search":                {"serviceUrl", "query", "limit"},
}

type helloJSON struct {
	Hello struct {
		Protocol   string     `json:"protocol"`
		Client     ClientInfo `json:"client"`
		Language   string     `json:"language"`
		Auth       []string   `json:"auth"`
		Operations []string   `json:"operations"`
	} `json:"hello"`
}

type okJSON struct {
	ID     json.RawMessage `json:"id"`
	OK     bool            `json:"ok"`
	Result Result          `json:"result"`
}

type failedJSON struct {
	ID    json.RawMessage `json:"id"`
	OK    bool            `json:"ok"`
	Error errorJSON       `json:"error"`
}

type errorJSON struct {
	Kind    string         `json:"kind"`
	Status  int            `json:"status,omitempty"`
	Message string         `json:"message"`
	Problem map[string]any `json:"problem,omitempty"`
}

// ServeStdio serves the driver on stdin and stdout, until end of input or shutdown: call it from
// main.
//
//	func main() {
//		if err := lwsdriver.ServeStdio(&MyAdapter{}); err != nil {
//			log.Fatal(err)
//		}
//	}
//
// stdout carries protocol lines only: log to stderr. From here on os.Stdout is stderr, for a package
// that took it before too, such as one with a log.New(os.Stdout, ...) of its own, so that whatever the
// adapter or its client prints goes to the log. C code called through cgo still writes to stdout.
func ServeStdio(adapter Adapter) error {
	protocol := *os.Stdout
	*os.Stdout = *os.Stderr // the file itself, not the variable: every copy of the pointer follows
	return Serve(adapter, os.Stdin, &protocol)
}

// Serve is the protocol, so that your adapter is only your client (driver/PROTOCOL.md sections 2
// and 3): it writes the hello, reads one request a line from in, calls the Adapter method of its
// operation, and writes one response a line to out, until end of input or shutdown. It returns an
// error only when in or out broke.
//
// Copy it as it is: it follows touchstone-driver/1, and nothing in it is particular to a client.
func Serve(adapter Adapter, in io.Reader, out io.Writer) error {
	w := bufio.NewWriter(out)
	implemented := implementedBy(adapter)
	if err := write(w, hello(adapter, implemented)); err != nil {
		return err
	}
	r := bufio.NewReader(in) // ReadBytes takes a line of any length
	for {
		line, readErr := r.ReadBytes('\n')
		if line = bytes.TrimSpace(line); len(line) > 0 {
			response, shutdown := respond(adapter, implemented, line)
			if err := write(w, response); err != nil {
				return err
			}
			if shutdown {
				return nil
			}
		}
		if readErr == io.EOF {
			return nil
		}
		if readErr != nil {
			return readErr
		}
	}
}

// implementedBy is what Operations names, and configure.
func implementedBy(adapter Adapter) map[string]bool {
	known := map[string]bool{"shutdown": true}
	for _, op := range operations {
		known[op.name] = true
	}
	implemented := map[string]bool{"configure": true}
	for _, name := range adapter.Operations() {
		if !known[name] {
			logger.Printf("Operations names %q, which is not an operation of %s", name, Protocol)
			continue
		}
		implemented[name] = true
	}
	return implemented
}

// hello is the client, its authentication, and every operation the adapter implements.
func hello(adapter Adapter, implemented map[string]bool) []byte {
	var h helloJSON
	h.Hello.Protocol = Protocol
	h.Hello.Client = adapter.Client()
	h.Hello.Language = "go"
	h.Hello.Auth = []string{}
	seen := map[string]bool{}
	for _, kind := range adapter.Auth() {
		if !seen[kind] {
			seen[kind] = true
			h.Hello.Auth = append(h.Hello.Auth, kind)
		}
	}
	h.Hello.Operations = []string{}
	for _, op := range operations {
		if implemented[op.name] {
			h.Hello.Operations = append(h.Hello.Operations, op.name)
		}
	}
	line, err := encode(h)
	if err != nil {
		panic(err) // strings only: it cannot fail
	}
	return line
}

// respond answers one request line, and says whether it was shutdown.
func respond(adapter Adapter, implemented map[string]bool, line []byte) ([]byte, bool) {
	var request map[string]json.RawMessage
	if err := json.Unmarshal(line, &request); err != nil || request == nil {
		return failed(nil, InvalidArgumentsError("a request is a JSON object")), false
	}
	id := request["id"]
	var name string
	_ = json.Unmarshal(request["op"], &name)
	if name == "shutdown" {
		return answered(id, name, Result{}), true
	}
	args := Args{}
	if raw, ok := request["args"]; ok {
		var given Args
		if json.Unmarshal(raw, &given) == nil && given != nil {
			args = given
		}
	}
	for _, op := range operations {
		if op.name == name && implemented[name] {
			if unknown := unknownArgument(name, args); unknown != "" {
				return failed(id, UnsupportedError("the argument "+unknown+" of "+name)), false
			}
			result, err := call(op, adapter, args)
			if err != nil {
				return failed(id, err), false
			}
			return answered(id, name, result), false
		}
	}
	if name == "" {
		name = "an operation without a name"
	}
	return failed(id, UnsupportedError(name)), false
}

// unknownArgument is an argument this version of the protocol does not define, to be refused rather than
// ignored in silence, or "".
func unknownArgument(op string, args Args) string {
	for name, value := range args {
		if value != nil && !slices.Contains(arguments[op], name) {
			return name
		}
	}
	return ""
}

// call runs an operation, turning a panic, and any error that is not an *Error, into internal: a bug
// in the adapter or the client, reported so that the adapter keeps running.
func call(op operation, adapter Adapter, args Args) (result Result, err *Error) {
	defer func() {
		if r := recover(); r != nil {
			logger.Printf("%s: panic: %v\n%s", op.name, r, debug.Stack())
			err = &Error{Kind: KindInternal, Message: fmt.Sprintf("panic: %v", r)}
		}
	}()
	result, failure := op.call(adapter, args)
	if failure == nil {
		return result, nil
	}
	if e, ok := failure.(*Error); ok && e == nil {
		return result, nil // a nil *Error, returned as an error, is not nil to Go: it means none
	}
	if errors.As(failure, &err) && err != nil {
		return nil, err
	}
	logger.Printf("%s: %v", op.name, failure)
	return nil, &Error{Kind: KindInternal, Message: failure.Error()}
}

func answered(id json.RawMessage, name string, result Result) []byte {
	if result == nil {
		result = Result{}
	}
	line, err := encode(okJSON{ID: id, OK: true, Result: result})
	if err != nil {
		logger.Printf("%s: the result is not JSON: %v", name, err)
		return failed(id, &Error{Kind: KindInternal, Message: "the result is not JSON: " + err.Error()})
	}
	return line
}

// kinds are the error kinds of section 4.2.
var kinds = map[string]bool{
	KindHTTP: true, KindAuthentication: true, KindProtocol: true, KindVerification: true,
	KindTransport: true, KindInvalidArguments: true, KindUnsupported: true, KindInternal: true,
}

// allowed is an error the protocol allows. One of an unknown kind, or with a status that is not an
// HTTP status, is a bug in the adapter, and the driver would call the adapter broken for it: it
// becomes internal.
func allowed(e *Error) *Error {
	var wrong string
	switch {
	case !kinds[e.Kind]:
		wrong = fmt.Sprintf("%q is not an error kind of %s", e.Kind, Protocol)
	case e.Status == 0 && e.Kind == KindHTTP:
		wrong = "an http error has a status"
	case e.Status != 0 && (e.Status < 100 || e.Status > 599):
		wrong = fmt.Sprintf("%d is not an HTTP status", e.Status)
	default:
		return e
	}
	logger.Printf("%s: %s", wrong, e.Message)
	return &Error{Kind: KindInternal, Message: wrong + ": " + e.Message}
}

func failed(id json.RawMessage, e *Error) []byte {
	e = allowed(e)
	message := e.Message
	if message == "" {
		message = e.Kind
	}
	said := errorJSON{Kind: e.Kind, Status: e.Status, Message: message, Problem: e.Problem}
	line, err := encode(failedJSON{ID: id, OK: false, Error: said})
	if err != nil {
		logger.Printf("the problem details are not JSON: %v", err)
		said.Problem = nil
		line, _ = encode(failedJSON{ID: id, OK: false, Error: said})
	}
	return line
}

// encode is one line of JSON, ending in "\n" (the encoder escapes newlines inside strings).
func encode(v any) ([]byte, error) {
	var b bytes.Buffer
	enc := json.NewEncoder(&b)
	enc.SetEscapeHTML(false)
	if err := enc.Encode(v); err != nil {
		return nil, err
	}
	return b.Bytes(), nil
}

// write writes one line and flushes it.
func write(w *bufio.Writer, line []byte) error {
	if _, err := w.Write(line); err != nil {
		return err
	}
	return w.Flush()
}

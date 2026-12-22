// Command stub is a client that fails in every way the runner has to outlive
// (driver/kit-tests/README.md).
package main

import (
	"fmt"
	"log"
	"math"
	"os"

	"example.com/lwsdriver"
)

// What a package does that logs to stdout: it takes os.Stdout before main runs.
var clientLog = log.New(os.Stdout, "", 0)

type StubAdapter struct {
	lwsdriver.Unsupported
}

func (a *StubAdapter) Client() lwsdriver.ClientInfo {
	return lwsdriver.ClientInfo{Name: "A failing client (Go)", Version: "0.0.0"}
}

func (a *StubAdapter) Auth() []string { return []string{"none"} }

func (a *StubAdapter) Operations() []string {
	return []string{"read", "search", "head", "create", "update", "patch", "delete"}
}

func (a *StubAdapter) Configure(lwsdriver.Args) (lwsdriver.Result, error) { return nil, nil }

func (a *StubAdapter) Read(args lwsdriver.Args) (lwsdriver.Result, error) {
	fmt.Println("stray println")
	clientLog.Print("stray logger")
	return lwsdriver.Result{
		"metadata":    map[string]any{"url": args["url"], "status": 200},
		"notModified": false,
		"body":        map[string]any{"text": args["accept"]},
		"strays":      []string{"stray println", "stray logger"},
	}, nil
}

func (a *StubAdapter) Search(lwsdriver.Args) (lwsdriver.Result, error) {
	return nil, fmt.Errorf("searching: %w", os.ErrDeadlineExceeded)
}

func (a *StubAdapter) Head(lwsdriver.Args) (lwsdriver.Result, error) {
	var none map[string]int
	none["a nil map"] = 1
	return nil, nil
}

func (a *StubAdapter) Create(lwsdriver.Args) (lwsdriver.Result, error) {
	return nil, lwsdriver.NewError("NotFoundError", 404, "the client's own name for it")
}

func (a *StubAdapter) Update(lwsdriver.Args) (lwsdriver.Result, error) {
	return nil, lwsdriver.HTTPError(0, "no response")
}

func (a *StubAdapter) Patch(lwsdriver.Args) (lwsdriver.Result, error) {
	return lwsdriver.Result{"size": math.NaN()}, nil
}

// remove succeeds: its *Error is nil.
func remove() (lwsdriver.Result, *lwsdriver.Error) { return lwsdriver.Result{}, nil }

func (a *StubAdapter) Delete(lwsdriver.Args) (lwsdriver.Result, error) {
	result, err := remove()
	return result, err // an error that is not nil, holding a nil *Error
}

func main() {
	if err := lwsdriver.ServeStdio(&StubAdapter{}); err != nil {
		log.Fatal(err)
	}
}

# Alignment with other LWS test efforts

What Touchstone has taken from other LWS test suites, what it has not, and why. Each section
names the snapshot it compares. Decisions are recorded in `DECISIONS.md`; this file collects
them in one place.

## LWS.net, branch `langsamu/abstract-dsl` (step templates)

**Compared:** lws-contrib/LWS.net, branch `langsamu/abstract-dsl`, head `8dada4b` (16 commits of
15 November 2026), chiefly `Suite/Model/Resources/templates.ttl`, `Suite/Model/TemplateExpander.cs`
and `Suite/Model/Resources/vocabulary.ttl`. First compared on 2026-12-01 (D-0116) and checked
again on 2026-12-07. The branch has no pull request, its head has not changed since 15 November,
and LWS.net's `main` has no templates. Its templates still name `application/lws+json` and
`application/lws+cid`, which the drafts of 23 November renamed.

**The model there:** a `:StepTemplate` declares parameters (a name, `:required`, `:default`) and
an `:expansion`, a step with placeholders (`urn:lws:param:` IRIs or `[ :param "…" ]` nodes). A step
becomes an instance by having the template as its type and giving `:argument`s. On loading, an
expander copies each expansion into the graph and removes the templates and arguments. Steps
are requests plus extractors, and each test case ends in one assertion.

**Status:** *Accepted* has been taken into the format. *Not adopted (D-0116)* was decided in
D-0116. *Not adopted (assessment)* is the reasoning of 2026-12-07, not yet reviewed by Erich.
*Already equivalent* needed nothing. *Open* waits on Erich.

| Item | Status | Touchstone today | Why |
|---|---|---|---|
| A media type written in one place (as `:ReadContainer`'s Accept is) | **Accepted** (D-0116, format 0.18.0, commit `3b258ba`) | `${media.lws}`, `${media.storageDescription}`, `${media.typeQuery}` in `accept`, `contentType` and `rdfIsomorphicWith`; one table in `definitions/EXECUTION.md` section 3 and in `MediaTypes.java`; lint rule 15 refuses the types written out | The drafts of 23 November renamed two media types, and following them rewrote about 260 lines across 20 definition files (D-0115). A rename is now one row and one constant. Only media types the LWS drafts define are named; registered ones (`application/json`, `text/turtle`, …) stay written out. D-0116's four review points are still open. |
| User-defined step templates (`:StepTemplate`, `:expansion`, instances typed by the template) | Not adopted (D-0116) | Typed request fields: `accept`, `contentType`, `ifMatch`, `body`, with `otherHeaders` for the rest | They make tests longer, not shorter: one template call there takes about 20 lines; the same step here takes 9, its expectation included. The typed fields already abbreviate what a template would. |
| Parameters (`:parameterName`, `:required`, `:default`) | Not adopted (D-0116) | Captures and engine variables, checked by the schema and the lint | Parameters are untyped, so a schema cannot check a call; a mistake surfaces only when the template is expanded. |
| Expansion by rewriting the graph | Not adopted (D-0116) | Definitions run as written | The expander deletes the templates and the arguments it consumed, so what runs is not what was written, and a report cannot point back at the line that failed. |
| Templates loaded for every document | Not adopted (D-0116) | Not applicable | A document does not name the templates it uses, so every template reaches every document. |
| `CreateContainer`, `CreateResource` | Not adopted (D-0116) | `prereqs.hierarchy` (`container:`, `dataResource:`) and the per-test `${test.container}` the engine creates | Setup is declared, not written as steps. |
| `ReadStorageDescription` | Not adopted (D-0116) | `${storage}` and `${service.<Type>}`, resolved by the engine | The engine reads the storage description itself; a test that needs a service names its variable, and is inapplicable when the storage lacks it. |
| `PutResourceIfMatch`, `PatchResourceIfMatch`, `DeleteResourceIfMatch` | Not adopted (assessment) | The request's `ifMatch:` field; `ifMatch: current` has the engine fetch the tag first | One field does what each template does. |
| `DeleteResource`, `PatchResource` | Not adopted (assessment) | A plain step of 3 to 5 lines | Nothing to abbreviate. |
| `ReadContainer`, `ReadLinkset` | Not adopted (assessment); the media-type idea in `ReadContainer` was accepted (first row) | A step with `accept:` and a `json:` pointer expectation that captures | Already as short as a template call. |
| Steps without expectations, and one assertion at the end of a test case | Not adopted (assessment) | Expectations on each step; the first failing one ends the test and is named; `precondition: true` makes the outcome inapplicable instead of failed | Reports name the step and expectation that failed, and a server without an optional feature is reported inapplicable, not failed. Their vocabulary has no precondition. The broken-twins self-test depends on telling those outcomes apart. |
| An expression language (`:single`, `:count`, `:resolve`, `:form`, `:greaterThan`) | Not adopted (assessment) | `${…}` templates and typed expectations: JSON pointer `some`, `equalsIri`, `minimum`/`maximum`/`minus` (0.19.0), and others | The typed expectations already cover what those expressions are used for. |
| Request headers as key/value pairs | Not adopted (assessment) | Typed request fields, with `otherHeaders` for headers they do not name | Typed fields are what let the schema and the lint check a test, and what make `ifMatch: current` and the media variables possible. |
| Turtle as the authoring format | Not adopted (settled, D-0047) | YAML-LD, exported to lws-test-suite's JSON-LD | Both are RDF; neither can say what the other cannot. The format follows lws-test-suite's. |
| Manifests that include manifests (`:include`) | Already equivalent | `include`, visited depth-first (`definitions/EXECUTION.md` section 2) | The same idea; nothing to take. |
| Reuse of repeated steps (the problem templates solve) | **Open** (not drafted) | 274 of 820 server steps repeat another word for word; the largest groups are 89 storage-description probes ("the storage offers service X, otherwise this test does not apply", about 1,230 lines) and 31 authorization-server metadata probes (about 440 lines) | Templates would shorten those steps but keep them as steps. A declared prerequisite, for example `prereqs.advertises: {service: [TypeSearchService], capability: [MoveResource]}`, checked against the storage description the engine already reads for `${service.*}`, would make each probe one line. `requires` cannot do it: it lists capabilities a target declares in `targets.yaml`, not what a server advertises. It would be a format change (0.20.0) and a decision of its own. Counts measured on 2026-12-07 by re-serialising the YAML, so approximate. |

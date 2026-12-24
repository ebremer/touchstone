package com.ebremer.touchstone.core.engine;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import com.ebremer.touchstone.core.definitions.StepDefinition;
import com.ebremer.touchstone.core.definitions.TestDefinition;
import com.ebremer.touchstone.core.engine.Http.Req;
import com.ebremer.touchstone.core.engine.Http.Resp;
import com.ebremer.touchstone.core.results.AssertionResult;
import com.ebremer.touchstone.core.results.Outcome;
import com.ebremer.touchstone.core.results.StepResult;
import com.ebremer.touchstone.core.results.TestResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs one test (EXECUTION.md section 4.2): capabilities, its own container, prerequisites,
 * steps in order, then cleanup whatever happened. The first failing expectation ends the test;
 * in a precondition step it makes the test inapplicable rather than failed.
 */
final class TestExecution {

    private static final Logger LOG = LoggerFactory.getLogger(TestExecution.class);
    private static final List<String> ACTIONS = List.of("read", "modify", "create", "delete");

    /** A location to DELETE at test end, who created it, and the URL the request that created it went to. */
    private record Cleanup(URI uri, String identity, URI from) {
    }

    private final RunSession run;
    private final TestDefinition test;
    private final Scope scope;
    private final List<StepResult> steps = new ArrayList<>();
    private final Deque<Cleanup> cleanups = new ArrayDeque<>();
    private URI container;
    private Outcome outcome = Outcome.PASSED;
    private String reason;
    /** The thread the test runs on, until it only has to clean up; guarded by this. */
    private Thread running;
    private boolean cleaningUp;
    private String stopped;

    TestExecution(RunSession run, TestDefinition test) {
        this.run = run;
        this.test = test;
        this.scope = new Scope(run, test);
    }

    TestResult execute() {
        try (RunTracing.Traced span = run.tracing().test(test)) {
            TestResult result = runTest();
            span.result(result);
            return result;
        }
    }

    /**
     * Ends the test at its next request or wait (section 4.1), unless it is over and cleaning up: that is
     * left to finish, and so is the clean-up of the test ended here. May be called from any thread, at any time.
     */
    synchronized void stop(String why) {
        if (cleaningUp || stopped != null) {
            return;
        }
        stopped = why;
        if (running != null) {
            running.interrupt();
        }
    }

    /** False when the test was stopped before it began. */
    private synchronized boolean begin() {
        running = Thread.currentThread();
        return stopped == null;
    }

    /** From here on the test is not interrupted; true when it was stopped before. */
    private synchronized boolean stoppedBeforeCleanup() {
        cleaningUp = true;
        if (stopped == null) {
            return false;
        }
        Thread.interrupted();
        return true;
    }

    private TestResult runTest() {
        long start = System.nanoTime();
        Set<String> missing = run.missingCapabilities(test);
        if (!missing.isEmpty()) {
            return result(Outcome.INAPPLICABLE, "the target does not declare " + String.join(", ", missing), start);
        }
        boolean stoppedEarly = false;
        try {
            if (begin() && traced("set up", this::setUp)) {
                for (StepDefinition step : test.steps()) {
                    if (!traced(step.label(), () -> step(step))) {
                        break;
                    }
                }
            }
        } catch (Unresolvable e) {
            outcome = e.outcome();
            reason = e.getMessage();
        } catch (RuntimeException | Error e) {
            // An Error too, such as a StackOverflowError: what one server answer does to the engine
            // must cost the test that met it, never the run and the results of every other test.
            engineFailed(e);
        } finally {
            stoppedEarly = stoppedBeforeCleanup();
            try {
                cleanup();
            } catch (RuntimeException | Error e) {
                LOG.warn("test {}: cleaning up ended with an engine error", test.id(), e);
            }
        }
        // Whatever an interrupted test came to is not its verdict.
        return stoppedEarly
                ? result(Outcome.CANT_TELL, "the run was stopped before this test had ended: " + stopped, start)
                : result(outcome, reason, start);
    }

    private void engineFailed(Throwable e) {
        end(Outcome.CANT_TELL, "the engine failed: " + e);
        LOG.warn("test {} ended with an engine error", test.id(), e);
    }

    /** Runs part of the test in a span of its own, which says what came of it; false when the test ends with it. */
    private boolean traced(String name, BooleanSupplier part) {
        try (RunTracing.Traced span = run.tracing().step(name)) {
            int before = steps.size();
            try {
                boolean goOn = part.getAsBoolean();
                span.result(goOn ? null : outcome, reason, steps.subList(before, steps.size()));
                return goOn;
            } catch (Unresolvable e) {
                span.result(e.outcome(), e.getMessage(), steps.subList(before, steps.size()));
                throw e;
            } catch (RuntimeException | Error e) {
                span.failed(e);
                throw e;
            }
        }
    }

    /** The test's own container, what it needs advertised, and its prerequisites; false when the test ends here. */
    private boolean setUp() {
        RunSession.Created created = run.createContainer(run.runRoot(), test.name(), scope);
        if (created.uri() == null) {
            steps.add(new StepResult("create the test container", created.trace(), List.of(), created.failure()));
            end(Outcome.CANT_TELL, "cannot create the test container: " + created.failure());
            return false;
        }
        container = created.uri();
        scope.bind("test.container", container.toString());
        if (test.prereqs() != null && test.prereqs().has("advertises")) {
            // 4.3: checked before anything is created for the test, so a test that does not
            // apply leaves nothing behind but its container, and sends nothing a setup step
            // would need the advertised service for.
            String unadvertised = RunSession.unadvertised(test.prereqs().get("advertises"),
                    run.advertisedDescription(scope));
            if (unadvertised != null) {
                end(Outcome.INAPPLICABLE, unadvertised);
                return false;
            }
        }
        return test.prereqs() == null || prerequisites();
    }

    private TestResult result(Outcome o, String why, long start) {
        long millis = (System.nanoTime() - start) / 1_000_000;
        return new TestResult(test.id(), test.label(), test.level(), test.requirements(), o, List.copyOf(steps),
                millis, o == Outcome.PASSED || o == Outcome.FAILED ? null : why);
    }

    // ------------------------------------------------------------------ prerequisites (4.3)

    /** Realises {@code prereqs.hierarchy} as alice; false when the test ends here. */
    private boolean prerequisites() {
        for (JsonNode entry : test.prereqs().path("hierarchy")) {
            boolean isContainer = entry.has("container");
            String variable = entry.path(isContainer ? "container" : "dataResource").asText();
            String parent = entry.has("in") ? scope.bound(entry.get("in").asText()) : container.toString();
            if (entry.path("absent").asBoolean(false)) {
                scope.bind(variable, parent + "touchstone-absent-" + UUID.randomUUID() + (isContainer ? "/" : ""));
                continue;
            }
            URI uri = create(entry, variable, isContainer, URI.create(parent));
            if (uri == null) {
                return false;
            }
            scope.bind(variable, uri.toString());
            if (entry.has("authorization") && !grant(entry.get("authorization"), variable, uri)) {
                return false;
            }
        }
        return true;
    }

    private URI create(JsonNode entry, String variable, boolean isContainer, URI parent) {
        String label = "prerequisite: create " + variable;
        if (isContainer) {
            RunSession.Created created = run.createContainer(parent, variable, scope);
            if (created.uri() == null) {
                steps.add(new StepResult(label, created.trace(), List.of(), created.failure()));
                end(Outcome.CANT_TELL, label + ": " + created.failure());
            }
            return created.uri();
        }
        List<Map.Entry<String, String>> headers = new ArrayList<>();
        headers.add(Http.header("Content-Type", Templates.expand(entry.path("contentType").asText(), scope)));
        if (entry.has("linkHeaders")) {
            List<String[]> links = new ArrayList<>();
            for (JsonNode l : entry.get("linkHeaders")) {
                String type = l.path("mediaType").isMissingNode() ? null : l.path("mediaType").asText();
                links.add(new String[] {Templates.expand(l.path("href").asText(), scope), l.path("rel").asText(), type});
            }
            headers.add(Http.header("Link", LinkValues.serialize(links)));
        }
        byte[] body;
        String text;
        if (entry.has("bodyURL")) {
            body = Requests.fixture(test.directory(), entry.get("bodyURL").asText());
            text = new String(body, StandardCharsets.UTF_8);
        } else if (entry.has("bodyJSON")) {
            text = Templates.expandJson(entry.get("bodyJSON"), scope).toString();
            body = text.getBytes(StandardCharsets.UTF_8);
        } else {
            text = Templates.expand(entry.path("body").asText(), scope);
            body = text.getBytes(StandardCharsets.UTF_8);
        }
        Req req = new Req("POST", parent, List.copyOf(headers), body, text).as("alice", scope);
        Resp resp;
        try {
            resp = run.send(req);
        } catch (IOException e) {
            steps.add(new StepResult(label, Http.trace(req, null), List.of(), "transport error: " + e));
            end(Outcome.CANT_TELL, label + ": POST " + parent + " failed: " + e);
            return null;
        }
        String location = resp.first("Location");
        if (resp.status() != 201 || location == null) {
            String why = "POST " + parent + " as alice answered " + resp.status()
                    + (location == null ? " without a Location" : "") + ", not 201";
            steps.add(new StepResult(label, Http.trace(req, resp), List.of(), why));
            if (entry.has("linkHeaders") && resp.status() / 100 == 4 && !RateLimits.isRefusal(resp.status())
                    && takenWithoutLinks(label, req)) {
                end(Outcome.INAPPLICABLE, label + ": " + why + ", and 201 to the same request without its Link header:"
                        + " the storage does not take these links");
                return null;
            }
            end(Outcome.CANT_TELL, label + ": " + why);
            return null;
        }
        URI created = null;
        String refusal;
        try {
            created = References.resolve(parent, location);
            refusal = run.reach().refusal(created, parent);
        } catch (IllegalArgumentException e) {
            refusal = "it is not a URL";
        }
        if (refusal != null) {
            String why = "POST " + parent + " as alice answered 201 with Location " + location
                    + ", which cannot be the new resource: " + refusal;
            steps.add(new StepResult(label, Http.trace(req, resp), List.of(), why));
            end(Outcome.CANT_TELL, label + ": " + why);
            return null;
        }
        steps.add(new StepResult(label, Http.trace(req, resp), List.of(), null));
        return created;
    }

    /**
     * Whether the storage answers a create it refused with 201 once the request has no {@code Link} header, so
     * that the links are what it refuses, as it may (4.3, item 3; D-0180). What that makes is in the test's own
     * container and goes with it.
     */
    private boolean takenWithoutLinks(String label, Req refused) {
        Req bare = new Req(refused.method(), refused.uri(),
                refused.headers().stream().filter(h -> !h.getKey().equalsIgnoreCase("Link")).toList(),
                refused.body(), refused.bodyText()).as("alice", scope);
        String again = label + ", without its links";
        try {
            Resp resp = run.send(bare);
            steps.add(new StepResult(again, Http.trace(bare, resp), List.of(),
                    resp.status() == 201 ? null : "answered " + resp.status() + ", not 201"));
            return resp.status() == 201;
        } catch (IOException e) {
            steps.add(new StepResult(again, Http.trace(bare, null), List.of(), "transport error: " + e));
            return false;
        }
    }

    /**
     * Grants the entry's access through the storage's access grant service, one grant per
     * assignee (4.3, item 4), or through the provisioning adapter when there is no service.
     */
    private boolean grant(JsonNode authorization, String variable, URI resource) {
        Map<String, List<String>> byAssignee = new LinkedHashMap<>();
        for (String action : ACTIONS) {
            for (JsonNode who : authorization.path(action)) {
                byAssignee.computeIfAbsent(who.asText(), k -> new ArrayList<>()).add(action);
            }
        }
        String service;
        try {
            service = scope.resolve("service.AccessGrantService").asText();
        } catch (Unresolvable e) {
            if (e.outcome() != Outcome.INAPPLICABLE) {
                throw e;
            }
            service = null;
        }
        for (Map.Entry<String, List<String>> g : byAssignee.entrySet()) {
            String assignee = g.getKey().equals("anonymous") ? RunSession.FOAF_AGENT
                    : run.credentials().cidUrl(g.getKey(), scope);
            String label = "prerequisite: grant " + g.getValue() + " on " + variable + " to " + g.getKey();
            if (service == null) {
                if (!run.adapter().grant(run.target(), resource, g.getValue(), assignee)) {
                    end(Outcome.INAPPLICABLE, label + ": the storage advertises no AccessGrantService and the"
                            + " provisioning adapter '" + run.adapter().id() + "' cannot grant access");
                    return false;
                }
                continue;
            }
            ObjectNode body = Templates.JSON.createObjectNode();
            // An ODRL Agreement of the LWS ODRL Access Profile (D-0130): alice, who grants, is the
            // assigner, and the target is the resource itself, a single Storage Resource.
            body.putArray("@context").add("https://www.w3.org/ns/lws/v1").add("https://www.w3.org/ns/lws/odrl/v1");
            body.putArray("type").add("AccessGrant");
            body.put("storage", scope.resolve("storage").asText());
            ObjectNode policy = body.putArray("access").addObject();
            policy.putArray("type").add("Agreement");
            // "A Policy MUST have one uid" (ODRL Information Model section 2.1).
            policy.put("uid", "urn:uuid:" + java.util.UUID.randomUUID());
            policy.put("profile", "https://www.w3.org/TR/lws10-odrl-profile/");
            ObjectNode permission = policy.putArray("permission").addObject();
            ArrayNode actions = permission.putArray("action");
            g.getValue().forEach(actions::add);
            permission.put("assigner", run.credentials().cidUrl("alice", scope));
            permission.put("assignee", assignee);
            permission.put("target", resource.toString());
            String text = body.toString();
            Req req = new Req("POST", URI.create(service), List.of(Http.header("Content-Type", RunSession.LWS_PROFILE)),
                    text.getBytes(StandardCharsets.UTF_8), text).as("alice", scope);
            Resp resp;
            try {
                resp = run.send(req);
            } catch (IOException e) {
                steps.add(new StepResult(label, Http.trace(req, null), List.of(), "transport error: " + e));
                end(Outcome.CANT_TELL, label + ": POST " + service + " failed: " + e);
                return false;
            }
            String location = resp.first("Location");
            if (resp.status() != 201 || location == null) {
                String why = "the access grant service answered " + resp.status()
                        + (location == null ? " without a Location" : "") + ", not 201";
                steps.add(new StepResult(label, Http.trace(req, resp), List.of(), why));
                // A refusal that waiting did not overcome says nothing about grants (section 4.5).
                end(RateLimits.isRefusal(resp.status()) ? Outcome.CANT_TELL : Outcome.INAPPLICABLE, label + ": " + why);
                return false;
            }
            URI granted;
            try {
                granted = References.resolve(URI.create(service), location);
            } catch (IllegalArgumentException e) {
                String why = "the access grant service answered 201 with Location " + location + ", which is not a URL";
                steps.add(new StepResult(label, Http.trace(req, resp), List.of(), why));
                end(Outcome.CANT_TELL, label + ": " + why);
                return false;
            }
            steps.add(new StepResult(label, Http.trace(req, resp), List.of(), null));
            cleanups.push(new Cleanup(granted, "alice", URI.create(service)));
        }
        return true;
    }

    private void end(Outcome o, String why) {
        outcome = o;
        reason = why;
    }

    // ------------------------------------------------------------------ steps (4.2, item 4)

    /**
     * Runs one step; false when the test ends with it. A polled step (section 4.4) is re-sent
     * every {@code pollEvery} seconds until its expectations hold or {@code pollWithin} seconds
     * have passed since the first attempt; only the attempt that is judged leaves captures and
     * cleanup registrations behind.
     *
     * <p>A 429 or 503 the step's {@code statusCode} does not name is waited out as its
     * {@code Retry-After} asks (section 4.5), and each attempt sent again is kept in the record.
     * One that waiting does not overcome is judged as it came if the expectation accepts it (a
     * {@code "4xx"} step and a 429); otherwise a polled step tries again at its next attempt, and
     * any other step ends the test cantTell, since the server has not yet answered the request.
     */
    private boolean step(StepDefinition step) {
        String identity = step.identity() != null ? step.identity() : test.identity() != null ? test.identity() : "alice";
        long within = step.polls() ? Math.max(step.pollWithin(), run.pollWithin()) : 0;
        long deadline = System.nanoTime() + within * 1_000_000_000L;
        int attempt = 1;
        int restarts = 0;
        while (true) {
            String label = attempt == 1 ? step.label() : step.label() + " (attempt " + attempt + ")";
            Map<String, String> before = scope.snapshot();
            Req req;
            try {
                req = Requests.build(step.request(), identity, scope, test.directory(), null);
            } catch (Unresolvable e) {
                steps.add(new StepResult(label, null, List.of(), "cannot build the request: " + e.getMessage()));
                end(e.outcome(), "step '" + step.label() + "': " + e.getMessage());
                return false;
            }
            JsonNode statusCode = step.response().path("statusCode");
            RateLimits.Result sent;
            try {
                sent = run.sendStep(req, statusCode);
            } catch (IOException e) {
                steps.add(new StepResult(label, Http.trace(req, null), List.of(), "transport error: " + e));
                end(Outcome.CANT_TELL, "step '" + step.label() + "': " + e);
                return false;
            } catch (Unresolvable e) {
                // Refused for a realm the identity has no token for (section 5.2).
                steps.add(new StepResult(label, Http.trace(req, null), List.of(), e.getMessage()));
                end(e.outcome(), "step '" + step.label() + "': " + e.getMessage());
                return false;
            }
            Resp resp = sent.response();
            if (sent.limited() && !MessageChecks.statusMatches(statusCode, resp.status())) {
                if (step.polls() && System.nanoTime() < deadline) {
                    // Like an attempt whose expectations do not hold yet: the next one may be answered.
                    scope.restore(before);
                    attempt++;
                    if (!pause(step)) {
                        return false;
                    }
                    continue;
                }
                record(label, sent);
                String why = "the server " + sent.unresolved();
                steps.add(new StepResult(label, Http.trace(req, resp), List.of(), why));
                end(Outcome.CANT_TELL, "step '" + step.label() + "': " + why
                        + "; a request the server has not answered is no evidence either way (EXECUTION.md section 4.5)");
                return false;
            }
            if (TokenClient.asksForAToken(step.request()) && TokenClient.refused(resp) && run.refusesItsClient(scope)) {
                record(label, sent);
                String why = run.tokenClient().advice(req.uri());
                steps.add(new StepResult(label, Http.trace(req, resp), List.of(), why));
                end(Outcome.INAPPLICABLE, "step '" + step.label() + "': " + why);
                return false;
            }
            Paging.Read paged = null;
            if (step.readsPages()) {
                try {
                    paged = Paging.read(scope, identity,
                            Templates.expand(step.request().path("accept").asText(null), scope),
                            req, resp, step.pages());
                } catch (IOException e) {
                    record(label, sent);
                    steps.add(new StepResult(label, Http.trace(req, resp), List.of(), "transport error reading the next page: " + e));
                    end(Outcome.CANT_TELL, "step '" + step.label() + "': reading the next page failed: " + e);
                    return false;
                }
                if (paged.gone() && restarts < Paging.RESTARTS && Set.of("GET", "QUERY").contains(req.method())) {
                    // The result may have changed since its first page was read: "Clients SHOULD restart".
                    restarts++;
                    record(label, sent);
                    String again = label + " (reading " + restarts + ", a page of which was gone)";
                    steps.add(new StepResult(again, Http.trace(req, resp), List.of(), null));
                    pages(again, new Paging.Read(paged.pages(), null, null, null));
                    scope.restore(before);
                    continue;
                }
                if (paged.failure() != null || paged.cantTell() != null) {
                    if (step.polls() && System.nanoTime() < deadline) {
                        // A page that is not one yet is an attempt that does not hold yet (section 4.4).
                        scope.restore(before);
                        attempt++;
                        if (!pause(step)) {
                            return false;
                        }
                        continue;
                    }
                    record(label, sent);
                    AssertionResult failure = paged.failure();
                    // With no page after the first, the first carries what went wrong (a self-link).
                    boolean alone = paged.pages().isEmpty();
                    steps.add(new StepResult(label, Http.trace(req, resp),
                            alone && failure != null ? List.of(failure) : List.of(), alone ? paged.cantTell() : null));
                    pages(label, paged);
                    if (failure == null) {
                        end(Outcome.CANT_TELL, "step '" + step.label() + "': " + paged.cantTell());
                    } else if (step.lateIsCantTell()) {
                        end(Outcome.CANT_TELL, late(step, within, failure));
                    } else if (step.precondition()) {
                        end(Outcome.INAPPLICABLE, "precondition '" + step.label() + "' does not hold: "
                                + failure.description() + " expected " + failure.expected() + ", got " + failure.actual());
                    } else {
                        end(Outcome.FAILED, null);
                    }
                    return false;
                }
            }
            Evaluator.Evaluation evaluation;
            try {
                evaluation = Evaluator.evaluate(step.response(), req, resp, scope, test.directory(),
                        accept -> Requests.build(step.request(), identity, scope, test.directory(), accept),
                        paged == null ? null : paged.merged());
            } catch (Unresolvable e) {
                record(label, sent);
                steps.add(new StepResult(label, Http.trace(req, resp), List.of(), e.getMessage()));
                end(e.outcome(), "step '" + step.label() + "': " + e.getMessage());
                return false;
            } catch (RuntimeException | Error e) {
                // The report has to show the answer the engine could not judge.
                record(label, sent);
                steps.add(new StepResult(label, Http.trace(req, resp), List.of(), "the engine failed: " + e));
                engineFailed(e);
                return false;
            }
            if (!evaluation.passed() && step.polls() && System.nanoTime() < deadline) {
                // Not yet: undo what this attempt bound and try again (section 4.4, item 3).
                scope.restore(before);
                attempt++;
                if (!pause(step)) {
                    return false;
                }
                continue;
            }
            evaluation.cleanup().forEach(uri -> cleanups.push(new Cleanup(uri, identity, req.uri())));
            record(label, sent);
            steps.add(new StepResult(label, Http.trace(req, resp), evaluation.results(), null));
            if (paged != null) {
                pages(label, paged);
            }
            if (evaluation.passed()) {
                return true;
            }
            AssertionResult failed = evaluation.results().getLast();
            String httpSubject = refusedHttpSubject(step, statusCode, resp);
            if (httpSubject != null) {
                end(Outcome.INAPPLICABLE, "step '" + step.label() + "': the credential was refused (" + resp.status() + "), and its"
                        + " subject is " + httpSubject + ", since the target's fixtures.baseUrl is an http URL; an authorization"
                        + " server has to take https subjects only (EXECUTION.md section 5.3)");
            } else if (step.lateIsCantTell()) {
                end(Outcome.CANT_TELL, late(step, within, failed));
            } else if (step.precondition()) {
                end(Outcome.INAPPLICABLE, "precondition '" + step.label() + "' does not hold: " + failed.description()
                        + " expected " + failed.expected() + ", got " + failed.actual());
            } else {
                end(Outcome.FAILED, null);
            }
            return false;
        }
    }

    /** Why a step that waited {@code within} seconds in vain says nothing about the server (section 4.4, item 4). */
    private static String late(StepDefinition step, long within, AssertionResult failed) {
        return "step '" + step.label() + "': not within " + within + " s: " + failed.description() + " expected "
                + failed.expected() + ", got " + failed.actual() + "; no specification says how long it may take, so it may"
                + " still come (the target's " + RunSession.POLL_WITHIN + " property has the harness wait longer)";
    }

    /**
     * The http subject of a credential that {@code step} sent and the server refused, where the step expects it to be
     * taken; else null (section 5.3).
     */
    private String refusedHttpSubject(StepDefinition step, JsonNode statusCode, Resp resp) {
        if (resp.status() / 100 != 4 || statusCode.isMissingNode() || MessageChecks.statusMatches(statusCode, resp.status())) {
            return null;
        }
        Set<String> credentials = new java.util.LinkedHashSet<>();
        RunSession.collectCredentials(step.request(), credentials);
        for (String name : credentials) {
            String subject = run.credentials().httpSubject(name, scope);
            if (subject != null) {
                return subject;
            }
        }
        return null;
    }

    /** Waits between the attempts of a polled step; false when interrupted, which ends the test. */
    private boolean pause(StepDefinition step) {
        try {
            Thread.sleep(step.pollEvery() * 1000L);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            end(Outcome.CANT_TELL, "step '" + step.label() + "': interrupted while polling");
            return false;
        }
    }

    /**
     * Keeps the pages after the first that a paged step read (section 4.6), each as an exchange of
     * its own; the last carries the failed check or the reason reading stopped, if any.
     */
    private void pages(String label, Paging.Read paged) {
        List<Paging.Page> pages = paged.pages();
        for (int i = 0; i < pages.size(); i++) {
            Paging.Page p = pages.get(i);
            boolean last = i == pages.size() - 1;
            List<AssertionResult> checks = last && paged.failure() != null ? List.of(paged.failure()) : List.of();
            steps.add(new StepResult(label + " (page " + (i + 2) + ")", Http.trace(p.req(), p.resp()), checks,
                    last ? paged.cantTell() : null));
        }
    }

    /** Keeps the attempts sent again, after a 429 or 503 (section 4.5) or for another realm (section 5.2), before the one judged. */
    private void record(String label, RateLimits.Result sent) {
        for (RateLimits.Refusal r : sent.retried()) {
            steps.add(new StepResult(label + " (" + r.note() + ")", Http.trace(r.req(), r.resp()), List.of(), null));
        }
    }

    // ------------------------------------------------------------------ cleanup (section 10)

    private void cleanup() {
        try (RunTracing.Traced span = run.tracing().step("clean up")) {
            deleteLeftovers();
        }
    }

    private void deleteLeftovers() {
        while (!cleanups.isEmpty()) {
            Cleanup c = cleanups.pop();
            // A Location is the server's word: one that names anything but a new resource is not followed.
            String refusal = run.reach().refusal(c.uri(), c.from());
            if (refusal != null) {
                LOG.warn("test {}: {}, named as created by a request to {}, is left as it is: {}", test.id(), c.uri(),
                        c.from(), refusal);
                continue;
            }
            try {
                int status = run.send(new Req("DELETE", c.uri(), List.of(), null, null).as(c.identity(), scope)).status();
                if (status / 100 != 2 && status != 404 && status != 410) {
                    LOG.warn("test {}: {} left on the target: DELETE answered {}", test.id(), c.uri(), status);
                }
            } catch (IOException | RuntimeException e) {
                LOG.warn("test {}: {} left on the target: {}", test.id(), c.uri(), e.getMessage());
            }
        }
        if (container != null) {
            run.deleteContainer(container, scope);
        }
        scope.closeInbox();
    }
}

package com.ebremer.touchstone.mcp.driver;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import com.ebremer.touchstone.core.definitions.ClientRules;
import com.ebremer.touchstone.core.definitions.DefinitionLoader;
import com.ebremer.touchstone.core.definitions.RuleDefinition;
import com.ebremer.touchstone.driver.AdapterRegistry;
import com.ebremer.touchstone.driver.DriveNote;
import com.ebremer.touchstone.driver.DriveSession;
import com.ebremer.touchstone.driver.DriveTracing;
import com.ebremer.touchstone.driver.Driver;
import com.ebremer.touchstone.driver.SessionClient;
import com.ebremer.touchstone.mcp.config.Catalog;
import com.ebremer.touchstone.mcp.config.DriverProperties;
import com.ebremer.touchstone.mcp.config.TouchstoneProperties;
import com.ebremer.touchstone.mcp.config.Traces;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * The clients this MCP server drives, and their sessions (CLIENT-TESTING.md section 14.2). Only the
 * stdio profile has it: the driving tools run the operator's registered adapters, on the operator's
 * machine, for the agent attached to this process, and are never hosted (section 14.3).
 *
 * <p>Adapters and services come only from the adapter registry. A session the driver starts is named
 * by its id from then on, and its key stays here: no tool answer, log line or adapter argument
 * carries it.
 */
@Component
@Profile("stdio")
public class DrivenSessions implements DisposableBean {

    /** A client this server drives, in one session. */
    public static final class Driven {
        final String clientId;
        final SessionClient session;
        volatile DriveSession driving;
        /** The latest drive of the whole session; guarded by this. */
        private DriveJob job;

        Driven(String clientId, SessionClient session, DriveSession driving) {
            this.clientId = clientId;
            this.session = session;
            this.driving = driving;
        }

        public String clientId() {
            return clientId;
        }

        public SessionClient session() {
            return session;
        }

        /** The running client, or null once it was stopped. */
        public DriveSession driving() {
            return driving;
        }

        /** The running client, to be driven: a client can be stopped while a call is on its way to it. */
        public DriveSession running() {
            DriveSession d = driving;
            if (d == null) {
                throw new IllegalStateException("the client " + clientId + " was stopped in session " + session.id());
            }
            return d;
        }
    }

    /** A whole session's drive, running in the background. */
    public static final class DriveJob {
        final String id;
        final Driven driven;
        final int total;
        final List<DriveNote> notes = new CopyOnWriteArrayList<>();
        volatile String status = "RUNNING";
        volatile String error;

        DriveJob(String id, Driven driven, int total) {
            this.id = id;
            this.driven = driven;
            this.total = total;
        }

        public String id() {
            return id;
        }

        public Driven driven() {
            return driven;
        }

        public int total() {
            return total;
        }

        public List<DriveNote> notes() {
            return List.copyOf(notes);
        }

        public String status() {
            return status;
        }

        public String error() {
            return error;
        }
    }

    private static final Logger log = LoggerFactory.getLogger(DrivenSessions.class);

    private final DriverProperties props;
    private final TouchstoneProperties touchstone;
    private final Catalog catalog;
    private final Traces traces;
    private final Map<String, Driven> sessions = new ConcurrentHashMap<>();
    private final Map<String, DriveJob> jobs = new ConcurrentHashMap<>();
    private final AtomicInteger jobIds = new AtomicInteger();
    private volatile ClientRules rules;

    public DrivenSessions(DriverProperties props, TouchstoneProperties touchstone, Catalog catalog) {
        this(props, touchstone, catalog, Traces.NONE);
    }

    /** Each driven client described as a trace to {@code traces}, from when it starts until it is stopped (D-0167). */
    @Autowired
    public DrivenSessions(DriverProperties props, TouchstoneProperties touchstone, Catalog catalog, Traces traces) {
        this.traces = traces;
        this.props = props;
        this.touchstone = touchstone;
        this.catalog = catalog;
    }

    /** The registry, read again on each call so that an edit to it applies at once. */
    public AdapterRegistry registry() {
        return AdapterRegistry.load(props.registry());
    }

    public ClientRules rules() {
        ClientRules r = rules;
        if (r == null) {
            r = DefinitionLoader.loadClientRules(touchstone.definitionsDir(), catalog.all());
            rules = r;
        }
        return r;
    }

    public RuleDefinition rule(String name) {
        return rules().find(name).orElseThrow(() -> new IllegalArgumentException("no client rule " + name));
    }

    public Collection<Driven> all() {
        return List.copyOf(sessions.values());
    }

    public Optional<Driven> find(String sessionId) {
        return Optional.ofNullable(sessionId == null ? null : sessions.get(sessionId));
    }

    /** The session client of a session this server started or attached to, by id. */
    public Optional<SessionClient> session(String sessionId) {
        return find(sessionId).map(Driven::session);
    }

    /**
     * The client {@code clientId} driven in {@code session}: a session this server drives, by id; a
     * session of a registered service, by its page's address with the key, which the driver then
     * attaches to; or, with none, the session this server last drove the client in, else a new one.
     */
    public Driven forClient(String clientId, String session, List<String> areas) throws IOException, InterruptedException {
        AdapterRegistry registry = registry();
        if (!registry.clients().containsKey(clientId)) {
            throw new IllegalArgumentException("no client " + clientId + " is registered; registered: "
                    + String.join(", ", registry.clients().keySet()));
        }
        if (session == null || session.isBlank()) {
            for (Driven d : sessions.values()) {
                if (d.clientId.equals(clientId) && d.driving != null && !d.driving.isBroken()) {
                    return d;
                }
            }
            DriveSession driving = traced(tracing -> DriveSession.open(registry.launcher(clientId, props.logs()),
                    registry.service(null), options(areas), tracing));
            return remember(new Driven(clientId, driving.session(), driving));
        }
        Driven known = sessions.get(session.trim());
        if (known != null) {
            if (!known.clientId.equals(clientId)) {
                throw new IllegalArgumentException("session " + known.session.id() + " drives " + known.clientId + ", not " + clientId);
            }
            if (known.driving == null) {
                known.driving = traced(tracing -> DriveSession.attach(registry.launcher(clientId, props.logs()),
                        known.session, options(areas), tracing));
            }
            return known;
        }
        SessionClient attached = attach(registry, session);
        DriveSession driving = traced(tracing -> DriveSession.attach(registry.launcher(clientId, props.logs()),
                attached, options(areas), tracing));
        return remember(new Driven(clientId, attached, driving));
    }

    /** How a client is started and its session set up. */
    private interface Start {
        DriveSession with(DriveTracing tracing) throws IOException, InterruptedException;
    }

    /** Starts a client; the trace of one that does not start ends there, and any other with {@link #close}. */
    private DriveSession traced(Start start) throws IOException, InterruptedException {
        DriveTracing tracing = traces.drive();
        DriveSession driving = null;
        try {
            driving = start.with(tracing);
            if (tracing.traceId() != null) {
                log.info("the drive in session {} is trace {}", driving.session().id(), tracing.traceId());
            }
            return driving;
        } finally {
            if (driving == null) {
                tracing.close();
            }
        }
    }

    private static void close(DriveSession driving) {
        try {
            driving.close();
        } finally {
            driving.tracing().close();
        }
    }

    /** A session to start a task in or arm a fault in: one this server drives, by id, or one of a registered service. */
    public SessionClient sessionFor(String session) throws IOException, InterruptedException {
        if (session == null || session.isBlank()) {
            throw new IllegalArgumentException("name a session: the id of one this server drives, or a session page's"
                    + " address with its key");
        }
        Driven known = sessions.get(session.trim());
        return known != null ? known.session : attach(registry(), session);
    }

    /**
     * Drives every rule in scope in the background; {@code progress} hears of each rule driven. A session
     * has one such drive at a time, since two would drive the same rules in turns, and stopping its client
     * ends it.
     */
    public DriveJob startJob(Driven driven, List<RuleDefinition> selected, Consumer<DriveJob> progress) {
        DriveSession driving = driven.running();
        DriveJob job = new DriveJob("drive-" + jobIds.incrementAndGet(), driven, selected.size());
        synchronized (driven) {
            if (driven.job != null && driven.job.status.equals("RUNNING")) {
                throw new IllegalStateException(driven.job.id + " is still driving " + driven.clientId + " in session "
                        + driven.session.id() + ": poll get_drive until it is not RUNNING, or end it with stop_driven_client");
            }
            driven.job = job;
        }
        jobs.put(job.id, job);
        Thread.ofVirtual().name(job.id).start(() -> {
            try {
                for (RuleDefinition rule : selected) {
                    DriveNote note = driving.drive(rule);
                    job.notes.add(note);
                    progress.accept(job);
                    if (driven.driving != driving
                            && (note.status() != DriveNote.Status.COMPLETED || job.notes.size() < job.total)) {
                        job.error = "the client was stopped";
                        job.status = "STOPPED";
                        return;
                    }
                }
                job.status = "COMPLETE";
            } catch (IOException | RuntimeException | Error e) {
                // An Error too: a job nobody marks as failed is running for ever.
                job.error = e.getMessage() == null ? e.toString() : e.getMessage();
                job.status = "FAILED";
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                job.error = "the drive was interrupted";
                job.status = "FAILED";
            }
        });
        return job;
    }

    public Optional<DriveJob> job(String id) {
        return Optional.ofNullable(id == null ? null : jobs.get(id));
    }

    /** Stops a driven client's adapters, and with them a drive of its session; the session stays readable by id. */
    public Driven stop(String sessionId) {
        Driven d = find(sessionId).orElseThrow(() -> new IllegalArgumentException("this server drives no session " + sessionId));
        DriveSession driving = d.driving;
        d.driving = null;
        if (driving != null) {
            close(driving);
        }
        return d;
    }

    public Driver.Options options(List<String> areas) {
        return new Driver.Options(areas == null || areas.isEmpty() ? Driver.AREAS : List.copyOf(areas), null,
                props.operationTimeout(), props.inboxHost(), props.inboxPort(), props.inboxPublicBase(), true);
    }

    @Override
    public void destroy() {
        for (Driven d : sessions.values()) {
            DriveSession driving = d.driving;
            d.driving = null;
            if (driving != null) {
                close(driving);
            }
        }
    }

    private Driven remember(Driven d) {
        sessions.put(d.session.id(), d);
        return d;
    }

    /**
     * A session page's address with its key, {@code {service}/sessions/{id}/page#key=…}, of a service
     * the registry names; an error never repeats the address, which holds the key.
     */
    private static SessionClient attach(AdapterRegistry registry, String address) throws IOException, InterruptedException {
        String s = address.trim();
        int hash = s.indexOf('#');
        String key = null;
        if (hash >= 0) {
            for (String part : s.substring(hash + 1).split("&")) {
                if (part.startsWith("key=")) {
                    key = part.substring(4);
                }
            }
        }
        if (key == null || key.isEmpty()) {
            throw new IllegalArgumentException("not a session this server drives, nor a session page's address with #key=…");
        }
        String page = s.substring(0, hash);
        List<String> registered = new ArrayList<>();
        for (URI service : registry.services().values()) {
            registered.add(service.toString());
            String prefix = service + "/sessions/";
            if (page.startsWith(prefix) && page.endsWith("/page")) {
                String id = page.substring(prefix.length(), page.length() - "/page".length());
                if (id.matches("[A-Za-z0-9_-]{1,64}")) {
                    return SessionClient.attach(service, id, key);
                }
            }
        }
        throw new IllegalArgumentException("not a session page of a service the adapter registry names; it names "
                + (registered.isEmpty() ? "none" : String.join(", ", registered)));
    }
}

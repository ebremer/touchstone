package com.ebremer.touchstone.clients;

import java.net.URI;
import java.nio.file.Path;

import com.ebremer.touchstone.core.catalog.CatalogRepository;
import com.ebremer.touchstone.core.definitions.ClientRules;
import com.ebremer.touchstone.core.definitions.DefinitionLoader;
import com.ebremer.touchstone.core.definitions.InvalidDefinitionsException;
import com.ebremer.touchstone.traces.TraceExport;

/**
 * Runs the client-session service:
 * {@code java -jar touchstone-clients.jar --public-base https://host/touchstone/clients [--bind 127.0.0.1]
 * [--port 18090] [--trust-forwarded-for] [--definitions definitions] [--catalog catalog]
 * [--allow-private-inboxes] [--proxy-targets proxy-targets.yaml] [--second-origin http://127.0.0.1:18091
 * [--second-port 18091]] [--otlp-endpoint http://localhost:4318]}. The client
 * rules are read from the definitions directory, and checked against the catalog, at start; a
 * rule that fails the checks stops the service (exit code 2). Behind a reverse proxy, proxy the public base path
 * and {@code /.well-known/lws-configuration} followed by it, keeping the paths, and pass
 * {@code --trust-forwarded-for} when the proxy replaces X-Forwarded-For with the address of its connection; behind one
 * that passes on what a client sent, anyone could dodge the limit per address. {@code --allow-private-inboxes} lets
 * notifications go to http URLs and private addresses, such as a client's inbox on the same
 * machine: for local development only, never on a public service. {@code --proxy-targets} names a
 * target registry of real servers deployed behind the service, which proxy sessions front
 * (CLIENT-TESTING.md section 10; ProxyTargets). {@code --second-origin} names another origin that
 * reaches the service and serves the third decoy's protected resource metadata (D-0126), and
 * {@code --second-port} a port to listen on for it; without {@code --second-port}, requests for it
 * must reach {@code --port}, as from a reverse proxy that keeps the Host header. Without a second
 * origin, the rule it is for is inapplicable in every session. {@code --otlp-endpoint} sends every session as
 * an OpenTelemetry trace to that OTLP/HTTP endpoint, where it may outlive the session; the pages say so.
 * An endpoint in the environment alone does not turn that on, though the other {@code OTEL_*} variables count (D-0167).
 */
public final class ClientLabMain {

    private ClientLabMain() {
    }

    public static void main(String[] args) throws InterruptedException {
        // The service's logging, which a library on someone else's classpath must not impose: the
        // MCP server's stdio transport, for one, owns standard output.
        if (System.getProperty("logback.configurationFile") == null) {
            System.setProperty("logback.configurationFile", "touchstone-clients-logback.xml");
        }
        String publicBase = null;
        String bind = "127.0.0.1";
        int port = 18090;
        boolean trust = false;
        boolean privateInboxes = false;
        Path definitions = Path.of("definitions");
        Path catalog = Path.of("catalog");
        Path proxies = null;
        URI secondOrigin = null;
        int secondPort = -1;
        String otlp = null;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--public-base" -> publicBase = args[++i];
                case "--bind" -> bind = args[++i];
                case "--port" -> port = Integer.parseInt(args[++i]);
                case "--trust-forwarded-for" -> trust = true;
                case "--allow-private-inboxes" -> privateInboxes = true;
                case "--definitions" -> definitions = Path.of(args[++i]);
                case "--catalog" -> catalog = Path.of(args[++i]);
                case "--proxy-targets" -> proxies = Path.of(args[++i]);
                case "--second-origin" -> secondOrigin = URI.create(args[++i]);
                case "--second-port" -> secondPort = Integer.parseInt(args[++i]);
                case "--otlp-endpoint" -> otlp = args[++i];
                default -> {
                    System.err.println("unknown option " + args[i]);
                    System.exit(2);
                }
            }
        }
        if (publicBase == null) {
            publicBase = "http://localhost:" + port + "/touchstone/clients";
        }
        ClientLabConfig config;
        try {
            config = ClientLabConfig.defaults(URI.create(publicBase), bind, port).withTrustForwardedFor(trust)
                    .withPrivateInboxes(privateInboxes).withSecondOrigin(secondOrigin, secondPort);
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.exit(2);
            return;
        }
        ClientRules rules;
        try {
            rules = DefinitionLoader.loadClientRules(definitions, CatalogRepository.load(catalog));
        } catch (InvalidDefinitionsException | IllegalStateException e) {
            System.err.println("cannot load the client rules: " + e.getMessage());
            System.exit(2);
            return;
        }
        ProxyTargets proxyTargets = ProxyTargets.NONE;
        if (proxies != null) {
            try {
                proxyTargets = ProxyTargets.load(proxies, config.publicBase());
            } catch (RuntimeException e) {
                System.err.println("cannot load the proxy targets: " + e.getMessage());
                System.exit(2);
                return;
            }
        }
        TraceExport export = otlp == null ? null : TraceExport.ofService(otlp, "touchstone-clients").orElse(null);
        if (otlp != null && export == null) {
            // Asked for by name and impossible: the log has said why.
            System.exit(2);
            return;
        }
        SessionTracing tracing = export == null ? SessionTracing.NONE : SessionTracing.of(export.tracer());
        try (export; ClientLab lab = ClientLab.start(config, rules, java.time.Clock.systemUTC(), proxyTargets, tracing)) {
            if (export != null) {
                // Whoever stops the service does it with a signal: the sessions' traces end, and are sent, first.
                Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                    try {
                        lab.close();
                    } finally {
                        export.close();
                    }
                }, "touchstone-traces"));
            }
            lab.join();
        }
    }
}

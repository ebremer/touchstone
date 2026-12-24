package com.ebremer.touchstone.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.ebremer.touchstone.clients.ClientLab;
import com.ebremer.touchstone.clients.ClientLabConfig;
import com.ebremer.touchstone.core.catalog.CatalogRepository;
import com.ebremer.touchstone.core.definitions.DefinitionLoader;
import com.ebremer.touchstone.fixtures.client.RefAdapter;
import com.ebremer.touchstone.fixtures.lws.RefLwsServer;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

/**
 * {@code touchstone run --otlp-endpoint} (D-0136) and {@code touchstone drive --otlp-endpoint} (D-0167): what they
 * did reaches an OTLP/HTTP endpoint as protobuf at {@code /v1/traces}, as Tempo takes it, and nothing about that
 * endpoint changes their verdict.
 */
class TracesTest {

    private static final String TEST = "core/containers#getContainer";

    @TempDir
    Path tmp;

    @Test
    void aRunIsSentToTheEndpointAndItsTraceIsNamed() throws Exception {
        try (RefLwsServer server = RefLwsServer.start(0); Receiver receiver = new Receiver(200)) {
            StringWriter out = new StringWriter();
            StringWriter err = new StringWriter();

            int exit = run(out, err, server.baseUri(), "--otlp-endpoint", receiver.base() + "/");

            assertThat(exit).as(out.toString() + err).isZero();
            assertThat(receiver.requests).isNotEmpty().allMatch("POST /v1/traces application/x-protobuf"::equals);
            assertThat(receiver.received()).contains("touchstone", "touchstone run ref", TEST, "set up", "clean up",
                    "http.request.method", "touchstone.test.outcome", "passed");
            assertThat(out.toString()).containsPattern(
                    "traces: \\d+ spans sent to " + receiver.base() + "/v1/traces \\(trace [0-9a-f]{32}\\)");
            assertThat(err.toString()).isEmpty();
        }
    }

    @Test
    void withoutAnEndpointNothingIsSaidOfTraces() throws Exception {
        try (RefLwsServer server = RefLwsServer.start(0)) {
            StringWriter out = new StringWriter();

            assertThat(run(out, out, server.baseUri())).isZero();
            assertThat(out.toString()).doesNotContain("traces:");
        }
    }

    @Test
    void anEndpointThatDoesNotAnswerChangesNeitherTheVerdictNorTheReports() throws Exception {
        int closed;
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            closed = s.getLocalPort();
        }
        try (RefLwsServer server = RefLwsServer.start(0)) {
            StringWriter out = new StringWriter();
            StringWriter err = new StringWriter();
            long start = System.nanoTime();

            int exit = run(out, err, server.baseUri(), "--otlp-endpoint", "http://127.0.0.1:" + closed);

            assertThat(exit).isZero();
            assertThat(out.toString()).contains("conformant: no MUST test failed").contains("reports: ");
            assertThat(err.toString()).containsPattern("traces: (\\d+) of \\1 spans not sent to http://127.0.0.1:" + closed)
                    .contains("it could not be reached: the connection failed.").contains("The run and its reports are not affected.")
                    .doesNotContain("\tat ");
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(60));
        }
    }

    @Test
    void anEndpointThatRefusesTheSpansIsReportedWithItsAnswer() throws Exception {
        try (RefLwsServer server = RefLwsServer.start(0); Receiver receiver = new Receiver(404)) {
            StringWriter out = new StringWriter();
            StringWriter err = new StringWriter();

            assertThat(run(out, err, server.baseUri(), "--otlp-endpoint", receiver.base())).isZero();
            assertThat(err.toString()).contains("spans not sent to").contains("it answered HTTP 404. The run and its reports");
        }
    }

    /**
     * OTEL_EXPORTER_OTLP_PROTOCOL is often set for a machine's other programs. The SDK reads a system
     * property of the same name in its place, which a test can set.
     */
    @Test
    void theEnvironmentsProtocolForOtherProgramsDoesNotStopTheRun() throws Exception {
        for (String property : new String[] {"otel.exporter.otlp.protocol", "otel.exporter.otlp.traces.protocol"}) {
            for (String protocol : new String[] {"grpc", "http/json"}) {
                System.setProperty(property, protocol);
                try (RefLwsServer server = RefLwsServer.start(0); Receiver receiver = new Receiver(200);
                     Receiver refusing = new Receiver(404)) {
                    StringWriter out = new StringWriter();
                    StringWriter err = new StringWriter();

                    assertThat(run(out, err, server.baseUri(), "--otlp-endpoint", receiver.base()))
                            .as(property + "=" + protocol + "\n" + err).isZero();
                    assertThat(receiver.requests).isNotEmpty()
                            .allMatch("POST /v1/traces application/x-protobuf"::equals);
                    assertThat(err.toString()).as("nothing to say when it works").isEmpty();

                    assertThat(run(out, err, server.baseUri(), "--otlp-endpoint", refusing.base())).isZero();
                    assertThat(err.toString()).contains("it answered HTTP 404. The environment asks for OTLP as " + protocol
                            + ", and Touchstone sends it as http/protobuf, by convention to port 4318. The run");
                } finally {
                    System.clearProperty(property);
                }
            }
        }
    }

    @Test
    void anEndpointThatIsNoUrlStopsTheRunBeforeItStarts() throws Exception {
        try (RefLwsServer server = RefLwsServer.start(0)) {
            for (String bad : new String[] {"localhost:4318", "ftp://127.0.0.1/", "not a url"}) {
                StringWriter out = new StringWriter();

                assertThat(run(out, out, server.baseUri(), "--otlp-endpoint", bad)).as(bad).isEqualTo(2);
                assertThat(out.toString()).as(bad).contains("cannot send traces: ").doesNotContain("\tat ");
            }
            assertThat(tmp.resolve("runs")).doesNotExist();
        }
    }

    @Test
    void propagationWithoutAnEndpointIsAMistake() throws Exception {
        try (RefLwsServer server = RefLwsServer.start(0)) {
            StringWriter out = new StringWriter();

            assertThat(run(out, out, server.baseUri(), "--propagate-trace")).isEqualTo(2);
            assertThat(out.toString()).contains("--propagate-trace needs an OTLP endpoint");
        }
    }

    @Test
    void aDriveIsSentToTheEndpointAndItsTraceIsNamed() throws Exception {
        try (Service service = new Service(tmp); Receiver receiver = new Receiver(200)) {
            StringWriter out = new StringWriter();
            StringWriter err = new StringWriter();

            int exit = service.drive(out, err, "--otlp-endpoint", receiver.base());

            assertThat(exit).as(out.toString() + err).isZero();
            assertThat(receiver.received()).contains("touchstone drive Touchstone reference client", "client-put-conditional",
                    "discover_storage", "touchstone.drive.status", "completed");
            assertThat(out.toString()).containsPattern(
                    "traces: \\d+ spans sent to " + receiver.base() + "/v1/traces \\(trace [0-9a-f]{32}\\)");
            assertThat(err.toString()).isEmpty();
        }
    }

    @Test
    void anEndpointThatRefusesADrivesSpansChangesNothingElse() throws Exception {
        try (Service service = new Service(tmp); Receiver receiver = new Receiver(404)) {
            StringWriter out = new StringWriter();
            StringWriter err = new StringWriter();

            assertThat(service.drive(out, err, "--otlp-endpoint", receiver.base())).isZero();
            assertThat(out.toString()).contains("no MUST failure");
            assertThat(err.toString()).contains("it answered HTTP 404. The drive and its results are not affected.");

            assertThat(service.drive(out, err, "--otlp-endpoint", "localhost:4318")).isEqualTo(2);
            assertThat(err.toString()).contains("cannot send traces: ");
        }
    }

    /** A client-session service in process, and a registry that names the reference adapter. */
    private static final class Service implements AutoCloseable {

        private final ClientLab lab;
        private final Path registry;
        private final Path results;

        Service(Path tmp) throws IOException {
            int port;
            try (ServerSocket s = new ServerSocket(0)) {
                port = s.getLocalPort();
            }
            URI service = URI.create("http://localhost:" + port + "/touchstone/clients");
            lab = ClientLab.start(ClientLabConfig.defaults(service, "127.0.0.1", port).withPrivateInboxes(true),
                    DefinitionLoader.loadClientRules(Path.of("..", "definitions"), CatalogRepository.load(Path.of("..", "catalog"))));
            results = tmp.resolve("results");
            registry = tmp.resolve("adapters.yaml");
            Files.writeString(registry, "services:\n  here: " + service + "\nclients:\n  ref:\n    command: ["
                    + Stream.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp",
                                    System.getProperty("java.class.path"), RefAdapter.class.getName())
                            .map(a -> "\"" + a.replace('\\', '/') + "\"").collect(Collectors.joining(", ")) + "]\n");
        }

        int drive(StringWriter out, StringWriter err, String... more) {
            List<String> args = new ArrayList<>(List.of("drive", "--registry", registry.toString(), "--client", "ref",
                    "--definitions", "../definitions", "--catalog", "../catalog", "--rule", "client-put-conditional",
                    "--out", results.toString()));
            args.addAll(List.of(more));
            CommandLine cmd = new CommandLine(new TouchstoneCli());
            cmd.setOut(new PrintWriter(out, true));
            cmd.setErr(new PrintWriter(err, true));
            return cmd.execute(args.toArray(String[]::new));
        }

        @Override
        public void close() {
            lab.close();
        }
    }

    private int run(StringWriter out, StringWriter err, URI server, String... more) throws IOException {
        Path targets = tmp.resolve("targets.yaml");
        Files.writeString(targets, "targets:\n  ref:\n    baseUrl: " + server
                + "\n    adapter: env\n    capabilities: []\n    properties: {}\n");
        List<String> args = new ArrayList<>(List.of("run", "--target", "ref", "--targets", targets.toString(),
                "--definitions", "../definitions", "--module", TEST, "--catalog", "../catalog",
                "--report-dir", tmp.resolve("runs").toString()));
        args.addAll(List.of(more));
        CommandLine cmd = new CommandLine(new TouchstoneCli());
        cmd.setOut(new PrintWriter(out, true));
        cmd.setErr(new PrintWriter(err, true));
        return cmd.execute(args.toArray(String[]::new));
    }

    /** An OTLP/HTTP endpoint that keeps what it is sent and answers every request alike. */
    private static final class Receiver implements AutoCloseable {

        private final HttpServer server;
        private final List<String> requests = new CopyOnWriteArrayList<>();
        private final List<byte[]> bodies = new CopyOnWriteArrayList<>();

        Receiver(int status) throws IOException {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                try (exchange) {
                    bodies.add(exchange.getRequestBody().readAllBytes());
                    requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI() + " "
                            + exchange.getRequestHeaders().getFirst("Content-Type"));
                    exchange.getResponseHeaders().set("Content-Type", "application/x-protobuf");
                    exchange.sendResponseHeaders(status, -1);
                }
            });
            server.start();
        }

        String base() {
            return "http://127.0.0.1:" + server.getAddress().getPort();
        }

        /** The messages as text: protobuf carries its strings as they are, which is enough to find one. */
        String received() {
            StringBuilder sb = new StringBuilder();
            bodies.forEach(b -> sb.append(new String(b, StandardCharsets.ISO_8859_1)));
            return sb.toString();
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }
}

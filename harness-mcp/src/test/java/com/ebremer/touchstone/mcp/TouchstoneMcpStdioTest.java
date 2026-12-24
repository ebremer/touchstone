package com.ebremer.touchstone.mcp;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.ebremer.touchstone.clients.ClientLab;
import com.ebremer.touchstone.clients.ClientLabConfig;
import com.ebremer.touchstone.core.catalog.CatalogRepository;
import com.ebremer.touchstone.core.definitions.DefinitionLoader;
import com.ebremer.touchstone.core.report.RunDirs;
import com.ebremer.touchstone.core.report.RunRecords;
import com.ebremer.touchstone.core.results.Outcome;
import com.ebremer.touchstone.core.results.RunResult;
import com.ebremer.touchstone.fixtures.ReferenceScenario;
import com.ebremer.touchstone.fixtures.client.RefAdapter;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The stdio profile, run the way an MCP client runs it: as a separate process spoken to over
 * standard input and output (DESIGN.md paragraph 6).
 *
 * <p>Nothing tested this profile, and it shipped dead. It set {@code protocol: STDIO}, which is
 * not a Spring AI server protocol, so the MCP server auto-configuration never matched: the
 * process started, logged that it had started, and answered nothing (D-0048). A context test
 * would not have caught that, because the context starts either way. Only a reply proves it.
 *
 * <p>The first line the process writes must be the reply to {@code initialize}. Protocol framing
 * lives on stdout, so a banner or a log line ahead of it would corrupt every client.
 */
class TouchstoneMcpStdioTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    /**
     * Starting the server takes about 15 s from a classpath on a slow disk, and more on a busy
     * machine, so 30 s failed servers that were merely slow (D-0135), and so did 90 s on a machine with
     * other work to do. A server that exits closes stdout and fails the test at once; only one that runs
     * and never answers takes this long.
     */
    private static final long REPLY_TIMEOUT_SECONDS = 300;

    @TempDir
    Path work;

    @Test
    void theStdioProfileAnswersOverStandardInputAndOutput() throws Exception {
        Path stderr = work.resolve("stderr.txt");
        List<String> command = List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"),
                TouchstoneMcpApplication.class.getName(),
                "--spring.profiles.active=stdio",
                "--touchstone.catalog=" + Path.of("..", "catalog").toAbsolutePath(),
                "--touchstone.definitions=" + Path.of("..", "definitions").toAbsolutePath(),
                "--touchstone.targets=" + Path.of("..", "targets.yaml").toAbsolutePath(),
                "--touchstone.runs=" + work.resolve("runs"),
                // The profile logs to a file in the working directory; keep it out of the module.
                "--logging.file.name=" + work.resolve("touchstone-mcp.log"));
        Process process = new ProcessBuilder(command).redirectError(stderr.toFile()).start();
        try (BufferedWriter in = process.outputWriter(StandardCharsets.UTF_8);
             BufferedReader out = process.inputReader(StandardCharsets.UTF_8)) {

            send(in, Map.of("jsonrpc", "2.0", "id", 1, "method", "initialize", "params", Map.of(
                    "protocolVersion", "2025-06-18",
                    "capabilities", Map.of(),
                    "clientInfo", Map.of("name", "stdio-smoke-test", "version", "0"))));
            JsonNode initialized = firstLine(out, stderr);
            assertThat(initialized.path("id").asInt())
                    .as("the first line on stdout is the reply to initialize: %s", initialized)
                    .isEqualTo(1);
            assertThat(initialized.at("/result/serverInfo/name").asText()).isEqualTo("touchstone-harness");

            send(in, Map.of("jsonrpc", "2.0", "method", "notifications/initialized"));
            send(in, Map.of("jsonrpc", "2.0", "id", 2, "method", "tools/call", "params", Map.of(
                    "name", "coverage",
                    "arguments", Map.of("module", "lws10-core"))));
            JsonNode reply = replyTo(2, out, stderr);
            assertThat(reply.at("/result/isError").asBoolean()).as("tool error: %s", reply).isFalse();
            assertThat(toolResult(reply).path("total").asInt()).isGreaterThan(100);
        } finally {
            process.destroy();
            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroyForcibly();
            }
        }
    }

    /**
     * Phase C8.2's acceptance (CLIENT-TESTING.md section 13): over stdio, an MCP client drives the
     * reference adapter through a session rule by rule, runs one operation, starts a task, arms a
     * fault and reads the findings by the session's id; and the tools refuse a client the adapter
     * registry does not name.
     */
    @Test
    void theDrivingToolsDriveAClientOverStandardInputAndOutput() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        String service = "http://localhost:" + port + "/touchstone/clients";
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        Path registry = work.resolve("adapters.yaml");
        Files.writeString(registry, "services:\n  here: " + service + "\nclients:\n  ref:\n    command: ["
                + Stream.of(java, "-cp", System.getProperty("java.class.path"), RefAdapter.class.getName())
                        .map(a -> "\"" + a.replace('\\', '/') + "\"").collect(Collectors.joining(", ")) + "]\n");
        Path stderr = work.resolve("stderr-driver.txt");
        Traces traces = new Traces();
        try (traces; ClientLab lab = ClientLab.start(
                ClientLabConfig.defaults(URI.create(service), "127.0.0.1", port).withPrivateInboxes(true),
                DefinitionLoader.loadClientRules(Path.of("..", "definitions"), CatalogRepository.load(Path.of("..", "catalog"))))) {
            List<String> command = List.of(java, "-cp", System.getProperty("java.class.path"),
                    TouchstoneMcpApplication.class.getName(),
                    "--spring.profiles.active=stdio",
                    "--touchstone.catalog=" + Path.of("..", "catalog").toAbsolutePath(),
                    "--touchstone.definitions=" + Path.of("..", "definitions").toAbsolutePath(),
                    "--touchstone.targets=" + Path.of("..", "targets.yaml").toAbsolutePath(),
                    "--touchstone.runs=" + work.resolve("runs"),
                    "--touchstone.driver.registry=" + registry,
                    "--touchstone.driver.logs=" + work.resolve("adapter-logs"),
                    "--logging.file.name=" + work.resolve("touchstone-mcp-driver.log"));
            ProcessBuilder server = new ProcessBuilder(command).redirectError(stderr.toFile());
            server.environment().put("OTEL_EXPORTER_OTLP_ENDPOINT", traces.base());
            Process process = server.start();
            try (BufferedWriter in = process.outputWriter(StandardCharsets.UTF_8);
                 BufferedReader out = process.inputReader(StandardCharsets.UTF_8)) {
                send(in, Map.of("jsonrpc", "2.0", "id", 1, "method", "initialize", "params", Map.of(
                        "protocolVersion", "2025-06-18", "capabilities", Map.of(),
                        "clientInfo", Map.of("name", "stdio-driver-test", "version", "0"))));
                assertThat(replyTo(1, out, stderr).path("id").asInt()).isEqualTo(1);
                send(in, Map.of("jsonrpc", "2.0", "method", "notifications/initialized"));

                send(in, Map.of("jsonrpc", "2.0", "id", 2, "method", "tools/list"));
                List<String> names = new ArrayList<>();
                replyTo(2, out, stderr).at("/result/tools").forEach(t -> names.add(t.path("name").asText()));
                assertThat(names).contains("list_driven_clients", "drive_client", "get_drive", "drive_rule",
                        "client_operation", "start_task", "arm_fault", "stop_driven_client", "get_client_findings");

                JsonNode driven = call(in, out, stderr, 3, "drive_rule",
                        Map.of("clientId", "ref", "rule", "client-put-conditional"));
                assertThat(driven.path("outcome").asText()).as("%s", driven).isEqualTo("passed");
                String session = driven.path("session").asText();

                JsonNode listed = call(in, out, stderr, 4, "list_driven_clients", Map.of());
                String storage = listed.at("/sessions/0/storage").asText();
                assertThat(listed.toString()).doesNotContain("key=");

                JsonNode found = call(in, out, stderr, 5, "client_operation",
                        Map.of("clientId", "ref", "op", "discover_storage", "args", Map.of("url", storage), "session", session));
                assertThat(found.path("ok").asBoolean()).as("%s", found).isTrue();

                JsonNode task = call(in, out, stderr, 6, "start_task",
                        Map.of("rule", "client-create-container-type-link", "session", session));
                assertThat(task.path("rule").asText()).isEqualTo("client-create-container-type-link");
                call(in, out, stderr, 7, "client_operation", Map.of("clientId", "ref", "op", "create_container",
                        "args", Map.of("parent", found.at("/result/storageRoot").asText(), "slug", "box"), "session", session));
                assertThat(call(in, out, stderr, 8, "arm_fault", Map.of("fault", "pageGone", "session", session))
                        .path("fault").asText()).isEqualTo("pageGone");

                JsonNode findings = call(in, out, stderr, 9, "get_client_findings",
                        Map.of("session", session, "outcome", "passed"));
                List<String> passed = new ArrayList<>();
                findings.path("rules").forEach(r -> passed.add(r.path("rule").asText()));
                assertThat(passed).contains("client-put-conditional", "client-create-container-type-link");

                send(in, Map.of("jsonrpc", "2.0", "id", 10, "method", "tools/call", "params", Map.of(
                        "name", "drive_rule", "arguments", Map.of("clientId", "nobody", "rule", "client-put-conditional"))));
                JsonNode refused = replyTo(10, out, stderr);
                assertThat(refused.at("/result/isError").asBoolean()).as("%s", refused).isTrue();
                assertThat(refused.toString()).contains("no client nobody");
            } finally {
                // The server's adapters exit when their input ends, as the protocol says; wait for them,
                // so that nothing still holds their logs.
                List<ProcessHandle> adapters = process.descendants().toList();
                process.destroy();
                if (!process.waitFor(10, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                }
                for (ProcessHandle adapter : adapters) {
                    try {
                        adapter.onExit().get(10, TimeUnit.SECONDS);
                    } catch (TimeoutException e) {
                        adapter.destroyForcibly();
                    }
                }
            }
            // The drive ends when the server stops, and what the environment asks for is sent before it exits (D-0167).
            assertThat(traces.received()).contains("touchstone drive Touchstone reference client", "client-put-conditional")
                    .doesNotContain("Bearer ");
        }
    }

    /**
     * A client stops a stdio server with SIGTERM, and kills it when it takes too long. Its runs end, delete
     * what they made on the target, and leave their reports (D-0149).
     */
    @Test
    void aServerThatIsStoppedEndsItsRunsAndCleansUpTheirTargets() throws Exception {
        Path stderr = work.resolve("stderr-stopped.txt");
        try (ReferenceScenario sut = ReferenceScenario.start(ReferenceScenario.Kind.SECURED); Traces traces = new Traces()) {
            StringBuilder targets = new StringBuilder("targets:\n  ref:\n    baseUrl: " + sut.storageBaseUri()
                    + "\n    adapter: env\n    capabilities: [" + String.join(", ", sut.capabilities()) + "]\n    properties:\n"
                    // Two at a time, so the run is far from over when the server is stopped.
                    + "      parallelism: '2'\n");
            sut.properties().forEach((k, v) -> targets.append("      ").append(k).append(": '").append(v).append("'\n"));
            Files.writeString(work.resolve("targets.yaml"), targets);
            ProcessBuilder server = new ProcessBuilder(
                    Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                    "-cp", System.getProperty("java.class.path"),
                    TouchstoneMcpApplication.class.getName(),
                    "--spring.profiles.active=stdio",
                    "--touchstone.catalog=" + Path.of("..", "catalog").toAbsolutePath(),
                    "--touchstone.definitions=" + Path.of("..", "definitions").toAbsolutePath(),
                    "--touchstone.targets=" + work.resolve("targets.yaml"),
                    "--touchstone.runs=" + work.resolve("runs"),
                    "--logging.file.name=" + work.resolve("touchstone-mcp-stopped.log"))
                    .redirectError(stderr.toFile());
            server.environment().put("OTEL_EXPORTER_OTLP_ENDPOINT", traces.base());
            Process process = server.start();
            String runId;
            try (BufferedWriter in = process.outputWriter(StandardCharsets.UTF_8);
                 BufferedReader out = process.inputReader(StandardCharsets.UTF_8)) {
                send(in, Map.of("jsonrpc", "2.0", "id", 1, "method", "initialize", "params", Map.of(
                        "protocolVersion", "2025-06-18", "capabilities", Map.of(),
                        "clientInfo", Map.of("name", "stdio-stop-test", "version", "0"))));
                assertThat(replyTo(1, out, stderr).path("id").asInt()).isEqualTo(1);
                send(in, Map.of("jsonrpc", "2.0", "method", "notifications/initialized"));
                runId = call(in, out, stderr, 2, "start_run", Map.of("targetId", "ref")).path("runId").asText();
                JsonNode run;
                int id = 3;
                do {
                    Thread.sleep(50);
                    run = call(in, out, stderr, id++, "get_run", Map.of("runId", runId));
                } while (run.path("completed").asInt() < 5);
                assertThat(run.path("status").asText()).isEqualTo("RUNNING");
                assertThat(sut.storage().residue()).as("the run is at work on the target").isNotEmpty();

                process.destroy();
                assertThat(process.waitFor(30, TimeUnit.SECONDS)).as("the server exits").isTrue();
            } finally {
                process.destroyForcibly();
            }
            assertThat(sut.storage().residue()).as("what the run left on the target").isEmpty();
            RunResult stopped = RunRecords.load(RunDirs.locate(work.resolve("runs"), runId).orElseThrow());
            assertThat(stopped.count(Outcome.PASSED)).isPositive();
            assertThat(stopped.count(Outcome.FAILED)).isZero();
            assertThat(stopped.results()).filteredOn(t -> t.outcome() == Outcome.CANT_TELL).isNotEmpty()
                    .allSatisfy(t -> assertThat(t.reason()).contains("the server was stopped"));
            assertThat(traces.received()).as("the run's own span, which ended last").contains("touchstone run ref", runId);
        }
    }

    /** Takes the traces of a server whose environment names it, as Tempo does. */
    private static final class Traces implements AutoCloseable {

        private final HttpServer server;
        private final List<String> bodies = new CopyOnWriteArrayList<>();

        Traces() throws IOException {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/v1/traces", exchange -> {
                try (exchange) {
                    // Protobuf carries its strings as they are, which is enough to find one.
                    bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.ISO_8859_1));
                    exchange.sendResponseHeaders(200, -1);
                }
            });
            server.start();
        }

        String base() {
            return "http://127.0.0.1:" + server.getAddress().getPort();
        }

        String received() {
            return String.join("", bodies);
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }

    private static JsonNode call(BufferedWriter in, BufferedReader out, Path stderr, int id, String tool,
                                 Map<String, Object> arguments) throws Exception {
        send(in, Map.of("jsonrpc", "2.0", "id", id, "method", "tools/call", "params", Map.of(
                "name", tool, "arguments", arguments)));
        JsonNode reply = replyTo(id, out, stderr);
        assertThat(reply.at("/result/isError").asBoolean()).as("%s failed: %s", tool, reply).isFalse();
        return toolResult(reply);
    }

    private static void send(BufferedWriter in, Map<String, Object> message) throws IOException {
        in.write(JSON.writeValueAsString(message));
        in.newLine();
        in.flush();
    }

    /** A tool's result: its structured content when present, else the JSON its text content carries. */
    private static JsonNode toolResult(JsonNode reply) throws JsonProcessingException {
        JsonNode structured = reply.at("/result/structuredContent");
        return structured.isMissingNode() ? JSON.readTree(reply.at("/result/content/0/text").asText()) : structured;
    }

    /** The reply with this id, skipping notifications; every line must be a JSON-RPC message. */
    private static JsonNode replyTo(int id, BufferedReader out, Path stderr) throws Exception {
        while (true) {
            JsonNode message = firstLine(out, stderr);
            if (message.path("id").asInt(-1) == id) {
                return message;
            }
        }
    }

    private static JsonNode firstLine(BufferedReader out, Path stderr) throws Exception {
        String line;
        try {
            line = CompletableFuture.supplyAsync(() -> {
                try {
                    return out.readLine();
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }).get(REPLY_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            throw new AssertionError("no reply on stdout within " + REPLY_TIMEOUT_SECONDS
                    + " s: the stdio profile started no MCP server (process stderr: " + stderr + ")", e);
        }
        assertThat(line).as("the server closed stdout (process stderr: %s)", stderr).isNotNull();
        try {
            return JSON.readTree(line);
        } catch (JsonProcessingException e) {
            throw new AssertionError("stdout carried a line that is not a protocol message: " + line, e);
        }
    }
}

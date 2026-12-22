package com.ebremer.touchstone.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import com.ebremer.touchstone.clients.ClientLab;
import com.ebremer.touchstone.clients.ClientLabConfig;
import com.ebremer.touchstone.core.catalog.CatalogRepository;
import com.ebremer.touchstone.core.definitions.DefinitionLoader;
import com.ebremer.touchstone.fixtures.client.RefAdapter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

/**
 * {@code touchstone drive} end to end (CLIENT-TESTING.md section 14.2): a registry naming the
 * reference adapter as a command, a client-session service in process, and the results it writes.
 */
class DriveCommandTest {

    @Test
    void drivesARegisteredClientAndWritesTheResults(@TempDir Path tmp) throws Exception {
        int port = freePort();
        URI service = URI.create("http://localhost:" + port + "/touchstone/clients");
        ClientLabConfig config = ClientLabConfig.defaults(service, "127.0.0.1", port).withPrivateInboxes(true);
        try (ClientLab lab = ClientLab.start(config, DefinitionLoader.loadClientRules(Path.of("..", "definitions"),
                CatalogRepository.load(Path.of("..", "catalog"))))) {
            String java = Path.of(System.getProperty("java.home"), "bin", "java").toString().replace("\\", "/");
            String classpath = System.getProperty("java.class.path").replace("\\", "/");
            Path registry = tmp.resolve("adapters.yaml");
            Files.writeString(registry, "services:\n  here: " + service + "\nclients:\n  ref:\n    command: ["
                    + List.of(java, "-cp", classpath, RefAdapter.class.getName()).stream()
                            .map(s -> "\"" + s + "\"").collect(Collectors.joining(", ")) + "]\n");
            Path out = tmp.resolve("results");
            StringWriter stdout = new StringWriter();
            StringWriter stderr = new StringWriter();
            CommandLine cmd = new CommandLine(new TouchstoneCli());
            cmd.setOut(new PrintWriter(stdout));
            cmd.setErr(new PrintWriter(stderr));
            int code = cmd.execute("drive", "--registry", registry.toString(), "--client", "ref",
                    "--definitions", "../definitions", "--catalog", "../catalog",
                    "--rule", "client-put-conditional", "--rule", "client-delete-conditional", "--out", out.toString());
            assertThat(code).as(stdout + "\n" + stderr).isZero();
            assertThat(stdout.toString()).contains("Touchstone reference client: no MUST failure");
            assertThat(stdout.toString()).doesNotContain("#key=");
            JsonNode results = new ObjectMapper().readTree(Files.readString(out.resolve("results.json")));
            for (JsonNode r : results.path("rules")) {
                if (r.path("rule").asText().equals("client-put-conditional")) {
                    assertThat(r.path("outcome").asText()).isEqualTo("passed");
                    assertThat(r.path("drive").path("status").asText()).isEqualTo("completed");
                }
            }
            assertThat(Files.readString(out.resolve("earl.ttl"))).contains("earl:automatic");
            assertThat(out.resolve("junit.xml")).exists();
            assertThat(out.resolve("adapter-logs").resolve("ref.log")).exists();
        }
    }

    /**
     * A service without a second origin cannot judge the rule its third decoy is for (D-0126): the
     * driver does not start its drive, says why, and the drive goes on to the next rule.
     */
    @Test
    void aRuleTheSessionCannotJudgeIsNotDriven(@TempDir Path tmp) throws Exception {
        int port = freePort();
        URI service = URI.create("http://localhost:" + port + "/touchstone/clients");
        ClientLabConfig config = ClientLabConfig.defaults(service, "127.0.0.1", port).withPrivateInboxes(true);
        try (ClientLab lab = ClientLab.start(config, DefinitionLoader.loadClientRules(Path.of("..", "definitions"),
                CatalogRepository.load(Path.of("..", "catalog"))))) {
            String java = Path.of(System.getProperty("java.home"), "bin", "java").toString().replace("\\", "/");
            String classpath = System.getProperty("java.class.path").replace("\\", "/");
            Path registry = tmp.resolve("adapters.yaml");
            Files.writeString(registry, "services:\n  here: " + service + "\nclients:\n  ref:\n    command: ["
                    + List.of(java, "-cp", classpath, RefAdapter.class.getName()).stream()
                            .map(s -> "\"" + s + "\"").collect(Collectors.joining(", ")) + "]\n");
            Path out = tmp.resolve("results");
            StringWriter stdout = new StringWriter();
            StringWriter stderr = new StringWriter();
            CommandLine cmd = new CommandLine(new TouchstoneCli());
            cmd.setOut(new PrintWriter(stdout));
            cmd.setErr(new PrintWriter(stderr));
            int code = cmd.execute("drive", "--registry", registry.toString(), "--client", "ref",
                    "--definitions", "../definitions", "--catalog", "../catalog",
                    "--rule", "client-token-after-metadata-origin-check", "--rule", "client-put-conditional",
                    "--out", out.toString());
            assertThat(code).as(stdout + "\n" + stderr).isZero();
            JsonNode results = new ObjectMapper().readTree(Files.readString(out.resolve("results.json")));
            int seen = 0;
            for (JsonNode r : results.path("rules")) {
                if (r.path("rule").asText().equals("client-token-after-metadata-origin-check")) {
                    seen++;
                    assertThat(r.path("outcome").asText()).isEqualTo("inapplicable");
                    assertThat(r.path("inapplicableBecause").asText()).isEqualTo("origin");
                    assertThat(r.path("drive").path("status").asText()).isEqualTo("not started");
                    assertThat(r.path("drive").path("reason").asText()).contains("no second origin");
                }
                if (r.path("rule").asText().equals("client-put-conditional")) {
                    seen++;
                    assertThat(r.path("drive").path("status").asText()).isEqualTo("completed");
                }
            }
            assertThat(seen).isEqualTo(2);
        }
    }

    @Test
    void anUnregisteredClientProducesNoVerdict(@TempDir Path tmp) throws Exception {
        Path registry = tmp.resolve("adapters.yaml");
        Files.writeString(registry, "services:\n  here: http://localhost:1/touchstone/clients\nclients: {}\n");
        StringWriter stderr = new StringWriter();
        CommandLine cmd = new CommandLine(new TouchstoneCli());
        cmd.setErr(new PrintWriter(stderr));
        int code = cmd.execute("drive", "--registry", registry.toString(), "--client", "nobody",
                "--definitions", "../definitions", "--catalog", "../catalog", "--out", tmp.resolve("r").toString());
        assertThat(code).isEqualTo(TouchstoneCli.HARNESS_ERROR);
        assertThat(stderr.toString()).contains("no client nobody");
    }

    @Test
    void aRuleThatDoesNotExistProducesNoVerdict(@TempDir Path tmp) throws Exception {
        Path registry = tmp.resolve("adapters.yaml");
        Files.writeString(registry, "services:\n  here: http://localhost:1/touchstone/clients\nclients:\n  ref:\n    command: [\"false\"]\n");
        StringWriter stderr = new StringWriter();
        CommandLine cmd = new CommandLine(new TouchstoneCli());
        cmd.setErr(new PrintWriter(stderr));
        int code = cmd.execute("drive", "--registry", registry.toString(), "--client", "ref", "--rule", "client-put-conditonal",
                "--definitions", "../definitions", "--catalog", "../catalog", "--out", tmp.resolve("r").toString());
        assertThat(code).isEqualTo(TouchstoneCli.HARNESS_ERROR);
        assertThat(stderr.toString()).contains("no rule is named client-put-conditonal");
    }

    @Test
    void aClientThatCannotBeConfiguredProducesNoVerdict(@TempDir Path tmp) throws Exception {
        int port = freePort();
        URI service = URI.create("http://localhost:" + port + "/touchstone/clients");
        try (ClientLab lab = ClientLab.start(ClientLabConfig.defaults(service, "127.0.0.1", port),
                DefinitionLoader.loadClientRules(Path.of("..", "definitions"), CatalogRepository.load(Path.of("..", "catalog"))))) {
            String java = Path.of(System.getProperty("java.home"), "bin", "java").toString().replace("\\", "/");
            String classpath = System.getProperty("java.class.path").replace("\\", "/");
            Path registry = tmp.resolve("adapters.yaml");
            Files.writeString(registry, "services:\n  here: " + service + "\nclients:\n  broken:\n    command: [\"" + java
                    + "\", \"-cp\", \"" + classpath + "\", \"" + UnconfigurableAdapter.class.getName() + "\"]\n");
            StringWriter stdout = new StringWriter();
            StringWriter stderr = new StringWriter();
            CommandLine cmd = new CommandLine(new TouchstoneCli());
            cmd.setOut(new PrintWriter(stdout));
            cmd.setErr(new PrintWriter(stderr));
            Path out = tmp.resolve("results");
            int code = cmd.execute("drive", "--registry", registry.toString(), "--client", "broken",
                    "--definitions", "../definitions", "--catalog", "../catalog", "--out", out.toString());
            assertThat(code).as(stdout + "\n" + stderr).isEqualTo(TouchstoneCli.HARNESS_ERROR);
            assertThat(stderr.toString()).contains("nothing was tested").contains("configure ended in internal: no storage library");
            // What there is to say is still written: which rules were not driven, and why.
            assertThat(out.resolve("results.json")).exists();
        }
    }

    /**
     * A client's JSON can hold half a surrogate pair, escaped, which is no character and which UTF-8 cannot
     * write. The results are written all the same, with the half as the client sent it.
     */
    @Test
    void halfASurrogatePairFromTheClientDoesNotLoseTheResults(@TempDir Path tmp) throws Exception {
        int port = freePort();
        URI service = URI.create("http://localhost:" + port + "/touchstone/clients");
        try (ClientLab lab = ClientLab.start(ClientLabConfig.defaults(service, "127.0.0.1", port),
                DefinitionLoader.loadClientRules(Path.of("..", "definitions"), CatalogRepository.load(Path.of("..", "catalog"))))) {
            String java = Path.of(System.getProperty("java.home"), "bin", "java").toString().replace("\\", "/");
            String classpath = System.getProperty("java.class.path").replace("\\", "/");
            Path registry = tmp.resolve("adapters.yaml");
            Files.writeString(registry, "services:\n  here: " + service + "\nclients:\n  half:\n    command: [\"" + java
                    + "\", \"-cp\", \"" + classpath + "\", \"" + HalfSurrogateAdapter.class.getName() + "\"]\n");
            StringWriter stdout = new StringWriter();
            StringWriter stderr = new StringWriter();
            CommandLine cmd = new CommandLine(new TouchstoneCli());
            cmd.setOut(new PrintWriter(stdout));
            cmd.setErr(new PrintWriter(stderr));
            Path out = tmp.resolve("results");
            int code = cmd.execute("drive", "--registry", registry.toString(), "--client", "half",
                    "--definitions", "../definitions", "--catalog", "../catalog", "--out", out.toString());
            assertThat(code).as(stdout + "\n" + stderr).isEqualTo(TouchstoneCli.HARNESS_ERROR);
            assertThat(stderr.toString()).contains("nothing was tested").contains("half a pair");
            JsonNode results = new ObjectMapper().readTree(out.resolve("results.json").toFile());
            assertThat(results.path("rules")).isNotEmpty().anySatisfy(
                    r -> assertThat(r.path("drive").path("reason").asText()).contains("half a pair: \ud800."));
            // The other two are written after it, and are whole.
            assertThat(Files.readString(out.resolve("earl.ttl"))).contains("earl:");
            assertThat(Files.readString(out.resolve("junit.xml"))).contains("</testsuite");
        }
    }

    /** An adapter whose client never gets as far as a request, and says why with half a surrogate pair. */
    public static final class HalfSurrogateAdapter {

        public static void main(String[] args) throws Exception {
            UnconfigurableAdapter.answer("half a pair: \\ud800.");
        }
    }

    /** An adapter whose client never gets as far as a request. */
    public static final class UnconfigurableAdapter {

        public static void main(String[] args) throws Exception {
            answer("no storage library");
        }

        /** Fails every operation with {@code message}, which goes into the JSON as it is. */
        static void answer(String message) throws Exception {
            System.out.println("{\"hello\": {\"protocol\": \"touchstone-driver/1\", \"client\": {\"name\": \"broken\"},"
                    + " \"auth\": [\"bearer\"], \"operations\": [\"discover_storage\"]}}");
            java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(System.in));
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                JsonNode request = new ObjectMapper().readTree(line);
                System.out.println("{\"id\": " + request.get("id") + (request.get("op").asText().equals("shutdown")
                        ? ", \"ok\": true, \"result\": {}}"
                        : ", \"ok\": false, \"error\": {\"kind\": \"internal\", \"message\": \"" + message + "\"}}"));
                if (request.get("op").asText().equals("shutdown")) {
                    return;
                }
            }
        }
    }

    private static int freePort() {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

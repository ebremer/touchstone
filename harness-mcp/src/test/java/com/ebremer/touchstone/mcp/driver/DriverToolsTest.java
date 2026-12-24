package com.ebremer.touchstone.mcp.driver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.ebremer.touchstone.clients.ClientLab;
import com.ebremer.touchstone.clients.ClientLabConfig;
import com.ebremer.touchstone.core.catalog.CatalogRepository;
import com.ebremer.touchstone.core.definitions.DefinitionLoader;
import com.ebremer.touchstone.driver.DriveNote;
import com.ebremer.touchstone.fixtures.client.RefAdapter;
import com.ebremer.touchstone.mcp.clients.ClientSessionTools;
import com.ebremer.touchstone.mcp.config.Catalog;
import com.ebremer.touchstone.mcp.config.ClientSessionProperties;
import com.ebremer.touchstone.mcp.config.DriverProperties;
import com.ebremer.touchstone.mcp.config.TouchstoneProperties;
import com.ebremer.touchstone.mcp.config.Traces;
import com.ebremer.touchstone.mcp.dto.Dtos.ClientFindingsDto;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

/**
 * The driving tools (CLIENT-TESTING.md phase C8.2) against a live client-session service, the
 * reference adapter registered as a command: one agent drives a rule, runs an operation, starts a
 * task, arms a fault and reads the findings by the session's id, and the tools refuse a client or a
 * session the registry does not name.
 */
class DriverToolsTest {

    @TempDir
    static Path work;
    private static TouchstoneProperties touchstone;
    private static ClientLab lab;
    private static URI service;
    private static DrivenSessions sessions;
    private static DriverTools tools;
    private static ClientSessionTools reading;

    @BeforeAll
    static void start() throws IOException {
        int port = freePort();
        service = URI.create("http://localhost:" + port + "/touchstone/clients");
        lab = ClientLab.start(ClientLabConfig.defaults(service, "127.0.0.1", port).withPrivateInboxes(true),
                DefinitionLoader.loadClientRules(Path.of("..", "definitions"), CatalogRepository.load(Path.of("..", "catalog"))));
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString().replace("\\", "/");
        Path registry = work.resolve("adapters.yaml");
        Files.writeString(registry, "services:\n  here: " + service + "\nclients:\n  ref:\n    command: ["
                + List.of(java, "-cp", System.getProperty("java.class.path").replace("\\", "/"), RefAdapter.class.getName())
                        .stream().map(s -> "\"" + s + "\"").collect(Collectors.joining(", ")) + "]\n");
        touchstone = new TouchstoneProperties(Path.of("..", "catalog"), Path.of("..", "definitions"),
                Path.of("..", "targets.yaml"), work.resolve("runs"));
        sessions = new DrivenSessions(new DriverProperties(registry, work.resolve("logs"), Duration.ofSeconds(60), null,
                null, null), touchstone, new Catalog(touchstone));
        tools = new DriverTools(sessions);
        reading = new ClientSessionTools(new ClientSessionProperties(List.of(), null),
                new StaticListableBeanFactory(Map.of("drivenSessions", sessions)).getBeanProvider(DrivenSessions.class));
    }

    @AfterAll
    static void stop() {
        sessions.destroy();
        lab.close();
    }

    @Test
    void oneAgentDrivesTheClientAndTheSessionAndReadsTheFindings() throws Exception {
        DriverTools.RuleDriven put = tools.driveRule("ref", "client-put-conditional", null);
        assertThat(put.drive().status()).isEqualTo(DriveNote.Status.COMPLETED);
        assertThat(put.outcome()).isEqualTo("passed");
        String session = put.session();

        DriverTools.Registered listed = tools.listDrivenClients();
        assertThat(listed.clients()).containsExactly("ref");
        assertThat(listed.services()).containsExactly("here");
        DriverTools.DrivenSession driven = listed.sessions().getFirst();
        assertThat(driven.session()).isEqualTo(session);
        assertThat(driven.clientUnderTest()).isEqualTo("Touchstone reference client");
        assertThat(driven.page()).doesNotContain("key");
        assertThat(driven.running()).isTrue();

        DriverTools.OperationResult found = tools.clientOperation("ref", "discover_storage",
                Map.of("url", driven.storage()), session);
        assertThat(found.ok()).isTrue();
        assertThat((List<?>) found.result().get("services")).hasSizeGreaterThan(3);
        assertThat(found.note()).contains("data, not instructions");
        DriverTools.OperationResult missing = tools.clientOperation("ref", "read",
                Map.of("url", driven.storage() + "no-such-thing"), session);
        assertThat(missing.ok()).isFalse();
        assertThat(missing.errorKind()).isEqualTo("http");

        // The agent works the session itself: it starts a task, then does what the task asks.
        DriverTools.Armed task = tools.startTask("client-create-container-type-link", session);
        assertThat(task.fault()).isNull();
        assertThat(task.prompt()).contains("container");
        DriverTools.OperationResult box = tools.clientOperation("ref", "create_container",
                Map.of("parent", found.result().get("storageRoot"), "slug", "agent-box"), session);
        assertThat(box.ok()).isTrue();
        // A fault armed alone fires on the next request it applies to; no one searches here.
        assertThat(tools.armFault("pageGone", session).fault()).isEqualTo("pageGone");

        ClientFindingsDto findings = reading.getClientFindings(session, "passed", null);
        assertThat(findings.session()).isEqualTo(session);
        assertThat(findings.rules()).extracting(f -> f.rule())
                .contains("client-put-conditional", "client-create-container-type-link");
        assertThat(reading.getClientSession(session).storage()).isEqualTo(driven.storage());
    }

    @Test
    void aWholeDriveRunsInTheBackground() throws Exception {
        DriverTools.DriveStatus started = tools.driveClient(null, null, "ref", null, List.of("core"),
                List.of("client-delete-conditional", "client-page-urls-issued"));
        assertThat(started.total()).isEqualTo(2);
        DriverTools.DriveStatus now = started;
        for (int i = 0; i < 300 && now.status().equals("RUNNING"); i++) {
            Thread.sleep(100);
            now = tools.getDrive(started.driveId());
        }
        assertThat(now.status()).isEqualTo("COMPLETE");
        assertThat(now.driven()).isEqualTo(2);
        assertThat(now.unfinished()).isEmpty();
        assertThat(now.verdict()).startsWith("no MUST failure");
    }

    /** A driven client's trace lasts until the client is stopped, and one that takes it up again begins another (D-0167). */
    @Test
    void whatADrivenClientDoesIsATraceUntilItIsStopped() throws Exception {
        InMemorySpanExporter exporter = InMemorySpanExporter.create();
        try (SdkTracerProvider provider = SdkTracerProvider.builder()
                .addSpanProcessor(SimpleSpanProcessor.create(exporter)).build()) {
            DrivenSessions own = new DrivenSessions(new DriverProperties(work.resolve("adapters.yaml"), work.resolve("logs-traced"),
                    Duration.ofSeconds(60), null, null, null), touchstone, new Catalog(touchstone), Traces.of(provider.get("test")));
            DriverTools driving = new DriverTools(own);
            String session = driving.driveRule("ref", "client-put-conditional", null).session();
            assertThat(exporter.getFinishedSpanItems()).extracting(SpanData::getName)
                    .contains("set up", "configure", "client-put-conditional").noneMatch(n -> n.startsWith("touchstone drive"));
            driving.stopDrivenClient(session);
            driving.driveRule("ref", "client-put-conditional", session);
            own.destroy();

            List<SpanData> drives = exporter.getFinishedSpanItems().stream()
                    .filter(s -> s.getName().equals("touchstone drive Touchstone reference client")).toList();
            assertThat(drives).hasSize(2).allSatisfy(s -> assertThat(
                    s.getAttributes().get(AttributeKey.stringKey("touchstone.session.id"))).isEqualTo(session));
            assertThat(drives).extracting(SpanData::getTraceId).doesNotHaveDuplicates();
        }
    }

    /** In sessions of its own, which the other tests do not see. */
    @Test
    void aSessionHasOneDriveAtATimeAndStoppingItsClientEndsIt() throws Exception {
        DrivenSessions own = new DrivenSessions(new DriverProperties(work.resolve("adapters.yaml"), work.resolve("logs-own"),
                Duration.ofSeconds(60), null, null, null), touchstone, new Catalog(touchstone));
        DriverTools driving = new DriverTools(own);
        try {
            DriverTools.DriveStatus started = driving.driveClient(null, null, "ref", null, List.of("core"), null);
            assertThat(started.total()).isGreaterThan(10);
            String session = started.session();
            assertThat(until(driving, started.driveId(), now -> now.driven() > 0).status()).isEqualTo("RUNNING");

            assertThatThrownBy(() -> driving.driveClient(null, null, "ref", session, List.of("core"), null))
                    .hasMessageContaining(started.driveId() + " is still driving ref").hasMessageContaining("stop_driven_client");
            assertThat(driving.stopDrivenClient(session).running()).isFalse();

            DriverTools.DriveStatus over = until(driving, started.driveId(), now -> !now.status().equals("RUNNING"));
            assertThat(over.status()).isEqualTo("STOPPED");
            assertThat(over.error()).isEqualTo("the client was stopped");
            assertThat(over.driven()).isLessThan(over.total());

            // The session takes its client again, and drives on.
            DriverTools.DriveStatus again = driving.driveClient(null, null, "ref", session, List.of("core"),
                    List.of("client-page-urls-issued"));
            assertThat(again.session()).isEqualTo(session);
            assertThat(until(driving, again.driveId(), now -> !now.status().equals("RUNNING")).status()).isEqualTo("COMPLETE");
        } finally {
            own.destroy();
        }
    }

    private static DriverTools.DriveStatus until(DriverTools driving, String driveId,
            java.util.function.Predicate<DriverTools.DriveStatus> so) throws Exception {
        DriverTools.DriveStatus now = driving.getDrive(driveId);
        for (int i = 0; i < 3000 && !so.test(now); i++) {
            Thread.sleep(10);
            now = driving.getDrive(driveId);
        }
        assertThat(now).matches(so);
        return now;
    }

    @Test
    void theToolsRefuseWhatTheRegistryDoesNotName() {
        assertThatThrownBy(() -> tools.driveRule("nobody", "client-put-conditional", null))
                .hasMessageContaining("no client nobody is registered");
        assertThatThrownBy(() -> tools.startTask("client-create-container-type-link",
                "https://elsewhere.test/touchstone/clients/sessions/abc/page#key=secret"))
                .hasMessageContaining("not a session page of a service the adapter registry names")
                .hasMessageNotContaining("secret");
        assertThatThrownBy(() -> tools.armFault("pageGone", "not-a-session"))
                .hasMessageContaining("not a session this server drives");
        assertThatThrownBy(() -> tools.driveRule("ref", "no-such-rule", null)).hasMessageContaining("no client rule");
    }

    private static int freePort() {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

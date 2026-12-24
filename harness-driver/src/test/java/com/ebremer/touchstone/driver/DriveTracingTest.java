package com.ebremer.touchstone.driver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.ebremer.touchstone.clients.ClientLab;
import com.ebremer.touchstone.clients.ClientLabConfig;
import com.ebremer.touchstone.clients.SessionTracing;
import com.ebremer.touchstone.fixtures.client.RefLwsClient.Flaw;
import com.fasterxml.jackson.databind.JsonNode;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The trace of a drive (D-0167): it says of every rule what the results say, holds the session the client was
 * driven in when the service sends its traces too, and carries no credential (DESIGN.md section 7.2), though the
 * driver gives the client tokens and keys, and the client presents them.
 */
class DriveTracingTest {

    private static final Pattern JWT = Pattern.compile("eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{4,}");
    private static final String DRIVER = "driver";
    private static final String SERVICE = "service";

    private final InMemorySpanExporter exporter = InMemorySpanExporter.create();
    private final SdkTracerProvider provider = SdkTracerProvider.builder()
            .addSpanProcessor(SimpleSpanProcessor.create(exporter)).build();
    private URI service;
    private ClientLab lab;

    @BeforeEach
    void start() throws IOException {
        int port = freePort();
        service = URI.create("http://localhost:" + port + "/touchstone/clients");
        lab = ClientLab.start(ClientLabConfig.defaults(service, "127.0.0.1", port).withPrivateInboxes(true),
                DriverSelfTest.RULES, SessionTracing.of(provider.get(SERVICE)));
    }

    @AfterEach
    void stop() {
        lab.close();
        provider.close();
    }

    @Test
    void aWholeDriveIsTracedAsItsResultsHaveItAndWithoutACredential() throws Exception {
        DriveTracing tracing = DriveTracing.of(provider.get(DRIVER));
        assertThat(tracing.traceId()).isNull();

        Driver.Report report = Driver.drive(DriverSelfTest.inProcess(Flaw.NONE), service, DriverSelfTest.RULES,
                Driver.Options.defaults().withoutPauses(), tracing);
        lab.close();
        List<SpanData> spans = exporter.getFinishedSpanItems();

        assertThat(spans.stream().map(SpanData::getTraceId).distinct()).as("the drive and the session are one trace")
                .containsExactly(tracing.traceId());
        Map<String, SpanData> byId = spans.stream().collect(Collectors.toMap(SpanData::getSpanId, s -> s));
        SpanData root = one(spans, s -> !byId.containsKey(s.getParentSpanId()));
        assertThat(root.getName()).isEqualTo("touchstone drive Touchstone reference client");
        assertThat(root.getStatus().getStatusCode()).isEqualTo(StatusCode.UNSET);
        SpanData setUp = one(spans, s -> s.getName().equals("set up"));
        assertThat(setUp.getParentSpanId()).isEqualTo(root.getSpanId());

        Map<String, String> outcomes = new HashMap<>();
        for (JsonNode r : report.results().path("rules")) {
            outcomes.put(r.path("rule").asText(), r.path("outcome").asText());
        }
        assertThat(number(root, "touchstone.drive.passed"))
                .isEqualTo(outcomes.values().stream().filter("passed"::equals).count()).isGreaterThan(50);
        Map<String, SpanData> rules = spans.stream().filter(s -> text(s, "touchstone.rule.name") != null)
                .collect(Collectors.toMap(SpanData::getName, s -> s));
        List<DriveNote> driven = report.notes().stream().filter(n -> n.status() != DriveNote.Status.NO_DRIVE).toList();
        assertThat(rules.keySet()).isEqualTo(driven.stream().map(DriveNote::rule).collect(Collectors.toSet()));
        for (DriveNote note : driven) {
            SpanData span = rules.get(note.rule());
            assertThat(span.getParentSpanId()).isEqualTo(root.getSpanId());
            assertThat(text(span, "touchstone.drive.status")).isEqualTo(note.status() == DriveNote.Status.COMPLETED
                    ? "completed" : "not started");
        }
        assertThat(spans).filteredOn(s -> "verify_notification".equals(text(s, "touchstone.operation"))).isNotEmpty()
                .as("what the inbox asks for is part of the rule being driven")
                .allMatch(s -> rules.containsKey(byId.get(s.getParentSpanId()).getName()));
        assertThat(spans.stream().filter(s -> s.getStatus().getStatusCode() == StatusCode.ERROR)
                .map(s -> s.getName() + " to " + text(s, "server.address") + ": " + s.getStatus().getDescription()).distinct())
                .as("an error a step is there for is none; a subscription's inbox that is nowhere is one")
                .containsExactly("POST to inbox.invalid: the inbox did not answer");

        SpanData session = one(spans, s -> s.getName().startsWith("client session "));
        assertThat(session.getParentSpanId()).isEqualTo(setUp.getSpanId());
        assertThat(text(session, "touchstone.session.id")).isEqualTo(text(root, "touchstone.session.id"));
        assertThat(number(session, "touchstone.session.passed")).isEqualTo(number(root, "touchstone.drive.passed"));
        List<SpanData> requests = spans.stream().filter(s -> number(s, "touchstone.exchange.seq") != null).toList();
        assertThat(requests.size()).isGreaterThan(100);
        assertThat(requests).allMatch(s -> s.getParentSpanId().equals(session.getSpanId()));
        Set<String> tried = requests.stream().map(s -> s.getAttributes().get(AttributeKey.stringArrayKey("touchstone.rules.passed")))
                .filter(java.util.Objects::nonNull).flatMap(List::stream).collect(Collectors.toSet());
        assertThat(tried).isEqualTo(outcomes.entrySet().stream().filter(e -> e.getValue().equals("passed"))
                .map(Map.Entry::getKey).collect(Collectors.toSet()));
        assertThat(requests).filteredOn(s -> s.getKind() == SpanKind.CLIENT).as("the notifications sent").isNotEmpty()
                .allMatch(s -> text(s, "url.full") == null && text(s, "url.path") == null && text(s, "server.address") != null);

        List<String> texts = new ArrayList<>();
        for (SpanData s : spans) {
            texts.add(s.getName());
            texts.add(String.valueOf(s.getStatus().getDescription()));
            s.getAttributes().forEach((k, v) -> texts.add(k.getKey() + "=" + v));
        }
        assertThat(texts).as("no token").noneMatch(t -> JWT.matcher(t).find());
        assertThat(texts).as("no header, no key").noneMatch(t -> t.contains("Bearer ") || t.contains("#key=")
                || t.contains("\"d\":"));
    }

    @Test
    void aClientThatFailsAMustRuleMakesTheDriveAnError() throws Exception {
        Driver.Report report = Driver.drive(DriverSelfTest.inProcess(Flaw.TOKEN_ALSO_IN_OWN_HEADER), service, DriverSelfTest.RULES,
                Driver.Options.defaults().withoutPauses().withRules(Set.of("client-put-conditional", "client-token-in-authorization-header")),
                DriveTracing.of(provider.get(DRIVER)));
        lab.close();
        List<SpanData> spans = exporter.getFinishedSpanItems();
        SpanData root = one(spans, s -> s.getName().startsWith("touchstone drive"));

        assertThat(report.mustFailed()).isTrue();
        assertThat(root.getStatus().getStatusCode()).isEqualTo(StatusCode.ERROR);
        assertThat(root.getAttributes().get(AttributeKey.stringArrayKey("touchstone.rules.failed")))
                .containsExactly("client-token-in-authorization-header");
        assertThat(spans).filteredOn(s -> s.getInstrumentationScopeInfo().getName().equals(SERVICE)
                && s.getAttributes().get(AttributeKey.stringArrayKey("touchstone.rules.failed")) != null).isNotEmpty()
                .allSatisfy(s -> {
                    assertThat(s.getStatus().getStatusCode()).isEqualTo(StatusCode.ERROR);
                    assertThat(s.getStatus().getDescription()).contains("client-token-in-authorization-header");
                });
    }

    /** What a step does not allow for ends the drive there; the rule and the operation say so. */
    @Test
    void anOperationThatGoesWrongIsAnErrorWhereItHappened() throws Exception {
        Driver.drive(DriverSelfTest.inProcess(Flaw.NONE, line -> !line.contains("\"verification\"") ? line
                        : line.replace("\"kind\":\"verification\"", "\"kind\":\"internal\"")), service, DriverSelfTest.RULES,
                Driver.Options.defaults().withoutPauses().withRules(Set.of("client-inbox-refuses-altered-body")),
                DriveTracing.of(provider.get(DRIVER)));
        List<SpanData> spans = exporter.getFinishedSpanItems();

        SpanData rule = one(spans, s -> s.getName().equals("client-inbox-refuses-altered-body"));
        assertThat(rule.getStatus().getStatusCode()).isEqualTo(StatusCode.ERROR);
        assertThat(text(rule, "touchstone.drive.status")).isEqualTo("stopped");
        assertThat(text(rule, "touchstone.drive.reason")).contains("verify_notification ended in internal");
        assertThat(spans).filteredOn(s -> "internal".equals(text(s, "touchstone.operation.error"))).isNotEmpty()
                .allMatch(s -> s.getStatus().getStatusCode() == StatusCode.ERROR);
    }

    @Test
    void aDriveThatStopsSaysAtWhichStep() throws Exception {
        Driver.drive(DriverSelfTest.inProcess(Flaw.NONE, line -> line.replaceAll("\"etag\":\"(\\\\.|[^\"\\\\])*\"", "\"etag\":null")),
                service, DriverSelfTest.RULES, Driver.Options.defaults().withoutPauses().withRules(Set.of("client-put-conditional")),
                DriveTracing.of(provider.get(DRIVER)));

        SpanData rule = one(exporter.getFinishedSpanItems(), s -> s.getName().equals("client-put-conditional"));
        assertThat(rule.getStatus().getStatusCode()).isEqualTo(StatusCode.ERROR);
        assertThat(number(rule, "touchstone.drive.step")).isEqualTo(2);
        assertThat(text(rule, "touchstone.drive.reason")).isEqualTo("/metadata/etag selects nothing in the result of read");
    }

    @Test
    void aDriveThatCannotStartEndsItsTraceWithWhy() throws Exception {
        URI nobody = URI.create("http://localhost:" + freePort() + "/touchstone/clients");
        assertThatThrownBy(() -> Driver.drive(DriverSelfTest.inProcess(Flaw.NONE), nobody, DriverSelfTest.RULES,
                Driver.Options.defaults(), DriveTracing.of(provider.get(DRIVER)))).isInstanceOf(IOException.class);

        SpanData root = one(exporter.getFinishedSpanItems(), s -> s.getName().startsWith("touchstone drive"));
        assertThat(root.getStatus().getStatusCode()).isEqualTo(StatusCode.ERROR);
        assertThat(text(root, "error.type")).contains("ConnectException");
    }

    /** The driver's own settings can hold the credential of the place its traces go to. */
    @Test
    void anAdapterIsNotGivenTheSettingsOfTheDriversTraces() {
        Map<String, String> environment = new HashMap<>(Map.of("PATH", "/bin", "OTEL_EXPORTER_OTLP_HEADERS", "authorization=secret",
                "OTEL_SERVICE_NAME", "touchstone"));
        AdapterLauncher.prepare(environment, Map.of("OTEL_SERVICE_NAME", "the-client", "MODE", "test"));
        assertThat(environment).containsExactlyInAnyOrderEntriesOf(
                Map.of("PATH", "/bin", "OTEL_SERVICE_NAME", "the-client", "MODE", "test"));
    }

    private static SpanData one(List<SpanData> spans, java.util.function.Predicate<SpanData> which) {
        List<SpanData> found = spans.stream().filter(which).toList();
        assertThat(found).extracting(SpanData::getName).hasSize(1);
        return found.getFirst();
    }

    private static String text(SpanData span, String key) {
        return span.getAttributes().get(AttributeKey.stringKey(key));
    }

    private static Long number(SpanData span, String key) {
        return span.getAttributes().get(AttributeKey.longKey(key));
    }

    private static int freePort() throws IOException {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
        }
    }
}

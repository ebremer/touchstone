package com.ebremer.touchstone.core.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

import com.ebremer.touchstone.core.catalog.CatalogRepository;
import com.ebremer.touchstone.core.catalog.Requirement;
import com.ebremer.touchstone.core.definitions.DefinitionLoader;
import com.ebremer.touchstone.core.definitions.Definitions;
import com.ebremer.touchstone.core.definitions.StepDefinition;
import com.ebremer.touchstone.core.definitions.TestDefinition;
import com.ebremer.touchstone.core.exec.ProvisioningException;
import com.ebremer.touchstone.core.exec.Target;
import com.ebremer.touchstone.core.results.Outcome;
import com.ebremer.touchstone.core.results.RunResult;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.SpanId;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** A run as a trace (D-0136): the shape of it, what its spans say, and what the target is sent. */
class RunTracingTest {

    private static Definitions definitions;

    private final InMemorySpanExporter spans = InMemorySpanExporter.create();
    private final SdkTracerProvider provider =
            SdkTracerProvider.builder().addSpanProcessor(SimpleSpanProcessor.create(spans)).build();
    private final List<String> traceparents = new CopyOnWriteArrayList<>();

    @BeforeAll
    static void load() {
        Set<String> catalog = CatalogRepository.load(Path.of("..", "catalog")).stream()
                .map(Requirement::iri).collect(Collectors.toSet());
        definitions = DefinitionLoader.load(Path.of("..", "definitions"), catalog);
    }

    @AfterEach
    void close() {
        provider.close();
    }

    @Test
    void aRunIsOneTraceOfItsTestsTheirStepsAndEveryRequest() throws Exception {
        RunTracing tracing = tracing(false);
        RunResult run = run(tracing, get("?access_token=s3cret&page=2", 200));

        assertThat(run.results().getFirst().outcome()).isEqualTo(Outcome.PASSED);
        List<SpanData> all = spans.getFinishedSpanItems();
        assertThat(all).extracting(SpanData::getTraceId).containsOnly(tracing.traceId());
        SpanData root = named("touchstone run stub");
        assertThat(root.getParentSpanId()).isEqualTo(SpanId.getInvalid());
        assertThat(root.getAttributes().get(AttributeKey.longKey("touchstone.run.passed"))).isEqualTo(1);
        assertThat(root.getAttributes().get(RunTracing.RUN_CONFORMANT)).isTrue();
        assertThat(root.getStatus().getStatusCode()).isEqualTo(StatusCode.UNSET);
        SpanData test = named("engine/trace#probe");
        assertThat(test.getParentSpanId()).isEqualTo(root.getSpanId());
        assertThat(test.getAttributes().get(RunTracing.TEST_LEVEL)).isEqualTo("MUST");
        assertThat(test.getAttributes().get(RunTracing.TEST_OUTCOME)).isEqualTo("passed");
        assertThat(children(test)).extracting(SpanData::getName).containsExactly("set up", "probe it", "clean up");

        // The run root and the test's container are made and deleted, and the step sends its request.
        assertThat(requestsUnder(root)).containsExactly("POST 201", "HEAD 404");
        assertThat(requestsUnder(named("set up"))).containsExactly("POST 201");
        SpanData request = children(named("probe it")).getFirst();
        assertThat(request.getKind()).isEqualTo(SpanKind.CLIENT);
        assertThat(request.getAttributes().get(AttributeKey.stringKey("url.full")))
                .as("a credential in a query string is redacted").endsWith("/probe?access_token=[REDACTED]&page=2");
        assertThat(traceparents).as("nothing more is sent unless asked for").containsOnly("none");
    }

    @Test
    void aFailureIsAnErrorOnTheTestAndTheStepThatFoundItAndNotOnTheRequest() throws Exception {
        RunResult run = run(tracing(false), get("", 418));

        assertThat(run.conformant()).isFalse();
        SpanData step = named("probe it");
        assertThat(step.getStatus().getStatusCode()).isEqualTo(StatusCode.ERROR);
        assertThat(step.getAttributes().get(RunTracing.STEP_OUTCOME)).isEqualTo("failed");
        assertThat(step.getAttributes().get(RunTracing.EXPECTED)).contains("418");
        assertThat(step.getAttributes().get(RunTracing.ACTUAL)).contains("200");
        assertThat(named("engine/trace#probe").getStatus().getStatusCode()).isEqualTo(StatusCode.ERROR);
        assertThat(named("engine/trace#probe").getStatus().getDescription()).contains("418").contains("200");
        assertThat(named("touchstone run stub").getStatus().getDescription()).startsWith("1 MUST test(s)");
        assertThat(children(step).getFirst().getStatus().getStatusCode()).isEqualTo(StatusCode.UNSET);
    }

    @Test
    void aRefusalATestAsksForIsNoError() throws Exception {
        run(tracing(false), get("missing", 404));

        assertThat(requestsUnder(named("probe it"))).containsExactly("GET 404");
        assertThat(spans.getFinishedSpanItems()).extracting(s -> s.getStatus().getStatusCode())
                .containsOnly(StatusCode.UNSET);
    }

    @Test
    void aTestThatDoesNotApplyIsNoErrorAndSaysWhy() throws Exception {
        TestDefinition t = get("", 200);
        run(tracing(false), new TestDefinition(t.id(), t.module(), t.name(), t.iri(), t.type(), t.label(), t.level(),
                t.status(), t.requirements(), t.traits(), List.of("Authentication"), t.identity(), List.of(), null,
                t.steps(), t.directory()));

        SpanData test = named(t.id());
        assertThat(test.getAttributes().get(RunTracing.TEST_OUTCOME)).isEqualTo("inapplicable");
        assertThat(test.getAttributes().get(RunTracing.TEST_REASON)).contains("Authentication");
        assertThat(test.getStatus().getStatusCode()).isEqualTo(StatusCode.UNSET);
    }

    @Test
    void theTargetIsSentTheSpanOfEachRequestWhenTheRunAsksForIt() throws Exception {
        run(tracing(true), get("", 200));

        List<String> sent = spans.getFinishedSpanItems().stream().filter(s -> s.getKind() == SpanKind.CLIENT)
                .map(s -> "00-" + s.getTraceId() + "-" + s.getSpanId() + "-"
                        + s.getSpanContext().getTraceFlags().asHex()).toList();
        assertThat(traceparents).containsExactlyInAnyOrderElementsOf(sent);
    }

    @Test
    void aRunThatCannotStartIsATraceToo() {
        Target gone = new Target("stub", URI.create("http://127.0.0.1:1/"), "env", Map.of(), Set.of());

        assertThatThrownBy(() -> Engine.run(gone, definitions, List.of(get("", 200)), null, tracing(false)))
                .isInstanceOf(ProvisioningException.class);
        assertThat(named("touchstone run stub").getStatus().getStatusCode()).isEqualTo(StatusCode.ERROR);
        assertThat(named("POST").getStatus().getStatusCode()).isEqualTo(StatusCode.ERROR);
        assertThat(named("POST").getAttributes().get(AttributeKey.stringKey("error.type"))).contains("Exception");
    }

    private RunTracing tracing(boolean propagate) {
        return RunTracing.of(provider.get("test"), propagate);
    }

    private RunResult run(RunTracing tracing, TestDefinition test) throws Exception {
        StubTarget.Handler handler = exchange -> {
            String sent = exchange.getRequestHeaders().getFirst("traceparent");
            traceparents.add(sent == null ? "none" : sent);
            if (exchange.getRequestURI().getPath().equals("/probe")) {
                StubTarget.answer(exchange, 200, Map.of(), "ok");
                return true;
            }
            return false;
        };
        try (StubTarget stub = StubTarget.start(handler)) {
            return Engine.run(new Target("stub", stub.base(), "env", Map.of(), Set.of()), definitions, List.of(test),
                    null, tracing);
        }
    }

    /** One step: an anonymous GET of the stub's {@code probe}, or of the sibling or query given. */
    private static TestDefinition get(String what, int expected) throws Exception {
        String url = what.isEmpty() || what.startsWith("?") ? "${target.baseUrl}probe" + what : "${target.baseUrl}" + what;
        StepDefinition step = new StepDefinition("probe it", "anonymous", false,
                Templates.JSON.readTree("{\"method\": \"GET\", \"url\": \"" + url + "\"}"),
                Templates.JSON.readTree("{\"statusCode\": " + expected + "}"));
        return new TestDefinition("engine/trace#probe", "engine/trace", "probe", Definitions.BASE + "engine/trace#probe",
                "ValidationTest", "a run is traced", "MUST", "Proposed", List.of(), List.of("Get"), List.of(), null,
                List.of(), null, List.of(step), Path.of("..", "definitions", "lws10"));
    }

    private SpanData named(String name) {
        return spans.getFinishedSpanItems().stream().filter(s -> s.getName().equals(name)).findFirst().orElseThrow();
    }

    private List<SpanData> children(SpanData parent) {
        return spans.getFinishedSpanItems().stream().filter(s -> s.getParentSpanId().equals(parent.getSpanId()))
                .sorted(java.util.Comparator.comparingLong(SpanData::getStartEpochNanos)).toList();
    }

    private List<String> requestsUnder(SpanData parent) {
        return children(parent).stream().filter(s -> s.getKind() == SpanKind.CLIENT).map(s -> s.getName() + " "
                + s.getAttributes().get(AttributeKey.longKey("http.response.status_code"))).toList();
    }
}

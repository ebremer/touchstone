package com.ebremer.touchstone.fixtures.definitions;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.ebremer.touchstone.core.catalog.CatalogRepository;
import com.ebremer.touchstone.core.catalog.Requirement;
import com.ebremer.touchstone.core.definitions.DefinitionLoader;
import com.ebremer.touchstone.core.definitions.Definitions;
import com.ebremer.touchstone.core.engine.Engine;
import com.ebremer.touchstone.core.engine.RunTracing;
import com.ebremer.touchstone.core.exec.Target;
import com.ebremer.touchstone.core.results.Outcome;
import com.ebremer.touchstone.core.results.RunResult;
import com.ebremer.touchstone.core.results.TestResult;
import com.ebremer.touchstone.fixtures.ReferenceScenario;
import com.ebremer.touchstone.fixtures.ReferenceScenario.Kind;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import org.junit.jupiter.api.Test;

/**
 * The trace of whole runs against the reference deployments (D-0136): it says of every test what the
 * results say, and it carries no credential (DESIGN.md section 7.2), though these runs mint, exchange,
 * present and are answered with many, and the broken deployment has the checks on them fail.
 */
class TracedRunTest {

    /** A signed token's header and the start of its claims, wherever it appears. */
    private static final Pattern JWT = Pattern.compile("eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{4,}");

    @Test
    void aWholeRunIsTracedAsItsResultsHaveItAndWithoutACredential() {
        check(Kind.SECURED);
    }

    @Test
    void soIsARunWhoseAuthorizationServerIsBroken() {
        RunResult run = check(Kind.BROKEN_AUTHORIZATION_SERVER);
        assertThat(run.count(Outcome.FAILED)).isPositive();
    }

    private static RunResult check(Kind kind) {
        Set<String> catalog = CatalogRepository.load(Path.of("..", "catalog")).stream()
                .map(Requirement::iri).collect(Collectors.toSet());
        Definitions definitions = DefinitionLoader.load(Path.of("..", "definitions"), catalog);
        InMemorySpanExporter exporter = InMemorySpanExporter.create();
        RunResult run;
        List<SpanData> spans;
        Map<String, String> properties;
        try (SdkTracerProvider provider = SdkTracerProvider.builder()
                     .addSpanProcessor(SimpleSpanProcessor.create(exporter)).build();
             ReferenceScenario scenario = ReferenceScenario.start(kind)) {
            properties = scenario.properties();
            Target target = new Target("reference", scenario.storageBaseUri(), "env", properties,
                    new LinkedHashSet<>(scenario.capabilities()));
            run = Engine.run(target, definitions, definitions.tests(), Engine.ProgressListener.NONE,
                    RunTracing.of(provider.get("test"), false));
            spans = exporter.getFinishedSpanItems();    // closing the provider empties the exporter
        }
        Map<String, SpanData> byId = spans.stream().collect(Collectors.toMap(SpanData::getSpanId, s -> s));

        assertThat(spans).hasSizeGreaterThan(2000);
        // The fixture host asks for the storage's key on a thread of its own when a delivery arrives.
        assertThat(spans.stream().filter(s -> !byId.containsKey(s.getParentSpanId()))
                .map(s -> s.getName() + " " + s.getAttributes().get(AttributeKey.stringKey("url.full"))).toList())
                .as("one root, the run").containsExactly("touchstone run reference null");
        assertThat(spans.stream().map(SpanData::getTraceId).distinct()).as("one trace").hasSize(1);
        assertThat(spans).filteredOn(s -> s.getKind() == SpanKind.CLIENT).hasSizeGreaterThan(1000)
                .allMatch(s -> s.getAttributes().get(AttributeKey.stringKey("url.full")) != null);

        Map<String, SpanData> tests = spans.stream()
                .filter(s -> s.getAttributes().get(AttributeKey.stringKey("touchstone.test.id")) != null)
                .collect(Collectors.toMap(SpanData::getName, s -> s));
        assertThat(tests.keySet()).isEqualTo(run.results().stream().map(TestResult::testId).collect(Collectors.toSet()));
        for (TestResult r : run.results()) {
            SpanData span = tests.get(r.testId());
            assertThat(span.getAttributes().get(AttributeKey.stringKey("touchstone.test.outcome")))
                    .as(r.testId()).isEqualTo(r.outcome().earl());
            boolean error = r.outcome() == Outcome.FAILED || r.outcome() == Outcome.CANT_TELL;
            assertThat(span.getStatus().getStatusCode() == StatusCode.ERROR).as(r.testId()).isEqualTo(error);
        }

        List<String> texts = new ArrayList<>();
        for (SpanData s : spans) {
            texts.add(s.getName());
            texts.add(String.valueOf(s.getStatus().getDescription()));
            s.getAttributes().forEach((k, v) -> texts.add(k.getKey() + "=" + v));
        }
        assertThat(texts).as("no token").noneMatch(t -> JWT.matcher(t).find());
        assertThat(texts).as("no Authorization header").noneMatch(t -> t.contains("Bearer ey"));
        // The private keys the harness signs with, and any other secret the target is registered with.
        List<String> secrets = properties.values().stream().flatMap(v -> Pattern.compile("\"d\"\\s*:\\s*\"([^\"]+)\"")
                .matcher(v).results().map(m -> m.group(1))).toList();
        assertThat(secrets).isNotEmpty();
        assertThat(texts).as("no private key").noneMatch(t -> secrets.stream().anyMatch(t::contains));
        return run;
    }
}

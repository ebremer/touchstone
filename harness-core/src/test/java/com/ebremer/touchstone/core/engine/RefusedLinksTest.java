package com.ebremer.touchstone.core.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import com.ebremer.touchstone.core.catalog.CatalogRepository;
import com.ebremer.touchstone.core.catalog.Requirement;
import com.ebremer.touchstone.core.definitions.DefinitionLoader;
import com.ebremer.touchstone.core.definitions.Definitions;
import com.ebremer.touchstone.core.definitions.StepDefinition;
import com.ebremer.touchstone.core.definitions.TestDefinition;
import com.ebremer.touchstone.core.exec.Target;
import com.ebremer.touchstone.core.results.Outcome;
import com.ebremer.touchstone.core.results.TestResult;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What a prerequisite comes to when the storage refuses to create it with its links (EXECUTION.md section 4.3, D-0180). */
class RefusedLinksTest {

    private static Definitions definitions;

    /** The creates of a data resource the stub was sent: "linked" for one with a Link header, else "bare". */
    private final List<String> creates = new CopyOnWriteArrayList<>();

    @BeforeAll
    static void load() {
        Set<String> catalog = CatalogRepository.load(Path.of("..", "catalog")).stream()
                .map(Requirement::iri).collect(Collectors.toSet());
        definitions = DefinitionLoader.load(Path.of("..", "definitions"), catalog);
    }

    @Test
    void aStorageThatRefusesTheLinksAloneMakesTheTestInapplicable() throws Exception {
        TestResult result = run(LINKED, 409, linked -> linked);

        assertThat(result.outcome()).isEqualTo(Outcome.INAPPLICABLE);
        assertThat(result.reason()).contains("create one").contains("answered 409").contains("without its Link header");
        assertThat(creates).containsExactly("linked", "bare");
        assertThat(result.steps()).extracting(s -> s.name()).contains("prerequisite: create one, without its links");
    }

    @Test
    void aStorageThatRefusesTheCreateWithoutThemTooIsUndecided() throws Exception {
        TestResult result = run(LINKED, 403, linked -> true);

        assertThat(result.outcome()).isEqualTo(Outcome.CANT_TELL);
        assertThat(result.reason()).contains("answered 403").doesNotContain("without its Link header");
        assertThat(creates).containsExactly("linked", "bare");
    }

    @Test
    void aServerErrorIsNoRefusal() throws Exception {
        TestResult result = run(LINKED, 500, linked -> linked);

        assertThat(result.outcome()).isEqualTo(Outcome.CANT_TELL);
        assertThat(creates).containsExactly("linked");
    }

    @Test
    void aCreateThatHasNoLinksIsNotAskedForAgain() throws Exception {
        TestResult result = run("", 409, linked -> true);

        assertThat(result.outcome()).isEqualTo(Outcome.CANT_TELL);
        assertThat(creates).containsExactly("bare");
    }

    @Test
    void aStorageThatTakesTheLinksIsAskedOnce() throws Exception {
        TestResult result = run(LINKED, 409, linked -> false);

        assertThat(result.outcome()).as(result.reason()).isEqualTo(Outcome.PASSED);
        assertThat(creates).containsExactly("linked");
    }

    private static final String LINKED = ", \"linkHeaders\": [{\"rel\": \"type\", \"href\": \"https://example.org/Note\"}]";

    private TestResult run(String links, int refusal, Predicate<Boolean> refused) throws IOException {
        StubTarget.Handler handler = exchange -> {
            String method = exchange.getRequestMethod();
            if (method.equals("GET") && exchange.getRequestURI().getPath().endsWith("/one")) {
                StubTarget.answer(exchange, 200, Map.of(), "one");
                return true;
            }
            if (!method.equals("POST") || exchange.getRequestHeaders().getFirst("Content-Type") == null) {
                return false;
            }
            boolean linked = exchange.getRequestHeaders().getFirst("Link") != null;
            creates.add(linked ? "linked" : "bare");
            if (refused.test(linked)) {
                StubTarget.answer(exchange, refusal, Map.of(), null);
            } else {
                StubTarget.answer(exchange, 201, Map.of("Location", exchange.getRequestURI().getPath() + "one"), null);
            }
            return true;
        };
        StepDefinition step = new StepDefinition("read it", null, false,
                Templates.JSON.readTree("{\"method\": \"GET\", \"url\": \"${one}\"}"),
                Templates.JSON.readTree("{\"statusCode\": 200}"));
        try (StubTarget storage = StubTarget.start(handler)) {
            Target target = new Target("stub", storage.base(), "env", Map.of(), Set.of());
            TestDefinition test = new TestDefinition("engine/links#links", "engine/links", "links",
                    Definitions.BASE + "engine/links#links", "ValidationTest", "a prerequisite with links", "MUST",
                    "Proposed", List.of(), List.of("Get"), List.of(), null, List.of(),
                    Templates.JSON.readTree("{\"hierarchy\": [{\"dataResource\": \"one\", \"contentType\": \"text/plain\","
                            + " \"body\": \"one\"" + links + "}]}"),
                    List.of(step), Path.of("..", "definitions", "lws10"));
            return Engine.runOne(target, definitions, test);
        }
    }
}

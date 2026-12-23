package com.ebremer.touchstone.core.definitions;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

/**
 * The media variables of format 0.18.0 (EXECUTION.md section 3): the engine's table is the
 * contract's, and the lint knows their names.
 */
class MediaTypesTest {

    /** A row of EXECUTION.md section 3's table: {@code | `media.<name>` | `<media type>`: ...}. */
    private static final Pattern ROW = Pattern.compile("^\\| `media\\.([A-Za-z][A-Za-z0-9]*)` \\| `([^`]+)`",
            Pattern.MULTILINE);
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void theEngineNamesExactlyTheMediaTypesOfTheContract() throws IOException {
        String execution = Files.readString(DefinitionLoaderTest.DEFINITIONS.resolve("EXECUTION.md"));
        Map<String, String> table = new LinkedHashMap<>();
        Matcher m = ROW.matcher(execution);
        while (m.find()) {
            table.put(m.group(1), m.group(2));
        }
        assertThat(MediaTypes.VARIABLES).containsExactlyEntriesOf(table);
    }

    @Test
    void aMediaVariableResolvesByName() {
        assertThat(MediaTypes.of("media.lws")).isEqualTo("application/ld+json; profile=\"https://www.w3.org/ns/lws/v1\"");
        assertThat(MediaTypes.of("media.storageDescription")).isEqualTo("application/cid");
        assertThat(MediaTypes.of("media.typeQuery")).isEqualTo("application/lws-query+json");
        assertThat(MediaTypes.of("media.container")).isNull();
        assertThat(MediaTypes.of("lws")).isNull();
    }

    @Test
    void theLintRefusesAMediaVariableTheContractDoesNotName() throws IOException {
        Definitions defs = DefinitionLoader.load(DefinitionLoaderTest.DEFINITIONS, DefinitionLoaderTest.CATALOG);
        StepDefinition step = new StepDefinition("read it", null, false,
                JSON.readTree("""
                        {"method": "GET", "url": "${test.container}", "accept": "image/png, ${media.lws};q=0.1"}"""),
                JSON.readTree("""
                        {"statusCode": 200, "contentType": "${media.container}"}"""));
        TestDefinition prereqs = test("lint-prereq", JSON.readTree("""
                {"hierarchy": [{"dataResource": "doc", "contentType": "${media.typo}", "body": "{}"}]}"""), step);

        List<String> errors = DefinitionLint.check(List.of(prereqs), defs.identities(), null);

        assertThat(errors).anyMatch(e -> e.contains("${media.container}") && e.contains("not a media type"));
        assertThat(errors).anyMatch(e -> e.contains("${media.typo}") && e.contains("not a media type"));
        assertThat(errors).noneMatch(e -> e.contains("${media.lws}"));
    }

    /** The engine binds no capture there, since several elements may match, so a later step's use of it is unbound. */
    @Test
    void theLintRefusesACaptureOnAnArraysElements() throws IOException {
        Definitions defs = DefinitionLoader.load(DefinitionLoaderTest.DEFINITIONS, DefinitionLoaderTest.CATALOG);
        for (String quantifier : List.of("some", "every", "none")) {
            StepDefinition step = new StepDefinition("read it", null, false,
                    JSON.readTree("""
                            {"method": "GET", "url": "${test.container}"}"""),
                    JSON.readTree("""
                            {"statusCode": 200, "json": [{"pointer": "/id", "capture": "outer"},
                              {"pointer": "/items", "%s": [{"pointer": "/id", "capture": "inner"}]}]}""".formatted(quantifier)));
            StepDefinition next = new StepDefinition("read both", null, false,
                    JSON.readTree("""
                            {"method": "GET", "url": "${outer}?${inner}"}"""), JSON.readTree("""
                            {"statusCode": 200}"""));

            List<String> errors = DefinitionLint.check(List.of(test("lint-capture", JSON.readTree("{}"), step, next)),
                    defs.identities(), null);

            assertThat(errors).as(quantifier).anyMatch(e -> e.contains("capture inside some, every or none"));
            assertThat(errors).as(quantifier).anyMatch(e -> e.contains("${inner}")).noneMatch(e -> e.contains("${outer}"));
        }
    }

    private static TestDefinition test(String name, com.fasterxml.jackson.databind.JsonNode prereqs,
                                       StepDefinition... steps) {
        return new TestDefinition("engine/media#" + name, "engine/media", name, Definitions.BASE + "engine/media#" + name,
                "ValidationTest", "media variables", "MUST", "Proposed", List.of(), List.of("Get"), List.of(), null,
                List.of(), prereqs, List.of(steps), Path.of("..", "definitions", "lws10"));
    }
}

package com.ebremer.touchstone.mcp.definitions;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import com.ebremer.touchstone.core.catalog.Requirement;
import com.ebremer.touchstone.core.definitions.DefinitionLoader;
import com.ebremer.touchstone.core.definitions.Definitions;
import com.ebremer.touchstone.core.definitions.TestDefinition;
import com.ebremer.touchstone.mcp.config.Catalog;
import com.ebremer.touchstone.mcp.config.TouchstoneProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The YAML-LD test definitions, loaded once at startup: they are repository content, not
 * input. Loading validates and lints them against the loaded catalog (definitions/EXECUTION.md
 * section 2), so a server that starts can run every test it lists, and a set of definitions
 * that cannot be run stops the server rather than failing one tool call at a time.
 */
public final class TestDefinitions {

    private static final Logger log = LoggerFactory.getLogger(TestDefinitions.class);

    private final Definitions definitions;

    /**
     * @throws IllegalStateException when the configured directory is not there, or when there is no catalog to
     *                               check the definitions against (D-0150)
     */
    public TestDefinitions(TouchstoneProperties props, Catalog catalog) {
        Path dir = props.definitionsDir();
        if (!Files.isDirectory(dir.resolve("lws10"))) {
            String problem = "no definitions at " + dir.toAbsolutePath() + " (expected lws10/)";
            if (props.definitions() != null) {
                throw new IllegalStateException(problem + " (touchstone.definitions)");
            }
            log.warn("{}: touchstone.definitions is not set, so there are no tests to run", problem);
            this.definitions = null;
            return;
        }
        if (catalog.all().isEmpty()) {
            throw new IllegalStateException("there is no catalog to check the requirements that the definitions at "
                    + dir.toAbsolutePath() + " cite: set touchstone.catalog");
        }
        this.definitions = DefinitionLoader.load(dir,
                catalog.all().stream().map(Requirement::iri).collect(Collectors.toSet()));
    }

    /** The definitions, for the engine; empty tools list nothing when none are configured. */
    public Definitions definitions() {
        if (definitions == null) {
            throw new IllegalStateException("no definitions are configured (touchstone.definitions)");
        }
        return definitions;
    }

    public List<TestDefinition> all() {
        return definitions == null ? List.of() : definitions.tests();
    }

    /** The tests a selector names: all, a module, a manifest path, a test id or a test name. */
    public List<TestDefinition> select(String selector) {
        return definitions == null ? List.of() : definitions.select(selector);
    }

    public Optional<TestDefinition> find(String idOrName) {
        return definitions == null ? Optional.empty() : definitions.find(idOrName);
    }
}

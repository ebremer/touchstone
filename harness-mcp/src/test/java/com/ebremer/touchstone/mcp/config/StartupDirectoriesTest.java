package com.ebremer.touchstone.mcp.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.ebremer.touchstone.mcp.definitions.TestDefinitions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * What the server does about a catalog or definitions directory that is not there (D-0150): it refuses one that is
 * set, which is a mistake, and starts without one that is not, since reading client sessions needs neither.
 *
 * <p>The tests run in the module's own directory, where neither default is.
 */
class StartupDirectoriesTest {

    private static final Path CATALOG = Path.of("..", "catalog");
    private static final Path DEFINITIONS = Path.of("..", "definitions");

    @TempDir
    Path work;

    private final ApplicationContextRunner server = new ApplicationContextRunner().withUserConfiguration(HarnessConfig.class);

    @Test
    void aCatalogThatIsSetMustBeThereAndHoldSomething() throws IOException {
        Path empty = Files.createDirectory(work.resolve("empty"));
        for (Path dir : List.of(work.resolve("typo"), empty)) {
            assertThatThrownBy(() -> new Catalog(props(dir, null))).isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining(dir.toString()).hasMessageContaining("touchstone.catalog");
        }
    }

    @Test
    void definitionsThatAreSetMustBeThere() throws IOException {
        Path empty = Files.createDirectory(work.resolve("empty"));
        for (Path dir : List.of(work.resolve("typo"), empty)) {
            TouchstoneProperties props = props(CATALOG, dir);
            Catalog catalog = new Catalog(props);
            assertThatThrownBy(() -> new TestDefinitions(props, catalog)).isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining(dir.toString()).hasMessageContaining("touchstone.definitions");
        }
    }

    /** Without the check, every requirement they cite would go unchecked. */
    @Test
    void definitionsNeedACatalog() {
        TouchstoneProperties props = props(null, DEFINITIONS);
        Catalog catalog = new Catalog(props);
        assertThat(catalog.all()).isEmpty();
        assertThatThrownBy(() -> new TestDefinitions(props, catalog)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("set touchstone.catalog");
    }

    @Test
    void neitherSetIsNoMistake() {
        TouchstoneProperties props = props(null, null);
        Catalog catalog = new Catalog(props);
        TestDefinitions definitions = new TestDefinitions(props, catalog);
        assertThat(catalog.all()).isEmpty();
        assertThat(definitions.all()).isEmpty();
        assertThat(definitions.select("all")).isEmpty();
        assertThat(definitions.find("getContainer")).isEmpty();
    }

    /** The same through the settings, as an operator gives them: the server starts, or says which one is wrong. */
    @Test
    void aMistakenSettingStopsTheServer() {
        server.run(started -> assertThat(started).hasNotFailed());
        server.withPropertyValues("touchstone.catalog=" + CATALOG, "touchstone.definitions=" + DEFINITIONS)
                .run(started -> {
                    assertThat(started).hasNotFailed();
                    assertThat(started.getBean(TestDefinitions.class).all()).isNotEmpty();
                });
        server.withPropertyValues("touchstone.catalog=" + work.resolve("typo"))
                .run(refused -> assertThat(refused).getFailure().hasRootCauseInstanceOf(IllegalStateException.class)
                        .rootCause().hasMessageContaining("touchstone.catalog"));
        server.withPropertyValues("touchstone.catalog=" + CATALOG, "touchstone.definitions=" + work.resolve("typo"))
                .run(refused -> assertThat(refused).getFailure().hasRootCauseInstanceOf(IllegalStateException.class)
                        .rootCause().hasMessageContaining("touchstone.definitions"));
    }

    private TouchstoneProperties props(Path catalog, Path definitions) {
        return new TouchstoneProperties(catalog, definitions, work.resolve("targets.yaml"), work.resolve("runs"));
    }
}

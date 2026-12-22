package com.ebremer.touchstone.core.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.util.Map;
import java.util.Set;

import com.ebremer.touchstone.core.exec.ProvisioningException;
import com.ebremer.touchstone.core.exec.Target;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** What a run takes for something it created, and where it sends credentials (EXECUTION.md sections 5.2 and 10). */
class ReachTest {

    private static final URI PARENT = URI.create("https://storage.example/data/run/");

    @ParameterizedTest
    @ValueSource(strings = {
            "https://storage.example/data/run/test/",
            "https://STORAGE.example:443/data/run/test/",
            // A server may name what it creates as it likes.
            "https://storage.example/6f1c/",
            "https://storage.example/data/runs/",
            "https://storage.example/data/run2",
    })
    void aNewResourceIsOneOnTheTargetsOrigin(String url) {
        assertThat(reach("https://storage.example/data/", Map.of()).refusal(URI.create(url), PARENT)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://storage.example/data/run/test/",
            "https://storage.example:8443/data/run/test/",
            "https://other.example/data/run/test/",
            "https://storage.example.evil.example/data/run/test/",
            "https://storage.example@evil.example/data/run/test/",
            "ftp://storage.example/data/run/test/",
            "urn:uuid:1234",
    })
    void aUrlOnAnotherOriginIsRefused(String url) {
        Reach reach = reach("https://storage.example/data/", Map.of());
        assertThat(reach.refusal(URI.create(url), PARENT)).contains("not on an origin of the target");
        assertThat(reach.admits(URI.create(url))).isFalse();
    }

    /** The parent, the registered URL and everything above them, however they are written. */
    @ParameterizedTest
    @ValueSource(strings = {
            "https://storage.example/data/run/",
            "https://storage.example/data/run",
            "https://storage.example/data/",
            "https://storage.example/data?all",
            "https://storage.example/",
            "https://storage.example",
            "https://storage.example//",
            "https://storage.example/data/run/test/../",
            "https://storage.example/data/run/%2e%2E/",
            "https://storage.example/data/run/#test",
            "https://storage.example/data/%72un/",
    })
    void whatWasThereBeforeIsRefused(String url) {
        assertThat(reach("https://storage.example/data/", Map.of()).refusal(URI.create(url), PARENT))
                .contains("or is above it");
    }

    /** The run root is not something a later request created, wherever that request went. */
    @Test
    void whatIsKeptIsRefusedLater() {
        Reach reach = reach("https://storage.example/data/", Map.of());
        URI grants = URI.create("https://storage.example/grants/");
        assertThat(reach.refusal(PARENT, grants)).isNull();
        reach.keep(PARENT);
        assertThat(reach.refusal(PARENT, grants)).contains("which was there before it");
        assertThat(reach.refusal(URI.create("https://storage.example/grants/1"), grants)).isNull();
    }

    /** A server that tells its resources apart by query is registered by a URL with one. */
    @Test
    void aQueryTellsResourcesApartOnlyWhenTheRegisteredUrlHasOne() {
        Reach reach = reach("https://storage.example/lws?id=root", Map.of());
        URI root = URI.create("https://storage.example/lws?id=root");
        assertThat(reach.refusal(URI.create("https://storage.example/lws?id=7"), root)).isNull();
        assertThat(reach.refusal(root, root)).isNotNull();
        assertThat(reach.refusal(URI.create("https://storage.example/lws"), root)).isNotNull();
    }

    @Test
    void theTargetCanNameMoreOrigins() {
        Reach reach = reach("https://storage.example/data/",
                Map.of("origins", "https://grants.example, http://localhost:8080/"));
        assertThat(reach.admits(URI.create("https://grants.example/1"))).isTrue();
        assertThat(reach.admits(URI.create("http://localhost:8080/x"))).isTrue();
        assertThat(reach.admits(URI.create("http://grants.example/1"))).isFalse();
    }

    @Test
    void anOriginThatIsNoneStopsTheRun() {
        assertThatThrownBy(() -> reach("https://storage.example/", Map.of("origins", "grants.example")))
                .isInstanceOf(ProvisioningException.class).hasMessageContaining("grants.example");
    }

    @Test
    void theStorageAndTheRootItsDescriptionNamesAreBothTheTargets() {
        Reach reach = new Reach(new Target("t", null, "env", Map.of(), Set.of(), URI.create("https://id.example/alice")));
        assertThat(reach.admits(URI.create("https://id.example/x"))).isTrue();
        assertThat(reach.admits(URI.create("https://root.example/x"))).isFalse();
        reach.registered(URI.create("https://root.example/data/"));
        assertThat(reach.admits(URI.create("https://root.example/x"))).isTrue();
        assertThat(reach.refusal(URI.create("https://root.example/"), PARENT)).isNotNull();
    }

    private static Reach reach(String baseUrl, Map<String, String> properties) {
        return new Reach(new Target("t", URI.create(baseUrl), "env", properties, Set.of()));
    }
}

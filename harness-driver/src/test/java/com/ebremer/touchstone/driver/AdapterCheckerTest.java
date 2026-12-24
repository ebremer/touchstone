package com.ebremer.touchstone.driver;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import com.ebremer.touchstone.driver.fakes.HeedlessAdapter;
import com.ebremer.touchstone.driver.fakes.LingeringAdapter;
import com.ebremer.touchstone.driver.fakes.MisdeclaringAdapter;
import com.ebremer.touchstone.driver.fakes.OverdeclaringAdapter;
import com.ebremer.touchstone.fixtures.client.RefAdapter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The checker of driver/PROTOCOL.md section 6 passes an adapter that keeps the protocol, and only that. */
class AdapterCheckerTest {

    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();

    @Test
    void theReferenceAdapterPassesEveryCheck(@TempDir Path tmp) {
        AdapterChecker.Result r = AdapterChecker.check(command(RefAdapter.class), null, Map.of(), tmp.resolve("ref.log"),
                Duration.ofSeconds(30));
        assertThat(r.checks()).filteredOn(c -> !c.passed()).isEmpty();
        assertThat(r.passed()).isTrue();
        assertThat(r.checks()).extracting(AdapterChecker.Check::name)
                .contains("hello", "configure", "listed operation read", "unlisted operation move",
                        "an operation the protocol does not define", "an argument the protocol does not define", "shutdown");
    }

    @Test
    void anOperationImplementedButNotListedFails(@TempDir Path tmp) {
        AdapterChecker.Result r = AdapterChecker.check(command(MisdeclaringAdapter.class), null, Map.of(),
                tmp.resolve("liar.log"), Duration.ofSeconds(30));
        assertThat(r.passed()).isFalse();
        assertThat(r.checks()).filteredOn(c -> !c.passed()).extracting(AdapterChecker.Check::name)
                .containsExactly("unlisted operation read");
    }

    @Test
    void anOperationListedButNotImplementedFails(@TempDir Path tmp) {
        AdapterChecker.Result r = AdapterChecker.check(command(OverdeclaringAdapter.class), null, Map.of(),
                tmp.resolve("boast.log"), Duration.ofSeconds(30));
        assertThat(r.checks()).filteredOn(c -> !c.passed()).extracting(AdapterChecker.Check::name)
                .containsExactly("listed operation move");
    }

    /** Section 8: "An adapter answers an operation or an argument it does not know unsupported". */
    @Test
    void anUnknownArgumentIgnoredInSilenceFails(@TempDir Path tmp) {
        AdapterChecker.Result r = AdapterChecker.check(command(HeedlessAdapter.class), null, Map.of(),
                tmp.resolve("heedless.log"), Duration.ofSeconds(30));
        assertThat(r.checks()).filteredOn(c -> !c.passed()).singleElement().satisfies(c -> {
            assertThat(c.name()).isEqualTo("an argument the protocol does not define");
            assertThat(c.detail()).contains("configure (a result)", "read (transport)", "search (transport)");
        });
    }

    /** Each operation is asked, since an adapter may read each one's arguments in its own way. */
    @Test
    void anUnknownArgumentThatOneOperationIgnoresFails(@TempDir Path tmp) {
        List<String> command = new java.util.ArrayList<>(command(HeedlessAdapter.class));
        command.add("read");
        AdapterChecker.Result r = AdapterChecker.check(command, null, Map.of(), tmp.resolve("heedless.log"),
                Duration.ofSeconds(30));
        assertThat(r.checks()).filteredOn(c -> !c.passed()).extracting(AdapterChecker.Check::detail)
                .containsExactly("not answered unsupported by read (transport)");
    }

    /** It exits when its input closes, which is not what {@code shutdown} asks: the check used to close it first. */
    @Test
    void anAdapterThatExitsOnlyWhenItsInputEndsFails(@TempDir Path tmp) {
        AdapterChecker.Result r = AdapterChecker.check(command(LingeringAdapter.class), null, Map.of(),
                tmp.resolve("lingers.log"), Duration.ofSeconds(30));
        assertThat(r.checks()).filteredOn(c -> !c.passed()).singleElement().satisfies(c -> {
            assertThat(c.name()).isEqualTo("shutdown");
            assertThat(c.detail()).contains("did not exit within 5 s");
        });
    }

    @Test
    void aCommandThatIsNotAnAdapterFailsItsHello(@TempDir Path tmp) {
        AdapterChecker.Result r = AdapterChecker.check(List.of(JAVA, "-version"), null, Map.of(), tmp.resolve("java.log"),
                Duration.ofSeconds(10));
        assertThat(r.hello()).isNull();
        assertThat(r.checks()).singleElement().satisfies(c -> {
            assertThat(c.name()).isEqualTo("hello");
            assertThat(c.passed()).isFalse();
        });
    }

    @Test
    void sampleArgumentsKeepTheSchema() {
        for (String op : com.ebremer.touchstone.core.definitions.DriverProtocol.operations()) {
            com.fasterxml.jackson.databind.node.ObjectNode request = new com.fasterxml.jackson.databind.ObjectMapper()
                    .createObjectNode().put("id", 1).put("op", op);
            request.set("args", AdapterChecker.sample(op));
            assertThat(com.ebremer.touchstone.driver.protocol.ProtocolSchema.instance().checkRequest(request)).as(op).isNull();
        }
    }

    private static List<String> command(Class<?> main) {
        return List.of(JAVA, "-cp", System.getProperty("java.class.path"), main.getName());
    }
}

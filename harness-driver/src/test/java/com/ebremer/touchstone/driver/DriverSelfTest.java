package com.ebremer.touchstone.driver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.IOException;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.ebremer.touchstone.clients.ClientLab;
import com.ebremer.touchstone.clients.ClientLabConfig;
import com.ebremer.touchstone.core.catalog.CatalogRepository;
import com.ebremer.touchstone.core.definitions.ClientRules;
import com.ebremer.touchstone.core.definitions.DefinitionLoader;
import com.ebremer.touchstone.driver.fakes.DeafAdapter;
import com.ebremer.touchstone.driver.protocol.AdapterConnection;
import com.ebremer.touchstone.driver.protocol.BrokenAdapterException;
import com.ebremer.touchstone.driver.protocol.ProtocolSchema;
import com.ebremer.touchstone.fixtures.client.RefAdapter;
import com.ebremer.touchstone.fixtures.client.RefLwsClient.Flaw;
import com.ebremer.touchstone.fixtures.client.Twins;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Proving the driver (CLIENT-TESTING.md section 14.5): the reference client, behind the reference
 * adapter and driven with nobody at the page, passes every rule, and every drive runs to its end;
 * behind the same adapter, each broken twin fails exactly the rules aimed at it, as in the client
 * rules' own self-test. So every drive reaches the mistake its rule exists to catch.
 */
class DriverSelfTest {

    static final ClientRules RULES = DefinitionLoader.loadClientRules(Path.of("..", "definitions"),
            CatalogRepository.load(Path.of("..", "catalog")));
    private static ClientLab lab;
    private static URI service;

    @BeforeAll
    static void start() {
        int port = freePort();
        service = URI.create("http://localhost:" + port + "/touchstone/clients");
        ClientLabConfig d = ClientLabConfig.defaults(service, "127.0.0.1", port);
        // As in the client rules' self-test: one session per client from this address, an index
        // without lag, notifications to an inbox on this machine, and a second origin (D-0126).
        int second = freePort();
        ClientLabConfig config = new ClientLabConfig(d.publicBase(), d.bindHost(), d.port(), false, 100, 100,
                d.idleTimeout(), d.maxLifetime(), d.maxBodyBytes(), d.maxRecordedResponseBytes(), d.maxExchanges(),
                d.maxResources(), d.maxStorageBytes(), d.requestBurst(), d.requestsPerSecond(), d.tokenLifetime(),
                Duration.ZERO, d.maxDeliveries(), true)
                .withSecondOrigin(URI.create("http://127.0.0.1:" + second), second);
        lab = ClientLab.start(config, RULES);
    }

    @AfterAll
    static void stop() {
        lab.close();
    }

    @Test
    void theReferenceClientPassesEveryRuleAndEveryDriveRunsToItsEnd() throws Exception {
        // With the pauses: they cost the reference a few seconds, and the twins none, as the index here does not lag.
        Driver.Report report = Driver.drive(inProcess(Flaw.NONE), service, RULES, Driver.Options.defaults());
        Set<String> unfinished = new TreeSet<>();
        report.notes().stream()
                .filter(n -> n.status() != DriveNote.Status.COMPLETED && n.status() != DriveNote.Status.NO_DRIVE)
                .forEach(n -> unfinished.add(n.toString()));
        assertThat(unfinished).isEmpty();
        assertThat(notPassed(report.results())).as(report.results().toPrettyString()).isEmpty();
        assertThat(report.results().get("rules")).hasSize(RULES.rules().size());
        assertThat(report.results().at("/verdict/text").asText())
                .isEqualTo("no MUST failure in 47 MUST rules exercised, of 47 that apply");
        assertThat(report.mustFailed()).isFalse();
        assertThat(report.earl()).contains("earl:automatic").doesNotContain("earl:semiAuto");
        assertThat(report.client().name()).isEqualTo("Touchstone reference client");
        assertThat(report.withNotes().at("/rules/0/drive/status").asText()).isNotEmpty();
    }

    /** The twins are driven side by side: each has a session and an adapter of its own, and mostly waits for them. */
    @ParameterizedTest
    @Execution(ExecutionMode.CONCURRENT)
    @EnumSource(value = Flaw.class, names = "NONE", mode = EnumSource.Mode.EXCLUDE)
    void eachTwinFailsExactlyTheRulesAimedAtIt(Flaw flaw) throws Exception {
        Driver.Report report = Driver.drive(inProcess(flaw), service, RULES, Driver.Options.defaults().withoutPauses());
        Set<String> failed = new TreeSet<>();
        for (JsonNode r : report.results().get("rules")) {
            if (r.get("outcome").asText().equals("failed")) {
                failed.add(r.get("rule").asText());
            }
        }
        assertThat(failed).as(flaw + "\n" + report.notes()).isEqualTo(Twins.AIMED.get(flaw));
    }

    /**
     * Phase C8.3's acceptance (CLIENT-TESTING.md section 13): an adapter built from the Java starter
     * kit, its files compiled as they are, over the reference client passes the drive of C8.1.
     */
    @Test
    void anAdapterBuiltFromTheJavaKitPassesTheDrive(@org.junit.jupiter.api.io.TempDir Path work) throws Exception {
        Driver.Report report = Driver.drive(JavaKit.launcher(JavaKit.compile(work)), service, RULES,
                Driver.Options.defaults().withoutPauses());
        assertThat(report.notes()).filteredOn(n -> n.status() != DriveNote.Status.COMPLETED
                && n.status() != DriveNote.Status.NO_DRIVE).isEmpty();
        assertThat(notPassed(report.results())).as(report.results().toPrettyString()).isEmpty();
        assertThat(report.client().name()).isEqualTo("Touchstone reference client, through the Java kit");
    }

    @Test
    void anAdapterInAProcessOfItsOwnIsDrivenTheSameWay() throws Exception {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        AdapterLauncher launcher = AdapterLauncher.process(
                List.of(java, "-cp", System.getProperty("java.class.path"), RefAdapter.class.getName()),
                null, Map.of(), Path.of("target", "adapter-logs", "reference.log"));
        Driver.Report report = Driver.drive(launcher, service, RULES, Driver.Options.defaults()
                .withRules(Set.of("client-put-conditional", "client-combined-update-prefer-set-linkset")));
        assertThat(report.notes()).extracting(DriveNote::status).containsOnly(DriveNote.Status.COMPLETED);
        for (JsonNode r : report.results().get("rules")) {
            if (Set.of("client-put-conditional", "client-combined-update-prefer-set-linkset").contains(r.path("rule").asText())) {
                assertThat(r.path("outcome").asText()).as(r.toPrettyString()).isEqualTo("passed");
            }
        }
    }

    /** Writing to it would wait for good, and so would closing it (driver/PROTOCOL.md section 2). */
    @Test
    void anAdapterThatStopsReadingIsStoppedAfterTheOperationsTimeout() {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        AdapterLauncher launcher = AdapterLauncher.process(
                List.of(java, "-cp", System.getProperty("java.class.path"), DeafAdapter.class.getName()),
                null, Map.of(), Path.of("target", "adapter-logs", "deaf.log"));
        Set<Long> before = children();
        AdapterLauncher.Adapter adapter = launcher.start();
        Set<Long> started = children();
        started.removeAll(before);
        assertTimeoutPreemptively(Duration.ofSeconds(60), () -> {
            // More than a pipe holds.
            var args = new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode()
                    .put("url", "https://s.test/" + "a".repeat(1 << 20));
            assertThatThrownBy(() -> adapter.connection().call("read", args, Duration.ofSeconds(1)))
                    .isInstanceOf(BrokenAdapterException.class).hasMessageContaining("did not read the request read within 1 s");
            adapter.close();
        });
        assertThat(started).isNotEmpty().allSatisfy(pid -> assertThat(ProcessHandle.of(pid)
                .map(p -> p.onExit().orTimeout(10, TimeUnit.SECONDS).join().isAlive()).orElse(false)).isFalse());
    }

    private static Set<Long> children() {
        return ProcessHandle.current().children().map(ProcessHandle::pid)
                .collect(java.util.stream.Collectors.toCollection(TreeSet::new));
    }

    /** The driver may run in a server that stays up, so what set-up started must not outlive its failure. */
    @Test
    void setUpThatFailsStopsWhatItStarted() throws Exception {
        Driver.Options d = Driver.Options.defaults().withoutPauses();
        Counted counted = new Counted(inProcess(Flaw.NONE));
        try (ServerSocket taken = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            assertThatThrownBy(() -> DriveSession.open(counted, service, withInboxPort(d, taken.getLocalPort())))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("cannot start the driver's inbox");
        }
        assertThat(counted.started).hasValue(2);
        assertThat(counted.running).hasValue(0);

        int inbox = freePort();
        Counted breaking = new Counted(inProcess(Flaw.NONE, line -> line.contains("\"storageRoot\"") ? "not JSON" : line));
        assertThatThrownBy(() -> DriveSession.open(breaking, service, withInboxPort(d, inbox)))
                .isInstanceOf(BrokenAdapterException.class).hasMessageContaining("not JSON");
        assertThat(breaking.started).hasValue(2);
        assertThat(breaking.running).hasValue(0);
        try (ServerSocket free = new ServerSocket()) {
            free.setReuseAddress(true);
            free.bind(new InetSocketAddress("127.0.0.1", inbox));
        }
    }

    private static Driver.Options withInboxPort(Driver.Options o, int port) {
        return new Driver.Options(o.areas(), o.rules(), o.operationTimeout(), o.inboxHost(), port, null, o.pauses());
    }

    /** Counts the adapters a launcher started, and those not closed yet. */
    private static final class Counted implements AdapterLauncher {
        private final AdapterLauncher launcher;
        private final AtomicInteger started = new AtomicInteger();
        private final AtomicInteger running = new AtomicInteger();

        Counted(AdapterLauncher launcher) {
            this.launcher = launcher;
        }

        @Override
        public Adapter start() {
            Adapter a = launcher.start();
            started.incrementAndGet();
            running.incrementAndGet();
            return new Adapter() {
                @Override
                public AdapterConnection connection() {
                    return a.connection();
                }

                @Override
                public void close() {
                    a.close();
                    running.decrementAndGet();
                }
            };
        }
    }

    @Test
    void aRuleOutOfScopeIsNotDrivenAndAnAreaWithoutItsServiceNeverStarts() throws Exception {
        Driver.Report report = Driver.drive(inProcess(Flaw.NONE), service, RULES,
                Driver.Options.defaults().withAreas(List.of("core")).withoutPauses());
        assertThat(report.notes()).allSatisfy(n -> assertThat(RULES.find(n.rule()).orElseThrow().area()).isEqualTo("core"));
        assertThat(report.results().at("/verdict/text").asText()).startsWith("no MUST failure");
    }

    /**
     * An adapter that answers {@code verify_notification} with anything but a verification error has not
     * said that the notification was forged, so the rule about forgeries is not passed (driver/PROTOCOL.md 5.2).
     */
    @Test
    void anAdapterThatCannotVerifyDoesNotPassTheForgeryRules() throws Exception {
        Set<String> forgeries = Set.of("client-inbox-refuses-altered-body", "client-inbox-refuses-unpublished-key");
        Driver.Report report = Driver.drive(inProcess(Flaw.NONE, line -> {
            boolean verdict = line.contains("\"kind\":\"verification\"") || line.contains("\"activities\":");
            return !verdict ? line : "{\"id\":" + id(line)
                    + ",\"ok\":false,\"error\":{\"kind\":\"internal\",\"message\":\"no key\"}}";
        }), service, RULES, Driver.Options.defaults().withRules(forgeries).withoutPauses());
        assertThat(report.notes()).hasSize(2).allSatisfy(n -> {
            assertThat(n.status()).isEqualTo(DriveNote.Status.STOPPED);
            assertThat(n.reason()).contains("verify_notification ended in internal: no key");
        });
        assertThat(outcomes(report.results(), forgeries)).containsOnly("untested");
        assertThat(report.nothingTested()).isEqualTo("no rule in scope was tried");
    }

    /** The task of the first rule has the session refuse the client's token, and it can get no other by itself. */
    @Test
    void aClientThatOnlyTakesATokenHasAFreshOneForEachDrive() throws Exception {
        Driver.Report report = Driver.drive(inProcess(Flaw.NONE, line -> !line.startsWith("{\"hello\"") ? line
                : line.replaceFirst("\"auth\":\\[[^\\]]*]", "\"auth\":[\"bearer\"]")), service, RULES,
                Driver.Options.defaults().withoutPauses().withRules(Set.of("client-token-after-discovery-checks",
                        "client-inbox-refuses-altered-body", "client-restart-after-refused-page")));
        assertThat(report.notes()).extracting(DriveNote::rule).startsWith("client-token-after-discovery-checks");
        assertThat(report.notes().subList(1, 3)).allSatisfy(n -> assertThat(n.status()).as(n.toString())
                .isEqualTo(DriveNote.Status.COMPLETED));
        assertThat(outcomes(report.results(), Set.of("client-inbox-refuses-altered-body"))).containsOnly("passed");
    }

    /**
     * A client may keep a token that has just replaced a refused one, though it is refused in turn, rather than
     * ask for one each time (D-0183). Three drives have the session refuse the client's token, one soon after another.
     */
    @Test
    void aClientThatPausesBeforeItReplacesATokenAgainPassesEveryRule() throws Exception {
        Driver.Report report = Driver.drive(inProcess(Flaw.NONE, null, Duration.ofMinutes(10)), service, RULES,
                Driver.Options.defaults().withoutPauses());
        assertThat(report.notes()).filteredOn(n -> n.status() != DriveNote.Status.COMPLETED
                && n.status() != DriveNote.Status.NO_DRIVE).isEmpty();
        assertThat(notPassed(report.results())).as(report.results().toPrettyString()).isEmpty();
    }

    /** {@code null} means absent (driver/PROTOCOL.md section 4), and there is nothing to make a PUT conditional on. */
    @Test
    void aNullInAResultIsNotCaptured() throws Exception {
        Driver.Report report = Driver.drive(inProcess(Flaw.NONE, line -> line.replaceAll("\"etag\":\"(\\\\.|[^\"\\\\])*\"", "\"etag\":null")),
                service, RULES, Driver.Options.defaults().withoutPauses().withRules(Set.of("client-put-conditional")));
        assertThat(report.notes()).containsExactly(DriveNote.stopped("client-put-conditional", 2,
                "/metadata/etag selects nothing in the result of read"));
        assertThat(outcomes(report.results(), Set.of("client-put-conditional"))).containsOnly("untested");
    }

    private static String id(String line) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"id\":(\\d+)").matcher(line);
        assertThat(m.find()).isTrue();
        return m.group(1);
    }

    private static List<String> outcomes(JsonNode results, Set<String> rules) {
        List<String> out = new java.util.ArrayList<>();
        for (JsonNode r : results.get("rules")) {
            if (rules.contains(r.get("rule").asText())) {
                out.add(r.get("outcome").asText());
            }
        }
        assertThat(out).hasSameSizeAs(rules);
        return out;
    }

    private static Set<String> notPassed(JsonNode results) {
        Set<String> out = new TreeSet<>();
        for (JsonNode r : results.get("rules")) {
            if (!r.get("outcome").asText().equals("passed")) {
                out.add(r.get("rule").asText() + ": " + r.get("outcome").asText());
            }
        }
        return out;
    }

    /** The reference adapter on a thread of its own, its standard streams pipes to the driver. */
    static AdapterLauncher inProcess(Flaw flaw) {
        return inProcess(flaw, null);
    }

    /** The same, each line the adapter writes changed on its way to the driver. */
    static AdapterLauncher inProcess(Flaw flaw, java.util.function.UnaryOperator<String> change) {
        return inProcess(flaw, change, Duration.ZERO);
    }

    /** The same, the client keeping a token that has replaced a refused one for {@code replacementPause}. */
    static AdapterLauncher inProcess(Flaw flaw, java.util.function.UnaryOperator<String> change, Duration replacementPause) {
        return () -> {
            try {
                PipedInputStream adapterIn = new PipedInputStream(1 << 16);
                PipedOutputStream toAdapter = new PipedOutputStream(adapterIn);
                PipedInputStream fromAdapter = new PipedInputStream(1 << 16);
                PipedOutputStream adapterOut = new PipedOutputStream(fromAdapter);
                Thread adapter = Thread.ofPlatform().daemon().name("ref-adapter-" + flaw).start(() -> {
                    try (adapterOut) {
                        RefAdapter.serve(adapterIn, change == null ? adapterOut : new Changed(adapterOut, change), flaw, replacementPause);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                });
                AdapterConnection c = new AdapterConnection(fromAdapter, toAdapter, ProtocolSchema.instance(),
                        Duration.ofSeconds(10));
                return new AdapterLauncher.Adapter() {
                    @Override
                    public AdapterConnection connection() {
                        return c;
                    }

                    @Override
                    public void close() {
                        AdapterLauncher.shutdown(c);
                        try {
                            adapter.join(5000);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }
                };
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        };
    }

    /** Holds what is written until its line ends, and passes the line on changed. */
    private static final class Changed extends java.io.OutputStream {
        private final java.io.OutputStream to;
        private final java.util.function.UnaryOperator<String> change;
        private final java.io.ByteArrayOutputStream line = new java.io.ByteArrayOutputStream();

        Changed(java.io.OutputStream to, java.util.function.UnaryOperator<String> change) {
            this.to = to;
            this.change = change;
        }

        @Override
        public void write(int b) throws IOException {
            if (b != '\n') {
                line.write(b);
                return;
            }
            String text = line.toString(java.nio.charset.StandardCharsets.UTF_8);
            line.reset();
            to.write((change.apply(text) + "\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            to.flush();
        }
    }

    private static int freePort() {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

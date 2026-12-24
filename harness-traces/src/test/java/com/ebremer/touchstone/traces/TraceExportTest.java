package com.ebremer.touchstone.traces;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

/** What a program that keeps running does with an endpoint (D-0167); what a command does is tested where the commands are. */
class TraceExportTest {

    private final ListAppender<ILoggingEvent> log = new ListAppender<>();
    private final ch.qos.logback.classic.Logger logger =
            (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(TraceExport.class);

    @BeforeEach
    void listen() {
        log.start();
        logger.addAppender(log);
        logger.setLevel(ch.qos.logback.classic.Level.INFO);
    }

    @AfterEach
    void stopListening() {
        logger.detachAppender(log);
    }

    @Test
    void theEnvironmentTurnsItOnAsItDoesForAnyOpenTelemetryProgram() {
        assertThat(TraceExport.inEnvironment(Map.of())).isFalse();
        assertThat(TraceExport.inEnvironment(Map.of("OTEL_EXPORTER_OTLP_ENDPOINT", " "))).isFalse();
        assertThat(TraceExport.inEnvironment(Map.of("OTEL_EXPORTER_OTLP_ENDPOINT", "http://tempo:4318"))).isTrue();
        assertThat(TraceExport.inEnvironment(Map.of("OTEL_EXPORTER_OTLP_TRACES_ENDPOINT", "http://tempo:4318/v1/traces")))
                .isTrue();
        assertThat(TraceExport.inEnvironment(Map.of("OTEL_EXPORTER_OTLP_ENDPOINT", "http://tempo:4318",
                "OTEL_SDK_DISABLED", "true"))).isFalse();
        assertThat(TraceExport.inEnvironment(Map.of("OTEL_EXPORTER_OTLP_ENDPOINT", "http://tempo:4318",
                "OTEL_TRACES_EXPORTER", "none"))).isFalse();
    }

    @Test
    void aServiceSaysOnceThatSpansAreNotSentTriesAgainAndSaysThatTheyAreAgain() throws Exception {
        try (Receiver receiver = new Receiver(404);
             TraceExport export = TraceExport.ofService(receiver.base(), "a-service", Duration.ofMillis(300)).orElseThrow()) {
            assertThat(said()).containsExactly("INFO traces are sent to " + receiver.base() + "/v1/traces");
            send(export, "first");
            assertThat(said()).as("one batch may fail").hasSize(1);
            send(export, "second");
            assertThat(said()).hasSize(2).last().asString().startsWith("WARN traces are not being sent to " + receiver.base())
                    .contains("it answered HTTP 404. Nothing else is affected");

            send(export, "left out");
            assertThat(receiver.bodies).as("it is left alone for a while").hasSize(2);
            Thread.sleep(400);
            send(export, "tried");
            assertThat(receiver.bodies).as("and tried again").hasSize(3);
            assertThat(said()).as("without another word").hasSize(2);

            receiver.status = 200;
            Thread.sleep(400);
            send(export, "taken");
            assertThat(said()).hasSize(3).last().isEqualTo("INFO traces are sent to " + receiver.base()
                    + "/v1/traces again; 4 spans were not");
            send(export, "and on");
            assertThat(receiver.received()).contains("a-service", "taken", "and on").doesNotContain("left out");
            assertThat(said()).hasSize(3);
        }
    }

    /** Its operator reads the log; the service does its work without. */
    @Test
    void settingsThatCannotWorkAreLoggedAndTheServiceRunsWithout() {
        assertThat(TraceExport.ofService("localhost:4318", "a-service")).isEmpty();
        assertThat(said()).singleElement().asString().startsWith("ERROR no traces are sent: the OTLP endpoint must be");
    }

    @Test
    void whatIsLeftIsSentWhenTheServiceStops() throws Exception {
        try (Receiver receiver = new Receiver(200)) {
            try (TraceExport export = TraceExport.ofService(receiver.base(), "a-service").orElseThrow()) {
                export.tracer().spanBuilder("the last").startSpan().end();
            }
            assertThat(receiver.received()).contains("the last");
        }
    }

    /** A signal closes it on one thread and the program's own end on another, and the process exits after either. */
    @Test
    void closingItTwiceAtOnceWaitsForTheSpansBothTimes() throws Exception {
        try (Receiver receiver = new Receiver(200)) {
            receiver.delayMillis = 700;
            TraceExport export = TraceExport.ofService(receiver.base(), "a-service").orElseThrow();
            export.tracer().spanBuilder("the last").startSpan().end();
            Thread first = Thread.ofPlatform().start(export::close);
            Thread.sleep(200);
            export.close();
            assertThat(receiver.answered).as("the endpoint has them").isEqualTo(1);
            first.join();
        }
    }

    private static void send(TraceExport export, String name) {
        export.tracer().spanBuilder(name).startSpan().end();
        export.finish(null, "");
    }

    private List<String> said() {
        return log.list.stream().map(e -> e.getLevel() + " " + e.getFormattedMessage()).toList();
    }

    /** An OTLP/HTTP endpoint that keeps what it is sent. */
    private static final class Receiver implements AutoCloseable {

        private final HttpServer server;
        private final List<byte[]> bodies = new CopyOnWriteArrayList<>();
        private volatile int status;
        private volatile long delayMillis;
        private volatile int answered;

        Receiver(int status) throws IOException {
            this.status = status;
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/v1/traces", exchange -> {
                try (exchange) {
                    bodies.add(exchange.getRequestBody().readAllBytes());
                    Thread.sleep(delayMillis);
                    answered++;
                    exchange.sendResponseHeaders(this.status, -1);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            server.start();
        }

        String base() {
            return "http://127.0.0.1:" + server.getAddress().getPort();
        }

        /** The messages as text: protobuf carries its strings as they are, which is enough to find one. */
        String received() {
            StringBuilder sb = new StringBuilder();
            bodies.forEach(b -> sb.append(new String(b, StandardCharsets.ISO_8859_1)));
            return sb.toString();
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }
}

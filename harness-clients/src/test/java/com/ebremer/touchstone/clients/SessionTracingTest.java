package com.ebremer.touchstone.clients;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.SpanId;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The traces of client sessions (D-0167): what they hold, what they leave out, and who is told of them. */
class SessionTracingTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final String TRACE = "0af7651916cd43dd8448eb211c80319c";
    private static final String PARENT = "b7ad6b7169203331";

    private final InMemorySpanExporter exporter = InMemorySpanExporter.create();
    private final SdkTracerProvider provider = SdkTracerProvider.builder()
            .addSpanProcessor(SimpleSpanProcessor.create(exporter)).build();
    private ClientLab lab;
    private String base;

    @AfterEach
    void stop() {
        lab.close();
        provider.close();
    }

    @Test
    void aSessionIsATraceOfWhatItsClientSentWithoutHeadersOrBodies() throws Exception {
        start(SessionTracing.of(provider.get("test")));
        JsonNode session = session(null);
        String storage = session.get("storage").asText();
        String alice = session.at("/tokens/alice").asText();
        assertThat(send("GET", storage, null, null).statusCode()).isEqualTo(401);
        String created = send("POST", storage, alice, "the body of it").headers().firstValue("Location").orElseThrow();
        // A PUT over what is there with no precondition: the client is to be careful, and this one is not.
        assertThat(send("PUT", created, alice, "another body").statusCode()).isBetween(200, 499);
        send("GET", storage + "x?access_token=" + alice, null, null);
        send("BREW", storage, alice, null);
        assertThat(exporter.getFinishedSpanItems()).hasSize(5);
        assertThat(end(session)).isBetween(200, 299);

        List<SpanData> spans = exporter.getFinishedSpanItems();
        SpanData root = spans.getLast();
        assertThat(root.getName()).isEqualTo("client session " + session.get("id").asText());
        assertThat(SpanId.isValid(root.getParentSpanId())).isFalse();
        assertThat(text(root, "touchstone.client.name")).isEqualTo("a client");
        assertThat(root.getAttributes().get(AttributeKey.booleanKey("touchstone.session.driven"))).isFalse();
        assertThat(root.getAttributes().get(AttributeKey.longKey("touchstone.session.exchanges"))).isEqualTo(5);
        assertThat(root.getAttributes().get(AttributeKey.longKey("touchstone.session.failed"))).isPositive();
        assertThat(root.getStatus().getStatusCode()).as("a MUST rule failed").isEqualTo(StatusCode.ERROR);

        List<SpanData> requests = spans.subList(0, 5);
        assertThat(requests).allSatisfy(s -> {
            assertThat(s.getTraceId()).isEqualTo(root.getTraceId());
            assertThat(s.getParentSpanId()).isEqualTo(root.getSpanId());
            assertThat(s.getKind()).isEqualTo(SpanKind.SERVER);
            assertThat(s.getEndEpochNanos()).isGreaterThanOrEqualTo(s.getStartEpochNanos());
        });
        assertThat(requests).extracting(SpanData::getName).containsExactly("GET", "POST", "PUT", "GET", "HTTP");
        SpanData anonymous = requests.getFirst();
        assertThat(anonymous.getAttributes().get(AttributeKey.longKey("http.response.status_code"))).isEqualTo(401);
        assertThat(anonymous.getStatus().getStatusCode()).as("a refusal is no error").isEqualTo(StatusCode.UNSET);
        assertThat(text(requests.get(1), "url.full")).isEqualTo(storage);
        assertThat(text(requests.get(1), "touchstone.exchange.identity")).isEqualTo("alice");
        assertThat(text(requests.get(3), "url.full")).startsWith(storage + "x?access_token=").doesNotContain(alice);
        assertThat(requests).filteredOn(s -> s.getAttributes().get(AttributeKey.stringArrayKey("touchstone.rules.failed")) != null)
                .isNotEmpty().allMatch(s -> s.getStatus().getStatusCode() == StatusCode.ERROR);

        StringBuilder all = new StringBuilder();
        spans.forEach(s -> all.append(s.getName()).append(s.getStatus()).append(s.getAttributes()));
        assertThat(all.toString()).doesNotContain(alice, session.get("key").asText(), "Bearer", "the body of it", "another body",
                "BREW");
    }

    /** As one that Touchstone's client driver started, whose drive is a trace of its own. */
    @Test
    void aSessionJoinsTheTraceOfWhateverStartedItWhenThatIsRecorded() throws Exception {
        start(SessionTracing.of(provider.get("test")));
        end(session("00-" + TRACE + "-" + PARENT + "-01"));
        end(session("00-" + TRACE + "-" + PARENT + "-00"));
        end(session("no traceparent at all"));

        List<SpanData> spans = exporter.getFinishedSpanItems();
        assertThat(spans).hasSize(3);
        assertThat(spans.getFirst().getTraceId()).isEqualTo(TRACE);
        assertThat(spans.getFirst().getParentSpanId()).isEqualTo(PARENT);
        assertThat(spans.subList(1, 3)).allSatisfy(s -> {
            assertThat(s.getTraceId()).isNotEqualTo(TRACE);
            assertThat(SpanId.isValid(s.getParentSpanId())).isFalse();
        });
    }

    /** The service says that a session leaves nothing behind, so it says as well when a trace of it may stay. */
    @Test
    void itsDeveloperIsToldWhenASessionIsTraced() throws Exception {
        start(SessionTracing.of(provider.get("test")));
        JsonNode traced = session(null);
        assertThat(traced.get("traced").asBoolean()).isTrue();
        assertThat(page("/")).contains("There is one exception").contains("It holds no headers, no bodies");
        assertThat(send("GET", traced.get("page").asText(), null, null).body()).contains("There is one exception");
        lab.close();
        exporter.reset();

        start(SessionTracing.NONE);
        JsonNode session = session("00-" + TRACE + "-" + PARENT + "-01");
        assertThat(session.get("traced").asBoolean()).isFalse();
        send("GET", session.get("storage").asText(), null, null);
        end(session);
        assertThat(page("/")).doesNotContain("There is one exception");
        assertThat(exporter.getFinishedSpanItems()).isEmpty();
    }

    @Test
    void sessionsThatAreGoingWhenTheServiceStopsEndTheirTraces() throws Exception {
        start(SessionTracing.of(provider.get("test")));
        session(null);
        session(null);
        lab.close();
        assertThat(exporter.getFinishedSpanItems()).hasSize(2);
        lab.close();
        assertThat(exporter.getFinishedSpanItems()).as("stopped twice, as by a signal").hasSize(2);
    }

    private static String text(SpanData span, String key) {
        return span.getAttributes().get(AttributeKey.stringKey(key));
    }

    private void start(SessionTracing tracing) throws IOException {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        base = "http://localhost:" + port + "/touchstone/clients";
        lab = ClientLab.start(ClientLabConfig.defaults(URI.create(base), "127.0.0.1", port), TestRules.RULES, tracing);
    }

    private JsonNode session(String traceparent) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + "/sessions")).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"clientUnderTest\":{\"name\":\"a client\"}}"));
        if (traceparent != null) {
            b.header("traceparent", traceparent);
        }
        HttpResponse<String> r = HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
        return JSON.readTree(r.body());
    }

    private static int end(JsonNode session) throws Exception {
        return send("DELETE", session.get("api").asText(), session.get("key").asText(), null).statusCode();
    }

    private String page(String path) throws Exception {
        return send("GET", base + path, null, null).body();
    }

    private static HttpResponse<String> send(String method, String url, String token, String body) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (token != null) {
            b.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            b.header("Content-Type", "text/plain");
        }
        return HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }
}

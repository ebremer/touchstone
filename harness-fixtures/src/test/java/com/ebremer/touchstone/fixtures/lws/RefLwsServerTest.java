package com.ebremer.touchstone.fixtures.lws;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Direct sanity checks of the reference server's trickier status paths. */
class RefLwsServerTest {

    private static RefLwsServer server;
    private static HttpClient http;

    @BeforeAll
    static void start() {
        server = RefLwsServer.start(0);
        http = HttpClient.newHttpClient();
    }

    @AfterAll
    static void stop() {
        server.close();
    }

    @Test
    void fullLifecycleWithConcurrencyAndContainmentRules() throws Exception {
        URI base = server.baseUri();

        // create a container
        HttpResponse<String> created = http.send(HttpRequest.newBuilder(base)
                .POST(HttpRequest.BodyPublishers.noBody())
                .header("Slug", "notes")
                .header("Link", "<https://www.w3.org/ns/lws#Container>; rel=\"type\"")
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(created.statusCode()).isEqualTo(201);
        URI container = base.resolve(created.headers().firstValue("Location").orElseThrow());
        assertThat(container.toString()).endsWith("/");

        // create a data resource inside it
        HttpResponse<String> note = http.send(HttpRequest.newBuilder(container)
                .POST(HttpRequest.BodyPublishers.ofString("v1"))
                .header("Content-Type", "text/plain")
                .header("Slug", "note")
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(note.statusCode()).isEqualTo(201);
        URI resource = base.resolve(note.headers().firstValue("Location").orElseThrow());

        // read it, keep the etag
        HttpResponse<String> read = http.send(HttpRequest.newBuilder(resource).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(read.statusCode()).isEqualTo(200);
        assertThat(read.body()).isEqualTo("v1");
        String etag = read.headers().firstValue("ETag").orElseThrow();

        // wrong If-Match -> 412; right one -> 204; unconditional -> 204, since the 21 September
        // 2026 draft dropped the MUST that answered it with 428
        assertThat(put(resource, "v2", "\"wrong\"").statusCode()).isEqualTo(412);
        assertThat(put(resource, "v2", etag).statusCode()).isEqualTo(204);
        assertThat(put(resource, "v2", null).statusCode()).isEqualTo(204);

        // conditional GET with the container's etag -> 304
        HttpResponse<String> listing = http.send(HttpRequest.newBuilder(container).build(),
                HttpResponse.BodyHandlers.ofString());
        String containerEtag = listing.headers().firstValue("ETag").orElseThrow();
        HttpResponse<String> conditional = http.send(HttpRequest.newBuilder(container)
                .header("If-None-Match", containerEtag).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(conditional.statusCode()).isEqualTo(304);

        // non-recursive delete of a non-empty container -> 409; Depth infinity -> 204
        assertThat(http.send(HttpRequest.newBuilder(container).DELETE().build(),
                HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(409);
        assertThat(http.send(HttpRequest.newBuilder(container).DELETE().header("Depth", "infinity").build(),
                HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(204);
        assertThat(http.send(HttpRequest.newBuilder(resource).build(),
                HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(404);
    }

    /**
     * A PUT is a content-only change, and a combined update of content and linkset only when the
     * client asks for one with Prefer: set-linkset, which the reference supports and reports with
     * Preference-Applied (lws10-core section 9.3, RFC 7240).
     */
    @Test
    void aPutUpdatesTheLinksetOnlyWhenAskedTo() throws Exception {
        String type = "<https://touchstone.invalid/types#Alpha>; rel=\"type\"";
        HttpResponse<String> created = http.send(HttpRequest.newBuilder(server.baseUri())
                .POST(HttpRequest.BodyPublishers.ofString("<> a <https://touchstone.invalid/types#Alpha> ."))
                .header("Content-Type", "text/turtle")
                .header("Link", type)
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(created.statusCode()).isEqualTo(201);
        URI resource = server.baseUri().resolve(created.headers().firstValue("Location").orElseThrow());

        HttpResponse<Void> contentOnly = http.send(HttpRequest.newBuilder(resource)
                .PUT(HttpRequest.BodyPublishers.ofString("<> a <https://touchstone.invalid/types#Beta> ."))
                .header("Content-Type", "text/turtle")
                .header("Link", type.replace("Alpha", "Beta"))
                .build(), HttpResponse.BodyHandlers.discarding());
        assertThat(contentOnly.statusCode()).isEqualTo(204);
        assertThat(contentOnly.headers().firstValue("Preference-Applied")).isEmpty();

        HttpResponse<Void> combined = http.send(HttpRequest.newBuilder(resource)
                .PUT(HttpRequest.BodyPublishers.ofString("<> a <https://touchstone.invalid/types#Beta> ."))
                .header("Content-Type", "text/turtle")
                .header("Link", type.replace("Alpha", "Beta"))
                .header("Prefer", "return=minimal, SET-LINKSET")
                .build(), HttpResponse.BodyHandlers.discarding());
        assertThat(combined.statusCode()).isEqualTo(204);
        assertThat(combined.headers().firstValue("Preference-Applied")).contains("set-linkset");
    }

    /**
     * Turtle the reference reads is served also as JSON-LD where Accept prefers it, with an entity
     * tag of its own, and every response says Vary: Accept (lws10-core section 10.1.2). Turtle it
     * does not read, and any other media type, is served as stored and does not vary.
     */
    @Test
    void simpleTurtleIsAlsoServedAsJsonLd() throws Exception {
        URI resource = create("text/turtle", """
                # a note, in the Turtle the reference reads
                <> a <http://example.org/Note> .
                <> <http://www.w3.org/2000/01/rdf-schema#label> "say \\"hi\\" \\u00e9"@en .

                <#part> <http://example.org/size> "3"^^<http://www.w3.org/2001/XMLSchema#integer> .
                <> <http://example.org/part> <#part> .
                """);
        HttpResponse<String> turtle = get(resource, null);
        assertThat(turtle.headers().firstValue("Content-Type")).contains("text/turtle");
        assertThat(turtle.headers().firstValue("Vary")).contains("Accept");
        assertThat(get(resource, "*/*").headers().firstValue("Content-Type")).contains("text/turtle");
        assertThat(get(resource, "application/ld+json; profile=\"https://www.w3.org/ns/lws/v1\"")
                .headers().firstValue("Content-Type")).contains("text/turtle");

        HttpResponse<String> jsonLd = get(resource, "text/turtle;q=0.5, application/ld+json");
        assertThat(jsonLd.headers().firstValue("Content-Type")).contains("application/ld+json");
        assertThat(jsonLd.headers().firstValue("Vary")).contains("Accept");
        String etag = jsonLd.headers().firstValue("ETag").orElseThrow();
        assertThat(etag).isNotEqualTo(turtle.headers().firstValue("ETag").orElseThrow());
        String self = resource.toString();
        assertThat(new ObjectMapper().readTree(jsonLd.body())).isEqualTo(new ObjectMapper().readTree("""
                [{"@id": "%1$s", "@type": ["http://example.org/Note"],
                  "http://www.w3.org/2000/01/rdf-schema#label": [{"@value": "say \\"hi\\" \\u00e9", "@language": "en"}],
                  "http://example.org/part": [{"@id": "%1$s#part"}]},
                 {"@id": "%1$s#part",
                  "http://example.org/size": [{"@value": "3", "@type": "http://www.w3.org/2001/XMLSchema#integer"}]}]
                """.formatted(self)));
        assertThat(http.send(HttpRequest.newBuilder(resource).header("Accept", "application/ld+json")
                .header("If-None-Match", etag).build(), HttpResponse.BodyHandlers.discarding()).statusCode())
                .isEqualTo(304);

        // The listing describes the JSON-LD too, after the stored Turtle, with the size it is served at.
        HttpResponse<String> listing = get(server.baseUri(), "application/ld+json; profile=\"https://www.w3.org/ns/lws/v1\"");
        JsonNode member = null;
        for (JsonNode item : new ObjectMapper().readTree(listing.body()).path("items")) {
            if (item.path("id").asText().equals(self)) {
                member = item;
            }
        }
        assertThat(member).isNotNull();
        assertThat(member.path("representations").get(0).path("format").asText()).isEqualTo("text/turtle");
        assertThat(member.path("representations").get(1).path("format").asText()).isEqualTo("application/ld+json");
        assertThat(member.path("representations").get(1).path("size").asInt())
                .isEqualTo(jsonLd.body().getBytes(java.nio.charset.StandardCharsets.UTF_8).length);

        URI prefixed = create("text/turtle", "@prefix ex: <http://example.org/> .\n<> a ex:Note .\n");
        HttpResponse<String> unread = get(prefixed, "application/ld+json");
        assertThat(unread.headers().firstValue("Content-Type")).contains("text/turtle");
        assertThat(unread.headers().firstValue("Vary")).isEmpty();
        assertThat(get(create("text/plain", "plain"), "application/ld+json").headers().firstValue("Vary")).isEmpty();
    }

    /**
     * A linkset is served as application/linkset (RFC 9264 section 4.1) where that is preferred,
     * with an entity tag of its own, and as application/linkset+json otherwise; both say Vary:
     * Accept. A write's If-Unmodified-Since and If-None-Match are honoured (RFC 9110 section 13.2.2).
     */
    @Test
    void linksetsNegotiateAndWritesHonourEveryPrecondition() throws Exception {
        URI resource = create("text/plain", "linked");
        HttpResponse<String> read = get(resource, null);
        String link = read.headers().allValues("Link").stream().flatMap(v -> java.util.Arrays.stream(v.split(",")))
                .filter(v -> v.contains("rel=\"linkset\"")).findFirst().orElseThrow();
        URI linkset = resource.resolve(link.substring(link.indexOf('<') + 1, link.indexOf('>')));

        HttpResponse<String> json = get(linkset, "application/linkset+json");
        assertThat(json.headers().firstValue("Content-Type")).contains("application/linkset+json");
        assertThat(json.headers().firstValue("Vary")).contains("Accept");
        HttpResponse<String> text = get(linkset, "application/linkset+json;q=0.5, application/linkset");
        assertThat(text.headers().firstValue("Content-Type")).contains("application/linkset");
        assertThat(text.headers().firstValue("Vary")).contains("Accept");
        assertThat(text.headers().firstValue("ETag")).isNotEqualTo(json.headers().firstValue("ETag"));
        assertThat(text.body()).contains("rel=\"up\"; anchor=\"" + resource + "\"");
        assertThat(get(linkset, "*/*").headers().firstValue("Content-Type")).contains("application/linkset+json");

        String since = "Sat, 01 Jan 2000 00:00:00 GMT";
        assertThat(http.send(HttpRequest.newBuilder(resource).PUT(HttpRequest.BodyPublishers.ofString("no"))
                .header("Content-Type", "text/plain").header("If-Unmodified-Since", since).build(),
                HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(412);
        assertThat(http.send(HttpRequest.newBuilder(resource).PUT(HttpRequest.BodyPublishers.ofString("no"))
                .header("Content-Type", "text/plain").header("If-None-Match", "*").build(),
                HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(412);
        assertThat(http.send(HttpRequest.newBuilder(resource).DELETE().header("If-Unmodified-Since", since).build(),
                HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(412);
        assertThat(get(resource, null).body()).isEqualTo("linked");
        // A date after the last change, and a tag that is not the resource's, let the write through.
        assertThat(http.send(HttpRequest.newBuilder(resource).PUT(HttpRequest.BodyPublishers.ofString("yes"))
                .header("Content-Type", "text/plain").header("If-Unmodified-Since", "Fri, 01 Jan 2100 00:00:00 GMT")
                .header("If-None-Match", "\"another\"").build(), HttpResponse.BodyHandlers.discarding()).statusCode())
                .isEqualTo(204);
    }

    private static URI create(String contentType, String body) throws Exception {
        HttpResponse<String> created = http.send(HttpRequest.newBuilder(server.baseUri())
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .header("Content-Type", contentType)
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(created.statusCode()).isEqualTo(201);
        return server.baseUri().resolve(created.headers().firstValue("Location").orElseThrow());
    }

    private static HttpResponse<String> get(URI uri, String accept) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(uri);
        if (accept != null) {
            b.header("Accept", accept);
        }
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<Void> put(URI uri, String body, String ifMatch) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(uri)
                .PUT(HttpRequest.BodyPublishers.ofString(body))
                .header("Content-Type", "text/plain");
        if (ifMatch != null) {
            b.header("If-Match", ifMatch);
        }
        return http.send(b.build(), HttpResponse.BodyHandlers.discarding());
    }
}

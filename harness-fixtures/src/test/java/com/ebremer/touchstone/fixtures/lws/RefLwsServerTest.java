package com.ebremer.touchstone.fixtures.lws;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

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
     * "Clients MAY provide initial user-managed metadata for the new resource by including one or more Link
     * headers", and a combined update replaces it (lws10-core sections 9.1 and 9.3). The server's own links
     * are not the client's to give.
     */
    @Test
    void aClientsLinkHeadersAreItsLinksetUntilACombinedUpdateReplacesThem() throws Exception {
        HttpResponse<String> created = http.send(HttpRequest.newBuilder(server.baseUri())
                .POST(HttpRequest.BodyPublishers.ofString("linked"))
                .header("Content-Type", "text/plain")
                .header("Link", "<https://example.org/else>; rel=\"author\"; anchor=\"https://example.org/other\"")
                .header("Link", "<https://example.org/licence>; rel=\"License\"; title=\"A, \\\"B\\\"; C\"; hreflang=en; hreflang=de,"
                        + " <#part>; rel=\"next https://example.org/rel\"")
                .header("Link", "<https://example.org/mine/>; rel=\"up\", <https://example.org/mine>; rel=\"linkset\"")
                .header("Link", "<https://touchstone.invalid/types#Alpha>; rel=\"type\", <::>; rel=\"license\"")
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(created.statusCode()).isEqualTo(201);
        URI resource = server.baseUri().resolve(created.headers().firstValue("Location").orElseThrow());

        URI linkset = linkset(resource);
        HttpResponse<String> read = get(linkset, null);
        ObjectMapper json = new ObjectMapper();
        JsonNode contexts = json.readTree(read.body()).path("linkset");
        assertThat(contexts).hasSize(2);
        JsonNode own = contexts.get(0);
        assertThat(own.path("anchor").asText()).isEqualTo(resource.toString());
        assertThat(own.path("license")).isEqualTo(json.readTree("""
                [{"href": "https://example.org/licence", "title": "A, \\"B\\"; C", "hreflang": ["en", "de"]}]"""));
        assertThat(own.path("next")).isEqualTo(json.readTree("[{\"href\": \"" + resource + "#part\"}]"));
        assertThat(own.path("https://example.org/rel")).isEqualTo(own.path("next"));
        assertThat(own.path("up")).isEqualTo(json.readTree("[{\"href\": \"" + server.baseUri() + "\"}]"));
        assertThat(own.path("type")).extracting(t -> t.path("href").asText())
                .containsExactly("https://www.w3.org/ns/lws#DataResource", "https://touchstone.invalid/types#Alpha");
        assertThat(own.path("linkset").toString()).doesNotContain("example.org");
        assertThat(contexts.get(1)).isEqualTo(json.readTree("""
                {"anchor": "https://example.org/other", "author": [{"href": "https://example.org/else"}]}"""));
        assertThat(links(get(resource, null))).anyMatch(l -> l.target().equals("https://example.org/licence")
                && l.relations().contains("license")).anyMatch(l -> l.target().endsWith("#Alpha") && l.relations().contains("type"));

        // Without the preference a PUT leaves the linkset alone; with it, its links are all there are.
        String etag = read.headers().firstValue("ETag").orElseThrow();
        String author = "<https://example.org/me>; rel=\"author\"";
        assertThat(putLinked(resource, author, null)).isEqualTo(204);
        assertThat(get(linkset, null).headers().firstValue("ETag")).contains(etag);
        assertThat(putLinked(resource, author, "set-linkset")).isEqualTo(204);
        HttpResponse<String> replaced = get(linkset, null);
        assertThat(replaced.headers().firstValue("ETag")).isPresent().get().isNotEqualTo(etag);
        JsonNode now = json.readTree(replaced.body()).path("linkset");
        assertThat(now).hasSize(1);
        assertThat(now.get(0).path("author")).isEqualTo(json.readTree("[{\"href\": \"https://example.org/me\"}]"));
        assertThat(now.get(0).has("license")).isFalse();
        assertThat(now.get(0).path("type")).hasSize(1);
        assertThat(links(get(resource, null))).noneMatch(l -> l.target().equals("https://example.org/licence"));
        assertThat(putLinked(resource, "<https://example.org/>; rel=\"up\"", "set-linkset")).isEqualTo(204);
        assertThat(json.readTree(get(linkset, null).body()).path("linkset").get(0).has("author")).isFalse();
    }

    /** A container takes links too, but not those its pages carry as their own. */
    @Test
    void aContainersLinksetHoldsItsClientsLinksButNoPagingLinks() throws Exception {
        URI container = createContainer(server.baseUri(),
                "<https://example.org/l>; rel=\"license\", <https://example.org/n>; rel=\"next\"");
        JsonNode own = new ObjectMapper().readTree(get(linkset(container), null).body()).path("linkset").get(0);
        assertThat(own.path("license").path(0).path("href").asText()).isEqualTo("https://example.org/l");
        assertThat(own.has("next")).isFalse();
        assertThat(links(get(container, null))).noneMatch(l -> l.relations().contains("next"));
    }

    /** Of the writes at once with one If-Match, one alone finds the resource as it was (RFC 9110 section 13.1.1). */
    @Test
    void oneOfFourConditionalWritesAtOnceSucceeds() throws Exception {
        URI resource = create("text/plain", "v0");
        for (int round = 0; round < 60; round++) {
            String etag = get(resource, null).headers().firstValue("ETag").orElseThrow();
            List<HttpRequest> puts = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                puts.add(HttpRequest.newBuilder(resource).PUT(HttpRequest.BodyPublishers.ofString(round + "/" + i))
                        .header("Content-Type", "text/plain").header("If-Match", etag).build());
            }
            assertThat(atOnce(puts)).extracting(HttpResponse::statusCode).as("round %s", round)
                    .containsExactlyInAnyOrder(204, 412, 412, 412);
        }
    }

    @Test
    void noPatchLosesAnothersChange() throws Exception {
        URI resource = create("application/json", "{}");
        List<String> members = new ArrayList<>();
        for (int round = 0; round < 40; round++) {
            List<HttpRequest> patches = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                String member = "m" + round + "-" + i;
                members.add(member);
                patches.add(HttpRequest.newBuilder(resource).method("PATCH", HttpRequest.BodyPublishers.ofString(
                        "[{\"op\":\"add\",\"path\":\"/" + member + "\",\"value\":1}]"))
                        .header("Content-Type", "application/json-patch+json").build());
            }
            assertThat(atOnce(patches)).extracting(HttpResponse::statusCode).containsOnly(204);
        }
        List<String> kept = new ArrayList<>();
        new ObjectMapper().readTree(get(resource, null).body()).fieldNames().forEachRemaining(kept::add);
        assertThat(kept).containsExactlyInAnyOrderElementsOf(members);
    }

    /** What is created in a container while it is deleted is deleted with it, or not created at all. */
    @Test
    void nothingOutlivesTheContainerItWasCreatedIn() throws Exception {
        for (int round = 0; round < 40; round++) {
            URI container = createContainer(server.baseUri(), null);
            HttpRequest create = HttpRequest.newBuilder(container).POST(HttpRequest.BodyPublishers.ofString("x"))
                    .header("Content-Type", "text/plain").build();
            List<HttpResponse<String>> answers = atOnce(List.of(create,
                    HttpRequest.newBuilder(container).DELETE().header("Depth", "infinity").build(), create));
            assertThat(answers.get(1).statusCode()).isEqualTo(204);
            assertThat(answers.get(0).statusCode()).isIn(201, 404);
            assertThat(server.residue()).as("round %s", round).noneMatch(p -> container.getPath().endsWith(p)
                    || p.startsWith(container.getPath()));
        }
    }

    /** A literal is as long as its author likes, and so is a list of types: neither may exhaust the stack. */
    @Test
    void longTurtleIsReadAndListed() throws Exception {
        String literal = "word \\\"quoted\\\" ".repeat(20_000);
        URI container = createContainer(server.baseUri(), null);
        URI resource = create(container, "text/turtle", "<> <http://example.org/text> \"" + literal + "\" .\n");
        HttpResponse<String> jsonLd = get(resource, "application/ld+json");
        assertThat(jsonLd.statusCode()).isEqualTo(200);
        assertThat(new ObjectMapper().readTree(jsonLd.body()).at("/0/http:~1~1example.org~1text/0/@value").asText())
                .isEqualTo("word \"quoted\" ".repeat(20_000));

        StringBuilder types = new StringBuilder("<> a <http://example.org/T0>");
        for (int i = 1; i < 10_000; i++) {
            types.append(", <http://example.org/T").append(i).append('>');
        }
        assertThat(get(create(container, "text/turtle", types + " .\n"), null).statusCode()).isEqualTo(200);
        assertThat(new ObjectMapper().readTree(get(container, LWS).body()).path("totalItems").asInt()).isEqualTo(2);
    }

    /** An IRI that is none names no type. The content is stored, listed and updated all the same. */
    @Test
    void turtleWithAnIriThatIsNoneIsStoredWhole() throws Exception {
        URI container = createContainer(server.baseUri(), null);
        String turtle = "<> a <http://example.org/%zz>, <http://example.org/{x}>, <http://example.org/T> .\n";
        URI resource = create(container, "text/turtle", turtle);
        assertThat(get(resource, null).body()).isEqualTo(turtle);
        assertThat(new ObjectMapper().readTree(get(container, LWS).body()).at("/items/0/id").asText())
                .isEqualTo(resource.toString());
        assertThat(http.send(HttpRequest.newBuilder(resource).PUT(HttpRequest.BodyPublishers.ofString(turtle + "# again\n"))
                .header("Content-Type", "text/turtle").build(), HttpResponse.BodyHandlers.discarding()).statusCode())
                .isEqualTo(204);
        assertThat(get(resource, null).body()).endsWith("# again\n");
    }

    /** JSON Patch changes JSON, and only its content (RFC 6902, RFC 5789 section 2.2). */
    @Test
    void aPatchKeepsTheMediaTypeAndAppliesToJsonAlone() throws Exception {
        String add = "[{\"op\":\"add\",\"path\":\"/b\",\"value\":2}]";
        for (String type : List.of("application/json", "application/ld+json", "application/geo+json; charset=utf-8")) {
            URI resource = create(type, "{\"a\":1}");
            assertThat(patch(resource, add)).as(type).isEqualTo(204);
            HttpResponse<String> patched = get(resource, null);
            assertThat(patched.body()).isEqualTo("{\"a\":1,\"b\":2}");
            assertThat(patched.headers().firstValue("Content-Type")).contains(type);
        }
        String replace = "[{\"op\":\"replace\",\"path\":\"\",\"value\":4}]";
        for (String[] other : new String[][] {{"text/plain", "3"}, {"text/plain", "{}"}, {"application/json", "3 apples"}}) {
            URI resource = create(other[0], other[1]);
            assertThat(patch(resource, replace)).as(String.join(" ", other)).isEqualTo(415);
            assertThat(get(resource, null).body()).isEqualTo(other[1]);
            assertThat(get(resource, null).headers().firstValue("Content-Type")).contains(other[0]);
        }
        URI number = create("application/json", "3");
        assertThat(patch(number, replace + " and more")).isEqualTo(400);
        assertThat(patch(number, replace)).isEqualTo(204);
        assertThat(get(number, null).body()).isEqualTo("4");
    }

    /** A listing changes with what it says of its members, and both of its validators with it (RFC 9110 section 8.8). */
    @Test
    void aListingsValidatorsChangeWithWhatItSaysOfItsMembers() throws Exception {
        URI outer = createContainer(server.baseUri(), null);
        URI inner = createContainer(outer, null);
        URI resource = create(inner, "text/plain", "one");
        HttpResponse<String> outerBefore = get(outer, LWS);
        HttpResponse<String> innerBefore = get(inner, LWS);
        // Last-Modified counts in seconds.
        Thread.sleep(1100);

        assertThat(put(resource, "three", null).statusCode()).isEqualTo(204);
        HttpResponse<String> innerAfter = get(inner, LWS, "If-Modified-Since", header(innerBefore, "Last-Modified"));
        assertThat(innerAfter.statusCode()).isEqualTo(200);
        assertThat(innerAfter.body()).isNotEqualTo(innerBefore.body());
        assertThat(header(innerAfter, "Last-Modified")).isNotEqualTo(header(innerBefore, "Last-Modified"));
        assertThat(header(innerAfter, "ETag")).isNotEqualTo(header(innerBefore, "ETag"));
        // The inner container itself was not modified, so what the outer one says of it stands.
        assertThat(get(outer, LWS, "If-None-Match", header(outerBefore, "ETag")).statusCode()).isEqualTo(304);
        assertThat(get(outer, LWS, "If-Modified-Since", header(outerBefore, "Last-Modified")).statusCode()).isEqualTo(304);

        // A member more, or one less, is a change of the container, whose time its own container lists.
        URI second = create(inner, "text/plain", "two");
        HttpResponse<String> outerAfter = get(outer, LWS, "If-None-Match", header(outerBefore, "ETag"));
        assertThat(outerAfter.statusCode()).isEqualTo(200);
        assertThat(outerAfter.body()).isNotEqualTo(outerBefore.body());
        assertThat(get(outer, LWS, "If-Modified-Since", header(outerBefore, "Last-Modified")).statusCode()).isEqualTo(200);
        assertThat(http.send(HttpRequest.newBuilder(second).DELETE().build(), HttpResponse.BodyHandlers.discarding())
                .statusCode()).isEqualTo(204);
        assertThat(get(outer, LWS, "If-None-Match", header(outerAfter, "ETag")).statusCode()).isEqualTo(200);
    }

    /** "A strong validator is unique across all versions of all representations" (RFC 9110 section 8.8.1). */
    @Test
    void everyRepresentationHasAnEntityTagOfItsOwnAndAWriteTakesAnyOfThem() throws Exception {
        URI root = server.baseUri();
        String description = header(get(root, "application/cid"), "ETag");
        String listing = header(get(root, LWS), "ETag");
        assertThat(description).isNotEqualTo(listing);
        assertThat(get(root, LWS, "If-None-Match", description).statusCode()).isEqualTo(200);
        assertThat(get(root, "application/cid", "If-None-Match", description).statusCode()).isEqualTo(304);

        URI container = createContainer(root, null);
        for (int i = 0; i < 6; i++) {
            create(container, "text/plain", "member");
        }
        URI second = URI.create(container + "?page=2");
        List<String> tags = new ArrayList<>();
        for (URI page : List.of(container, second)) {
            for (String type : List.of(LWS, "application/json", "text/turtle")) {
                HttpResponse<String> read = get(page, type);
                String tag = header(read, "ETag");
                tags.add(tag);
                HttpResponse<String> again = get(page, type, "If-None-Match", tag);
                assertThat(again.statusCode()).as(page + " as " + type).isEqualTo(304);
                assertThat(again.headers().firstValue("Vary")).contains("Accept");
            }
        }
        assertThat(tags).doesNotHaveDuplicates();
        assertThat(get(second, LWS, "If-None-Match", tags.getFirst()).statusCode()).isEqualTo(200);

        URI turtle = create(container, "text/turtle", "<> a <http://example.org/T> .\n");
        String converted = header(get(turtle, "application/ld+json"), "ETag");
        assertThat(http.send(HttpRequest.newBuilder(turtle).PUT(HttpRequest.BodyPublishers.ofString("no"))
                .header("Content-Type", "text/turtle").header("If-None-Match", converted).build(),
                HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(412);
        assertThat(put(turtle, "plain", converted).statusCode()).isEqualTo(204);
        assertThat(put(turtle, "plainer", converted).statusCode()).isEqualTo(412);

        assertThat(deleteAll(container, tags.getLast())).isEqualTo(412);
        assertThat(deleteAll(container, header(get(second, "text/turtle"), "ETag"))).isEqualTo(204);
    }

    private static final String LWS = "application/ld+json; profile=\"https://www.w3.org/ns/lws/v1\"";

    private static String header(HttpResponse<?> response, String name) {
        return response.headers().firstValue(name).orElseThrow();
    }

    private static int deleteAll(URI container, String ifMatch) throws Exception {
        return http.send(HttpRequest.newBuilder(container).DELETE().header("Depth", "infinity").header("If-Match", ifMatch)
                .build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private static int patch(URI resource, String operations) throws Exception {
        return http.send(HttpRequest.newBuilder(resource).method("PATCH", HttpRequest.BodyPublishers.ofString(operations))
                .header("Content-Type", "application/json-patch+json").build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private static URI createContainer(URI parent, String links) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(parent).POST(HttpRequest.BodyPublishers.noBody())
                .header("Link", "<https://www.w3.org/ns/lws#Container>; rel=\"type\"");
        if (links != null) {
            b.header("Link", links);
        }
        HttpResponse<String> created = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
        assertThat(created.statusCode()).isEqualTo(201);
        return parent.resolve(created.headers().firstValue("Location").orElseThrow());
    }

    private static List<HttpResponse<String>> atOnce(List<HttpRequest> requests) {
        return requests.stream().map(r -> http.sendAsync(r, HttpResponse.BodyHandlers.ofString())).toList().stream()
                .map(java.util.concurrent.CompletableFuture::join).toList();
    }

    private static List<LinkField> links(HttpResponse<?> response) {
        return LinkField.parse(response.headers().allValues("Link"));
    }

    private static URI linkset(URI resource) throws Exception {
        return resource.resolve(links(get(resource, null)).stream().filter(l -> l.relations().contains("linkset"))
                .findFirst().orElseThrow().target());
    }

    private static int putLinked(URI resource, String link, String prefer) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(resource).PUT(HttpRequest.BodyPublishers.ofString("linked again"))
                .header("Content-Type", "text/plain").header("Link", link);
        if (prefer != null) {
            b.header("Prefer", prefer);
        }
        return http.send(b.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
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
        return create(server.baseUri(), contentType, body);
    }

    private static URI create(URI container, String contentType, String body) throws Exception {
        HttpResponse<String> created = http.send(HttpRequest.newBuilder(container)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .header("Content-Type", contentType)
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(created.statusCode()).isEqualTo(201);
        return server.baseUri().resolve(created.headers().firstValue("Location").orElseThrow());
    }

    private static HttpResponse<String> get(URI uri, String accept) throws Exception {
        return get(uri, accept, null, null);
    }

    private static HttpResponse<String> get(URI uri, String accept, String condition, String value) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(uri);
        if (accept != null) {
            b.header("Accept", accept);
        }
        if (condition != null) {
            b.header(condition, value);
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

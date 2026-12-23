package com.ebremer.touchstone.fixtures.lws;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** What the reference server makes of a request's headers: conditions and ranges (RFC 9110), links, and how many it can serve. */
class RefLwsServerRequestsTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String CONTAINER = "<https://www.w3.org/ns/lws#Container>";
    private static final String JSON_PATCH = "application/json-patch+json";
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

    // ------------------------------------------------------------------ RFC 9110

    /** Section 14.2: Range is for GET, and one with an unknown unit or that is not valid is ignored. */
    @Test
    void aRangeIsServedToAGetAndIgnoredWhereItSaysNothing() throws Exception {
        URI digits = create(server.baseUri(), "text/plain", "0123456789");
        assertPart(send("GET", digits, null, "Range", "bytes=0-3"), "bytes 0-3/10", "0123");
        assertPart(send("GET", digits, null, "Range", "bytes=7-"), "bytes 7-9/10", "789");
        assertPart(send("GET", digits, null, "Range", "bytes=-2"), "bytes 8-9/10", "89");
        assertPart(send("GET", digits, null, "Range", "bytes=-99999999999999999999"), "bytes 0-9/10", "0123456789");
        assertPart(send("GET", digits, null, "Range", "Bytes=9-99999999999999999999"), "bytes 9-9/10", "9");
        for (String range : List.of("items=0-3", "bytes=3-1", "bytes=x-y", "bytes=-", "bytes", "bytes=0-1,4-5")) {
            HttpResponse<String> r = send("GET", digits, null, "Range", range);
            assertThat(r.statusCode()).as(range).isEqualTo(200);
            assertThat(r.body()).as(range).isEqualTo("0123456789");
        }
        for (String range : List.of("bytes=10-", "bytes=100-200", "bytes=-0", "bytes=99999999999999999999-")) {
            HttpResponse<String> r = send("GET", digits, null, "Range", range);
            assertThat(r.statusCode()).as(range).isEqualTo(416);
            assertThat(r.headers().firstValue("Content-Range")).as(range).hasValue("bytes */10");
        }
        HttpResponse<String> head = send("HEAD", digits, null, "Range", "bytes=0-3");
        assertThat(head.statusCode()).isEqualTo(200);
        assertThat(head.headers().firstValue("Content-Length")).hasValue("10");
        URI empty = create(server.baseUri(), "text/plain", "");
        assertThat(send("GET", empty, null, "Range", "bytes=-5").statusCode()).isEqualTo(200);
        assertThat(send("GET", empty, null, "Range", "bytes=0-").statusCode()).isEqualTo(416);
    }

    /** Section 13.1.5: a part of what the client has part of, or all of what there is now. */
    @Test
    void ifRangeGivesTheWholeOfWhatHasChanged() throws Exception {
        URI digits = create(server.baseUri(), "text/plain", "0123456789");
        HttpResponse<String> read = send("GET", digits, null);
        String etag = read.headers().firstValue("ETag").orElseThrow();
        String date = read.headers().firstValue("Last-Modified").orElseThrow();
        assertPart(send("GET", digits, null, "Range", "bytes=0-3", "If-Range", etag), "bytes 0-3/10", "0123");
        assertPart(send("GET", digits, null, "Range", "bytes=0-3", "If-Range", date), "bytes 0-3/10", "0123");
        String earlier = DateTimeFormatter.RFC_1123_DATE_TIME.format(ZonedDateTime.now(ZoneOffset.UTC).minusDays(1));
        String later = DateTimeFormatter.RFC_1123_DATE_TIME.format(ZonedDateTime.now(ZoneOffset.UTC).plusDays(1));
        for (String other : List.of("W/" + etag, "\"other\"", earlier, later, "yesterday")) {
            HttpResponse<String> r = send("GET", digits, null, "Range", "bytes=0-3", "If-Range", other);
            assertThat(r.statusCode()).as(other).isEqualTo(200);
            assertThat(r.body()).as(other).isEqualTo("0123456789");
        }
        // Changed again in the second it was made in, most likely: then the date cannot tell the two apart.
        assertThat(send("PUT", digits, "abcdefghij", "Content-Type", "text/plain").statusCode()).isEqualTo(204);
        assertThat(send("PUT", digits, "ABCDEFGHIJ", "Content-Type", "text/plain").statusCode()).isEqualTo(204);
        assertThat(send("GET", digits, null, "Range", "bytes=0-3", "If-Range", etag).body()).isEqualTo("ABCDEFGHIJ");
        String now = send("GET", digits, null).headers().firstValue("Last-Modified").orElseThrow();
        if (now.equals(date)) {
            assertThat(send("GET", digits, null, "Range", "bytes=0-3", "If-Range", now).body()).isEqualTo("ABCDEFGHIJ");
        }
    }

    /** Sections 13.1.1 and 13.1.2: a list of entity tags, compared strongly by If-Match and weakly by If-None-Match. */
    @Test
    void conditionsTakeListsOfEntityTags() throws Exception {
        URI note = create(server.baseUri(), "text/plain", "one");
        String etag = etag(note);
        for (String same : List.of(etag, "W/" + etag, "\"x\", " + etag, "\"x\",W/" + etag + ",\"y\"", "\"a,b\", " + etag, "*")) {
            assertThat(send("GET", note, null, "If-None-Match", same).statusCode()).as(same).isEqualTo(304);
            assertThat(send("PUT", note, "two", "Content-Type", "text/plain", "If-None-Match", same).statusCode()).as(same).isEqualTo(412);
        }
        assertThat(send("GET", note, null, "If-None-Match", "\"x\"", "If-None-Match", etag).statusCode()).isEqualTo(304);
        assertThat(send("GET", note, null, "If-None-Match", "\"x\", \"y\"").statusCode()).isEqualTo(200);

        for (String other : List.of("W/" + etag, "\"x\", \"y\"", "x", "\"x\", W/" + etag)) {
            assertThat(send("GET", note, null, "If-Match", other).statusCode()).as(other).isEqualTo(412);
            assertThat(send("PUT", note, "two", "Content-Type", "text/plain", "If-Match", other).statusCode()).as(other).isEqualTo(412);
            assertThat(send("DELETE", note, null, "If-Match", other).statusCode()).as(other).isEqualTo(412);
        }
        for (String same : List.of("*", "\"x\", %s", "%s , \"y\"")) {
            String tags = same.formatted(etag(note));
            assertThat(send("GET", note, null, "If-Match", tags).statusCode()).as(same).isEqualTo(200);
            assertThat(send("PUT", note, "two", "Content-Type", "text/plain", "If-Match", tags).statusCode()).as(same).isEqualTo(204);
        }
        URI linkset = link(send("GET", note, null), "linkset");
        String add = "[{\"op\":\"add\",\"path\":\"/linkset/0/license\",\"value\":[{\"href\":\"https://x.example/l\"}]}]";
        assertThat(send("PATCH", linkset, add, "Content-Type", JSON_PATCH, "If-Match", "W/" + etag(linkset)).statusCode()).isEqualTo(412);
        assertThat(send("PATCH", linkset, add, "Content-Type", JSON_PATCH, "If-Match", "\"x\", " + etag(linkset)).statusCode()).isEqualTo(204);
        URI description = link(send("GET", note, null), "describedby");
        assertThat(send("PUT", description, "", "Content-Type", "text/turtle", "If-Match", "\"x\"").statusCode()).isEqualTo(412);
        assertThat(send("PUT", description, "", "Content-Type", "text/turtle", "If-Match", "\"x\", " + etag(description)).statusCode()).isEqualTo(204);
    }

    // ------------------------------------------------------------------ links and methods

    /** RFC 8288 section 3: a parameter's value may be a token or a quoted string, and rel holds several relations. */
    @Test
    void aContainerIsAskedForHoweverItsTypeLinkIsWritten() throws Exception {
        for (String link : List.of(CONTAINER + ";rel=type", CONTAINER + "; REL=\"Type\"", CONTAINER + "; title=\"a, b\"; rel=\"type\"",
                "<https://x.example/>; rel=\"license\", " + CONTAINER + "; rel=\"type\"", CONTAINER + "; rel=\"https://x.example/r type\"")) {
            assertThat(send("POST", server.baseUri(), "", "Link", link).headers().firstValue("Location").orElseThrow()).as(link).endsWith("/");
        }
        for (String link : List.of(CONTAINER + "; rel=\"related\"", CONTAINER + "; rel=\"related\", <https://x.example/T>; rel=\"type\"",
                CONTAINER + "; rel=\"type\"; anchor=\"https://x.example/\"")) {
            assertThat(send("POST", server.baseUri(), "", "Link", link).headers().firstValue("Location").orElseThrow()).as(link).doesNotEndWith("/");
        }
    }

    /** A resource offers the methods it has: only JSON is patched, so only JSON offers PATCH. */
    @Test
    void onlyJsonOffersPatch() throws Exception {
        HttpResponse<String> text = send("GET", create(server.baseUri(), "text/plain", "x"), null);
        assertThat(text.headers().firstValue("Allow")).hasValue("GET, HEAD, PUT, DELETE");
        assertThat(text.headers().firstValue("Accept-Patch")).isEmpty();
        for (String type : List.of("application/json", "application/ld+json; profile=\"https://x.example/\"")) {
            HttpResponse<String> json = send("GET", create(server.baseUri(), type, "{}"), null);
            assertThat(json.headers().firstValue("Allow")).hasValue("GET, HEAD, PUT, PATCH, DELETE");
            assertThat(json.headers().firstValue("Accept-Patch")).hasValue(JSON_PATCH);
        }
        URI note = create(server.baseUri(), "text/plain", "x");
        HttpResponse<String> refused = send("PATCH", note, "[]", "Content-Type", JSON_PATCH);
        assertThat(refused.statusCode()).isEqualTo(415);
        assertThat(refused.headers().firstValue("Accept-Patch")).isEmpty();
        HttpResponse<String> post = send("POST", note, "x", "Content-Type", "text/plain");
        assertThat(post.statusCode()).isEqualTo(405);
        assertThat(post.headers().firstValue("Allow")).hasValue("GET, HEAD, PUT, DELETE");
    }

    // ------------------------------------------------------------------ what headers have room for

    /** Every read carries a resource's links as headers, so more than there is room for are refused when they are written. */
    @Test
    void aResourceKeepsOnlyTheLinksItCanServe() throws Exception {
        URI note = create(server.baseUri(), "text/plain", "x");
        URI linkset = link(send("GET", note, null), "linkset");
        String long_ = "https://x.example/" + "a".repeat(900_000);
        assertThat(send("PATCH", linkset, add("related", long_), "Content-Type", JSON_PATCH).statusCode()).isEqualTo(507);
        assertThat(send("GET", note, null).statusCode()).isEqualTo(200);
        assertThat(links(send("GET", note, null))).noneMatch(l -> l.contains("related"));

        // As many as there is room for are kept, and served to a client that reads them.
        String almost = "https://x.example/" + "a".repeat(RefLwsServer.MAX_LINKS - 200);
        assertThat(send("PATCH", linkset, add("related", almost), "Content-Type", JSON_PATCH).statusCode()).isEqualTo(204);
        assertThat(links(send("GET", note, null))).contains("<" + almost + ">; rel=\"related\"");
        assertThat(send("PATCH", linkset, add("license", "https://x.example/" + "a".repeat(400)), "Content-Type", JSON_PATCH).statusCode()).isEqualTo(507);

        // A create's relative links grow when they are resolved: 780 of them are under 8 KB in the request.
        String links = String.join(",", java.util.Collections.nCopies(780, "<a>;rel=b"));
        int before = JSON.readTree(send("GET", server.baseUri(), null, "Accept", "application/json").body()).path("totalItems").asInt();
        assertThat(send("POST", server.baseUri(), "x", "Content-Type", "text/plain", "Link", links).statusCode()).isEqualTo(507);
        assertThat(JSON.readTree(send("GET", server.baseUri(), null, "Accept", "application/json").body()).path("totalItems").asInt()).isEqualTo(before);
        assertThat(send("PUT", note, "y", "Content-Type", "text/plain", "Prefer", "set-linkset", "Link", links).statusCode()).isEqualTo(507);
        assertThat(send("GET", note, null).body()).isEqualTo("x");
    }

    /** A page link holds the filter, so a filter has to fit in a request's URL and several times in a response's headers. */
    @Test
    void aSearchIsPagedOrItsFilterRefused() throws Exception {
        HttpResponse<String> found = search(1_500);
        assertThat(found.statusCode()).isEqualTo(200);
        assertThat(send("GET", link(found, "first"), null).statusCode()).isEqualTo(200);
        HttpResponse<String> longest = search(RefLwsServer.MAX_FILTER);
        assertThat(longest.statusCode()).isEqualTo(200);
        assertThat(send("GET", link(longest, "first"), null).statusCode()).isEqualTo(200);
        // Too complex for this server, which is 422 and not 413 (lws10-index section 7.2); one that is no filter is 400 at any length.
        assertThat(search(RefLwsServer.MAX_FILTER + 1).statusCode()).isEqualTo(422);
        assertThat(search(200_000).statusCode()).isEqualTo(422);
        assertThat(send("QUERY", server.baseUri().resolve("/_types/search"), "[" + "1,".repeat(RefLwsServer.MAX_FILTER) + "1]",
                "Content-Type", "application/lws-query+json").statusCode()).isEqualTo(400);
    }

    /** A search for one type, its filter {@code length} bytes long. */
    private static HttpResponse<String> search(int length) throws Exception {
        String around = "{\"type\":[\"https://x.example/\"]}";
        String filter = around.replace("e/\"", "e/" + "t".repeat(length - around.length()) + "\"");
        assertThat(filter.getBytes(StandardCharsets.UTF_8)).hasSize(length);
        return send("QUERY", server.baseUri().resolve("/_types/search"), filter, "Content-Type", "application/lws-query+json");
    }

    /** A name taken from a Slug is part of every URL under it. */
    @Test
    void aLongSlugIsCutToAUsableName() throws Exception {
        HttpResponse<String> made = send("POST", server.baseUri(), "x", "Content-Type", "text/plain", "Slug", "s".repeat(6_000));
        assertThat(made.statusCode()).isEqualTo(201);
        URI note = URI.create(made.headers().firstValue("Location").orElseThrow());
        assertThat(note.getPath()).hasSizeLessThan(300);
        assertThat(send("GET", note, null).statusCode()).isEqualTo(200);
    }

    // ------------------------------------------------------------------ moves and deletions

    /** A storage that gives moved resources new identifiers: every earlier one leads to the one it has. */
    @Test
    void everyEarlierIdentifierLeadsToTheLatest() throws Exception {
        try (RefLwsServer renaming = RefLwsServer.start(0)) {
            renaming.moveCapability(true, false);
            URI a = container(renaming.baseUri());
            URI b = container(renaming.baseUri());
            URI c = container(renaming.baseUri());
            URI inner = container(a);
            URI note = create(inner, "text/plain", "x");
            String name = note.getPath().substring(inner.getPath().length());

            URI atB = move(inner, b);
            URI atC = move(atB, c);
            for (URI old : List.of(inner, atB)) {
                assertLeads(old, atC);
                assertLeads(old.resolve(name), atC.resolve(name));
                assertLeads(meta(old), meta(atC));
                assertLeads(meta(old.resolve(name)), meta(atC.resolve(name)));
            }
            // Back where it was: its first identifier is its own again, and its linkset's.
            URI back = move(atC, a);
            assertThat(back).isEqualTo(inner);
            for (URI own : List.of(inner, note, meta(inner), meta(note))) {
                assertThat(send("GET", own, null).statusCode()).as(own.toString()).isEqualTo(200);
            }
            assertLeads(atB, inner);
            assertLeads(meta(atC.resolve(name)), meta(note));

            // What is deleted leaves no way to what is made under its last name afterwards.
            assertThat(send("DELETE", inner, null, "Depth", "infinity").statusCode()).isEqualTo(204);
            assertThat(send("GET", atB, null).statusCode()).isEqualTo(404);
            URI other = container(a);
            assertThat(other).isEqualTo(inner);
            assertThat(send("GET", atB, null).statusCode()).isEqualTo(404);
        }
    }

    /** Section 10.3.2: a subscription covers everything in a container, so each thing a recursive delete takes is told. */
    @Test
    void aRecursiveDeleteTellsOfEverythingItTakes() throws Exception {
        try (RefLwsServer storage = RefLwsServer.start(0)) {
            List<JsonNode> toContainer = new CopyOnWriteArrayList<>();
            List<JsonNode> toMember = new CopyOnWriteArrayList<>();
            storage.deliverWith(d -> {
                try {
                    (d.inbox().getPath().equals("/member") ? toMember : toContainer).add(JSON.readTree(d.body()));
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
                return CompletableFuture.completedFuture(204);
            });
            URI top = container(storage.baseUri());
            URI inner = container(top);
            URI note = create(inner, "text/plain", "x");
            subscribe(storage, top, "container");
            subscribe(storage, note, "member");
            assertThat(send("DELETE", top, null, "Depth", "infinity").statusCode()).isEqualTo(204);
            long until = System.nanoTime() + 5_000_000_000L;
            while ((toContainer.size() < 3 || toMember.isEmpty()) && System.nanoTime() < until) {
                Thread.sleep(20);
            }
            assertThat(deleted(toContainer)).containsExactlyInAnyOrder(top.toString(), inner.toString(), note.toString());
            assertThat(deleted(toMember)).containsExactly(note.toString());
        }
    }

    // ------------------------------------------------------------------ helpers

    private static List<String> deleted(List<JsonNode> activities) {
        List<String> out = new ArrayList<>();
        for (JsonNode envelope : activities) {
            assertThat(envelope.at("/activity/type/0").asText()).as(envelope.toString()).isEqualTo("Delete");
            out.add(envelope.at("/activity/object/id").asText());
        }
        return out;
    }

    private static void subscribe(RefLwsServer storage, URI topic, String inbox) throws Exception {
        String body = "{\"@context\":\"https://www.w3.org/ns/lws/v1\",\"type\":\"WebhookSubscription\",\"topic\":[\"" + topic
                + "\"],\"inbox\":\"https://inbox.example/" + inbox + "\"}";
        HttpResponse<String> made = send("POST", storage.baseUri().resolve("/_subscriptions/"), body, "Content-Type",
                "application/ld+json; profile=\"https://www.w3.org/ns/lws/v1\"");
        assertThat(made.statusCode()).as(made.body()).isEqualTo(201);
    }

    private static void assertLeads(URI old, URI now) throws Exception {
        HttpResponse<String> r = send("GET", old, null);
        assertThat(r.statusCode()).as(old.toString()).isEqualTo(301);
        assertThat(r.headers().firstValue("Location")).as(old.toString()).hasValue(now.toString());
    }

    private static URI meta(URI resource) {
        return URI.create(resource.toString().replaceAll("/$", "") + ".meta");
    }

    /** Moves a resource into a container, and gives its identifier there. */
    private static URI move(URI resource, URI container) throws Exception {
        HttpResponse<String> r = send("PATCH", meta(resource), "[{\"op\":\"replace\",\"path\":\"/linkset/0/up\",\"value\":[{\"href\":\""
                + container + "\"}]}]", "Content-Type", JSON_PATCH);
        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        return URI.create(JSON.readTree(r.body()).path("linkset").path(0).path("anchor").asText());
    }

    private static String add(String relation, String href) {
        return "[{\"op\":\"add\",\"path\":\"/linkset/0/" + relation + "\",\"value\":[{\"href\":\"" + href + "\"}]}]";
    }

    private static URI container(URI parent) throws Exception {
        return URI.create(send("POST", parent, "", "Link", CONTAINER + "; rel=\"type\"").headers().firstValue("Location").orElseThrow());
    }

    private static URI create(URI parent, String contentType, String body) throws Exception {
        HttpResponse<String> made = send("POST", parent, body, "Content-Type", contentType);
        assertThat(made.statusCode()).isEqualTo(201);
        return URI.create(made.headers().firstValue("Location").orElseThrow());
    }

    private static String etag(URI resource) throws Exception {
        return send("GET", resource, null).headers().firstValue("ETag").orElseThrow();
    }

    private static List<String> links(HttpResponse<?> response) {
        return response.headers().allValues("Link");
    }

    private static URI link(HttpResponse<?> response, String relation) {
        return LinkField.parse(links(response)).stream().filter(l -> l.relations().contains(relation)).findFirst()
                .map(l -> response.uri().resolve(l.target())).orElseThrow();
    }

    private static void assertPart(HttpResponse<String> r, String range, String body) {
        assertThat(r.statusCode()).as(range).isEqualTo(206);
        assertThat(r.headers().firstValue("Content-Range")).hasValue(range);
        assertThat(r.body()).isEqualTo(body);
    }

    private static HttpResponse<String> send(String method, URI uri, String body, String... headers) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(uri).method(method,
                body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        for (int i = 0; i < headers.length; i += 2) {
            b.header(headers[i], headers[i + 1]);
        }
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }
}

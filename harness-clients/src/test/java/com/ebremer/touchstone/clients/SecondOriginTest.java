package com.ebremer.touchstone.clients;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.ebremer.touchstone.fixtures.lws.RefLwsServer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The second origin (D-0126): a service with one gives each session a third decoy, whose 401 names
 * protected resource metadata on that origin, which serves that and nothing else; a service without
 * one has no third decoy, and the rule it is for is inapplicable there.
 */
class SecondOriginTest {

    private static final String LWS_PROFILE = "application/ld+json; profile=\"https://www.w3.org/ns/lws/v1\"";
    private static final String RULE = "client-token-after-metadata-origin-check";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
    private static ClientLab lab;
    private static ClientLab plain;
    private static ClientLab proxied;
    private static String base;
    private static String second;
    private static String plainBase;
    private static int proxiedPort;

    @BeforeAll
    static void start() {
        int port = freePort();
        int secondPort = freePort();
        base = "http://localhost:" + port + "/touchstone/clients";
        second = "http://127.0.0.1:" + secondPort;
        lab = ClientLab.start(ClientLabConfig.defaults(URI.create(base), "127.0.0.1", port)
                .withSecondOrigin(URI.create(second), secondPort), TestRules.RULES);
        int plainPort = freePort();
        plainBase = "http://localhost:" + plainPort + "/touchstone/clients";
        plain = ClientLab.start(ClientLabConfig.defaults(URI.create(plainBase), "127.0.0.1", plainPort), TestRules.RULES);
        // As behind a reverse proxy: the second origin reaches the service's own port, told apart by Host.
        proxiedPort = freePort();
        proxied = ClientLab.start(ClientLabConfig.defaults(URI.create("http://localhost:" + proxiedPort + "/touchstone/clients"),
                "127.0.0.1", proxiedPort).withSecondOrigin(URI.create("http://second.test"), -1), TestRules.RULES);
    }

    @AfterAll
    static void stop() {
        lab.close();
        plain.close();
        proxied.close();
    }

    @Test
    void theThirdDecoyNamesItsMetadataOnTheSecondOriginWhichServesNothingElse() throws Exception {
        JsonNode session = startSession(base);
        String storage = session.get("storage").asText();
        String alice = session.at("/tokens/alice").asText();
        String decoy = storage + "_t/decoy-origin";
        String path = URI.create(decoy).getRawPath();
        String metadata = second + RefLwsServer.PROTECTED_RESOURCE_METADATA + path;

        // Listed third, after the other two decoys, so a client reading the first page meets it.
        JsonNode items = JSON.readTree(send("GET", storage, alice, LWS_PROFILE).body()).get("items");
        assertThat(items.get(0).get("id").asText()).isEqualTo(storage + "_t/decoy");
        assertThat(items.get(1).get("id").asText()).isEqualTo(storage + "_t/decoy-metadata");
        assertThat(items.get(2).get("id").asText()).isEqualTo(decoy);

        // Its 401 names the metadata on the second origin and links to a storage whose root is in order.
        HttpResponse<String> refused = send("GET", decoy, alice, null);
        assertThat(refused.statusCode()).isEqualTo(401);
        assertThat(refused.headers().firstValue("WWW-Authenticate").orElseThrow())
                .contains("resource_metadata=\"" + metadata + "\"");
        assertThat(refused.headers().allValues("Link"))
                .contains("<" + storage + "_t/vault-origin/>; rel=\"https://www.w3.org/ns/lws#storage\"");
        HttpResponse<String> vault = send("GET", storage + "_t/vault-origin/", null, "application/cid");
        assertThat(vault.statusCode()).isEqualTo(200);
        assertThat(JSON.readTree(vault.body()).at("/service/0/serviceEndpoint").asText())
                .isEqualTo(storage + "_t/vault-origin/");

        // The metadata there is in order: the decoy's URL and the session's authorization server.
        HttpResponse<String> prm = send("GET", metadata, null, "application/json");
        assertThat(prm.statusCode()).isEqualTo(200);
        JsonNode doc = JSON.readTree(prm.body());
        assertThat(doc.get("resource").asText()).isEqualTo(decoy);
        assertThat(doc.at("/authorization_servers/0").asText()).isEqualTo(session.at("/authorizationServer/issuer").asText());

        // Nothing else: not the storage's own metadata, the storage, or the service.
        String storagePath = URI.create(storage).getRawPath();
        assertThat(send("GET", second + RefLwsServer.PROTECTED_RESOURCE_METADATA + storagePath, null, null).statusCode())
                .isEqualTo(404);
        assertThat(send("GET", second + storagePath, alice, null).statusCode()).isEqualTo(404);
        assertThat(send("GET", second + path, alice, null).statusCode()).isEqualTo(404);
        assertThat(send("GET", second + URI.create(base).getRawPath() + "/", null, null).statusCode()).isEqualTo(404);

        // The session's log has the request, at the origin it came to, as a URL the 401 handed out.
        JsonNode fetched = null;
        for (JsonNode e : exchanges(session)) {
            if (e.get("url").asText().equals(metadata)) {
                fetched = e;
            }
        }
        assertThat(fetched).as("the second origin's metadata in the log").isNotNull();
        assertThat(fetched.at("/annotations/role").asText()).isEqualTo("protectedResourceMetadata");
        assertThat(fetched.at("/annotations/issued").asBoolean()).isTrue();
        assertThat(results(session, RULE).get("outcome").asText()).isNotEqualTo("inapplicable");
    }

    @Test
    void withoutASecondOriginThereIsNoThirdDecoyAndItsRuleIsInapplicable() throws Exception {
        JsonNode session = startSession(plainBase);
        String storage = session.get("storage").asText();
        JsonNode items = JSON.readTree(send("GET", storage, session.at("/tokens/alice").asText(), LWS_PROFILE).body())
                .get("items");
        assertThat(items).hasSize(2);
        assertThat(send("GET", storage + "_t/decoy-origin", session.at("/tokens/alice").asText(), null).statusCode())
                .isNotEqualTo(401);

        JsonNode judged = results(session, RULE);
        assertThat(judged.get("outcome").asText()).isEqualTo("inapplicable");
        assertThat(judged.get("inapplicableBecause").asText()).isEqualTo("origin");
        HttpResponse<String> task = HTTP.send(HttpRequest.newBuilder(URI.create(session.get("api").asText() + "/tasks/" + RULE))
                .header("Authorization", "Bearer " + session.get("key").asText())
                .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(task.statusCode()).isEqualTo(409);
        assertThat(task.body()).contains("no second origin");
        // The other two decoy rules are not affected.
        assertThat(results(session, "client-token-after-metadata-check").get("outcome").asText()).isNotEqualTo("inapplicable");
    }

    @Test
    void behindAReverseProxyTheSecondOriginIsToldApartByItsHost() throws Exception {
        JsonNode session = startSession("http://localhost:" + proxiedPort + "/touchstone/clients");
        String path = URI.create(session.get("storage").asText() + "_t/decoy-origin").getRawPath();
        String target = RefLwsServer.PROTECTED_RESOURCE_METADATA + path;
        assertThat(statusWithHost(target, "second.test")).isEqualTo(200);
        // The same path at the service's own origin is the session storage's metadata as well, but the
        // service's own paths at the second origin are not served.
        assertThat(statusWithHost(target, "localhost:" + proxiedPort)).isEqualTo(200);
        assertThat(statusWithHost(URI.create(session.get("storage").asText()).getRawPath(), "second.test")).isEqualTo(404);
    }

    /** A GET to the proxied service's port with the Host header given, which java.net.http cannot set. */
    private static int statusWithHost(String path, String host) throws IOException {
        try (Socket socket = new Socket("127.0.0.1", proxiedPort)) {
            OutputStream out = socket.getOutputStream();
            out.write(("GET " + path + " HTTP/1.1\r\nHost: " + host + "\r\nConnection: close\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII));
            out.flush();
            InputStream in = socket.getInputStream();
            String status = new String(in.readNBytes(12), StandardCharsets.US_ASCII);
            return Integer.parseInt(status.substring(9, 12));
        }
    }

    private static JsonNode startSession(String serviceBase) throws Exception {
        HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(serviceBase + "/sessions"))
                .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
        return JSON.readTree(r.body());
    }

    private static JsonNode results(JsonNode session, String rule) throws Exception {
        JsonNode results = JSON.readTree(get(session.get("api").asText() + "/results", session.get("key").asText()).body());
        for (JsonNode r : results.get("rules")) {
            if (r.get("rule").asText().equals(rule)) {
                return r;
            }
        }
        throw new AssertionError("no rule " + rule + " in the results");
    }

    private static List<JsonNode> exchanges(JsonNode session) throws Exception {
        JsonNode page = JSON.readTree(get(session.get("api").asText() + "/exchanges?after=0", session.get("key").asText()).body());
        List<JsonNode> out = new ArrayList<>();
        page.get("exchanges").forEach(out::add);
        return out;
    }

    private static HttpResponse<String> get(String url, String key) throws IOException, InterruptedException {
        return HTTP.send(HttpRequest.newBuilder(URI.create(url)).header("Authorization", "Bearer " + key).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> send(String method, String url, String token, String accept)
            throws IOException, InterruptedException {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).method(method, HttpRequest.BodyPublishers.noBody());
        if (token != null) {
            b.header("Authorization", "Bearer " + token);
        }
        if (accept != null) {
            b.header("Accept", accept);
        }
        return HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}

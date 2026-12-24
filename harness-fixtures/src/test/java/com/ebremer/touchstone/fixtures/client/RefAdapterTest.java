package com.ebremer.touchstone.fixtures.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.Signature;
import java.util.Base64;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ebremer.touchstone.core.definitions.DriverProtocol;
import com.ebremer.touchstone.fixtures.client.RefLwsClient.Flaw;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.sun.net.httpserver.HttpServer;

/** What the reference client reports to a driver (driver/PROTOCOL.md sections 4 and 5.2). */
class RefAdapterTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String INBOX = "https://inbox.example/inbox/one";
    private static final String COVERED = "\"@method\" \"@scheme\" \"@authority\" \"@path\" \"content-type\"";

    private final RefAdapter adapter = new RefAdapter(Flaw.NONE);
    private HttpServer storage;
    private String url;
    private ECKey key;

    @BeforeEach
    void start() throws Exception {
        key = new ECKeyGenerator(Curve.P_256).keyID("notify-key").generate();
        storage = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        url = "http://127.0.0.1:" + storage.getAddress().getPort() + "/";
        ObjectNode description = JSON.createObjectNode().put("id", url);
        description.putArray("verificationMethod").addObject().put("id", "#notify-key")
                .set("publicKeyJwk", JSON.readTree(key.toPublicJWK().toJSONString()));
        serve("/", "application/lws+cid", JSON.writeValueAsBytes(description));
        storage.start();
    }

    @AfterEach
    void stop() {
        storage.stop(0);
    }

    /** Section 8 has it answer an argument it does not know unsupported, so it has to know them all. */
    @Test
    void itKnowsEveryArgumentOfItsOperations() {
        for (String op : RefAdapter.OPERATIONS) {
            if (!op.equals("shutdown")) {
                assertThat(RefAdapter.ARGUMENTS.get(op)).as(op).isEqualTo(DriverProtocol.arguments(op));
            }
        }
        ObjectNode args = JSON.createObjectNode().put("url", url).put("noSuchArgument", true);
        assertThat(catchThrowableOfType(RefAdapter.Failure.class, () -> adapter.call("head", args)).kind()).isEqualTo("unsupported");
    }

    @Test
    void aBinaryBodyComesBackAsItIs() throws Exception {
        byte[] everyByte = new byte[256];
        for (int i = 0; i < everyByte.length; i++) {
            everyByte[i] = (byte) i;
        }
        serve("/image", "image/png", everyByte);
        serve("/untyped", null, everyByte);
        serve("/text", "text/plain; charset=utf-8", "héllo".getBytes(StandardCharsets.UTF_8));

        assertThat(read("image").path("base64").binaryValue()).isEqualTo(everyByte);
        assertThat(read("untyped").path("base64").binaryValue()).isEqualTo(everyByte);
        assertThat(read("text")).isEqualTo(JSON.readTree("{\"text\": \"héllo\"}"));
    }

    @Test
    void aVerifiedNotificationIsReportedWithItsActivity() throws Exception {
        JsonNode verified = verify("""
                {"type": "Notification", "storage": "%s", "activity": {"id": "urn:uuid:1", "type": "Update",
                 "object": {"id": "%sa.txt", "type": ["DataResource"]}}}""".formatted(url, url), true);
        assertThat(verified.path("storage").asText()).isEqualTo(url);
        assertThat(verified.path("keyid").asText()).isEqualTo(url + "#notify-key");
        assertThat(verified.path("activities")).isEqualTo(JSON.readTree("""
                [{"id": "urn:uuid:1", "types": ["Update"], "object": "%sa.txt", "objectTypes": ["DataResource"]}]
                """.formatted(url)));
    }

    @Test
    void everyActivityOfABatchIsReported() throws Exception {
        JsonNode verified = verify("""
                {"type": "Notification", "storage": "%s", "activity": [
                 {"type": ["Create", "https://example.org/Import"], "object": "%sa.txt"},
                 {"type": "Delete", "object": {"id": "%sb.txt"}}]}""".formatted(url, url, url), true);
        assertThat(verified.path("activities")).isEqualTo(JSON.readTree("""
                [{"types": ["Create", "https://example.org/Import"], "object": "%sa.txt", "objectTypes": []},
                 {"types": ["Delete"], "object": "%sb.txt", "objectTypes": []}]""".formatted(url, url)));
    }

    /** The signature is genuine, and says nothing of the body: anyone on the way could have written it. */
    @Test
    void aSignatureThatDoesNotCoverTheDigestIsRefused() {
        RefAdapter.Failure refused = catchThrowableOfType(RefAdapter.Failure.class, () -> verify("""
                {"type": "Notification", "storage": "%s", "activity": {"type": "Update", "object": "%sa.txt"}}
                """.formatted(url, url), false));
        assertThat(refused.kind()).isEqualTo("verification");
        assertThat(refused).hasMessage("the signature does not cover Content-Digest");
    }

    private JsonNode read(String path) throws Exception {
        return adapter.call("read", JSON.createObjectNode().put("url", url + path)).path("body");
    }

    /** Signs a delivery of {@code body} with the storage's key, and has the adapter verify it. */
    private JsonNode verify(String body, boolean coversDigest) throws Exception {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        String digest = "sha-256=:" + Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(bytes)) + ":";
        String params = "(" + COVERED + (coversDigest ? " \"content-digest\"" : "") + ");created=1766400000;keyid=\"" + url
                + "#notify-key\"";
        String base = "\"@method\": POST\n\"@scheme\": https\n\"@authority\": inbox.example\n\"@path\": /inbox/one\n"
                + "\"content-type\": application/lws+json\n" + (coversDigest ? "\"content-digest\": " + digest + "\n" : "")
                + "\"@signature-params\": " + params;
        Signature signer = Signature.getInstance("SHA256withECDSAinP1363Format");
        signer.initSign(key.toECPrivateKey());
        signer.update(base.getBytes(StandardCharsets.UTF_8));

        ObjectNode args = JSON.createObjectNode().put("method", "POST").put("url", INBOX)
                .put("bodyBase64", Base64.getEncoder().encodeToString(bytes));
        ObjectNode headers = args.putObject("headers");
        headers.putArray("content-type").add("application/lws+json");
        headers.putArray("content-digest").add(digest);
        headers.putArray("signature-input").add("sig=" + params);
        headers.putArray("signature").add("sig=:" + Base64.getEncoder().encodeToString(signer.sign()) + ":");
        return adapter.call("verify_notification", args);
    }

    private void serve(String path, String type, byte[] body) {
        storage.createContext(path, exchange -> {
            if (type != null) {
                exchange.getResponseHeaders().add("Content-Type", type);
            }
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
    }
}

package com.ebremer.touchstone.mcp;

import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The endpoint answers the names its operator allows, and no web page. Requests are written by hand,
 * since an HTTP client does not let its caller set {@code Host}.
 */
class McpEndpointGuardTest {

    private static final String INITIALIZE = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":"
            + "{\"protocolVersion\":\"2025-06-18\",\"capabilities\":{},\"clientInfo\":{\"name\":\"t\",\"version\":\"1\"}}}";

    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    class AsShipped {

        @LocalServerPort
        int port;

        @Test
        void aClientOnThisMachineIsAnswered() throws Exception {
            for (String host : new String[] {"127.0.0.1:" + port, "localhost:" + port, "[::1]:" + port, "localhost"}) {
                assertThat(initialize(port, host, null)).as(host).isEqualTo(200);
            }
            assertThat(initialize(port, "localhost:" + port, "http://localhost:6274")).isEqualTo(200);
            assertThat(initialize(port, "localhost:" + port, "http://127.0.0.1:" + port)).isEqualTo(200);
        }

        @Test
        void aNameThatWasRebound() throws Exception {
            for (String host : new String[] {"evil.example", "evil.example:" + port, "127.0.0.1.evil.example:" + port,
                    "localhost.evil.example", "evil.example:80@localhost:" + port, "0.0.0.0:" + port}) {
                assertThat(initialize(port, host, null)).as(host).isIn(400, 421);
                assertThat(initialize(port, host, "http://" + host)).as(host).isIn(400, 403);
            }
        }

        @Test
        void aPageFromElsewhere() throws Exception {
            for (String origin : new String[] {"http://evil.example", "https://evil.example:" + port, "null",
                    "http://localhost.evil.example", "http://localhost:80.evil.example", "https://localhost:" + port}) {
                assertThat(initialize(port, "127.0.0.1:" + port, origin)).as(origin).isEqualTo(403);
            }
            // Not only the endpoint, and not only POST.
            assertThat(status(port, "GET", "/mcp", "evil.example", null, "")).isEqualTo(421);
            assertThat(status(port, "DELETE", "/elsewhere", "evil.example", null, "")).isEqualTo(421);
        }
    }

    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
            "touchstone.mcp.allowed-hosts=mcp.example.org", "touchstone.mcp.allowed-origins=https://app.example.org"})
    class Hosted {

        @LocalServerPort
        int port;

        @Test
        void anOperatorNamesWhatIsAnswered() throws Exception {
            assertThat(initialize(port, "mcp.example.org", null)).isEqualTo(200);
            assertThat(initialize(port, "mcp.example.org", "https://app.example.org")).isEqualTo(200);
            assertThat(initialize(port, "mcp.example.org", "http://localhost:6274")).isEqualTo(403);
            assertThat(initialize(port, "mcp.example.org:8443", null)).isEqualTo(421);
            assertThat(initialize(port, "localhost:" + port, null)).isEqualTo(421);
        }
    }

    private static int initialize(int port, String host, String origin) throws IOException {
        return status(port, "POST", "/mcp", host, origin, INITIALIZE);
    }

    private static int status(int port, String method, String path, String host, String origin, String body) throws IOException {
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(20_000);
            socket.getOutputStream().write((method + " " + path + " HTTP/1.1\r\nHost: " + host + "\r\n"
                    + (origin == null ? "" : "Origin: " + origin + "\r\n")
                    + "Content-Type: application/json\r\nAccept: application/json, text/event-stream\r\n"
                    + "Connection: close\r\nContent-Length: " + body.length() + "\r\n\r\n" + body)
                    .getBytes(StandardCharsets.US_ASCII));
            StringBuilder line = new StringBuilder();
            for (int c = socket.getInputStream().read(); c >= 0 && c != '\r'; c = socket.getInputStream().read()) {
                line.append((char) c);
            }
            return Integer.parseInt(line.toString().split(" ")[1]);
        }
    }
}

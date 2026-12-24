package com.ebremer.touchstone.mcp;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A client that is connected keeps an event stream open for as long as it lives, and to the web server that is a
 * request under way, which it waits for when it stops: 30 s, for nothing.
 */
class StopWithClientsTest {

    // Most of it is for the server to start, from a classpath on a slow disk and a busy machine; its exit has a limit below.
    @Test
    @Timeout(300)
    void aConnectedClientDoesNotHoldTheServersExit(@TempDir Path work) throws Exception {
        ConfigurableApplicationContext server = SpringApplication.run(TouchstoneMcpApplication.class, "--server.port=0",
                "--touchstone.runs=" + work.resolve("runs"), "--touchstone.targets=" + work.resolve("targets.yaml"));
        try (HttpClient http = HttpClient.newHttpClient()) {
            URI mcp = URI.create("http://localhost:" + ((WebServerApplicationContext) server).getWebServer().getPort() + "/mcp");
            HttpResponse<String> initialized = http.send(HttpRequest.newBuilder(mcp)
                    .header("Content-Type", "application/json").header("Accept", "application/json, text/event-stream")
                    .POST(HttpRequest.BodyPublishers.ofString("""
                            {"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {"protocolVersion": "2025-06-18",
                             "capabilities": {}, "clientInfo": {"name": "stays", "version": "1"}}}""")).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(initialized.statusCode()).isEqualTo(200);
            HttpRequest listen = HttpRequest.newBuilder(mcp).header("Accept", "text/event-stream")
                    .header("Mcp-Session-Id", initialized.headers().firstValue("Mcp-Session-Id").orElseThrow()).build();
            CompletableFuture<Long> stream = http.sendAsync(listen, HttpResponse.BodyHandlers.ofInputStream())
                    .thenApplyAsync(response -> {
                        try (InputStream in = response.body()) {
                            return in.transferTo(java.io.OutputStream.nullOutputStream());
                        } catch (java.io.IOException cut) {
                            return -1L;
                        }
                    });
            Thread.sleep(1_000);
            assertThat(stream).as("the stream is open").isNotDone();

            long start = System.nanoTime();
            server.close();

            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
            assertThat(stream.get(10, TimeUnit.SECONDS)).as("the stream ended").isNotNull();
        } finally {
            server.close();
        }
    }
}

package com.ebremer.touchstone.driver.fakes;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

import com.ebremer.touchstone.fixtures.client.RefAdapter;
import com.ebremer.touchstone.fixtures.client.RefLwsClient.Flaw;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * The reference adapter, which here never hears of an argument the protocol does not define: an adapter
 * that ignores one in silence, which the checker must fail. With {@code read} as its argument, only its
 * {@code read} does.
 */
public final class HeedlessAdapter {

    private HeedlessAdapter() {
    }

    public static void main(String[] args) throws IOException {
        ObjectMapper json = new ObjectMapper();
        PipedInputStream toReference = new PipedInputStream(1 << 16);
        PipedOutputStream requests = new PipedOutputStream(toReference);
        Thread.ofPlatform().daemon().start(() -> {
            try (requests; BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = in.readLine()) != null) {
                    if (line.contains("noSuchArgument")) {
                        JsonNode request = json.readTree(line);
                        if (args.length == 0 || request.path("op").asText().equals(args[0])) {
                            ((ObjectNode) request.get("args")).remove("noSuchArgument");
                            line = request.toString();
                        }
                    }
                    requests.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                    requests.flush();
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        RefAdapter.serve(toReference, System.out, Flaw.NONE);
        System.exit(0);
    }
}

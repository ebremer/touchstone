package com.example.lwsdriver;

import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** A client that fails in every way the runner has to outlive (driver/kit-tests/README.md). */
public final class StubAdapter implements LwsDriverAdapter {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public ClientInfo client() {
        return new ClientInfo("A failing client (Java)", "0.0.0", null);
    }

    @Override
    public Set<String> auth() {
        return Set.of("none");
    }

    @Override
    public JsonNode configure(JsonNode args) {
        return null;
    }

    @Override
    public JsonNode read(JsonNode args) {
        System.out.println("stray println");
        System.out.printf("stray %s%n", "printf");
        ObjectNode result = JSON.createObjectNode();
        result.putObject("metadata").put("url", args.path("url").asText()).put("status", 200);
        result.put("notModified", false).putObject("body").put("text", args.path("accept").asText());
        result.putArray("strays").add("stray println").add("stray printf");
        return result;
    }

    @Override
    public JsonNode search(JsonNode args) {
        Thread thread = new Thread(() -> {
            throw new IllegalStateException("in a thread of the client's");
        });
        thread.start();
        return JSON.createObjectNode().put("truncated", false).set("items", JSON.createArrayNode());
    }

    @Override
    public JsonNode head(JsonNode args) {
        throw new NoClassDefFoundError("a class the client's build left out");
    }

    @Override
    public JsonNode create(JsonNode args) throws AdapterError {
        throw new AdapterError("NotFoundException", 404, "the client's own name for it");
    }

    @Override
    public JsonNode update(JsonNode args) throws AdapterError {
        throw AdapterError.http(0, "no response");
    }

    @Override
    public JsonNode patch(JsonNode args) {
        return JSON.createObjectNode().putPOJO("client", new Object());
    }

    @Override
    public JsonNode delete(JsonNode args) {
        return null;
    }

    public static void main(String[] args) {
        AdapterRunner.serve(new StubAdapter(), System.in, System.out);
        System.exit(0);
    }
}

package com.ebremer.touchstone.mcp.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Who may address the MCP endpoint over HTTP. Its tools are not authenticated, and listening on
 * loopback does not keep web pages out: a page can point a name of its own at 127.0.0.1 (DNS
 * rebinding), and the browser then sends its requests here. Such a request still says which name
 * it was sent to, and which page sent it.
 *
 * <p>An entry is compared as it is written, or on any port when it ends in {@code :*}. The defaults
 * are the names of this machine's loopback interface; setting a list replaces its defaults.
 *
 * @param allowedHosts the {@code Host} values answered, such as {@code mcp.example.org}
 * @param allowedOrigins the {@code Origin} values answered, such as {@code https://app.example.org};
 *     a request without one, as clients that are no browser send, needs none
 */
@ConfigurationProperties(prefix = "touchstone.mcp")
public record McpEndpointProperties(List<String> allowedHosts, List<String> allowedOrigins) {

    private static final List<String> LOOPBACK = List.of("127.0.0.1:*", "localhost:*", "[::1]:*");

    public McpEndpointProperties {
        // An empty list would turn the SDK's check of Host off, so it means the default too.
        allowedHosts = allowedHosts == null || allowedHosts.isEmpty() ? LOOPBACK : List.copyOf(allowedHosts);
        allowedOrigins = allowedOrigins == null || allowedOrigins.isEmpty()
                ? LOOPBACK.stream().map(host -> "http://" + host).toList() : List.copyOf(allowedOrigins);
    }
}

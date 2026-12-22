package com.ebremer.touchstone.mcp.config;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import io.modelcontextprotocol.server.transport.DefaultServerTransportSecurityValidator;
import io.modelcontextprotocol.server.transport.ServerTransportSecurityException;
import io.modelcontextprotocol.server.transport.ServerTransportSecurityValidator;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Refuses a request addressed to a host, or sent by a web page, that {@link McpEndpointProperties}
 * does not name: with 421 and 403, as the MCP SDK's own validator has it. A filter rather than a
 * setting of the transport, so that it holds for whichever HTTP transport is configured.
 */
final class McpEndpointGuard extends OncePerRequestFilter {

    private static final Logger LOG = LoggerFactory.getLogger(McpEndpointGuard.class);

    private final ServerTransportSecurityValidator validator;

    McpEndpointGuard(McpEndpointProperties allowed) {
        this.validator = DefaultServerTransportSecurityValidator.builder()
                .allowedHosts(allowed.allowedHosts()).allowedOrigins(allowed.allowedOrigins()).build();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            validator.validateHeaders(Map.of("Host", values(request, "Host"), "Origin", values(request, "Origin")));
        } catch (ServerTransportSecurityException e) {
            LOG.warn("refused a request: {}. touchstone.mcp.allowed-hosts and touchstone.mcp.allowed-origins say what is"
                    + " answered", e.getMessage());
            response.setStatus(e.getStatusCode());
            response.setContentType("text/plain;charset=utf-8");
            response.getWriter().write(e.getMessage() + "\n");
            return;
        }
        chain.doFilter(request, response);
    }

    private static List<String> values(HttpServletRequest request, String name) {
        return Collections.list(request.getHeaders(name));
    }
}

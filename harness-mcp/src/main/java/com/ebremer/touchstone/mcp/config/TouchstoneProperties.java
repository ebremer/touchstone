package com.ebremer.touchstone.mcp.config;

import java.nio.file.Path;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Harness locations for the MCP server. The target registry is pre-registered
 * out-of-band (DESIGN.md paragraph 7.1): MCP tools accept only target ids, and the set
 * of targets comes from {@link #targets()} — never from tool input. This is the
 * SSRF/abuse boundary.
 *
 * @param catalog     the requirements catalog, or null when it is not set; see {@link #catalogDir()}
 * @param definitions the test definitions, or null when they are not set; see {@link #definitionsDir()}
 */
@ConfigurationProperties(prefix = "touchstone")
public record TouchstoneProperties(
        Path catalog,
        Path definitions,
        Path targets,
        Path runs) {

    public TouchstoneProperties {
        targets = targets != null ? targets : Path.of("targets.yaml");
        runs = runs != null ? runs : Path.of("runs");
    }

    /**
     * Where the catalog is, by default {@code catalog} in the working directory. Only the default may be
     * missing (D-0150): a server that just reads client sessions needs none, but a path that was given and is
     * not there is a mistake.
     */
    public Path catalogDir() {
        return catalog != null ? catalog : Path.of("catalog");
    }

    /** Where the definitions are, by default {@code definitions} in the working directory, as for the catalog. */
    public Path definitionsDir() {
        return definitions != null ? definitions : Path.of("definitions");
    }
}

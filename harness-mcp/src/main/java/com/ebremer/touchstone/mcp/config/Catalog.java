package com.ebremer.touchstone.mcp.config;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import com.ebremer.touchstone.core.catalog.CatalogRepository;
import com.ebremer.touchstone.core.catalog.Requirement;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The requirements catalog, loaded once at startup and shared by the read-only tools. */
public final class Catalog {

    private static final Logger log = LoggerFactory.getLogger(Catalog.class);

    private final List<Requirement> requirements;

    /** @throws IllegalStateException when the configured directory is not there, or holds no requirement (D-0150) */
    public Catalog(TouchstoneProperties props) {
        Path dir = props.catalogDir();
        boolean there = Files.isDirectory(dir);
        this.requirements = there ? CatalogRepository.load(dir) : List.of();
        if (requirements.isEmpty()) {
            String problem = (there ? "no requirements in the catalog directory: " : "catalog directory not found: ")
                    + dir.toAbsolutePath();
            if (props.catalog() != null) {
                throw new IllegalStateException(problem + " (touchstone.catalog)");
            }
            log.warn("{}: touchstone.catalog is not set, so there are no requirements to list", problem);
        }
    }

    public List<Requirement> all() {
        return requirements;
    }

    public Optional<Requirement> find(String iri) {
        return requirements.stream().filter(r -> r.iri().equals(iri)).findFirst();
    }
}

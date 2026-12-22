package com.ebremer.touchstone.core.report;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import com.ebremer.touchstone.core.catalog.Requirement;
import com.ebremer.touchstone.core.results.RunResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Writes the full report bundle for one run — {@code run.json}, {@code report.json},
 * {@code earl.ttl}, {@code junit.xml}, {@code report.html}, {@code report.md}, {@code report.pdf} — under
 * {@code runsDir/<stamp>-<runId>/} (DESIGN.md paragraph 5.5). Shared by the CLI and the MCP
 * layer.
 *
 * <p>{@code run.json} is the evidence: every step and every redacted exchange. The four
 * {@code report.*} files are the finding, and all four are rendered from one model, so they
 * cannot disagree about whether the run conformed. See {@link RunDirs} for the directory name
 * and {@link RunDirs#locate} for finding a bundle by run id afterwards.
 *
 * <p>Each file is written on its own (D-0149): what a server sent may be more than one format can
 * hold, and that must cost the run neither its other reports nor its verdict.
 */
public final class Reports {

    private static final Logger LOG = LoggerFactory.getLogger(Reports.class);

    /**
     * A run's reports.
     *
     * @param directory where they are
     * @param written the names of the files that were written
     * @param missing those that could not be, each with the reason
     */
    public record Bundle(Path directory, List<String> written, Map<String, String> missing) {

        /** What is missing and why, in one line; null when nothing is. */
        public String problem() {
            return missing.isEmpty() ? null : "not every report could be written: " + missing.entrySet().stream()
                    .map(e -> e.getKey() + " (" + e.getValue() + ")").collect(Collectors.joining(", "));
        }
    }

    private Reports() {
    }

    /** @throws UncheckedIOException when the run gets no report at all, as on a full disk */
    public static Bundle writeAll(RunResult run, List<Requirement> catalog, Path runsDir) {
        Map<String, Consumer<Path>> files = new LinkedHashMap<>();
        files.put("run.json", file -> RunRecords.save(run, file));
        files.put("report.json", file -> JsonReport.write(run, catalog, file));
        files.put("report.md", file -> MarkdownReport.write(run, catalog, file));
        files.put("report.html", file -> HtmlReport.write(run, catalog, file));
        files.put("report.pdf", file -> PdfReport.write(run, catalog, file));
        files.put("earl.ttl", file -> EarlReport.write(run, file));
        files.put("junit.xml", file -> JUnitXmlReport.write(run, file));
        return write(run.runId(), RunDirs.resolve(runsDir, run.startedAt(), run.runId()), files);
    }

    static Bundle write(String runId, Path runDir, Map<String, Consumer<Path>> files) {
        try {
            Files.createDirectories(runDir);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot create run directory " + runDir, e);
        }
        List<String> written = new ArrayList<>();
        Map<String, String> missing = new LinkedHashMap<>();
        files.forEach((name, writer) -> {
            Path file = runDir.resolve(name);
            try {
                writer.accept(file);
                written.add(name);
            } catch (RuntimeException | Error e) {
                LOG.warn("run {}: {} could not be written", runId, file, e);
                missing.put(name, e.getCause() == null ? e.toString() : e.getCause().toString());
                discard(file);
            }
        });
        if (written.isEmpty()) {
            throw new UncheckedIOException(new IOException("no report could be written to " + runDir + ": " + missing));
        }
        return new Bundle(runDir, List.copyOf(written), Collections.unmodifiableMap(missing));
    }

    /** Half a report reads as a whole one, so what a failed writer left is removed. */
    private static void discard(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            LOG.warn("{} is incomplete, and could not be removed: {}", file, e.toString());
        }
    }
}

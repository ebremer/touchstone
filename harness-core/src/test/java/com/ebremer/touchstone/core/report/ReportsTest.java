package com.ebremer.touchstone.core.report;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.xml.parsers.DocumentBuilderFactory;

import com.ebremer.touchstone.core.results.AssertionResult;
import com.ebremer.touchstone.core.results.HttpExchangeTrace;
import com.ebremer.touchstone.core.results.Outcome;
import com.ebremer.touchstone.core.results.RunResult;
import com.ebremer.touchstone.core.results.StepResult;
import com.ebremer.touchstone.core.results.TestResult;
import org.apache.jena.riot.RDFDataMgr;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Element;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A run's reports, whatever the server put into them (D-0149). */
class ReportsTest {

    private static final List<String> ALL = List.of("run.json", "report.json", "report.md", "report.html", "report.pdf",
            "earl.ttl", "junit.xml");

    @TempDir
    Path tmp;

    /** Every control character, the noncharacters XML excludes, both halves of a surrogate pair alone, and a whole pair. */
    @Test
    void anyCharacterAServerSendsLeavesEveryReportReadable() throws Exception {
        StringBuilder hostile = new StringBuilder("before ");
        for (char c = 0; c < 0x20; c++) {
            hostile.append(c);
        }
        for (char c = 0x7F; c < 0xA0; c++) {
            hostile.append(c);
        }
        hostile.append("\uFFFE\uFFFF").append((char) 0xD800).append(' ').append((char) 0xDC00).append(" \uD83D\uDE00 after");
        RunResult run = runThatMet(hostile.toString());

        Reports.Bundle bundle = Reports.writeAll(run, List.of(), tmp);

        assertThat(bundle.problem()).isNull();
        assertThat(bundle.written()).containsExactlyElementsOf(ALL);
        assertThat(RunRecords.load(bundle.directory())).isEqualTo(run);
        assertThat(RDFDataMgr.loadModel(bundle.directory().resolve("earl.ttl").toString()).size()).isPositive();
        Element suite = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(bundle.directory().resolve("junit.xml").toFile()).getDocumentElement();
        assertThat(suite.getElementsByTagName("failure").item(0).getTextContent())
                .contains("before \uFFFD").contains("\uD83D\uDE00 after");
        assertThat(((Element) suite.getElementsByTagName("skipped").item(0)).getAttribute("message"))
                .startsWith("why before \uFFFD").endsWith("\uD83D\uDE00 after");
        assertThat(Files.readString(bundle.directory().resolve("report.html"))).contains("before ").contains("</html>");
        assertThat(Files.readString(bundle.directory().resolve("report.md"))).contains("before ");
        try (PDDocument pdf = Loader.loadPDF(bundle.directory().resolve("report.pdf").toFile())) {
            assertThat(new PDFTextStripper().getText(pdf)).contains("before").contains("after");
        }
    }

    /** PDFBox throws on a character its font cannot draw, so none may get to it. */
    @Test
    void thePdfsFontsDrawWhateverIsLeftOfAnyCharacter() throws Exception {
        for (Standard14Fonts.FontName name : List.of(Standard14Fonts.FontName.HELVETICA, Standard14Fonts.FontName.HELVETICA_BOLD)) {
            PDFont font = new PDType1Font(name);
            StringBuilder refused = new StringBuilder();
            for (int c = 0; c <= 0xFFFF; c++) {
                try {
                    font.encode(PdfReport.wa(String.valueOf((char) c)));
                } catch (IllegalArgumentException e) {
                    refused.append(Integer.toHexString(c)).append(' ');
                }
            }
            assertThat(refused.toString()).as("%s", name).isEmpty();
        }
    }

    @Test
    void aReportThatCannotBeWrittenCostsNoOther() throws Exception {
        Map<String, Consumer<Path>> files = new LinkedHashMap<>();
        files.put("first", file -> text(file, "whole"));
        files.put("half", file -> {
            text(file, "ha");
            throw new IllegalArgumentException("no glyph");
        });
        files.put("error", file -> {
            throw new StackOverflowError();
        });
        files.put("last", file -> text(file, "whole"));

        Reports.Bundle bundle = Reports.write("r1", tmp.resolve("run"), files);

        assertThat(bundle.written()).containsExactly("first", "last");
        assertThat(bundle.missing()).containsOnlyKeys("half", "error");
        assertThat(bundle.problem()).contains("half (java.lang.IllegalArgumentException: no glyph)").contains("StackOverflowError");
        try (var left = Files.list(bundle.directory())) {
            assertThat(left.map(p -> p.getFileName().toString())).as("half a report is not left").containsExactlyInAnyOrder("first", "last");
        }
    }

    @Test
    void aRunWithNoReportAtAllIsAnError() throws Exception {
        Map<String, Consumer<Path>> files = Map.of("only", file -> {
            throw new UncheckedIOException(new IOException("No space left on device"));
        });
        assertThatThrownBy(() -> Reports.write("r1", tmp.resolve("run"), files)).isInstanceOf(UncheckedIOException.class)
                .hasMessageContaining("no report could be written").hasMessageContaining("No space left on device");
        Path file = Files.writeString(tmp.resolve("a-file"), "");
        assertThatThrownBy(() -> Reports.writeAll(runThatMet("x"), List.of(), file)).isInstanceOf(UncheckedIOException.class)
                .hasMessageContaining("cannot create run directory");
    }

    private static void text(Path file, String text) {
        try {
            Files.writeString(file, text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A failed test whose body, header and check hold {@code text}, and an inapplicable one whose reason does. */
    private static RunResult runThatMet(String text) {
        HttpExchangeTrace trace = new HttpExchangeTrace("GET", URI.create("http://localhost:4711/x"), Map.of(), null, 200,
                Map.of("X-Any", List.of(text)), text);
        StepResult step = new StepResult("step", trace, List.of(new AssertionResult("json /a", false, "\"b\"", text)), null);
        return new RunResult("ref", "http://localhost:4711/", "run1", "2026-07-16T21:00:00Z", List.of(
                new TestResult("core/x#failed", "label", "MUST", List.of(ReportTestData.REQ_A), Outcome.FAILED, List.of(step), 1, null),
                new TestResult("core/x#skipped", "label", "MUST", List.of(ReportTestData.REQ_A), Outcome.INAPPLICABLE, List.of(), 1,
                        "why " + text)));
    }
}

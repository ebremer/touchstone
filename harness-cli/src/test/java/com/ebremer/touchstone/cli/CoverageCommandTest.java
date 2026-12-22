package com.ebremer.touchstone.cli;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

import static org.assertj.core.api.Assertions.assertThat;

class CoverageCommandTest {

    @TempDir
    Path tmp;

    @Test
    void reportsZeroCoverageOfACatalogNoTestCites() throws Exception {
        Files.writeString(tmp.resolve("mini.ttl"), """
                @prefix touchstone: <https://example.org/touchstone/vocab#> .
                @prefix req: <https://example.org/touchstone/req/test-module/> .

                req:alpha
                    a touchstone:Requirement ;
                    touchstone:level "MUST" ;
                    touchstone:specModule "test-module" ;
                    touchstone:summary "Alpha requirement." .

                req:gamma
                    a touchstone:Requirement ;
                    touchstone:level "SHOULD" ;
                    touchstone:specModule "test-module" ;
                    touchstone:summary "Gamma requirement." .

                req:delta
                    a touchstone:Requirement ;
                    touchstone:level "MUST" ;
                    touchstone:specModule "test-module" ;
                    touchstone:appliesTo touchstone:Client ;
                    touchstone:summary "A client requirement, which a server run does not count." .
                """);

        StringWriter out = new StringWriter();
        CommandLine cmd = new CommandLine(new TouchstoneCli());
        cmd.setOut(new PrintWriter(out));
        cmd.setErr(new PrintWriter(new StringWriter()));

        int exit = cmd.execute("coverage", "--catalog", tmp.toString(), "--definitions", "../definitions");

        assertThat(exit).isZero();
        assertThat(out.toString())
                .contains("0 of 2 covered")
                .contains("test-module")
                .containsPattern("MUST\\s+0/1")
                .containsPattern("SHOULD\\s+0/1")
                .contains("1 more requirement(s) bind only clients");
    }

    @Test
    void anUnexpectedFailureExitsTwoNotOne() throws Exception {
        // Nothing anticipates a catalog that does not parse, so this reaches picocli as an
        // exception. The exit code must still say "the harness could not run" (2), because 1
        // is kept for a verdict (D-0048).
        Files.writeString(tmp.resolve("broken.ttl"), "this is not Turtle .");

        StringWriter out = new StringWriter();
        CommandLine cmd = new CommandLine(new TouchstoneCli());
        cmd.setOut(new PrintWriter(out));
        cmd.setErr(new PrintWriter(out));

        int exit = cmd.execute("coverage", "--catalog", tmp.toString(), "--definitions", "../definitions");

        assertThat(exit).isEqualTo(2);
    }

    @Test
    void aMistypedDirectoryIsNotAnEmptyOne() {
        for (List<String> args : List.of(List.of("--catalog", "../catalog", "--definitions", tmp.resolve("typo").toString()),
                List.of("--catalog", tmp.resolve("typo").toString(), "--definitions", "../definitions"))) {
            StringWriter out = new StringWriter();
            StringWriter err = new StringWriter();
            CommandLine cmd = new CommandLine(new TouchstoneCli());
            cmd.setOut(new PrintWriter(out));
            cmd.setErr(new PrintWriter(err));
            List<String> line = new ArrayList<>(List.of("coverage"));
            line.addAll(args);
            assertThat(cmd.execute(line.toArray(String[]::new))).isEqualTo(TouchstoneCli.HARNESS_ERROR);
            assertThat(err.toString()).contains("directory not found: " + tmp.resolve("typo"));
            assertThat(out.toString()).isEmpty();
        }
    }
}

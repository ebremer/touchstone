package com.ebremer.touchstone.core.exec;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The registry holds credentials, and what is wrong with it is printed, logged and answered by an MCP tool. */
class TargetRegistryTest {

    @Test
    void aRegistryThatDoesNotParseIsReportedByItsPlaceAlone(@TempDir Path tmp) throws IOException {
        Path file = tmp.resolve("targets.yaml");
        for (String wrong : new String[] {"token.alice: \"SECRET", "token.alice: SECRET: x", "token.alice: 'SECRET' y",
                "token.alice: [SECRET", "\ttoken.alice: SECRET", "token.alice: \"SECRET\\q\""}) {
            Files.writeString(file, "targets:\n  mine:\n    baseUrl: https://s.example/\n    properties:\n      " + wrong + "\n");
            Throwable e = catchThrowable(() -> TargetRegistry.load(file));
            assertThat(e).as(wrong).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("targets.yaml")
                    .hasMessageContaining("is not valid YAML").hasMessageContaining("line 5, column ");
            StringWriter trace = new StringWriter();
            e.printStackTrace(new PrintWriter(trace));
            assertThat(trace.toString()).as(wrong).doesNotContain("SECRET");
        }
    }
}

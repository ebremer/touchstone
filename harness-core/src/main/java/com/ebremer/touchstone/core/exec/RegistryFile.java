package com.ebremer.touchstone.core.exec;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import org.yaml.snakeyaml.error.Mark;
import org.yaml.snakeyaml.error.MarkedYAMLException;

/**
 * Reads a registry of the operator's, which may hold credentials: the target registry's tokens and
 * signing keys, the adapter registry's environments. What is wrong with one is said by its place alone.
 * The YAML parser's own message quotes the line it stopped at, and that line, mistyped, is often the one
 * with the token, so neither the message nor the exception that carries it leaves here.
 */
public final class RegistryFile {

    /** What the parser says of a key it has met; the key is a name, and no credential. */
    private static final java.util.regex.Pattern TWICE = java.util.regex.Pattern.compile("Duplicate field '(.*)'", java.util.regex.Pattern.DOTALL);

    private RegistryFile() {
    }

    /**
     * @param what the registry, as an error names it: "target registry"
     * @throws UncheckedIOException when the file cannot be read
     * @throws IllegalArgumentException when it is not YAML, or has a key twice
     */
    public static JsonNode read(Path file, String what) {
        String text;
        try {
            text = Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read the " + what + " " + file, e);
        }
        try {
            return new ObjectMapper(YAMLFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build()).readTree(text);
        } catch (JsonProcessingException e) {
            java.util.regex.Matcher twice = TWICE.matcher(String.valueOf(e.getOriginalMessage()));
            if (twice.matches()) {
                // YAML has every key once, and the last one used to win without a word.
                throw new IllegalArgumentException("the " + what + " " + file + " has " + twice.group(1) + " twice in one place: line "
                        + e.getLocation().getLineNr() + ", column " + e.getLocation().getColumnNr());
            }
            throw new IllegalArgumentException("the " + what + " " + file + " is not valid YAML" + place(e)
                    + " (the line is not shown, since it may hold a credential)");
        }
    }

    /** Where the parser stopped, and where what it was reading began: an unclosed quote is found at the end of the file. */
    private static String place(JsonProcessingException e) {
        if (e.getCause() instanceof MarkedYAMLException yaml && yaml.getProblemMark() != null) {
            String stopped = ": the parser stopped at " + place(yaml.getProblemMark());
            return yaml.getContextMark() == null ? stopped
                    : stopped + ", reading what begins at " + place(yaml.getContextMark());
        }
        JsonLocation at = e.getLocation();
        return at == null ? "" : ": the parser stopped at line " + at.getLineNr() + ", column " + at.getColumnNr();
    }

    private static String place(Mark mark) {
        return "line " + (mark.getLine() + 1) + ", column " + (mark.getColumn() + 1);
    }
}

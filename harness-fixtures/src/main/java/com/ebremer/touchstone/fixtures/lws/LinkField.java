package com.ebremer.touchstone.fixtures.lws;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * One link of a {@code Link} header field (RFC 8288 section 3), its references as they were sent. The engine
 * has a parser of its own, so that one of them can catch the other out.
 *
 * @param target the text between the angle brackets
 * @param parameters each parameter's values in the order they were sent, by lower-case name
 */
record LinkField(String target, Map<String, List<String>> parameters) {

    /** The first value of a parameter, or null: RFC 8288 has all but the first {@code rel} and {@code anchor} ignored. */
    String parameter(String name) {
        List<String> values = parameters.get(name);
        return values == null ? null : values.getFirst();
    }

    /** The relation types, the registered ones in lower case, as they compare; an extension's is a URI, kept as it is. */
    List<String> relations() {
        String rel = parameter("rel");
        if (rel == null || rel.isBlank()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String type : rel.trim().split("\\s+")) {
            out.add(type.contains(":") ? type : type.toLowerCase(Locale.ROOT));
        }
        return out;
    }

    /** Every link of the field lines, in order. What is not a link is passed over up to the next comma. */
    static List<LinkField> parse(List<String> fieldLines) {
        List<LinkField> out = new ArrayList<>();
        for (String line : fieldLines) {
            new Parser(line).links(out);
        }
        return out;
    }

    private static final class Parser {
        private final String line;
        private int at;

        Parser(String line) {
            this.line = line;
        }

        void links(List<LinkField> out) {
            while (true) {
                while (at < line.length() && (line.charAt(at) == ',' || blank(line.charAt(at)))) {
                    at++;
                }
                if (at >= line.length()) {
                    return;
                }
                int close = line.charAt(at) == '<' ? line.indexOf('>', at) : -1;
                if (close > 0) {
                    String target = line.substring(at + 1, close).trim();
                    at = close + 1;
                    out.add(new LinkField(target, parameters()));
                }
                toNextLink();
            }
        }

        private Map<String, List<String>> parameters() {
            Map<String, List<String>> out = new LinkedHashMap<>();
            while (next(';')) {
                String name = until("=;,").toLowerCase(Locale.ROOT);
                String value = !next('=') ? "" : at < line.length() && line.charAt(at) == '"' ? quoted() : until(";,");
                if (!name.isEmpty()) {
                    out.computeIfAbsent(name, n -> new ArrayList<>()).add(value);
                }
            }
            return out;
        }

        /** Steps over {@code c} and the blanks around it, when it is what comes next. */
        private boolean next(char c) {
            blanks();
            if (at >= line.length() || line.charAt(at) != c) {
                return false;
            }
            at++;
            blanks();
            return true;
        }

        private String until(String ends) {
            int start = at;
            while (at < line.length() && ends.indexOf(line.charAt(at)) < 0) {
                at++;
            }
            return line.substring(start, at).trim();
        }

        /** A quoted string (RFC 9110 section 5.6.4), its escapes undone. */
        private String quoted() {
            StringBuilder out = new StringBuilder();
            for (at++; at < line.length() && line.charAt(at) != '"'; at++) {
                if (line.charAt(at) == '\\' && at + 1 < line.length()) {
                    at++;
                }
                out.append(line.charAt(at));
            }
            at++;
            return out.toString();
        }

        /** To the next comma that is in no quoted string. */
        private void toNextLink() {
            while (at < line.length() && line.charAt(at) != ',') {
                if (line.charAt(at) == '"') {
                    quoted();
                } else {
                    at++;
                }
            }
        }

        private void blanks() {
            while (at < line.length() && blank(line.charAt(at))) {
                at++;
            }
        }

        private static boolean blank(char c) {
            return c == ' ' || c == '\t';
        }
    }
}

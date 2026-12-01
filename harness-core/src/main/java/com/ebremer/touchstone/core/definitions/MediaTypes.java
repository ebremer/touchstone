package com.ebremer.touchstone.core.definitions;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The media types the LWS specifications define or choose for themselves, which change with the
 * drafts, as the variables {@code ${media.<name>}} name them (EXECUTION.md section 3, format
 * 0.18.0). A draft that renames one changes this class and that table, and no definition.
 * Media types registered for other specifications ({@code application/json},
 * {@code application/linkset+json}, {@code text/turtle} and the like) are written as they are.
 *
 * <p>A test keeps {@link #VARIABLES} equal to the table in EXECUTION.md, and
 * {@code tools/definitions/lint_definitions.py} reads that table, so the three never disagree.
 */
public final class MediaTypes {

    /**
     * JSON-LD in the LWS profile: a container representation, a subscription request and
     * response, a webhook delivery, the access services' JSON-LD and the index services' default
     * response (lws10-core section 11.1, since the draft of 23 November 2026).
     */
    public static final String LWS = "application/ld+json; profile=\"https://www.w3.org/ns/lws/v1\"";

    /** A storage description (lws10-core, "Storage Description Resource"): CID 1.0's media type. */
    public static final String STORAGE_DESCRIPTION = "application/cid";

    /** The baseline query format of the Type Search Service (lws10-index). */
    public static final String TYPE_QUERY = "application/lws-query+json";

    /** The prefix of the variables, {@code media.}. */
    public static final String PREFIX = "media.";

    /** Each variable's name after {@link #PREFIX}, and its media type, in the order EXECUTION.md lists them. */
    public static final Map<String, String> VARIABLES;

    static {
        Map<String, String> v = new LinkedHashMap<>();
        v.put("lws", LWS);
        v.put("storageDescription", STORAGE_DESCRIPTION);
        v.put("typeQuery", TYPE_QUERY);
        VARIABLES = Collections.unmodifiableMap(v);
    }

    private MediaTypes() {
    }

    /** The media type {@code expression} names, such as {@code media.lws}, or null if it names none. */
    public static String of(String expression) {
        return expression.startsWith(PREFIX) ? VARIABLES.get(expression.substring(PREFIX.length())) : null;
    }
}

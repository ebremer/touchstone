package com.ebremer.touchstone.core.results;

import java.util.List;

/** Result of one manifest step: its (redacted) exchange, assertions, and any harness error. */
public record StepResult(
        String name,
        HttpExchangeTrace trace,
        List<AssertionResult> assertions,
        String error) {

    public StepResult {
        // It may quote what the server answered, a Location for one.
        error = Redaction.redactText(error);
    }

    public boolean failed() {
        return assertions.stream().anyMatch(a -> !a.passed());
    }
}

package com.ebremer.touchstone.clients;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** What a session remembers of the tokens it handed out. */
class IssuedTokensTest {

    private static final Instant NOW = Instant.parse("2026-12-22T12:00:00Z");

    @Test
    void aTokenIsForgottenAWhileAfterItExpires() {
        IssuedTokens tokens = new IssuedTokens();
        tokens.add("first", NOW.plusSeconds(60), NOW);
        tokens.add("second", NOW.plus(Duration.ofDays(1)), NOW.plusSeconds(61));
        assertThat(tokens.contains("first")).isTrue();
        tokens.add("third", NOW.plus(Duration.ofDays(1)), NOW.plusSeconds(61).plus(IssuedTokens.AFTER_EXPIRY));
        assertThat(tokens.all()).containsExactlyInAnyOrder("second", "third");
    }

    @Test
    void theOldestGoFirstWhenThereAreTooMany() {
        IssuedTokens tokens = new IssuedTokens();
        for (int i = 0; i < IssuedTokens.MAX + 5; i++) {
            tokens.add("token " + i, NOW.plusSeconds(3600), NOW);
        }
        assertThat(tokens.all()).hasSize(IssuedTokens.MAX).doesNotContain("token 4").contains("token 5");
    }
}

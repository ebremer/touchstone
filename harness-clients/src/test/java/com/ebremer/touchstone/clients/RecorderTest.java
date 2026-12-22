package com.ebremer.touchstone.clients;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** The recorder's bounds (CLIENT-TESTING.md section 8.2): the log and the ledger stay bounded whatever a client sends. */
class RecorderTest {

    @Test
    void theLogKeepsItsSizeAsWellAsItsCount() {
        Recorder recorder = new Recorder(url -> true, 100);
        String big = "x".repeat(64 << 10);
        for (int i = 0; i < 50; i++) {
            recorder.append(seq -> exchange(seq, big));
        }
        long kept = recorder.after(0, 500).size();
        // 100 exchanges' worth of text holds about twelve of 65 KiB each.
        assertThat(kept).isBetween(10L, 13L);
        assertThat(recorder.recorded()).isEqualTo(50);
        assertThat(recorder.dropped()).isEqualTo(50 - kept);
        // The latest exchange stays, however large.
        recorder.append(seq -> exchange(seq, "y".repeat(2 << 20)));
        assertThat(recorder.after(0, 500)).extracting(Exchange::seq).containsExactly(51L);
    }

    /** Anyone who knows a storage's URL can send preflights, and requests beyond the rate, without end. */
    @Test
    void whatNoRuleJudgesDoesNotPushOutTheClientsTraffic() {
        Recorder recorder = new Recorder(url -> true, 100);
        for (int i = 0; i < 20; i++) {
            recorder.append(seq -> exchange(seq, "mine"));
        }
        for (int i = 0; i < 500; i++) {
            String role = i % 2 == 0 ? "preflight" : "limited";
            recorder.append(seq -> exchange(seq, "", role));
        }
        List<Exchange> kept = recorder.after(0, 1000);
        assertThat(kept).hasSize(30);
        assertThat(kept.subList(0, 20)).extracting(Exchange::seq).containsExactlyElementsOf(
                java.util.stream.LongStream.rangeClosed(1, 20).boxed().toList());
        // Of its own, the latest: they show a developer what was refused.
        assertThat(kept.subList(20, 30)).extracting(Exchange::seq).containsExactlyElementsOf(
                java.util.stream.LongStream.rangeClosed(511, 520).boxed().toList());
        assertThat(recorder.recorded()).isEqualTo(520);
        assertThat(recorder.dropped()).isEqualTo(490);
        // Large ones, such as writes a full storage refused, are held to a tenth of the text as well.
        for (int i = 0; i < 5; i++) {
            recorder.append(seq -> exchange(seq, "x".repeat(64 << 10), "limited"));
        }
        assertThat(recorder.after(0, 1000)).hasSize(21).extracting(Exchange::seq).startsWith(1L).endsWith(20L, 525L);
        // The client's own traffic still fills the log, and pushes out the oldest of either kind.
        for (int i = 0; i < 100; i++) {
            recorder.append(seq -> exchange(seq, "mine"));
        }
        assertThat(recorder.after(0, 1000)).hasSize(100).first().extracting(Exchange::seq).isEqualTo(526L);
    }

    @Test
    void theLedgerForgetsUrlsBeyondItsBound() {
        Recorder recorder = new Recorder(url -> true, 100);
        String base = "https://lab.example/s/x/storage/";
        assertThat(recorder.repeats(base + "kept", "GET")).isFalse();
        for (int i = 1; i < Recorder.MAX_URLS; i++) {
            recorder.repeats(base + "made-up-" + i, "GET");
        }
        // Full: a URL seen before is still remembered, a new one is not.
        assertThat(recorder.repeats(base + "kept", "GET")).isTrue();
        assertThat(recorder.repeats(base + "new", "GET")).isFalse();
        assertThat(recorder.repeats(base + "new", "GET")).isFalse();
    }

    /** A client with several requests in flight draws several 401s, and answers each in its own time (D-0145). */
    @Test
    void aTokenRequestAnswersThe401OfTheUrlItNamesAndNoOther() {
        Recorder recorder = new Recorder(url -> true, 100);
        recorder.metadataNames(url -> !url.endsWith("/decoy"));
        unauthorized(recorder, "a");
        unauthorized(recorder, "b");
        assertThat(recorder.discoveryValid(STORAGE + "a")).isTrue();
        unauthorized(recorder, "c");
        assertThat(recorder.discoveryValid(STORAGE + "b")).isTrue();
        assertThat(recorder.discoveryValid(STORAGE + "c")).isTrue();

        // Two requests for one URL are two 401s.
        unauthorized(recorder, "a");
        unauthorized(recorder, "a");
        assertThat(recorder.discoveryValid(STORAGE + "a")).isTrue();
        unauthorized(recorder, "b");
        assertThat(recorder.discoveryValid(STORAGE + "a")).isTrue();
        assertThat(recorder.discoveryValid(STORAGE + "b")).isTrue();

        // A token renewed with nothing refused answers no 401, whatever an earlier one left unanswered.
        unauthorized(recorder, "a");
        unauthorized(recorder, "b");
        assertThat(recorder.discoveryValid(STORAGE + "a")).isTrue();
        assertThat(recorder.discoveryValid(STORAGE + "a")).isNull();
        assertThat(recorder.discoveryValid(STORAGE + "b")).isTrue();
    }

    @Test
    void aTokenRequestForAnythingButAUrlThatDrewA401Fails() {
        Recorder recorder = new Recorder(url -> true, 100);
        recorder.metadataNames(url -> !url.endsWith("/decoy"));
        assertThat(recorder.discoveryValid(STORAGE)).isNull();
        unauthorized(recorder, "a");
        // The storage, as the drafts before 15 December 2026 had it.
        assertThat(recorder.discoveryValid(STORAGE)).isFalse();
        assertThat(recorder.discoveryValid(STORAGE + "a")).isTrue();
        // One whose metadata names another resource, however late the client asks.
        unauthorized(recorder, "decoy");
        unauthorized(recorder, "a");
        assertThat(recorder.discoveryValid(STORAGE + "a")).isTrue();
        assertThat(recorder.discoveryValid(STORAGE + "decoy")).isFalse();
    }

    private static final String STORAGE = "https://lab.example/s/x/storage/";

    private static void unauthorized(Recorder recorder, String resource) {
        recorder.learn(STORAGE + resource, "dataResource", 401, Map.of("WWW-Authenticate", List.of("Bearer realm=\"r\","
                + " resource_metadata=\"https://lab.example/.well-known/oauth-protected-resource/" + resource + "\"")), null);
    }

    private static Exchange exchange(long seq, String text) {
        return exchange(seq, text, "dataResource");
    }

    private static Exchange exchange(long seq, String text, String role) {
        return new Exchange(seq, "2026-10-05T00:00:00Z", 1, "PUT", "https://lab.example/s/x/storage/r", Map.of(),
                new Exchange.Body(text.length(), text, false), 204, Map.<String, List<String>>of(), Exchange.Body.NONE,
                annotations(role), List.of());
    }

    private static Exchange.Annotations annotations(String role) {
        return new Exchange.Annotations("storage", role, null, null, List.of(), false, null, null, null, null, Map.of(),
                false, false, false, false, false, null, null, null, null, null, null, null, null, null);
    }
}

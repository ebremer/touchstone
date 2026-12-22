package com.ebremer.touchstone.clients;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** What a rule makes of a client's request: its body as JSON, and a URL that is not quite one. */
class ObservedTest {

    /** The same bodies fail a server's {@code json} expectations (EXECUTION.md section 7.8, D-0146). */
    @ParameterizedTest
    @ValueSource(strings = {"{\"a\": 1} trailing", "{\"a\": 1}{\"a\": 2}", "{\"a\": 1, \"a\": 2}", "{\"a\": ", ""})
    void aBodyThatIsNotOneJsonValueIsNotJson(String body) {
        assertThat(observed("https://s.test/", body).json()).isNull();
    }

    @Test
    void aBodyThatIsOneJsonValueIsRead() {
        assertThat(observed("https://s.test/", " {\"a\": {\"a\": 1}}\n").json().at("/a/a").asInt()).isEqualTo(1);
    }

    @Test
    void aUrlWithCharactersAUriMayNotHaveIsReadWithThemEncoded() {
        assertThat(observed("https://s.test/a?q={x}|y%zz%20", "").uri()).hasToString("https://s.test/a?q=%7Bx%7D%7Cy%25zz%20");
        assertThat(observed("https://[s.test/", "").uri()).hasToString("about:invalid");
    }

    private static Observed observed(String url, String body) {
        return new Observed(1, "POST", url, Map.of(), body.getBytes(StandardCharsets.UTF_8), 200, null);
    }
}

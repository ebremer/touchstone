package com.ebremer.touchstone.fixtures;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The reference's resolver against RFC 3986 section 5.4's examples, and the cases java.net.URI gets wrong. */
class RefsTest {

    @ParameterizedTest
    @CsvSource(quoteCharacter = '\'', value = {
        "g:h, g:h", "g, http://a/b/c/g", "./g, http://a/b/c/g", "g/, http://a/b/c/g/", "/g, http://a/g",
        "//g, http://g", "?y, http://a/b/c/d;p?y", "g?y, http://a/b/c/g?y", "'#s', 'http://a/b/c/d;p?q#s'",
        "'g#s', 'http://a/b/c/g#s'", ";x, http://a/b/c/;x", "'', http://a/b/c/d;p?q", "., http://a/b/c/",
        "./, http://a/b/c/", ".., http://a/b/", "../g, http://a/b/g", "../.., http://a/", "../../g, http://a/g",
        "../../../g, http://a/g", "../../../../g, http://a/g", "g;x=1/../y, http://a/b/c/y"})
    void resolvesTheExamplesOfRfc3986(String reference, String expected) {
        assertThat(Refs.resolve(URI.create("http://a/b/c/d;p?q"), reference)).hasToString(expected);
    }

    @ParameterizedTest
    @CsvSource({"https://s.test, a, https://s.test/a", "https://s.test, ?page=2, https://s.test?page=2",
        "https://s.test/search, ?page=2, https://s.test/search?page=2",
        "https://s.test/search?page=1, ?page=2, https://s.test/search?page=2",
        "https://s.test/a/, https://t.test/b, https://t.test/b"})
    void resolvesAgainstABaseWithoutAPathAndAQueryAlone(String base, String reference, String expected) {
        assertThat(Refs.resolve(URI.create(base), reference)).hasToString(expected);
    }
}

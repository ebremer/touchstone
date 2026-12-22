package com.ebremer.touchstone.core.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Reference resolution (RFC 3986 section 5.4 lists what each has to give), and the links that rely on it. */
class ReferencesTest {

    @ParameterizedTest
    @CsvSource(delimiter = ' ', value = {
        // Section 5.4.1, normal examples.
        "g:h g:h", "g http://a/b/c/g", "./g http://a/b/c/g", "g/ http://a/b/c/g/", "/g http://a/g", "//g http://g",
        "?y http://a/b/c/d;p?y", "g?y http://a/b/c/g?y", "#s http://a/b/c/d;p?q#s", "g#s http://a/b/c/g#s",
        "g?y#s http://a/b/c/g?y#s", ";x http://a/b/c/;x", "g;x http://a/b/c/g;x", "g;x?y#s http://a/b/c/g;x?y#s",
        "'' http://a/b/c/d;p?q", ". http://a/b/c/", "./ http://a/b/c/", ".. http://a/b/", "../ http://a/b/",
        "../g http://a/b/g", "../.. http://a/", "../../ http://a/", "../../g http://a/g",
        // Section 5.4.2, abnormal examples, strictly.
        "../../../g http://a/g", "../../../../g http://a/g", "/./g http://a/g", "/../g http://a/g", "g. http://a/b/c/g.",
        ".g http://a/b/c/.g", "g.. http://a/b/c/g..", "..g http://a/b/c/..g", "./../g http://a/b/g", "./g/. http://a/b/c/g/",
        "g/./h http://a/b/c/g/h", "g/../h http://a/b/c/h", "g;x=1/./y http://a/b/c/g;x=1/y", "g;x=1/../y http://a/b/c/y",
        "g?y/./x http://a/b/c/g?y/./x", "g?y/../x http://a/b/c/g?y/../x", "g#s/./x http://a/b/c/g#s/./x", "http:g http:g"})
    void theExamplesOfRfc3986(String reference, String target) {
        assertThat(References.resolve("http://a/b/c/d;p?q", reference)).isEqualTo(target);
    }

    @Test
    void whatRfc2396ResolvesOtherwise() {
        assertThat(References.resolve(URI.create("http://s/search?type=a"), "?page=2")).hasToString("http://s/search?page=2");
        assertThat(References.resolve(URI.create("http://s"), "a")).hasToString("http://s/a");
        assertThat(References.resolve(URI.create("http://s/a//b/"), "c")).hasToString("http://s/a//b/c");
        assertThatThrownBy(() -> References.resolve(URI.create("http://s/"), "a b{")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aLinkAboutTheResourceItselfIsKept() {
        URI base = URI.create("https://s/search?type=a");
        List<LinkValues.Link> links = LinkValues.parse(List.of("<?type=a&page=2>; rel=\"next\"; anchor=\"\"",
                "<>; rel=\"self\"", "<x>; rel=\"up\"; anchor=\"#part\""), base);
        assertThat(links).extracting(LinkValues.Link::target)
                .containsExactly("https://s/search?type=a&page=2", "https://s/search?type=a");
    }
}

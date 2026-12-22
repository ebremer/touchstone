package com.ebremer.touchstone.fixtures.lws;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** The Link header field as RFC 8288 section 3 writes it, and what a client may get wrong in it. */
class LinkFieldTest {

    @Test
    void commasAndSemicolonsInAReferenceOrAQuotedStringSeparateNothing() {
        List<LinkField> links = LinkField.parse(List.of(
                "<https://x.example/a,b;c>; rel=\"license\"; title=\"one, \\\"two\\\"; <three>\" , <d> ;REL = author",
                "<e>;rel=next;hreflang=en;hreflang=de"));
        assertThat(links).extracting(LinkField::target).containsExactly("https://x.example/a,b;c", "d", "e");
        assertThat(links.get(0).parameter("title")).isEqualTo("one, \"two\"; <three>");
        assertThat(links.get(0).parameters().keySet()).containsExactly("rel", "title");
        assertThat(links.get(1).relations()).containsExactly("author");
        assertThat(links.get(2).parameters()).isEqualTo(Map.of("rel", List.of("next"), "hreflang", List.of("en", "de")));
    }

    @Test
    void aRelationIsAnyOfItsNamesAndOnlyTheFirstRelCounts() {
        LinkField link = LinkField.parse(List.of("<a>; rel=\"Next  https://X.example/Rel\"; rel=\"up\"")).getFirst();
        assertThat(link.relations()).containsExactly("next", "https://X.example/Rel");
        assertThat(LinkField.parse(List.of("<a>; title=x")).getFirst().relations()).isEmpty();
        assertThat(LinkField.parse(List.of("<a>; rel=\"\"")).getFirst().relations()).isEmpty();
        assertThat(LinkField.parse(List.of("<a>; rel")).getFirst().relations()).isEmpty();
    }

    @Test
    void whatIsNoLinkIsPassedOver() {
        assertThat(LinkField.parse(List.of("", " , ,", "nonsense; rel=\"a, b\", <a>; rel=up", "<unclosed; rel=x")))
                .containsExactly(new LinkField("a", Map.of("rel", List.of("up"))));
        // A quoted string nobody closed, and an escape with nothing after it, end with the line.
        assertThat(LinkField.parse(List.of("<a>; rel=\"up", "<b>; rel=\"up\\"))).extracting(LinkField::target)
                .containsExactly("a", "b");
        assertThat(LinkField.parse(List.of("<a>; rel=up junk, <b>; rel=up"))).hasSize(2);
        assertThat(LinkField.parse(List.of("<a>; rel=\"up\" junk, <b>; rel=up"))).hasSize(2);
    }
}

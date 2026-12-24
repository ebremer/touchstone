package com.ebremer.touchstone.clients;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** What the log hides besides the fields named for credentials: tokens by their form, and those it has seen. */
class SecretsTest {

    private static final String JWT = base64("{\"alg\":\"RS256\"}") + "." + base64("{\"sub\":\"https://a.test/#me\"}")
            + ".c2lnbmF0dXJlLXNpZ25hdHVyZQ";
    private static final String OPAQUE = "Zm9v/YmFy+YmF6~0123456789==";
    private final Secrets secrets = new Secrets();

    @Test
    void aJwtIsFoundWhereverItIs() {
        String hidden = Redaction.redacted(JWT);
        assertThat(secrets.scrub(JWT)).isEqualTo(hidden);
        assertThat(secrets.scrub("The token is " + JWT + ".")).isEqualTo("The token is " + hidden + ".");
        assertThat(secrets.scrub("{\"note\":\"" + JWT + "\"}")).isEqualTo("{\"note\":\"" + hidden + "\"}");
        String unsigned = JWT.substring(0, JWT.lastIndexOf('.') + 1);
        assertThat(secrets.scrub("x " + unsigned)).isEqualTo("x " + Redaction.redacted(unsigned));
        String encrypted = base64("{\"alg\":\"dir\"}") + "..aXY.Y2lwaGVydGV4dA.dGFn";
        assertThat(secrets.scrub(encrypted)).isEqualTo(Redaction.redacted(encrypted));
        assertThat(secrets.scrub("token_" + JWT)).isEqualTo("token_" + hidden);
        // Echoed as it was sent, its dots encoded: the fingerprint is the token's all the same.
        assertThat(secrets.scrub("<https://a.test/?t=" + JWT.replace(".", "%2e") + ">; rel=\"self\""))
                .isEqualTo("<https://a.test/?t=" + hidden + ">; rel=\"self\"");
    }

    @Test
    void whatIsNoCredentialStaysAsItIs() {
        for (String text : new String[] {"", "eyJ", "https://storage.example.org/v1.0.2/a.b.c.txt",
                "a sentence. another one... and eyJhbGciOiJSUzI1NiJ9 alone", "3f2a.eyJhbGciOiJSUzI1NiJ9.x",
                "https://a.test/x?page=2&q=a%20b&&=", "/a//b/%zz?%zz=%", "?"}) {
            assertThat(secrets.scrub(text)).isEqualTo(text);
            assertThat(secrets.url(text)).isEqualTo(text);
        }
        byte[] bytes = {(byte) 0xff, 0, (byte) 0x80, 'e', 'y', 'J', '.', '.'};
        assertThat(secrets.body(bytes)).isSameAs(bytes);
    }

    @Test
    void anOpaqueTokenIsFoundOnceItHasBeenSeen() {
        assertThat(secrets.scrub("X " + OPAQUE)).isEqualTo("X " + OPAQUE);
        secrets.remember(OPAQUE);
        String hidden = Redaction.redacted(OPAQUE);
        assertThat(secrets.scrub("X " + OPAQUE)).isEqualTo("X " + hidden);
        String encoded = java.net.URLEncoder.encode(OPAQUE, StandardCharsets.UTF_8);
        assertThat(secrets.scrub("see ?key=" + encoded)).doesNotContain(encoded).contains(Redaction.fingerprint(OPAQUE));
        // Too short to look for, or no token at all: both would be found in what is no credential.
        secrets.remember("test");
        secrets.remember("https://storage.example.org/");
        assertThat(secrets.scrub("a test of https://storage.example.org/")).isEqualTo("a test of https://storage.example.org/");
    }

    @Test
    void aUrlIsScrubbedAsItReads() {
        secrets.remember(OPAQUE);
        String dotted = JWT.replace(".", "%2E");
        String hidden = "%5Bredacted+" + Redaction.fingerprint(JWT) + "%5D";
        assertThat(secrets.url("https://a.test/x?token=" + JWT + "&page=2")).isEqualTo("https://a.test/x?token=" + hidden + "&page=2");
        assertThat(secrets.url("https://a.test/x?token=" + dotted)).isEqualTo("https://a.test/x?token=" + hidden);
        assertThat(secrets.url("https://a.test/" + dotted + "/x")).isEqualTo("https://a.test/" + hidden + "/x");
        assertThat(secrets.url("/x?key=" + java.net.URLEncoder.encode(OPAQUE, StandardCharsets.UTF_8)))
                .isEqualTo("/x?key=%5Bredacted+" + Redaction.fingerprint(OPAQUE) + "%5D");
        assertThat(secrets.url("/x?access_token=short")).isEqualTo("/x?access_token=%5Bredacted+" + Redaction.fingerprint("short") + "%5D");
    }

    @Test
    void aSamlAssertionIsFoundInEitherAlphabet() {
        byte[] xml = ("<saml:Assertion ID=\"a\">" + "\u00ff\u00fe?>".repeat(20) + "</saml:Assertion>").getBytes(StandardCharsets.UTF_8);
        for (String assertion : new String[] {Base64.getEncoder().encodeToString(xml), Base64.getUrlEncoder().withoutPadding().encodeToString(xml)}) {
            assertThat(secrets.scrub("a " + assertion + " b")).isEqualTo("a " + Redaction.redacted(assertion) + " b");
            assertThat(secrets.url("/x?t=" + java.net.URLEncoder.encode(assertion, StandardCharsets.UTF_8)))
                    .isEqualTo("/x?t=%5Bredacted+" + Redaction.fingerprint(assertion) + "%5D");
        }
    }

    /**
     * A body that starts a token over and over, or is all words long enough to be one, takes no longer
     * to read than any other. The bodies are large, so that one read again for each word takes well
     * over the limit.
     */
    @Test
    void aBodyMadeToBeSlowIsNot() {
        // Loads the classes first: that takes seconds from a slow disk, and is not what is timed.
        assertThat(secrets.scrub("eyJhbGciOi.eyJzdWIi.c2ln PHNhbWw" + "A".repeat(40))).doesNotContain("eyJ", "PHNhbWw");
        for (String part : new String[] {"eyJ", "eyJ.", "eyJ-", "PHNhbWw", "eyJ eyJ. ", "a-word-of-sixteen "}) {
            String body = part.repeat((8 << 20) / part.length());
            assertThat(org.junit.jupiter.api.Assertions.assertTimeout(java.time.Duration.ofSeconds(5),
                    () -> secrets.scrub(body))).isNotNull();
        }
    }

    @Test
    void aTokenRequestIsRedactedWhateverItIs() {
        assertThat(Redaction.credentialRequest("grant_type=x&subject_token=abc&token=def", false))
                .contains("grant_type=x").doesNotContain("abc", "def");
        assertThat(Redaction.credentialRequest("{\"grant_type\":\"x\",\"in\":[{\"client_assertion\":\"abc\"}]}", false))
                .contains("\"grant_type\":\"x\"").doesNotContain("abc");
        for (String neither : new String[] {"my password is abc", "<token>abc</token>", "abc", "a=1&\nabc"}) {
            assertThat(Redaction.credentialRequest(neither, false)).isEqualTo(Redaction.redacted(neither));
        }
    }

    private static String base64(String s) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }
}

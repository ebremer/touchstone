package com.ebremer.touchstone.core.results;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * DESIGN.md paragraph 7.2: strip before anything leaves the harness. A trace is copied
 * verbatim into run.json, report.html and every MCP get_trace, so anything a credential
 * can ride in has to be scrubbed at construction — not only the Authorization header.
 */
class RedactionTest {

    @Test
    void credentialHeadersAreReplacedAndOthersSurvive() {
        Map<String, List<String>> headers = Map.of(
                "Authorization", List.of("Bearer eyJhbGciOi.secret.value"),
                "DPoP", List.of("proof"),
                "Set-Cookie", List.of("session=abc"),
                "Content-Type", List.of("application/ld+json; profile=\"https://www.w3.org/ns/lws/v1\""),
                "WWW-Authenticate", List.of("Bearer realm=\"storage\", error=\"invalid_token\""));

        Map<String, List<String>> out = Redaction.redactHeaders(headers);

        assertThat(out.get("Authorization")).containsExactly(Redaction.REDACTED);
        assertThat(out.get("DPoP")).containsExactly(Redaction.REDACTED);
        assertThat(out.get("Set-Cookie")).containsExactly(Redaction.REDACTED);
        assertThat(out.get("Content-Type")).containsExactly("application/ld+json; profile=\"https://www.w3.org/ns/lws/v1\"");
        assertThat(out.get("WWW-Authenticate"))
                .as("a challenge is the evidence a 401 test exists to capture, not a secret")
                .containsExactly("Bearer realm=\"storage\", error=\"invalid_token\"");
    }

    @Test
    void aTokenExchangeResponseBodyIsScrubbed() {
        // The shape of core 5.2.3: the storage-facing access token comes back in the body.
        String body = """
                {"access_token":"eyJhbGciOiJSUzI1NiJ9.SECRET","issued_token_type":"urn:ietf:params:oauth:token-type:access_token",
                 "token_type":"Bearer","expires_in":300,"refresh_token":"RT-SECRET"}""";

        String out = Redaction.redactBody(body);

        assertThat(out).doesNotContain("eyJhbGciOiJSUzI1NiJ9.SECRET", "RT-SECRET");
        assertThat(out).contains("\"access_token\":\"" + Redaction.REDACTED + "\"");
        assertThat(out).contains("\"refresh_token\":\"" + Redaction.REDACTED + "\"");
        assertThat(out)
                .as("everything that is not a credential still has to be readable")
                .contains("urn:ietf:params:oauth:token-type:access_token")
                .contains("\"expires_in\":300");
    }

    @Test
    void aTokenExchangeRequestFormBodyIsScrubbed() {
        String body = "grant_type=urn:ietf:params:oauth:grant-type:token-exchange"
                + "&subject_token=ID-TOKEN-SECRET&subject_token_type=urn:ietf:params:oauth:token-type:id_token"
                + "&audience=https://storage.example/";

        String out = Redaction.redactBody(body);

        assertThat(out).doesNotContain("ID-TOKEN-SECRET");
        assertThat(out).contains("subject_token=" + Redaction.REDACTED);
        assertThat(out).contains("grant_type=urn:ietf:params:oauth:grant-type:token-exchange");
        assertThat(out).contains("audience=https://storage.example/");
    }

    @Test
    void aTokenInAQueryStringIsScrubbed() {
        URI uri = URI.create("https://sut.example/c/note?access_token=SECRET&depth=1");

        assertThat(Redaction.redactUri(uri))
                .hasToString("https://sut.example/c/note?access_token=" + Redaction.REDACTED + "&depth=1");
    }

    @Test
    void anOrdinaryUriIsUntouched() {
        URI uri = URI.create("https://sut.example/c/note");
        assertThat(Redaction.redactUri(uri)).isSameAs(uri);
        assertThat(Redaction.redactUri(null)).isNull();
    }

    @Test
    void theTraceItselfRedactsEveryChannelAtConstruction() {
        HttpExchangeTrace trace = HttpExchangeTrace.of(
                "POST",
                URI.create("https://as.example/token?access_token=LEAK"),
                Map.of("Authorization", List.of("Bearer LEAK")),
                "subject_token=LEAK&grant_type=x",
                200,
                Map.of("Content-Type", List.of("application/json")),
                "{\"access_token\":\"LEAK\"}");

        assertThat(trace.uri().toString()).doesNotContain("LEAK");
        assertThat(trace.requestHeaders().get("Authorization")).containsExactly(Redaction.REDACTED);
        assertThat(trace.requestBody()).doesNotContain("LEAK");
        assertThat(trace.responseBody()).doesNotContain("LEAK");
    }

    @Test
    void bodiesStayTruncated() {
        String big = "x".repeat(5000);
        String out = Redaction.redactBody(big);
        assertThat(out).hasSizeLessThan(big.length()).contains("[truncated 2952 chars]");
    }

    @Test
    void anEmptyOrAbsentBodyIsReturnedAsIs() {
        assertThat(Redaction.redactBody(null)).isNull();
        assertThat(Redaction.redactBody("")).isEmpty();
    }

    private static final String JWT = "eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiJhbGljZSJ9.c2lnbmF0dXJl";

    @Test
    void aCheckOnACredentialRecordsThatItHeldNotTheCredential() {
        // A token exchange test checks the access_token it was issued; the value it examined
        // went into run.json verbatim until results were redacted as traces are.
        AssertionResult captured = AssertionResult.ok("json /access_token captured as accessToken", "a value",
                "\"" + JWT + "\"");
        assertThat(captured.actual()).isEqualTo(Redaction.REDACTED);
        AssertionResult typed = AssertionResult.ok("json /access_token jsonType", "a JSON string", "\"opaque\"");
        assertThat(typed.actual()).isEqualTo(Redaction.REDACTED);
        // A member whose name merely contains a credential name is not one.
        AssertionResult tokenType = AssertionResult.ok("json /token_type matches", "matches /bearer/", "\"Bearer\"");
        assertThat(tokenType.actual()).isEqualTo("\"Bearer\"");
    }

    @Test
    void aCredentialInAResponseHeaderIsBlankedAndTheRestOfItStays() {
        Map<String, List<String>> out = Redaction.redactHeaders(Map.of(
                "WWW-Authenticate", List.of("Bearer realm=\"storage\", error_description=\"token " + JWT + " has expired\""),
                "Location", List.of("https://sut.example/n?access_token=SECRET&v=1", "/cb#id_token=SECRET"),
                "Link", List.of("</p2?token=SECRET>; rel=\"next\", </>; rel=\"up\""),
                "X-Trace", List.of("status code=5, no token=here")));

        assertThat(out.get("WWW-Authenticate"))
                .containsExactly("Bearer realm=\"storage\", error_description=\"token [REDACTED] has expired\"");
        assertThat(out.get("Location"))
                .containsExactly("https://sut.example/n?access_token=[REDACTED]&v=1", "/cb#id_token=[REDACTED]");
        assertThat(out.get("Link")).containsExactly("</p2?token=[REDACTED]>; rel=\"next\", </>; rel=\"up\"");
        assertThat(out.get("X-Trace")).containsExactly("status code=5, no token=here");
    }

    /** What a check saw, and the sentence that says why a test ended, quote the server too. */
    @Test
    void aResultThatQuotesAHeaderIsBlankedLikeIt() {
        assertThat(AssertionResult.ok("Location", "present", "/n?access_token=SECRET").actual())
                .isEqualTo("/n?access_token=[REDACTED]");
        String reason = "POST answered 201 with Location /n?access_token=SECRET, which is " + JWT;
        assertThat(new StepResult("s", null, List.of(), reason).error()).doesNotContain("SECRET", "eyJ").contains("201");
        assertThat(new TestResult("t", "t", "MUST", List.of(), Outcome.CANT_TELL, List.of(), 0, reason).reason())
                .doesNotContain("SECRET", "eyJ").contains("201");
    }

    @Test
    void aCredentialMemberIsBlankedToItsEnd() {
        assertThat(Redaction.redactBody("{\"password\": \"a\\\"SECRET\", \"n\": 1}"))
                .isEqualTo("{\"password\": \"[REDACTED]\", \"n\": 1}");
        assertThat(Redaction.redactBody("{\"access_token\": \"SECRET")).isEqualTo("{\"access_token\": \"[REDACTED]");
    }

    @Test
    void aJwtInAUriIsBlankedWhereverItIs() {
        assertThat(Redaction.redactUri(URI.create("https://sut.example/t/" + JWT + "/x?jwt=" + JWT)))
                .hasToString("https://sut.example/t/%5BREDACTED%5D/x?jwt=%5BREDACTED%5D");
    }

    /** Redaction reads whole bodies, and a server writes them: its time must follow their length. */
    @Test
    void aBodyMadeToBeSlowToRedactIsNot() {
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            for (String unit : List.of("eyJ", "eyJ.", "eyJabc.a", "a.", "\"code\":\"", "?token=", "\\\"", "\"token\" ")) {
                Redaction.redactBody(unit.repeat(2_000_000 / unit.length()));
            }
        });
    }

    @Test
    void aJwtIsBlankedWhateverItIsCalled() {
        assertThat(Redaction.redactValue("body", "www.example." + JWT + ", then " + JWT))
                .isEqualTo("www.example.[REDACTED], then [REDACTED]");
        assertThat(Redaction.redactValue("body", "x" + JWT)).isEqualTo("x[REDACTED]");
        assertThat(Redaction.redactValue("body", "eyJ.a.b and a.b.c.d")).isEqualTo("eyJ.a.b and a.b.c.d");
        assertThat(Redaction.redactValue("body", "prefix " + JWT + " suffix")).isEqualTo("prefix [REDACTED] suffix");
        assertThat(Redaction.redactValue("body", "unsecured eyJhbGciOiJub25lIn0.eyJzdWIiOiJhIn0."))
                .isEqualTo("unsecured [REDACTED]");
        assertThat(Redaction.redactBody("{\"credential\":\"" + JWT + "\"}")).doesNotContain("eyJ");
        assertThat(Redaction.redactValue("status code", "200")).isEqualTo("200");
    }
}

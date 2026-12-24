package com.ebremer.touchstone.core.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.xml.crypto.dsig.XMLSignature;
import javax.xml.crypto.dsig.XMLSignatureFactory;
import javax.xml.crypto.dsig.dom.DOMValidateContext;
import javax.xml.parsers.DocumentBuilderFactory;

import com.ebremer.touchstone.core.results.AssertionResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.util.Base64URL;
import com.nimbusds.jose.jwk.RSAKey;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** The engine's parsers and matchers, each against the rule of EXECUTION.md it implements. */
class EnginePartsTest {

    // ------------------------------------------------------------------ RFC 9110 challenges (7.6)

    @Test
    void challengeParamsAreFoundInAnyOrder() {
        List<Challenges.Challenge> cs = Challenges.parse(List.of(
                "Bearer realm=\"https://s/\", as_uri=\"https://as/\", error=\"invalid_token\""));
        assertThat(cs).hasSize(1);
        assertThat(cs.getFirst().scheme()).isEqualTo("Bearer");
        assertThat(cs.getFirst().param("AS_URI")).isEqualTo("https://as/");
        assertThat(cs.getFirst().param("realm")).isEqualTo("https://s/");
    }

    @Test
    void severalChallengesInOneFieldAreToldApart() {
        List<Challenges.Challenge> cs = Challenges.parse(List.of(
                "Newauth realm=\"apps\", type=1, title=\"Login to \\\"apps\\\", please\", Basic realm=\"simple\"",
                "Negotiate abc123==, Bearer as_uri=\"https://as/\",realm=r,error=invalid_token"));
        assertThat(cs).extracting(Challenges.Challenge::scheme)
                .containsExactly("Newauth", "Basic", "Negotiate", "Bearer");
        assertThat(cs.get(0).param("title")).isEqualTo("Login to \"apps\", please");
        assertThat(cs.get(0).param("type")).isEqualTo("1");
        assertThat(cs.get(2).token68()).isEqualTo("abc123==");
        assertThat(cs.get(3).param("as_uri")).isEqualTo("https://as/");
        assertThat(cs.get(3).param("realm")).isEqualTo("r");
        assertThat(cs.get(3).param("error")).isEqualTo("invalid_token");
    }

    @Test
    void anUnquotedUriIsNotAnAuthParam() {
        // ':' and '/' are not tchar, so RFC 9110 needs a URI quoted. A server that does not
        // quote one has sent no as_uri parameter at all, and the challenge test says so.
        Challenges.Challenge c = Challenges.parse(List.of("Bearer as_uri=https://as/")).getFirst();
        assertThat(c.param("as_uri")).isNull();
    }

    // ------------------------------------------------------------------ RFC 8288 links (7.4)

    /** On a 201 the links are the new resource's, whichever way they say so (section 7.4, D-0173). */
    @Test
    void linksOfANewResourceAreItsOwnWithOrWithoutAnAnchor() {
        URI request = URI.create("https://s/c/");
        URI created = URI.create("https://s/c/r");
        List<LinkValues.Link> links = LinkValues.parse(List.of("<r.meta>; rel=\"linkset\"",
                "<./>; rel=\"up\"; anchor=\"r\"", "<https://s/c/.meta>; rel=\"linkset\"; anchor=\"https://s/c/\"",
                "<x>; rel=\"up\"; anchor=\"https://s/other\""), request, created);
        assertThat(links).extracting(LinkValues.Link::target).containsExactly("https://s/c/r.meta", "https://s/c/");
    }

    @Test
    void linksAreParsedFromEveryFieldAndResolved() {
        URI base = URI.create("https://s/c/r");
        List<LinkValues.Link> links = LinkValues.parse(List.of(
                "<../>; rel=\"up\", <https://s/>; rel=\"https://www.w3.org/ns/lws#storage\"",
                "<r.meta>; rel=\"linkset alternate\"; type=\"application/linkset+json\"",
                "<https://elsewhere/>; rel=\"up\"; anchor=\"https://other/\""), base);
        assertThat(links).hasSize(3);
        assertThat(links.get(0).target()).isEqualTo("https://s/");
        assertThat(links.get(0).hasRel("UP")).isTrue();
        assertThat(links.get(1).hasRel("https://www.w3.org/ns/lws#storage")).isTrue();
        assertThat(links.get(1).hasRel("https://www.w3.org/ns/LWS#storage")).isFalse();
        assertThat(links.get(2).hasRel("alternate")).isTrue();
        assertThat(links.get(2).param("type")).isEqualTo("application/linkset+json");
        assertThat(links.get(2).target()).isEqualTo("https://s/c/r.meta");
    }

    @Test
    void requestLinksAreSerializedAsSection62Says() {
        List<String[]> links = new ArrayList<>();
        links.add(new String[] {"https://www.w3.org/ns/lws#Container", "type", null});
        links.add(new String[] {"https://x/", "describedby", "text/turtle"});
        assertThat(LinkValues.serialize(links)).isEqualTo(
                "<https://www.w3.org/ns/lws#Container>; rel=\"type\", <https://x/>; rel=\"describedby\"; type=\"text/turtle\"");
    }

    // ------------------------------------------------------------------ templates (3)

    @Test
    void aWholeExpressionTakesItsJsonValue() {
        Templates.Resolver r = e -> e.equals("n") ? LongNode.valueOf(42) : TextNode.valueOf("v:" + e);
        JsonNode out = Templates.expandJson(json("{\"a\":\"${n}\",\"b\":\"x${n}y\",\"c\":[\"${s}\"]}"), r);
        assertThat(out.toString()).isEqualTo("{\"a\":42,\"b\":\"x42y\",\"c\":[\"v:s\"]}");
        assertThat(Templates.expand("${a}/${b}", r)).isEqualTo("v:a/v:b");
    }

    // ------------------------------------------------------------------ json expectations (7.8)

    @Test
    void jsonExpectationsMatchByContent() {
        JsonNode body = json("{\"items\":[{\"id\":\"a\",\"type\":\"DataResource\",\"n\":1},"
                + "{\"id\":\"b/\",\"type\":[\"Container\",\"x\"],\"n\":2.0}],\"total\":2}");
        assertThat(passes(body, "[{\"pointer\":\"/items\",\"some\":[{\"pointer\":\"/id\",\"equals\":\"b/\"},"
                + "{\"pointer\":\"/type\",\"hasValue\":\"Container\"}]}]")).isTrue();
        assertThat(passes(body, "[{\"pointer\":\"/items\",\"every\":[{\"pointer\":\"/n\",\"jsonType\":\"number\"}]}]"))
                .isTrue();
        assertThat(passes(body, "[{\"pointer\":\"/items\",\"none\":[{\"pointer\":\"/id\",\"equals\":\"c\"}]}]")).isTrue();
        assertThat(passes(body, "[{\"pointer\":\"/items/1/n\",\"equals\":2}]")).as("numbers compare numerically").isTrue();
        assertThat(passes(body, "[{\"pointer\":\"/items\",\"count\":2}]")).isTrue();
        assertThat(passes(body, "[{\"pointer\":\"/missing\",\"optional\":true,\"equals\":1}]")).isTrue();
        assertThat(passes(body, "[{\"pointer\":\"/missing\",\"exists\":false}]")).isTrue();
        assertThat(passes(body, "[{\"pointer\":\"/total\",\"exists\":false}]")).isFalse();
        assertThat(passes(body, "[{\"pointer\":\"/missing\",\"equals\":1}]")).isFalse();
        assertThat(passes(body, "[{\"pointer\":\"/items\",\"some\":[{\"pointer\":\"/id\",\"equals\":\"z\"}]}]")).isFalse();
    }

    @Test
    void equalsIgnoresMemberOrderAndCapturesBind() {
        JsonNode body = json("{\"o\":{\"b\":2,\"a\":1},\"s\":\"text\",\"t\":{\"k\":true}}");
        Map<String, String> captured = new HashMap<>();
        List<AssertionResult> results = new ArrayList<>();
        boolean ok = JsonChecks.check("json", body, json("[{\"pointer\":\"/o\",\"equals\":{\"a\":1,\"b\":2}},"
                + "{\"pointer\":\"/s\",\"capture\":\"s\"},{\"pointer\":\"/t\",\"capture\":\"t\"}]"),
                e -> TextNode.valueOf(e), URI.create("https://s/"), captured::put, results);
        assertThat(ok).isTrue();
        assertThat(captured).containsEntry("s", "text").containsEntry("t", "{\"k\":true}");
    }

    /** Since 0.26.0: a URL is bound as the request URL resolves it, and what names nothing fails (D-0173). */
    @Test
    void capturedUrlsAreResolved() {
        Map<String, String> captured = new HashMap<>();
        JsonNode body = json("{\"a\":\"../s/1\",\"b\":\"https://t/x\",\"n\":7,\"bad\":\"a b\"}");
        URI request = URI.create("https://s/c/d");
        assertThat(JsonChecks.check("json", body,
                json("[{\"pointer\":\"/a\",\"captureIri\":\"a\"},{\"pointer\":\"/b\",\"captureIri\":\"b\"}]"),
                e -> TextNode.valueOf(e), request, captured::put, new ArrayList<>())).isTrue();
        assertThat(captured).containsEntry("a", "https://s/s/1").containsEntry("b", "https://t/x");
        assertThat(passes(body, "[{\"pointer\":\"/n\",\"captureIri\":\"n\"}]")).isFalse();
        assertThat(passes(body, "[{\"pointer\":\"/bad\",\"captureIri\":\"bad\"}]")).isFalse();

        assertThat(MessageChecks.headers(json("[{\"headerName\":\"Content-Location\",\"captureIri\":\"h\"}]"),
                name -> List.of("e?q"), request, e -> TextNode.valueOf(e), captured::put, new ArrayList<>())).isTrue();
        assertThat(captured).containsEntry("h", "https://s/c/e?q");
        assertThat(MessageChecks.headers(json("[{\"headerName\":\"Content-Location\",\"captureIri\":\"none\"}]"),
                name -> List.of(), request, e -> TextNode.valueOf(e), captured::put, new ArrayList<>())).isFalse();
    }

    /** Since 0.27.0: JSON-LD writes a collection of one as an array or bare (D-0175). */
    @Test
    void aLoneValueIsACollectionOfOneWhereTheExpectationSaysSo() {
        JsonNode body = json("{\"one\":{\"n\":1},\"many\":[{\"n\":1},{\"n\":2}],\"none\":[]}");
        assertThat(passes(body, "[{\"pointer\":\"/one\",\"some\":[{\"pointer\":\"/n\",\"equals\":1}]}]")).isFalse();
        assertThat(passes(body, "[{\"pointer\":\"/one\",\"some\":[{\"pointer\":\"/n\",\"equals\":1}],\"asArray\":true}]")).isTrue();
        assertThat(passes(body, "[{\"pointer\":\"/one\",\"asArray\":true,\"count\":1}]")).isTrue();
        assertThat(passes(body, "[{\"pointer\":\"/one\",\"asArray\":true,\"none\":[{\"pointer\":\"/n\",\"equals\":1}]}]")).isFalse();
        assertThat(passes(body, "[{\"pointer\":\"/many\",\"asArray\":true,\"count\":2}]")).isTrue();
        assertThat(passes(body, "[{\"pointer\":\"/none\",\"asArray\":true,\"some\":[{\"pointer\":\"\",\"exists\":true}]}]")).isFalse();
        assertThat(passes(body, "[{\"pointer\":\"/absent\",\"asArray\":true,\"count\":0}]")).as("nothing is no collection").isFalse();
    }

    /** Since 0.27.0: one of several expectations on header fields holds (D-0175). */
    @Test
    void oneOfSeveralHeaderExpectationsMayDo() {
        JsonNode either = json("[{\"anyOf\":[{\"headerName\":\"Cache-Control\",\"matches\":\"private\"},"
                + "{\"headerName\":\"Vary\",\"matches\":\"Authorization\"}]}]");
        List<AssertionResult> results = new ArrayList<>();
        java.util.function.BiFunction<String, String, Boolean> holds = (cache, vary) -> MessageChecks.headers(either,
                name -> name.equals("Vary") ? List.of(vary) : cache == null ? List.of() : List.of(cache), URI.create("https://s/"),
                e -> TextNode.valueOf(e), (k, v) -> { }, results);
        assertThat(holds.apply("private", "Accept")).isTrue();
        assertThat(holds.apply(null, "Accept, Authorization")).isTrue();
        assertThat(results).as("only what held is reported").allMatch(AssertionResult::passed);
        assertThat(holds.apply("public", "Accept")).isFalse();
        assertThat(results.getLast().description()).contains("Cache-Control").contains("Vary");
        assertThat(results.getLast().actual()).contains("public").contains("Accept");
    }

    /** A token need not name its key; one that names a key is held to it (EXECUTION.md section 7, item 9). */
    @Test
    void aTokenWithoutAKidMayBeSignedWithAnyKeyForSignatures() {
        com.nimbusds.jose.jwk.JWK a = Jwts.freshEc("a");
        com.nimbusds.jose.jwk.JWK b = Jwts.freshRsa("b");
        com.nimbusds.jose.jwk.JWK sealing = new ECKey.Builder(Jwts.freshEc("c")).keyUse(com.nimbusds.jose.jwk.KeyUse.ENCRYPTION).build();
        assertThat(Jwts.candidates(null, List.of(a, b, sealing))).containsExactly(a, b);
        assertThat(Jwts.candidates("b", List.of(a, b, sealing))).containsExactly(b);
        assertThat(Jwts.candidates("z", List.of(a, b, sealing))).isEmpty();
    }

    /** A key of a kind this harness does not know is not one that is missing: the test cannot tell. */
    @Test
    void aKeyThatCannotBeReadIsNoMissingKey() {
        Jwts.Keys keys = Jwts.keys(json("{\"keys\":[" + Jwts.freshEc("a").toPublicJWK() + ",{\"kty\":\"AKP\",\"kid\":\"new\"},"
                + "{\"kty\":\"EC\",\"crv\":\"BP-256\",\"kid\":\"curve\",\"x\":\"AA\",\"y\":\"AA\"}]}"));
        assertThat(keys.known()).extracting(com.nimbusds.jose.jwk.JWK::getKeyID).containsExactly("a");
        assertThat(keys.unknownFor("new")).contains("AKP");
        assertThat(keys.unknownFor("curve")).contains("BP-256");
        assertThat(keys.unknownFor(null)).isNotNull();
        assertThat(keys.unknownFor("a")).isNull();
        assertThat(keys.unknownFor("missing")).isNull();
        assertThatThrownBy(() -> Jwts.keys(json("{\"keys\":{}}"))).isInstanceOf(IllegalArgumentException.class);
    }

    /** No If-Match holds with a weak entity tag, not even the current one (RFC 9110 section 13.1.1). */
    @Test
    void onlyAStrongEntityTagGoesInIfMatch() {
        assertThat(Headers.strong("\"a\"")).isEqualTo("\"a\"");
        assertThat(Headers.strong("W/\"a\"")).isNull();
        assertThat(Headers.strong(null)).isNull();
    }

    /** Since 0.19.0: inclusive number bounds, on a number or on its difference from another (D-0122). */
    @Test
    void jsonNumberBoundsCompareAValueOrADifference() {
        JsonNode token = json("{\"iat\":1764633600,\"exp\":1764633900,\"name\":\"t\",\"items\":[{\"n\":3},{\"n\":7}]}");
        assertThat(passes(token, "[{\"pointer\":\"/exp\",\"minus\":\"/iat\",\"minimum\":1,\"maximum\":300}]")).isTrue();
        assertThat(passes(token, "[{\"pointer\":\"/exp\",\"minus\":\"/iat\",\"maximum\":299}]")).isFalse();
        assertThat(passes(token, "[{\"pointer\":\"/iat\",\"minus\":\"/exp\",\"minimum\":1}]")).isFalse();
        assertThat(passes(token, "[{\"pointer\":\"/exp\",\"minimum\":1764633900,\"maximum\":1764633900.5}]")).isTrue();
        assertThat(passes(token, "[{\"pointer\":\"/name\",\"minimum\":0}]")).as("not a number").isFalse();
        assertThat(passes(token, "[{\"pointer\":\"/exp\",\"minus\":\"/missing\",\"maximum\":300}]"))
                .as("nothing to subtract").isFalse();
        assertThat(passes(token, "[{\"pointer\":\"/items\",\"every\":[{\"pointer\":\"/n\",\"minimum\":3}]}]")).isTrue();
        assertThat(passes(token, "[{\"pointer\":\"/items\",\"every\":[{\"pointer\":\"/n\",\"maximum\":5}]}]")).isFalse();
    }

    // ------------------------------------------------------------------ credentials (5)

    @Test
    void aP256DidKeyIsMulticodecP256PubInBase58btc() {
        ECKey key = Jwts.freshEc("k");
        String did = DidKeys.did(key);
        assertThat(did).startsWith("did:key:zDn");
        assertThat(did.length()).isBetween(55, 60);
    }

    @Test
    void theThreeSignatureFaultsNeedNoSigningKey() {
        ECKey key = Jwts.freshEc("k1");
        String token = Jwts.sign(json("{\"alg\":\"ES256\",\"kid\":\"k1\"}"), json("{\"sub\":\"a\"}"), key);
        assertThat(Jwts.verify(token, key)).isTrue();

        assertThat(Jwts.verify(Jwts.corruptSignature(token), key)).isFalse();
        String none = Jwts.algNone(token);
        assertThat(none).endsWith(".");
        assertThat(Jwts.decode(none).header().path("alg").asText()).isEqualTo("none");
        assertThat(Jwts.decode(none).claims()).isEqualTo(Jwts.decode(token).claims());
        String mac = Jwts.hmacWithPublicKey(token, Jwts.macSecret("HmacWithPublicKey", json(key.toPublicJWK().toJSONString())));
        assertThat(Jwts.verify(mac, key)).isFalse();
        assertThat(Jwts.decode(mac).header()).isEqualTo(json("{\"alg\":\"HS256\",\"kid\":\"k1\"}"));
        assertThat(Jwts.decode(mac).claims()).isEqualTo(Jwts.decode(token).claims());
        String unknown = Jwts.resignWithUnknownKey(token);
        assertThat(Jwts.decode(unknown).header().path("kid").asText()).isEqualTo(Jwts.UNKNOWN_KID);
        assertThat(Jwts.verify(unknown, key)).isFalse();
    }

    /** A server signs with what it likes: each of these is a valid signature, and its faults are not. */
    @Test
    void everyAlgorithmAServerMaySignWithIsVerified() {
        Map<String, com.nimbusds.jose.jwk.JWK> keys = Map.of("ES256", Jwts.freshEc("k"),
                "ES384", Jwts.freshEc("k", Curve.P_384), "ES512", Jwts.freshEc("k", Curve.P_521),
                "EdDSA", Jwts.freshEd("k", Curve.Ed25519), "Ed25519", Jwts.freshEd("k", Curve.Ed25519),
                "Ed448", Jwts.freshEd("k", Curve.Ed448), "RS256", Jwts.freshRsa("k"), "PS384", Jwts.freshRsa("k"));
        keys.forEach((alg, key) -> {
            String token = Jwts.sign(json("{\"alg\":\"" + alg + "\",\"kid\":\"k\"}"), json("{\"sub\":\"a\"}"), key);
            assertThat(Jwts.verify(token, key.toPublicJWK())).as(alg).isTrue();
            assertThat(Jwts.verify(Jwts.corruptSignature(token), key)).as(alg + " corrupted").isFalse();
            String unknown = Jwts.resignWithUnknownKey(token);
            assertThat(Jwts.decode(unknown).header().path("alg").asText()).isEqualTo(alg);
            assertThat(Jwts.verify(unknown, key)).as(alg + " by another key").isFalse();
            keys.forEach((other, wrong) -> {
                if (!wrong.getKeyType().equals(key.getKeyType())) {
                    assertThat(Jwts.verify(token, wrong)).as(alg + " with a key for " + other).isFalse();
                }
            });
        });
        // RFC 8037 appendix A.4: a signature this code did not make.
        String rfc = "eyJhbGciOiJFZERTQSJ9.RXhhbXBsZSBvZiBFZDI1NTE5IHNpZ25pbmc"
                + ".hgyY0il_MGCjP0JzlnLWG1PPOt7-09PGcvMg3AIbQR6dWbhijcNR4ki4iylGjg5BhVsPt9g7sVvpAr_MuM0KAg";
        assertThat(Jwts.verify(rfc, new com.nimbusds.jose.jwk.OctetKeyPair.Builder(Curve.Ed25519,
                new com.nimbusds.jose.util.Base64URL("11qYAYKxCrfVS_7TyWQHOg7hcvPapiMlrwIaaPcHURo")).build())).isTrue();
    }

    /** An algorithm the engine lacks is nothing against the token. */
    @Test
    void anAlgorithmTheEngineLacksIsNotAWrongSignature() {
        ECKey p256 = Jwts.freshEc("k");
        ECKey secp256k1 = new ECKey.Builder(Curve.SECP256K1, new com.nimbusds.jose.util.Base64URL(
                "eb5mfvncu6xVoGKVzocLBwKb_NstzijZWfKBWxb4F5g"), new com.nimbusds.jose.util.Base64URL(
                "SDradyajxGVdpPv8DhEIqP0XtEimhVQZnEfQj_sQ1Lg")).build();
        String token = Jwts.sign(json("{\"alg\":\"ES256\"}"), json("{\"sub\":\"a\"}"), p256);
        String es256k = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"ES256K\"}".getBytes(
                StandardCharsets.UTF_8)) + token.substring(token.indexOf('.'));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> Jwts.verify(es256k, secp256k1))
                .isInstanceOf(UnsupportedOperationException.class).hasMessageContaining("ES256K");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> Jwts.resignWithUnknownKey(es256k))
                .isInstanceOf(Unresolvable.class).hasMessageContaining("cannot sign with ES256K");
        assertThat(Jwts.verify(token, secp256k1)).isFalse();
    }

    @Test
    void samlAssertionsAreSignedAndTheirFaultsBreakTheSignature() throws Exception {
        RSAKey key = Jwts.freshRsa("idp");
        JsonNode fields = json("{\"issuer\":\"https://idp/\",\"nameId\":\"https://agent/\",\"nameIdFormat\":"
                + "\"urn:oasis:names:tc:SAML:2.0:nameid-format:persistent\",\"recipient\":\"https://client/\","
                + "\"audience\":[\"https://client/\",\"https://as/\"],\"notBefore\":1790000000,\"notOnOrAfter\":1790000300}");
        String valid = SamlAssertions.mint(fields, SamlAssertions.RSA_SHA256, key.toRSAPrivateKey(),
                key.toRSAPublicKey(), null, null);
        assertThat(validates(valid, key)).isTrue();
        assertThat(xml(valid)).contains("<saml:Audience>https://as/</saml:Audience>")
                .contains("NotOnOrAfter=\"2026-09-21T");
        assertThat(validates(SamlAssertions.mint(fields, SamlAssertions.RSA_SHA256, key.toRSAPrivateKey(),
                key.toRSAPublicKey(), null, "SignatureCorrupted"), key)).isFalse();
        assertThat(xml(SamlAssertions.mint(fields, SamlAssertions.RSA_SHA256, key.toRSAPrivateKey(),
                key.toRSAPublicKey(), null, "Unsigned"))).doesNotContain("Signature");
    }

    private static boolean validates(String encoded, RSAKey key) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);
        Document doc = f.newDocumentBuilder().parse(new ByteArrayInputStream(
                Base64.getUrlDecoder().decode(encoded)));
        Element assertion = doc.getDocumentElement();
        assertion.setIdAttribute("ID", true);
        NodeList sig = doc.getElementsByTagNameNS(XMLSignature.XMLNS, "Signature");
        if (sig.getLength() != 1) {
            return false;
        }
        DOMValidateContext ctx = new DOMValidateContext(key.toRSAPublicKey(), sig.item(0));
        return XMLSignatureFactory.getInstance("DOM").unmarshalXMLSignature(ctx).validate(ctx);
    }

    private static String xml(String encoded) {
        return new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------------------ sameOrigin (7.6, 7.8)

    @Test
    void sameOriginComparesSchemeHostAndPort() {
        assertThat(LinkValues.sameOrigin("https://S.example/a?b", "https://s.example:443/c/")).isTrue();
        assertThat(LinkValues.sameOrigin("http://s.example/", "http://s.example:80")).isTrue();
        assertThat(LinkValues.sameOrigin("https://s.example/", "http://s.example/")).isFalse();
        assertThat(LinkValues.sameOrigin("https://s.example/", "https://s.example:8443/")).isFalse();
        assertThat(LinkValues.sameOrigin("https://s.example/", "https://evil.example/")).isFalse();
        assertThat(LinkValues.sameOrigin("/relative", "https://s.example/")).isFalse();
        assertThat(passes(json("{\"serviceEndpoint\":\"/root/\"}"),
                "[{\"pointer\":\"/serviceEndpoint\",\"sameOrigin\":\"https://s/c/\"}]")).isTrue();
        assertThat(passes(json("{\"serviceEndpoint\":\"https://vault.invalid/root/\"}"),
                "[{\"pointer\":\"/serviceEndpoint\",\"sameOrigin\":\"https://s/c/\"}]")).isFalse();
    }

    // ------------------------------------------------------------------ rdfIsomorphicWith (7.11)

    private static final String LISTING = "{\"@context\":\"https://www.w3.org/ns/lws/v1\",\"id\":\"https://s/c/\","
            + "\"type\":\"Container\",\"totalItems\":2,\"items\":["
            + "{\"id\":\"https://s/c/a\",\"type\":\"DataResource\","
            + "\"representations\":[{\"format\":\"text/plain\",\"size\":3}],\"modified\":\"2026-10-19T12:00:00Z\"},"
            + "{\"id\":\"https://s/c/b/\",\"type\":\"Container\",\"modified\":\"2026-10-19T12:00:00Z\"}]}";
    private static final String TURTLE = """
            @prefix lws: <https://www.w3.org/ns/lws#> .
            @prefix dcterms: <http://purl.org/dc/terms/> .
            @prefix schema: <http://schema.org/> .
            @prefix xsd: <http://www.w3.org/2001/XMLSchema#> .
            <> a lws:Container ; lws:totalItems 2 ; lws:items <a>, <b/> .
            <a> a lws:DataResource ; lws:representations [ dcterms:format "text/plain" ; schema:size "3"^^xsd:long ] ;
              dcterms:modified "2026-10-19T12:00:00Z"^^xsd:dateTime .
            <b/> a lws:Container .
            """;

    @Test
    void anLwsProfileListingIsReadWithTheBundledContext() {
        URI base = URI.create("https://s/c/");
        var json = JsonLdGraphs.dataset(LISTING.getBytes(StandardCharsets.UTF_8), "application/ld+json; profile=\"https://www.w3.org/ns/lws/v1\"", base);
        var turtle = JsonLdGraphs.dataset(TURTLE.getBytes(StandardCharsets.UTF_8),
                "text/turtle; profile=\"https://www.w3.org/ns/lws/v1\"", base);
        // The context scopes modified and representations to data resources, and format and size to
        // representations, so a contained container's modified is no RDF, and a representation is
        // a blank node, which isomorphism matches.
        assertThat(JsonLdGraphs.compare(turtle, json)).isEqualTo("isomorphic");
        var stated = JsonLdGraphs.dataset((TURTLE + "<b/> dcterms:modified \"2026-10-19T12:00:00Z\"^^xsd:dateTime .\n")
                .getBytes(StandardCharsets.UTF_8), "text/turtle", base);
        assertThat(JsonLdGraphs.compare(stated, json)).startsWith("not isomorphic: 11 quads against 10")
                .contains("only in this response");
    }

    @Test
    void onlyRdfMediaTypesAreRead() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> JsonLdGraphs.dataset(new byte[0], "text/html",
                URI.create("https://s/"))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("text/html");
    }

    /**
     * With the key in another encoding, the MAC would be one that no confused verifier accepts either, and the
     * definitions would pass and test nothing. So each token is compared with one made by OpenSSL, whose
     * {@code openssl ec -pubout} wrote this key.
     */
    @Test
    void eachHmacFaultIsKeyedWithTheOctetsThatOpenSslWrites() {
        JsonNode key = json("{\"kty\":\"EC\",\"crv\":\"P-256\",\"kid\":\"k1\",\"x\":\"zjMPkwVEEFo04NImojnEyi95kJ7pBJeuOVL9olhSDgU\","
                + "\"y\":\"4V4S6kJ91Wm5k9n7VwLktKEuLE9wyM2USwRoDz5PUPw\",\"alg\":\"ES256\"}");

        Map.of("HmacWithPublicKey", "JHyOw1ciDTjZls8CJQhP33hmxpoX4esxy5J2QLnihhA",
                "HmacWithPublicKeyDer", "Wk3V3ESlSw5qKyWRHMVIc6o8LK6bUVbTsts6g_i_4XQ",
                "HmacWithPublicKeyJwk", "7d-Ik80vvFU0ZMcCVpBT2QKLGoHunK3xjvsVLCdrm0s").forEach((fault, mac) ->
                assertThat(Jwts.hmacWithPublicKey("eyJhbGciOiJFUzI1NiIsInR5cCI6IkpXVCIsImtpZCI6ImsxIn0.eyJzdWIiOiJhIn0.AA",
                        Jwts.macSecret(fault, key))).as(fault)
                        .isEqualTo("eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCIsImtpZCI6ImsxIn0.eyJzdWIiOiJhIn0." + mac));
    }

    /** An authorization server signs with the kind of key it likes; {@code openssl pkey -pubout} wrote these two. */
    @Test
    void thePublicKeysOfOtherAlgorithmsHaveTheSameForms() {
        String rsa = """
                -----BEGIN PUBLIC KEY-----
                MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAyY4+/ieu5SdQXGvpw+/a
                TeMRjZrBiKGicYiGqTeH9Mza2P/ko8JgZ6tZj2FOFmK2z0duufWfWfOHhWhEwJEN
                /6j+KyK2GRgbwU1azX/fqIefP8ei08b3qeIiqMRZx6c+DxiBL8BIz/uBak/GVktD
                5qlmxQ/MtxdlyT5gmW0bCvzETPF/CUho/oyavS2KGvyI5gpzEgsRKxBALpaZh3S4
                mnWBgSVyHVqCUYVi0TgwZAZZHkEuJRYKN/Dn0EfwzQkrU1yRNRGAqtrQAHD+riUk
                71GzD5B/gwBnmowDxuLqQAZrNT/q6y82JsbIPe58CqiJMCMuQ7vbsVdVv3DfuXdt
                ywIDAQAB
                -----END PUBLIC KEY-----
                """;
        String ed = """
                -----BEGIN PUBLIC KEY-----
                MCowBQYDK2VwAyEA5h3mOcggUeL6eeRm9G6Wwyf2+Fg1GEkgj6CtMiNf988=
                -----END PUBLIC KEY-----
                """;
        Map.of("{\"kty\":\"RSA\",\"e\":\"AQAB\",\"n\":\"yY4-_ieu5SdQXGvpw-_aTeMRjZrBiKGicYiGqTeH9Mza2P_ko8JgZ6tZj2FOFmK2z0duufW"
                        + "fWfOHhWhEwJEN_6j-KyK2GRgbwU1azX_fqIefP8ei08b3qeIiqMRZx6c-DxiBL8BIz_uBak_GVktD5qlmxQ_MtxdlyT5gmW0bCvzETPF"
                        + "_CUho_oyavS2KGvyI5gpzEgsRKxBALpaZh3S4mnWBgSVyHVqCUYVi0TgwZAZZHkEuJRYKN_Dn0EfwzQkrU1yRNRGAqtrQAHD-riUk71"
                        + "GzD5B_gwBnmowDxuLqQAZrNT_q6y82JsbIPe58CqiJMCMuQ7vbsVdVv3DfuXdtyw\"}", rsa,
                "{\"kty\":\"OKP\",\"crv\":\"Ed25519\",\"x\":\"5h3mOcggUeL6eeRm9G6Wwyf2-Fg1GEkgj6CtMiNf988\"}", ed)
                .forEach((jwk, pem) -> {
                    assertThat(new String(Jwts.macSecret("HmacWithPublicKey", json(jwk)), StandardCharsets.US_ASCII))
                            .isEqualTo(pem);
                    assertThat(Jwts.macSecret("HmacWithPublicKeyDer", json(jwk))).isEqualTo(java.util.Base64.getMimeDecoder()
                            .decode(pem.replaceAll("-----[A-Z ]+-----", "")));
                });
    }

    /** A MAC keyed with the secret that a server and its storage share is a valid token, and no attack. */
    @Test
    void aSharedSecretHasNoPublicForm() {
        JsonNode secret = json("{\"kty\":\"oct\",\"k\":\"c2VjcmV0LXNlY3JldC1zZWNyZXQtc2VjcmV0LXNlY3JldA\"}");
        for (String fault : List.of("HmacWithPublicKey", "HmacWithPublicKeyDer", "HmacWithPublicKeyJwk")) {
            assertThatThrownBy(() -> Jwts.macSecret(fault, secret)).as(fault).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("is not public");
        }
    }

    private static boolean passes(JsonNode body, String expectations) {
        return JsonChecks.check("json", body, json(expectations), e -> TextNode.valueOf(e),
                URI.create("https://s/"), (k, v) -> { }, new ArrayList<>());
    }

    private static JsonNode json(String s) {
        try {
            return Templates.JSON.readTree(s);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }
}

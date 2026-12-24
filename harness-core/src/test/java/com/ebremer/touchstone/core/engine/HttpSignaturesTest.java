package com.ebremer.touchstone.core.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import org.junit.jupiter.api.Test;

/** The fixture host's RFC 9421 / RFC 9530 inspection of a delivery (EXECUTION.md section 5.4). */
class HttpSignaturesTest {

    private static final URI INBOX = URI.create("https://fixtures.test/touchstone-fixtures/t/inbox/abc/");
    private static final String STORAGE = "https://storage.test/lws/";
    private static final byte[] BODY = "{\"type\":\"Notification\"}".getBytes(StandardCharsets.UTF_8);

    private static String digest(byte[] body) throws Exception {
        return "sha-256=:" + Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(body)) + ":";
    }

    /** Signs the six components the webhook suite requires, as a conforming server does. */
    private static Map<String, List<String>> signed(String jdkAlg, java.security.PrivateKey key, String alg,
                                                    String keyid, URI target, byte[] body) throws Exception {
        String params = "(\"@method\" \"@scheme\" \"@authority\" \"@path\" \"content-type\" \"content-digest\")"
                + ";created=1790000000;keyid=\"" + keyid + "\";alg=\"" + alg + "\"";
        String cd = digest(body);
        String base = "\"@method\": POST\n\"@scheme\": " + target.getScheme() + "\n\"@authority\": "
                + target.getRawAuthority() + "\n\"@path\": " + target.getRawPath()
                + "\n\"content-type\": application/ld+json; profile=\"https://www.w3.org/ns/lws/v1\"\n\"content-digest\": " + cd
                + "\n\"@signature-params\": " + params;
        Signature s = Signature.getInstance(jdkAlg);
        s.initSign(key);
        s.update(base.getBytes(StandardCharsets.UTF_8));
        return Map.of("Content-Type", List.of("application/ld+json; profile=\"https://www.w3.org/ns/lws/v1\""), "Content-Digest", List.of(cd),
                "Signature-Input", List.of("sig1=" + params),
                "Signature", List.of("sig1=:" + Base64.getEncoder().encodeToString(s.sign()) + ":"));
    }

    private static ObjectNode description(JsonNode publicJwk, boolean inAuthentication) {
        ObjectNode d = Templates.JSON.createObjectNode();
        d.put("id", STORAGE);
        ObjectNode vm = d.putArray("verificationMethod").addObject();
        vm.put("id", STORAGE + "#key-1");
        vm.put("type", "JsonWebKey");
        vm.set("publicKeyJwk", publicJwk);
        if (inAuthentication) {
            d.putArray("authentication").add(STORAGE + "#key-1");
        }
        return d;
    }

    @Test
    void anEcdsaSignedDeliveryVerifies() throws Exception {
        ECKey ec = new com.nimbusds.jose.jwk.gen.ECKeyGenerator(Curve.P_256).keyID("key-1").generate();
        var headers = signed("SHA256withECDSAinP1363Format", ec.toECPrivateKey(), "ecdsa-p256-sha256",
                STORAGE + "#key-1", INBOX, BODY);
        JsonNode jwk = Templates.JSON.readTree(ec.toPublicJWK().toJSONString());

        ObjectNode r = HttpSignatures.inspect(INBOX, "POST", headers, BODY, u -> description(jwk, true));

        assertThat(r.path("contentDigest").path("valid").asBoolean()).isTrue();
        JsonNode s = r.path("signature");
        assertThat(s.path("verified").asBoolean()).as(s.toString()).isTrue();
        assertThat(s.path("keyResolved").asBoolean()).isTrue();
        assertThat(s.path("keyInAuthentication").asBoolean()).isTrue();
        assertThat(s.path("storageDescriptionIdMatches").asBoolean()).isTrue();
        assertThat(s.path("created").asLong()).isEqualTo(1790000000L);
        assertThat(s.path("covered").toString()).contains("@authority", "content-digest");
    }

    @Test
    void anEd25519SignedDeliveryVerifies() throws Exception {
        KeyPair kp = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        byte[] spki = kp.getPublic().getEncoded();
        String x = Base64.getUrlEncoder().withoutPadding().encodeToString(java.util.Arrays.copyOfRange(spki, 12, 44));
        JsonNode jwk = Templates.JSON.readTree("{\"kty\":\"OKP\",\"crv\":\"Ed25519\",\"x\":\"" + x + "\"}");
        var headers = signed("Ed25519", kp.getPrivate(), "ed25519", STORAGE + "#key-1", INBOX, BODY);

        JsonNode s = HttpSignatures.inspect(INBOX, "POST", headers, BODY, u -> description(jwk, true)).path("signature");
        assertThat(s.path("verified").asBoolean()).as(s.toString()).isTrue();
    }

    /** One signature over the method alone, with the parameters and by the verification method given. */
    private static JsonNode inspected(java.util.function.Consumer<ObjectNode> method, String covered, String alg, String jdkAlg,
                                      java.security.spec.AlgorithmParameterSpec spec, java.security.PrivateKey key) throws Exception {
        String params = "(" + covered + ");created=1790000000;keyid=\"" + STORAGE + "#key-1\"" + (alg == null ? "" : ";alg=\"" + alg + "\"");
        Signature s = Signature.getInstance(jdkAlg);
        if (spec != null) {
            s.setParameter(spec);
        }
        s.initSign(key);
        s.update((covered + ": POST\n\"@signature-params\": " + params).getBytes(StandardCharsets.UTF_8));
        ObjectNode d = description(Templates.JSON.createObjectNode(), true);
        ObjectNode vm = (ObjectNode) d.path("verificationMethod").get(0);
        vm.remove("publicKeyJwk");
        method.accept(vm);
        return HttpSignatures.inspect(INBOX, "POST", Map.of("Signature-Input", List.of("sig1=" + params),
                "Signature", List.of("sig1=:" + Base64.getEncoder().encodeToString(s.sign()) + ":")), BODY, u -> d).path("signature");
    }

    private static java.util.function.Consumer<ObjectNode> jwk(com.nimbusds.jose.jwk.JWK key) {
        return vm -> {
            try {
                vm.set("publicKeyJwk", Templates.JSON.readTree(key.toPublicJWK().toJSONString()));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        };
    }

    private static java.util.function.Consumer<ObjectNode> multikey(int codec, byte[] raw) {
        byte[] bytes = new byte[raw.length + 2];
        bytes[0] = (byte) (codec >> 8);
        bytes[1] = (byte) codec;
        System.arraycopy(raw, 0, bytes, 2, raw.length);
        return vm -> vm.put("type", "Multikey").put("publicKeyMultibase", "z" + DidKeys.base58(bytes));
    }

    private static byte[] compressed(ECKey key) {
        byte[] x = key.getX().decode();
        byte[] point = new byte[x.length + 1];
        point[0] = (byte) (key.getY().decodeToBigInteger().testBit(0) ? 3 : 2);
        System.arraycopy(x, 0, point, 1, x.length);
        return point;
    }

    /** Webhook section 5 has any algorithm of RFC 9421 and any verification method of CID 1.0 (D-0175). */
    @Test
    void everyKindOfKeyTheHarnessKnowsVerifies() throws Exception {
        String method = "\"@method\"";
        for (int i = 0; i < 8; i++) { // both signs of y
            ECKey p256 = Jwts.freshEc("key-1");
            ECKey p384 = Jwts.freshEc("key-1", Curve.P_384);
            assertThat(inspected(jwk(p384), method, "ecdsa-p384-sha384", "SHA384withECDSAinP1363Format", null, p384.toECPrivateKey())
                    .path("verified").asBoolean()).isTrue();
            assertThat(inspected(multikey(0x8024, compressed(p256)), method, null, "SHA256withECDSAinP1363Format", null, p256.toECPrivateKey())
                    .path("verified").asBoolean()).isTrue();
            assertThat(inspected(multikey(0x8124, compressed(p384)), method, "ecdsa-p384-sha384", "SHA384withECDSAinP1363Format", null,
                    p384.toECPrivateKey()).path("verified").asBoolean()).isTrue();
        }
        KeyPair ed = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        assertThat(inspected(multikey(0xed01, java.util.Arrays.copyOfRange(ed.getPublic().getEncoded(), 12, 44)), method, "ed25519",
                "Ed25519", null, ed.getPrivate()).path("verified").asBoolean()).isTrue();

        com.nimbusds.jose.jwk.RSAKey rsa = Jwts.freshRsa("key-1");
        var pss256 = new java.security.spec.PSSParameterSpec("SHA-256", "MGF1", java.security.spec.MGF1ParameterSpec.SHA256, 32, 1);
        var pss512 = new java.security.spec.PSSParameterSpec("SHA-512", "MGF1", java.security.spec.MGF1ParameterSpec.SHA512, 64, 1);
        var ps256 = new com.nimbusds.jose.jwk.RSAKey.Builder(rsa).algorithm(com.nimbusds.jose.JWSAlgorithm.PS256).build();
        var rs256 = new com.nimbusds.jose.jwk.RSAKey.Builder(rsa).algorithm(com.nimbusds.jose.JWSAlgorithm.RS256).build();
        assertThat(inspected(jwk(ps256), method, null, "RSASSA-PSS", pss256, rsa.toRSAPrivateKey()).path("verified").asBoolean()).isTrue();
        assertThat(inspected(jwk(rs256), method, null, "SHA256withRSA", null, rsa.toRSAPrivateKey()).path("verified").asBoolean()).isTrue();
        assertThat(inspected(jwk(rsa), method, null, "SHA256withRSA", null, rsa.toRSAPrivateKey()).path("verified").asBoolean()).isTrue();
        assertThat(inspected(jwk(rsa), method, null, "RSASSA-PSS", pss512, rsa.toRSAPrivateKey()).path("verified").asBoolean()).isTrue();
        // A key for one algorithm does not verify what another made.
        assertThat(inspected(jwk(rs256), method, null, "RSASSA-PSS", pss256, rsa.toRSAPrivateKey()).path("verified").isBoolean()).isTrue();
        assertThat(inspected(jwk(rs256), method, "rsa-pss-sha512", "RSASSA-PSS", pss512, rsa.toRSAPrivateKey()).path("verified").asBoolean(true))
                .as("the key says RS256").isFalse();
    }

    /** Null, not false: what this host does not know is nothing against the server. */
    @Test
    void whatTheHostCannotCheckIsNull() throws Exception {
        ECKey ec = Jwts.freshEc("key-1");
        String es256 = "SHA256withECDSAinP1363Format";
        List<JsonNode> undecided = List.of(
                inspected(multikey(0xeb01, new byte[96]), "\"@method\"", null, es256, null, ec.toECPrivateKey()),
                inspected(jwk(ec), "\"@method\"", "ml-dsa-65", es256, null, ec.toECPrivateKey()),
                inspected(vm -> vm.put("type", "SomeNewKey"), "\"@method\"", null, es256, null, ec.toECPrivateKey()),
                inspected(jwk(ec), "\"content-type\";sf", null, es256, null, ec.toECPrivateKey()),
                inspected(jwk(ec), "\"@query-param\";name=\"a)b\"", null, es256, null, ec.toECPrivateKey()),
                inspected(jwk(ec), "\"@something-new\"", null, es256, null, ec.toECPrivateKey()));
        assertThat(undecided).allSatisfy(s -> {
            assertThat(s.path("verified").isNull()).as(s.toString()).isTrue();
            assertThat(s.path("reason").asText()).isNotBlank();
            assertThat(s.path("keyResolved").asBoolean()).isTrue();
        });
        assertThat(undecided.get(3).path("covered").toString()).isEqualTo("[\"content-type\"]");
        // Malformed is not unknown.
        assertThat(inspected(multikey(0x8024, new byte[12]), "\"@method\"", null, es256, null, ec.toECPrivateKey())
                .path("verified").asBoolean(true)).isFalse();
        assertThat(inspected(jwk(ec), "\"@status\"", null, es256, null, ec.toECPrivateKey()).path("verified").asBoolean(true)).isFalse();

        var headers = signed(es256, ec.toECPrivateKey(), "ecdsa-p256-sha256", STORAGE + "#key-1", INBOX, BODY);
        JsonNode elsewhere = HttpSignatures.inspect(INBOX, "POST", headers, BODY, u -> {
            throw new HttpSignatures.Undecided("not one of the target's origins");
        }).path("signature");
        assertThat(elsewhere.path("keyResolved").isNull()).isTrue();
        assertThat(elsewhere.path("verified").isNull()).isTrue();
    }

    /** RFC 9421 section 4.3: whoever is on the way may sign too, before the storage's own signature or after. */
    @Test
    void theSignatureThatVerifiesIsTheOneRecorded() throws Exception {
        ECKey ec = Jwts.freshEc("key-1");
        JsonNode jwk = Templates.JSON.readTree(ec.toPublicJWK().toJSONString());
        Map<String, List<String>> headers = new java.util.HashMap<>(signed("SHA256withECDSAinP1363Format", ec.toECPrivateKey(),
                "ecdsa-p256-sha256", STORAGE + "#key-1", INBOX, BODY));
        String input = headers.get("Signature-Input").getFirst();
        String signature = headers.get("Signature").getFirst();
        headers.put("Signature-Input", List.of("gw=(\"@method\");keyid=\"https://gw.test/k#1\", " + input));
        headers.put("Signature", List.of("gw=:AAAA:", signature));
        JsonNode s = HttpSignatures.inspect(INBOX, "POST", headers, BODY, u -> u.toString().equals(STORAGE) ? description(jwk, true) : null)
                .path("signature");
        assertThat(s.path("label").asText()).isEqualTo("sig1");
        assertThat(s.path("verified").asBoolean()).as(s.toString()).isTrue();

        // A sender that names many costs the host no more than ten looks.
        java.util.concurrent.atomic.AtomicInteger fetched = new java.util.concurrent.atomic.AtomicInteger();
        StringBuilder inputs = new StringBuilder("s=()");
        StringBuilder values = new StringBuilder("s=:AAAA:");
        for (int i = 0; i < 200; i++) {
            inputs.append(", s").append(i).append("=();keyid=\"https://gw.test/").append(i).append("#1\"");
            values.append(", s").append(i).append("=:AAAA:");
        }
        HttpSignatures.inspect(INBOX, "POST", Map.of("Signature-Input", List.of(inputs.toString()), "Signature", List.of(values.toString())),
                BODY, u -> {
                    fetched.incrementAndGet();
                    return null;
                });
        assertThat(fetched.get()).isLessThan(HttpSignatures.MAX_SIGNATURES);
    }

    @Test
    void aSignatureOverAnotherAuthorityOrBodyDoesNotVerify() throws Exception {
        ECKey ec = new com.nimbusds.jose.jwk.gen.ECKeyGenerator(Curve.P_256).keyID("key-1").generate();
        JsonNode jwk = Templates.JSON.readTree(ec.toPublicJWK().toJSONString());
        // signed for a different inbox: the authority in the base differs
        var elsewhere = signed("SHA256withECDSAinP1363Format", ec.toECPrivateKey(), "ecdsa-p256-sha256",
                STORAGE + "#key-1", URI.create("https://other.test/hook/"), BODY);
        assertThat(HttpSignatures.inspect(INBOX, "POST", elsewhere, BODY, u -> description(jwk, true))
                .path("signature").path("verified").asBoolean()).isFalse();
        // a body that is not the one digested
        var headers = signed("SHA256withECDSAinP1363Format", ec.toECPrivateKey(), "ecdsa-p256-sha256",
                STORAGE + "#key-1", INBOX, BODY);
        byte[] other = "{\"type\":\"Other\"}".getBytes(StandardCharsets.UTF_8);
        assertThat(HttpSignatures.inspect(INBOX, "POST", headers, other, u -> description(jwk, true))
                .path("contentDigest").path("valid").asBoolean()).isFalse();
    }

    @Test
    void anUnsignedDeliveryAndAnUnresolvableKeyAreRecordedAsSuch() throws Exception {
        JsonNode unsigned = HttpSignatures.inspect(INBOX, "POST", Map.of("Content-Type", List.of("application/ld+json; profile=\"https://www.w3.org/ns/lws/v1\"")),
                BODY, u -> null);
        assertThat(unsigned.path("signature").path("present").asBoolean()).isFalse();
        assertThat(unsigned.path("contentDigest").path("present").asBoolean()).isFalse();

        ECKey ec = new com.nimbusds.jose.jwk.gen.ECKeyGenerator(Curve.P_256).keyID("key-1").generate();
        var headers = signed("SHA256withECDSAinP1363Format", ec.toECPrivateKey(), "ecdsa-p256-sha256",
                STORAGE + "#key-2", INBOX, BODY);
        JsonNode jwk = Templates.JSON.readTree(ec.toPublicJWK().toJSONString());
        JsonNode s = HttpSignatures.inspect(INBOX, "POST", headers, BODY, u -> description(jwk, false)).path("signature");
        assertThat(s.path("keyResolved").asBoolean()).isFalse();
        assertThat(s.path("verified").asBoolean()).isFalse();
    }
}

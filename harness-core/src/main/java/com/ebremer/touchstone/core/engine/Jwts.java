package com.ebremer.touchstone.core.engine;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.Signature;
import java.security.SignatureException;
import java.security.spec.EncodedKeySpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSObject;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.Payload;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.crypto.RSASSAVerifier;

import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.OctetKeyPair;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.util.Base64URL;

/**
 * Compact JWS minting, decoding and the three signature faults a real token can be given
 * without the issuer's key (vocab.yamlld): SignatureCorrupted, AlgNone and UnknownKeyId. The three
 * of HmacWithPublicKey need only the public half of the key.
 */
final class Jwts {

    /** The kid a re-signed token names, which no JWKS or controlled identifier document publishes. */
    static final String UNKNOWN_KID = "touchstone-unknown-kid";

    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64D = Base64.getUrlDecoder();

    private Jwts() {
    }

    /** A token decoded without verification. */
    record Decoded(ObjectNode header, ObjectNode claims, String[] parts) {
    }

    /** Signs {@code claims} under {@code header}, both taken exactly as given (member order kept). */
    static String sign(JsonNode header, JsonNode claims, JWK key) {
        try {
            if (key instanceof OctetKeyPair okp) {
                String input = B64.encodeToString(header.toString().getBytes(StandardCharsets.UTF_8)) + "."
                        + B64.encodeToString(claims.toString().getBytes(StandardCharsets.UTF_8));
                Signature signature = Signature.getInstance(okp.getCurve().getName());
                signature.initSign(edKey(okp.getCurve(), okp.getDecodedD(), true, KeyFactory::generatePrivate));
                signature.update(input.getBytes(StandardCharsets.US_ASCII));
                return input + "." + B64.encodeToString(signature.sign());
            }
            JWSHeader h = JWSHeader.parse(header.toString());
            JWSObject jws = new JWSObject(h, new Payload(claims.toString()));
            jws.sign(signer(key));
            return jws.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("cannot sign a token: " + e.getMessage(), e);
        }
    }

    static Decoded decode(String token) {
        String[] parts = token.split("\\.", -1);
        if (parts.length != 3) {
            throw new IllegalArgumentException("not a compact JWS: " + parts.length + " parts");
        }
        try {
            JsonNode header = Templates.JSON.readTree(B64D.decode(parts[0]));
            JsonNode claims = Templates.JSON.readTree(B64D.decode(parts[1]));
            if (!header.isObject() || !claims.isObject()) {
                throw new IllegalArgumentException("header or payload is not a JSON object");
            }
            return new Decoded((ObjectNode) header, (ObjectNode) claims, parts);
        } catch (java.io.IOException | IllegalArgumentException e) {
            throw new IllegalArgumentException("not a decodable JWS: " + e.getMessage(), e);
        }
    }

    /** SignatureCorrupted: the last byte of the signature flipped; header and claims unchanged. */
    static String corruptSignature(String token) {
        Decoded d = decode(token);
        byte[] sig = B64D.decode(d.parts()[2]);
        if (sig.length == 0) {
            throw new IllegalArgumentException("the token has no signature to corrupt");
        }
        sig[sig.length - 1] ^= (byte) 0xFF;
        return d.parts()[0] + "." + d.parts()[1] + "." + B64.encodeToString(sig);
    }

    /** AlgNone: the header's alg set to "none" and the signature part left empty; claims unchanged. */
    static String algNone(String token) {
        Decoded d = decode(token);
        ObjectNode header = d.header().deepCopy();
        header.put("alg", "none");
        return B64.encodeToString(header.toString().getBytes(StandardCharsets.UTF_8)) + "." + d.parts()[1] + ".";
    }

    /**
     * The HmacWithPublicKey faults: the header's alg set to HS256, and in the signature's place a MAC keyed with
     * {@code secret}, one of the {@linkplain #macSecret forms} of the public key; claims unchanged. A verifier that
     * takes the algorithm from the token and hands it the key it has accepts this, though anyone can make it
     * (RFC 8725 section 2.1).
     */
    static String hmacWithPublicKey(String token, byte[] secret) {
        Decoded d = decode(token);
        ObjectNode header = d.header().deepCopy();
        header.put("alg", "HS256");
        String input = B64.encodeToString(header.toString().getBytes(StandardCharsets.UTF_8)) + "." + d.parts()[1];
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return input + "." + B64.encodeToString(mac.doFinal(input.getBytes(StandardCharsets.US_ASCII)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("cannot compute an HMAC: " + e.getMessage(), e);
        }
    }

    /**
     * The octets of a public key in the form that {@code fault} names, exact to the last one, since a verifier is
     * only fooled by the form in which it holds the key itself (EXECUTION.md section 5.3).
     *
     * @param jwk the key as its owner publishes it: for the Jwk form, its members in their order
     * @throws IllegalArgumentException when it is no public key that has the form
     */
    static byte[] macSecret(String fault, JsonNode jwk) {
        return switch (fault) {
            case "HmacWithPublicKey" -> pem(der(jwk)).getBytes(StandardCharsets.US_ASCII);
            case "HmacWithPublicKeyDer" -> der(jwk);
            case "HmacWithPublicKeyJwk" -> {
                der(jwk); // a public key at all
                yield jwk.toString().getBytes(StandardCharsets.UTF_8);
            }
            default -> throw new IllegalArgumentException("not a fault with a MAC: " + fault);
        };
    }

    /** As {@code openssl pkey -pubout} writes it: RFC 7468, lines of 64, a line feed after the last too. */
    private static String pem(byte[] der) {
        String body = Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(der);
        return "-----BEGIN PUBLIC KEY-----\n" + body + "\n-----END PUBLIC KEY-----\n";
    }

    /** The SubjectPublicKeyInfo (RFC 5280 section 4.1) of a public JWK. */
    private static byte[] der(JsonNode jwk) {
        try {
            return switch (JWK.parse(jwk.toString())) {
                case ECKey ec -> ec.toECPublicKey().getEncoded();
                case RSAKey rsa -> rsa.toRSAPublicKey().getEncoded();
                case OctetKeyPair okp -> {
                    byte[] prefix = edPrefix(okp.getCurve(), false);
                    byte[] x = okp.getDecodedX();
                    byte[] der = Arrays.copyOf(prefix, prefix.length + x.length);
                    System.arraycopy(x, 0, der, prefix.length, x.length);
                    yield der;
                }
                default -> throw new IllegalArgumentException("a key of type " + jwk.path("kty").asText() + " is not public");
            };
        } catch (java.text.ParseException | JOSEException | GeneralSecurityException e) {
            throw new IllegalArgumentException("not a usable public key: " + e.getMessage(), e);
        }
    }

    /** UnknownKeyId: the same header and claims, re-signed by a fresh key whose kid nobody publishes. */
    static String resignWithUnknownKey(String token) {
        Decoded d = decode(token);
        JWK fresh = freshFor(d.header().path("alg").asText());
        ObjectNode header = d.header().deepCopy();
        header.put("kid", UNKNOWN_KID);
        return sign(header, d.claims(), fresh);
    }

    /** A key like the one a server signed with: the unknown kid has to be all that is wrong with the token. */
    private static JWK freshFor(String alg) {
        return switch (alg) {
            case "ES256" -> freshEc(UNKNOWN_KID);
            case "ES384" -> freshEc(UNKNOWN_KID, Curve.P_384);
            case "ES512" -> freshEc(UNKNOWN_KID, Curve.P_521);
            case "EdDSA", "Ed25519" -> freshEd(UNKNOWN_KID, Curve.Ed25519);
            case "Ed448" -> freshEd(UNKNOWN_KID, Curve.Ed448);
            case "RS256", "RS384", "RS512", "PS256", "PS384", "PS512" -> freshRsa(UNKNOWN_KID);
            default -> throw Unresolvable.cantTell("the engine cannot sign with " + alg
                    + ", so it cannot make the token's twin with an unknown kid");
        };
    }

    /**
     * Whether {@code key} verifies the token's signature. False too when the token's algorithm is not one for
     * such a key.
     *
     * @throws UnsupportedOperationException when they fit and this engine cannot verify them: a missing
     *     algorithm of its own is nothing against the token
     */
    static boolean verify(String token, JWK key) {
        String alg;
        JWSObject jws;
        try {
            jws = JWSObject.parse(token);
            alg = jws.getHeader().getAlgorithm().getName();
        } catch (java.text.ParseException e) {
            return false;
        }
        boolean fits = switch (key) {
            case ECKey ec -> alg.equals(algorithm(ec.getCurve()));
            case RSAKey rsa -> alg.startsWith("RS") || alg.startsWith("PS");
            case OctetKeyPair okp -> alg.equals("EdDSA") || alg.equals(okp.getCurve().getName());
            default -> false;
        };
        if (!fits || JWSAlgorithm.NONE.getName().equals(alg)) {
            return false;
        }
        if (alg.equals("ES256K")) {
            // The JDK dropped the curve (JDK-8235540), and the library answers as if the signature were wrong.
            throw new UnsupportedOperationException("ES256K, whose curve secp256k1 the JDK does not have");
        }
        try {
            return switch (key) {
                case ECKey ec -> jws.verify(new ECDSAVerifier(ec.toPublicJWK()));
                case OctetKeyPair okp -> verifyEd(token, okp);
                default -> jws.verify(new RSASSAVerifier(((RSAKey) key).toPublicJWK()));
            };
        } catch (JOSEException | GeneralSecurityException e) {
            throw new UnsupportedOperationException(alg + " with a " + key.getKeyType() + " key: " + e.getMessage(), e);
        }
    }

    /** The one JWS algorithm an elliptic curve is for (RFC 7518 section 3.4, RFC 8812 section 3.2). */
    private static String algorithm(Curve curve) {
        return Map.of(Curve.P_256, "ES256", Curve.P_384, "ES384", Curve.P_521, "ES512", Curve.SECP256K1, "ES256K")
                .getOrDefault(curve, "none");
    }

    private static boolean verifyEd(String token, OctetKeyPair key) throws GeneralSecurityException {
        int dot = token.lastIndexOf('.');
        Signature signature = Signature.getInstance(key.getCurve().getName());
        signature.initVerify(edKey(key.getCurve(), key.getDecodedX(), false, KeyFactory::generatePublic));
        signature.update(token.substring(0, dot).getBytes(StandardCharsets.US_ASCII));
        try {
            return signature.verify(B64D.decode(token.substring(dot + 1)));
        } catch (SignatureException | IllegalArgumentException e) {
            // Of the wrong length, or not base64url: no signature of this key.
            return false;
        }
    }

    /** What precedes the raw key in a DER SubjectPublicKeyInfo or PrivateKeyInfo (RFC 8410 sections 4 and 7). */
    private static byte[] edPrefix(Curve curve, boolean secret) throws GeneralSecurityException {
        String hex = curve.equals(Curve.Ed25519) ? secret ? "302e020100300506032b657004220420" : "302a300506032b6570032100"
                : curve.equals(Curve.Ed448) ? secret ? "3047020100300506032b6571043b0439" : "3043300506032b6571033a00" : null;
        if (hex == null) {
            throw new NoSuchAlgorithmException("no signatures on the curve " + curve);
        }
        return HexFormat.of().parseHex(hex);
    }

    private interface FromSpec<K> {
        K key(KeyFactory factory, EncodedKeySpec spec) throws GeneralSecurityException;
    }

    /**
     * An EdDSA key as the JDK wants it. Nimbus verifies EdDSA through Tink, an optional dependency this
     * project does without, since the JDK has the algorithm.
     */
    private static <K> K edKey(Curve curve, byte[] raw, boolean secret, FromSpec<K> make) throws GeneralSecurityException {
        byte[] prefix = edPrefix(curve, secret);
        byte[] der = Arrays.copyOf(prefix, prefix.length + raw.length);
        System.arraycopy(raw, 0, der, prefix.length, raw.length);
        return make.key(KeyFactory.getInstance(curve.getName()),
                secret ? new PKCS8EncodedKeySpec(der) : new X509EncodedKeySpec(der));
    }

    static java.security.PublicKey edPublicKey(Curve curve, byte[] x) throws GeneralSecurityException {
        return edKey(curve, x, false, KeyFactory::generatePublic);
    }

    /** The keys of a JWKS, and those of them this harness cannot read, of a {@code kty} or a curve it does not know. */
    record Keys(List<JWK> known, List<JsonNode> unknown) {

        /** Why a token of this {@code kid}, or of none, may be signed with a key that cannot be read; else null. */
        String unknownFor(String kid) {
            return unknown.stream().filter(k -> kid == null || kid.equals(k.path("kid").asText(null))).findFirst()
                    .map(k -> "the harness cannot read the JWKS's key " + k.path("kid").asText("without a kid") + ", of kty "
                            + k.path("kty").asText("none") + " and crv " + k.path("crv").asText("none")).orElse(null);
        }
    }

    static Keys keys(JsonNode jwks) {
        if (!jwks.path("keys").isArray()) {
            throw new IllegalArgumentException("it has no array of keys");
        }
        List<JWK> known = new java.util.ArrayList<>();
        List<JsonNode> unknown = new java.util.ArrayList<>();
        for (JsonNode key : jwks.get("keys")) {
            try {
                known.add(JWK.parse(key.toString()));
            } catch (java.text.ParseException | RuntimeException e) {
                unknown.add(key);
            }
        }
        return new Keys(known, unknown);
    }

    /**
     * The keys of a JWKS that a token may be signed with: those its {@code kid} names, or, without one, which RFC 7515
     * section 4.1.4 allows, all that are for signatures.
     */
    static List<JWK> candidates(String kid, List<JWK> keys) {
        return keys.stream().filter(k -> kid != null ? kid.equals(k.getKeyID())
                : !com.nimbusds.jose.jwk.KeyUse.ENCRYPTION.equals(k.getKeyUse())).toList();
    }

    static ECKey freshEc(String kid) {
        return freshEc(kid, Curve.P_256);
    }

    static ECKey freshEc(String kid, Curve curve) {
        try {
            return new ECKeyGenerator(curve).keyID(kid).generate();
        } catch (JOSEException e) {
            throw new IllegalStateException("cannot generate a " + curve + " key", e);
        }
    }

    static OctetKeyPair freshEd(String kid, Curve curve) {
        try {
            KeyPair pair = KeyPairGenerator.getInstance(curve.getName()).generateKeyPair();
            byte[] x = pair.getPublic().getEncoded();
            byte[] d = pair.getPrivate().getEncoded();
            return new OctetKeyPair.Builder(curve,
                    Base64URL.encode(Arrays.copyOfRange(x, edPrefix(curve, false).length, x.length)))
                    .d(Base64URL.encode(Arrays.copyOfRange(d, edPrefix(curve, true).length, d.length))).keyID(kid).build();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("cannot generate an " + curve + " key", e);
        }
    }

    static RSAKey freshRsa(String kid) {
        try {
            return new RSAKeyGenerator(2048).keyID(kid).generate();
        } catch (JOSEException e) {
            throw new IllegalStateException("cannot generate an RSA key", e);
        }
    }

    /** RS256 for an RSA key, ES256 for a P-256 key: the algorithms EXECUTION.md 5.2 names. */
    static String algorithmFor(JWK key) {
        return key instanceof ECKey ? "ES256" : "RS256";
    }

    private static JWSSigner signer(JWK key) throws JOSEException {
        if (key instanceof ECKey ec) {
            return new ECDSASigner(ec);
        }
        if (key instanceof RSAKey rsa) {
            return new RSASSASigner(rsa);
        }
        throw new IllegalArgumentException("unsupported signing key type " + key.getKeyType());
    }
}

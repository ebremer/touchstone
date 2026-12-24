package com.ebremer.touchstone.core.engine;

import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.Signature;
import java.security.SignatureException;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.PSSParameterSpec;
import java.text.ParseException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import com.ebremer.touchstone.core.engine.HttpSignatures.Undecided;
import com.fasterxml.jackson.databind.JsonNode;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.OctetKeyPair;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.util.Base64URL;

/**
 * Checks a signature with a verification method of a controlled identifier document (CID 1.0 section 2.2), whose key is
 * a {@code publicKeyJwk} or a {@code publicKeyMultibase}, under the algorithm that an HTTP message signature is made
 * with: one of RFC 9421 section 3.3, its JWS algorithms (section 3.3.7) included.
 */
final class VerificationKeys {

    /** The names of the HTTP Signature Algorithms registry, by the JWS algorithm that computes the same. */
    private static final Map<String, String> REGISTERED = Map.of("ecdsa-p256-sha256", "ES256", "ecdsa-p384-sha384", "ES384",
            "ed25519", "Ed25519", "rsa-pss-sha512", "PS512", "rsa-v1_5-sha256", "RS256");

    private VerificationKeys() {
    }

    /**
     * Whether {@code signature} is one of {@code data} by the key of {@code method}.
     *
     * @param alg the signature's {@code alg} parameter, or null: the key then says what it is for (RFC 9421 section 3.2)
     * @throws Undecided                when the harness does not know the key's kind or the algorithm
     * @throws IllegalArgumentException when the key is a kind it knows, and malformed
     */
    static boolean verifies(JsonNode method, String alg, byte[] data, byte[] signature) {
        JWK key = key(method);
        List<String> fits = algorithms(key);
        if (alg != null) {
            String named = REGISTERED.get(alg);
            if (named == null) {
                if (alg.startsWith("hmac-")) {
                    throw new IllegalArgumentException(alg + " has no public key");
                }
                throw new Undecided("the harness does not know the algorithm " + alg);
            }
            if (!fits.contains(named)) {
                throw new IllegalArgumentException("the key is not one for " + alg);
            }
            fits = List.of(named);
        }
        for (String algorithm : fits) {
            if (verify(algorithm, key, data, signature)) {
                return true;
            }
        }
        if (fits.size() > 1) {
            throw new Undecided("nothing says which RSA algorithm the signature is made with, and it is neither of RFC 9421's");
        }
        return false;
    }

    /** What a key is for: what its JWK's alg says, else what its type and curve say. Two for an RSA key that does not say. */
    private static List<String> algorithms(JWK key) {
        String said = key.getAlgorithm() == null ? null : key.getAlgorithm().getName();
        String type = switch (key) {
            case ECKey ec when Curve.P_256.equals(ec.getCurve()) -> "ES256";
            case ECKey ec when Curve.P_384.equals(ec.getCurve()) -> "ES384";
            case ECKey ec when Curve.P_521.equals(ec.getCurve()) -> "ES512";
            case OctetKeyPair okp when Curve.Ed25519.equals(okp.getCurve()) || Curve.Ed448.equals(okp.getCurve()) -> okp.getCurve().getName();
            case RSAKey rsa -> null;
            default -> throw new Undecided("the harness does not verify signatures with a key like " + key.getKeyType() + " "
                    + key.toPublicJWK().toJSONObject().get("crv"));
        };
        if (type != null) {
            if (said != null && !said.equals(type) && !said.equals("EdDSA")) {
                throw new IllegalArgumentException("the key's alg is " + said + ", and it is a key for " + type);
            }
            return List.of(type);
        }
        if (said == null) {
            return List.of("PS512", "RS256");
        }
        if (!said.matches("[RP]S(256|384|512)")) {
            throw new IllegalArgumentException("the key's alg is " + said + ", and it is an RSA key");
        }
        return List.of(said);
    }

    private static boolean verify(String algorithm, JWK key, byte[] data, byte[] bytes) {
        try {
            String hash = algorithm.substring(2);
            Signature signature;
            switch (algorithm.substring(0, 2)) {
                case "ES" -> {
                    signature = Signature.getInstance("SHA" + hash + "withECDSAinP1363Format");
                    signature.initVerify(key.toECKey().toECPublicKey());
                }
                case "RS" -> {
                    signature = Signature.getInstance("SHA" + hash + "withRSA");
                    signature.initVerify(rsa(key));
                }
                case "PS" -> {
                    signature = Signature.getInstance("RSASSA-PSS");
                    signature.setParameter(new PSSParameterSpec("SHA-" + hash, "MGF1", new MGF1ParameterSpec("SHA-" + hash),
                            Integer.parseInt(hash) / 8, 1));
                    signature.initVerify(rsa(key));
                }
                default -> {
                    OctetKeyPair okp = key.toOctetKeyPair();
                    signature = Signature.getInstance(algorithm);
                    signature.initVerify(Jwts.edPublicKey(okp.getCurve(), okp.getDecodedX()));
                }
            }
            signature.update(data);
            return signature.verify(bytes);
        } catch (SignatureException e) {
            return false; // Of the wrong length: no signature of this key.
        } catch (GeneralSecurityException | JOSEException e) {
            throw new IllegalArgumentException("not a usable key for " + algorithm + ": " + e.getMessage(), e);
        }
    }

    private static RSAPublicKey rsa(JWK key) throws JOSEException {
        return key.toRSAKey().toRSAPublicKey();
    }

    // ------------------------------------------------------------------ the key

    private static JWK key(JsonNode method) {
        if (method.path("publicKeyJwk").isObject()) {
            JsonNode jwk = method.get("publicKeyJwk");
            if (!List.of("EC", "OKP", "RSA").contains(jwk.path("kty").asText())
                    || jwk.path("crv").asText().equals("secp256k1")) {
                throw new Undecided("the harness does not know keys like " + jwk.path("kty").asText() + " " + jwk.path("crv").asText());
            }
            try {
                return JWK.parse(jwk.toString());
            } catch (ParseException e) {
                throw new IllegalArgumentException("the publicKeyJwk is no JWK: " + e.getMessage(), e);
            }
        }
        if (method.path("publicKeyMultibase").isTextual()) {
            return multikey(method.get("publicKeyMultibase").asText());
        }
        throw new Undecided("the harness does not know verification methods of the type " + method.path("type").asText("(none)"));
    }

    /** A Multikey's public key (CID 1.0 section 2.2.2): base58btc of a multicodec prefix and the key, for the three it names with a curve known here. */
    private static JWK multikey(String multibase) {
        if (!multibase.startsWith("z")) {
            throw new Undecided("the harness reads a publicKeyMultibase in base58btc only");
        }
        byte[] bytes = DidKeys.fromBase58(multibase.substring(1));
        int codec = bytes.length < 2 ? 0 : (bytes[0] & 0xFF) << 8 | bytes[1] & 0xFF;
        byte[] raw = bytes.length < 2 ? bytes : Arrays.copyOfRange(bytes, 2, bytes.length);
        return switch (codec) {
            case 0xed01 -> {
                if (raw.length != 32) {
                    throw new IllegalArgumentException("the Ed25519 key has " + raw.length + " bytes");
                }
                yield new OctetKeyPair.Builder(Curve.Ed25519, Base64URL.encode(raw)).build();
            }
            case 0x8024 -> point(Curve.P_256, 32, raw);
            case 0x8124 -> point(Curve.P_384, 48, raw);
            default -> throw new Undecided("the harness does not know the kind of key this publicKeyMultibase has");
        };
    }

    /** A compressed point (SEC 1 section 2.3.4). Both curves have a field prime that is 3 modulo 4, so a root is one power. */
    private static ECKey point(Curve curve, int size, byte[] raw) {
        if (raw.length != size + 1 || raw[0] != 2 && raw[0] != 3) {
            throw new IllegalArgumentException("not a compressed point on " + curve);
        }
        var spec = curve.toECParameterSpec().getCurve();
        BigInteger p = ((java.security.spec.ECFieldFp) spec.getField()).getP();
        BigInteger x = new BigInteger(1, Arrays.copyOfRange(raw, 1, raw.length));
        BigInteger square = x.modPow(BigInteger.valueOf(3), p).add(spec.getA().multiply(x)).add(spec.getB()).mod(p);
        BigInteger y = square.modPow(p.add(BigInteger.ONE).shiftRight(2), p);
        if (x.compareTo(p) >= 0 || !y.multiply(y).mod(p).equals(square)) {
            throw new IllegalArgumentException("no point on " + curve + " has this x");
        }
        if (y.testBit(0) != (raw[0] == 3)) {
            y = p.subtract(y);
        }
        return new ECKey.Builder(curve, ECKey.encodeCoordinate(size * 8, x), ECKey.encodeCoordinate(size * 8, y)).build();
    }
}

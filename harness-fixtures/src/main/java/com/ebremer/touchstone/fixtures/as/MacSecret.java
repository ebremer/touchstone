package com.ebremer.touchstone.fixtures.as;

import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.PublicKey;

import org.bouncycastle.util.io.pem.PemObject;
import org.bouncycastle.util.io.pem.PemWriter;

/**
 * The forms in which a verifier may hold a public key, and which a broken twin of a reference server takes for the
 * secret of a MAC when a token says HS256 (RFC 8725 section 2.1). Written apart from the harness's own code, whose
 * mistakes in a form it would otherwise share.
 */
public enum MacSecret {

    /** PEM text, a line feed after every line. */
    PEM,
    /** The DER SubjectPublicKeyInfo. */
    DER,
    /** The JWK's JSON text. */
    JWK;

    /**
     * The key in this form, or null when it does not have it.
     *
     * @param jwk the JWK's text as the verifier found it, or null when it found the key otherwise
     */
    public byte[] of(PublicKey key, String jwk) {
        return switch (this) {
            case PEM -> pem(key);
            case DER -> key.getEncoded();
            case JWK -> jwk == null ? null : jwk.getBytes(StandardCharsets.UTF_8);
        };
    }

    private static byte[] pem(PublicKey key) {
        StringWriter text = new StringWriter();
        try (PemWriter out = new PemWriter(text)) {
            out.writeObject(new PemObject("PUBLIC KEY", key.getEncoded()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return text.toString().replace("\r\n", "\n").getBytes(StandardCharsets.US_ASCII);
    }
}

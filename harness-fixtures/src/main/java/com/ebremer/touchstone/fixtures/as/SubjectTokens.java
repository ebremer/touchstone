package com.ebremer.touchstone.fixtures.as;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.PublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import javax.xml.XMLConstants;
import javax.xml.crypto.dsig.Reference;
import javax.xml.crypto.dsig.XMLSignature;
import javax.xml.crypto.dsig.XMLSignatureFactory;
import javax.xml.crypto.dsig.dom.DOMValidateContext;
import javax.xml.parsers.DocumentBuilderFactory;

import com.ebremer.touchstone.fixtures.ssi.Base58;
import com.ebremer.touchstone.fixtures.ssi.DidKey;
import com.ebremer.touchstone.fixtures.ssi.SelfIssuedJwt;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.util.Base64URL;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * How the reference authorization server validates a subject token before it issues anything
 * (core WD section 5.2.3, "validate before issuing"): the CID suite's self-issued JWTs, for
 * HTTPS and did:key subjects, the
 * OpenID Connect ID Token and the SAML 2.0 assertion, each the way its suite says. Written
 * apart from the harness's own credential code on purpose: a reference that shared the
 * harness's encoder would share its bugs, and the two would cancel out.
 */
final class SubjectTokens {

    static final String JWT = "urn:ietf:params:oauth:token-type:jwt";
    static final String ID_TOKEN = "urn:ietf:params:oauth:token-type:id_token";
    static final String SAML2 = "urn:ietf:params:oauth:token-type:saml2";
    private static final String LWS = "https://www.w3.org/ns/lws#";
    private static final String SAML = "urn:oasis:names:tc:SAML:2.0:assertion";
    private static final long SKEW = 60;
    /** Longer than any did:key of the two kinds taken here, and short enough to decode. */
    private static final int MAX_DID_KEY = 100;
    private static final ObjectMapper JSON = new ObjectMapper();

    /** A token that must not be exchanged; the message goes into {@code error_description}. */
    static final class Invalid extends Exception {
        Invalid(String message) {
            super(message);
        }
    }

    /** Who a valid subject token authenticates, and the client presenting it. */
    record Subject(String subject, String clientId) {
    }

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private final Map<String, PublicKey> samlIdps;
    /** Where documents come from instead of the network, when set; see {@link RefAuthorizationServer#dereferenceOnly}. */
    private volatile RefAuthorizationServer.Documents documents;

    /** The JWKS of each OpenID Provider met so far, when they are kept; see {@link RefAuthorizationServer#keepProviderKeys}. */
    private volatile Map<String, String> providerKeys;

    /** Whether the server shows a defect on purpose (D-0117). */
    private final Predicate<RefAuthorizationServer.Defect> broken;

    /** Whether the server does another way what the drafts leave to it (D-0172). */
    private final Predicate<RefAuthorizationServer.Choice> chose;

    SubjectTokens(Map<String, PublicKey> samlIdps, Predicate<RefAuthorizationServer.Defect> broken,
                  Predicate<RefAuthorizationServer.Choice> chose) {
        this.samlIdps = samlIdps;
        this.broken = broken;
        this.chose = chose;
    }

    /** The time by this server's clock. */
    private Instant clock() {
        return chose.test(RefAuthorizationServer.Choice.CLOCK_BEHIND) ? Instant.now().minusSeconds(RefAuthorizationServer.SECONDS_BEHIND) : Instant.now();
    }

    /** How far, in seconds, another clock may be from this server's. */
    private long leeway() {
        return chose.test(RefAuthorizationServer.Choice.CLOCK_BEHIND) ? 0 : SKEW;
    }

    void dereferenceOnly(RefAuthorizationServer.Documents documents) {
        this.documents = documents;
    }

    void keepProviderKeys() {
        this.providerKeys = new ConcurrentHashMap<>();
    }

    Subject verify(String token, String type, String audience) throws Invalid {
        try {
            return verified(token, type, audience);
        } catch (RuntimeException e) {
            // What a library makes of a malformed token is the client's error, not this server's.
            throw new Invalid("the subject token cannot be read: " + e.getMessage());
        }
    }

    private Subject verified(String token, String type, String audience) throws Invalid {
        if (chose.test(RefAuthorizationServer.Choice.ONLY_DID_KEY_SUBJECTS_AND_UNLISTED)
                && !(type.equals(JWT) && String.valueOf(claims(parse(token)).getSubject()).startsWith("did:key:"))) {
            throw new Invalid("this server takes did:key subjects only");
        }
        if (chose.test(RefAuthorizationServer.Choice.NO_JWT_CREDENTIALS) && type.equals(JWT)) {
            throw new Invalid("this server takes ID Tokens and SAML assertions only");
        }
        Subject subject = byType(token, type, audience);
        if (chose.test(RefAuthorizationServer.Choice.ONLY_HTTPS_SUBJECTS) && subject.subject().startsWith("http:")) {
            throw new Invalid("this server takes subjects with https URIs, and DIDs");
        }
        return subject;
    }

    private Subject byType(String token, String type, String audience) throws Invalid {
        return switch (type) {
            case JWT -> {
                SignedJWT jwt = parse(token);
                String sub = claims(jwt).getSubject();
                yield sub != null && sub.startsWith("did:key:") ? didKey(token, jwt, audience) : cid(jwt, audience);
            }
            case ID_TOKEN -> oidc(parse(token), audience);
            case SAML2 -> saml(token, audience);
            default -> throw new Invalid("unsupported subject_token_type " + type);
        };
    }

    /** The broken twin's "validation": read the subject and believe it. */
    Subject unverified(String token, String type) {
        try {
            if (type.equals(SAML2)) {
                Document doc = xml(token);
                Node nameId = doc.getElementsByTagNameNS(SAML, "NameID").item(0);
                return new Subject(nameId == null ? "anonymous" : nameId.getTextContent().trim(), "unknown");
            }
            String[] parts = token.split("\\.", -1);
            JsonNode claims = JSON.readTree(Base64.getUrlDecoder().decode(parts[1]));
            return new Subject(claims.path("sub").asText("anonymous"), claims.path("client_id").asText("unknown"));
        } catch (Exception e) {
            return new Subject("anonymous", "unknown");
        }
    }

    // ------------------------------------------------------------------ CID, did:key subject

    /**
     * The CID suite for a DID subject: the controlled identifier document is the DID document
     * the did:key method derives, whose one verification method is {@code did:key:z...#z...};
     * the kid must name it.
     */
    private Subject didKey(String token, SignedJWT jwt, String audience) throws Invalid {
        JWTClaimsSet c = selfIssued(jwt, audience);
        String did = c.getSubject();
        // The did:key method's value is multibase, and z says base58btc: without it the identifier is another, or none.
        if (!did.startsWith("did:key:z") || did.length() > MAX_DID_KEY) {
            throw new Invalid("the subject is not the did:key of a P-256 or an Ed25519 key");
        }
        String kid = jwt.getHeader().getKeyID();
        String method = did + "#" + did.substring("did:key:".length());
        if (kid == null || !(kid.equals(method) || (did + "#" + kid).equals(method))) {
            throw new Invalid("the kid names no verification method of the DID document " + did + " derives");
        }
        byte[] decoded;
        try {
            decoded = Base58.decode(did.substring("did:key:z".length()));
        } catch (IllegalArgumentException e) {
            throw new Invalid("the did:key is not base58btc: " + e.getMessage());
        }
        if (decoded.length == 35 && (decoded[0] & 0xff) == 0x80 && decoded[1] == 0x24) {
            ECKey key = decompressP256(Arrays.copyOfRange(decoded, 2, 35));
            verifyEs256(jwt, key, null);
        } else if (decoded.length == 34 && (decoded[0] & 0xff) == 0xed && decoded[1] == 0x01) {
            // The header says how the token is signed (RFC 7515 section 4.1.1), so one that names another
            // algorithm does not verify. EdDSA is RFC 8037's name, Ed25519 RFC 9864's.
            if (!JWSAlgorithm.Ed25519.equals(jwt.getHeader().getAlgorithm())) {
                requireAlgorithm(jwt, JWSAlgorithm.EdDSA);
            }
            SelfIssuedJwt.Parsed parsed = SelfIssuedJwt.parse(token);
            if (!SelfIssuedJwt.verifyEdDsa(parsed, DidKey.publicKeyFromDid(did))) {
                throw new Invalid("the signature does not verify with the key the did:key names");
            }
        } else {
            throw new Invalid("the did:key names neither a P-256 nor an Ed25519 key");
        }
        return new Subject(did, did);
    }

    /** SEC 1 point decompression on P-256: y from y^2 = x^3 - 3x + b, with the parity the prefix gives. */
    static ECKey decompressP256(byte[] compressed) throws Invalid {
        if (compressed.length != 33 || (compressed[0] != 2 && compressed[0] != 3)) {
            throw new Invalid("not a compressed P-256 point");
        }
        BigInteger p = new BigInteger("ffffffff00000001000000000000000000000000ffffffffffffffffffffffff", 16);
        BigInteger b = new BigInteger("5ac635d8aa3a93e7b3ebbd55769886bc651d06b0cc53b0f63bce3c3e27d2604b", 16);
        BigInteger x = new BigInteger(1, Arrays.copyOfRange(compressed, 1, 33));
        BigInteger rhs = x.pow(3).subtract(x.multiply(BigInteger.valueOf(3))).add(b).mod(p);
        BigInteger y = rhs.modPow(p.add(BigInteger.ONE).shiftRight(2), p);
        if (!y.modPow(BigInteger.TWO, p).equals(rhs)) {
            throw new Invalid("the point is not on P-256");
        }
        if (y.testBit(0) != (compressed[0] == 3)) {
            y = p.subtract(y);
        }
        return new ECKey.Builder(Curve.P_256, Base64URL.encode(unsigned(x)), Base64URL.encode(unsigned(y))).build();
    }

    private static byte[] unsigned(BigInteger n) {
        byte[] raw = n.toByteArray();
        byte[] out = new byte[32];
        int copy = Math.min(raw.length, 32);
        System.arraycopy(raw, raw.length - copy, out, 32 - copy, copy);
        return out;
    }

    // ------------------------------------------------------------------ CID

    private Subject cid(SignedJWT jwt, String audience) throws Invalid {
        JWTClaimsSet c = selfIssued(jwt, audience);
        String subject = c.getSubject();
        String kid = jwt.getHeader().getKeyID();
        if (kid == null) {
            throw new Invalid("a CID credential names its verification method in kid, and this one has none");
        }
        String methodId = kid.contains(":") ? kid : subject + "#" + kid;
        JsonNode doc = fetch(subject, "application/ld+json, application/cid+json, application/json");
        if (!subject.equals(doc.path("id").asText())) {
            throw new Invalid("the controlled identifier document at " + subject + " names another id");
        }
        JsonNode method = authenticationMethod(doc, subject, methodId);
        if (method == null) {
            throw new Invalid("the controlled identifier document names no authentication method " + methodId);
        }
        // CID 1.0 section 3.3: the method must be the subject's, and in force.
        if (!subject.equals(resolve(method.path("controller").asText(null), subject))) {
            throw new Invalid("verification method " + methodId + " is controlled by another identifier");
        }
        for (String bound : List.of("revoked", "expires")) {
            if (method.hasNonNull(bound)) {
                java.time.Instant at;
                try {
                    at = java.time.OffsetDateTime.parse(method.path(bound).asText()).toInstant();
                } catch (RuntimeException e) {
                    throw new Invalid("verification method " + methodId + " has an unreadable " + bound + " time");
                }
                if (!java.time.Instant.now().isBefore(at)) {
                    throw new Invalid("verification method " + methodId + " is " + bound + " (" + at + ")");
                }
            }
        }
        JWK key;
        String text = method.path("publicKeyJwk").toString();
        try {
            key = JWK.parse(text);
        } catch (Exception e) {
            throw new Invalid("verification method " + methodId + " carries no usable publicKeyJwk");
        }
        if (!(key instanceof ECKey ec)) {
            throw new Invalid("verification method " + methodId + " is not a P-256 key");
        }
        verifyEs256(jwt, ec, text);
        return new Subject(subject, subject);
    }

    /**
     * The method {@code id} among those the {@code authentication} relationship names (CID 1.0
     * section 3.3): embedded in it, or referenced from it and defined under
     * {@code verificationMethod} in the same document. A key listed only under
     * {@code verificationMethod}, or only for another relationship, is not one the subject
     * authenticates with, so it is not found.
     */
    private static JsonNode authenticationMethod(JsonNode doc, String subject, String id) {
        for (JsonNode entry : doc.path("authentication")) {
            JsonNode m = entry;
            if (entry.isTextual()) {
                String ref = resolve(entry.asText(), subject);
                m = null;
                for (JsonNode candidate : doc.path("verificationMethod")) {
                    if (candidate.isObject() && ref.equals(resolve(candidate.path("id").asText(null), subject))) {
                        m = candidate;
                    }
                }
            }
            if (m != null && m.isObject() && id.equals(resolve(m.path("id").asText(null), subject))) {
                return m;
            }
        }
        return null;
    }

    /** A {@code #fragment} reference resolved against the subject's document; anything else as is. */
    private static String resolve(String ref, String subject) {
        return ref != null && ref.startsWith("#") ? subject + ref : ref;
    }

    /** sub = iss = client_id, aud includes this server, exp in the future, iat present and not ahead. */
    private JWTClaimsSet selfIssued(SignedJWT jwt, String audience) throws Invalid {
        JWTClaimsSet c = claims(jwt);
        String sub = c.getSubject();
        Object clientId = c.getClaim("client_id");
        if (sub == null || !sub.equals(c.getIssuer()) || !sub.equals(clientId)) {
            throw new Invalid("sub, iss and client_id must be the same identifier");
        }
        times(c);
        if (c.getAudience() == null || !c.getAudience().contains(audience)) {
            throw new Invalid("aud does not include this authorization server");
        }
        return c;
    }

    // ------------------------------------------------------------------ OpenID Connect

    private Subject oidc(SignedJWT jwt, String audience) throws Invalid {
        JWTClaimsSet c = claims(jwt);
        String issuer = c.getIssuer();
        String subject = c.getSubject();
        if (issuer == null || subject == null) {
            throw new Invalid("an ID Token needs iss and sub");
        }
        Object azp = c.getClaim("azp");
        if (!(azp instanceof String client)) {
            throw new Invalid("the ID Token names no azp, so the client it was issued to is unknown");
        }
        // OpenID suite section 4, and OpenID Connect Core section 3.1.3.7, which section 5 has a verifier follow.
        if (!broken.test(RefAuthorizationServer.Defect.ID_TOKEN_CLIENT_NOT_IN_AUDIENCE)
                && (c.getAudience() == null || !c.getAudience().contains(client))) {
            throw new Invalid("aud does not include the client " + client + " that azp names");
        }
        times(c);
        if (c.getAudience() == null || !c.getAudience().contains(audience)) {
            throw new Invalid("aud does not include this authorization server");
        }
        JsonNode doc = fetch(subject, "application/ld+json, application/cid+json, application/json");
        // Section 5: "with an id value equal to the subject identifier".
        if (!subject.equals(doc.path("id").asText())
                && !broken.test(RefAuthorizationServer.Defect.ID_TOKEN_DOCUMENT_ID_UNCHECKED)) {
            throw new Invalid("the controlled identifier document at " + subject + " names another id");
        }
        boolean named = false;
        for (JsonNode service : doc.path("service")) {
            if (hasType(service.path("type"), "OpenIdProvider") && issuer.equals(service.path("serviceEndpoint").asText())
                    && (service.hasNonNull("id") || !chose.test(RefAuthorizationServer.Choice.SERVICES_WITHOUT_ID_IGNORED))) {
                named = true;
            }
        }
        if (!named) {
            throw new Invalid("the subject's controlled identifier document names no OpenID Provider " + issuer);
        }
        JsonNode discovery = fetch(issuer.replaceAll("/$", "") + "/.well-known/openid-configuration", "application/json");
        if (!issuer.equals(discovery.path("issuer").asText())) {
            throw new Invalid("the OpenID Provider's discovery document names another issuer");
        }
        if (chose.test(RefAuthorizationServer.Choice.PROVIDER_METADATA_CHECKED)
                && !hasType(discovery.path("id_token_signing_alg_values_supported"), "RS256")) {
            throw new Invalid("the OpenID Provider's discovery document does not list RS256");
        }
        String text = providerKeys(discovery.path("jwks_uri").asText());
        JWK key;
        try {
            key = JWKSet.parse(text).getKeyByKeyId(jwt.getHeader().getKeyID());
        } catch (java.text.ParseException e) {
            throw new Invalid("the OpenID Provider's JWKS does not parse");
        }
        if (key == null) {
            throw new Invalid("the OpenID Provider publishes no key " + jwt.getHeader().getKeyID());
        }
        if (key instanceof ECKey ec) {
            if (!macPassesForSignature(jwt, ec, jwk(text, ec.getKeyID()))) {
                verifyEc(jwt, ec);
            }
        } else if (key instanceof RSAKey rsa) {
            try {
                if (!jwt.verify(new RSASSAVerifier(rsa))) {
                    throw new Invalid("the ID Token's signature does not verify");
                }
            } catch (com.nimbusds.jose.JOSEException e) {
                throw new Invalid("the ID Token's signature cannot be checked: " + e.getMessage());
            }
        } else {
            throw new Invalid("unsupported key type " + key.getKeyType());
        }
        return new Subject(subject, client);
    }

    /** The JWKS as the provider serves it, or as it did when this server keeps it. */
    private String providerKeys(String jwksUri) throws Invalid {
        Map<String, String> kept = providerKeys;
        String keys = kept == null ? null : kept.get(jwksUri);
        if (keys == null) {
            keys = fetchText(jwksUri, "application/json");
            if (kept != null) {
                kept.put(jwksUri, keys);
            }
        }
        return keys;
    }

    /** The text of the key {@code kid} in a JWKS, without the whitespace around its members. */
    private static String jwk(String jwks, String kid) throws Invalid {
        try {
            for (JsonNode key : JSON.readTree(jwks).path("keys")) {
                if (kid.equals(key.path("kid").asText())) {
                    return key.toString();
                }
            }
        } catch (IOException e) {
            throw new Invalid("the OpenID Provider's JWKS is not JSON");
        }
        return null;
    }

    private static boolean hasType(JsonNode type, String wanted) {
        for (JsonNode t : type.isArray() ? type : List.of(type)) {
            if (t.asText().equals(wanted) || t.asText().equals(LWS + wanted)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ SAML 2.0

    private Subject saml(String token, String audience) throws Invalid {
        Document doc;
        try {
            doc = xml(token);
        } catch (Exception e) {
            throw new Invalid("the subject token is not a base64url-encoded XML document");
        }
        Element assertion = doc.getDocumentElement();
        if (!SAML.equals(assertion.getNamespaceURI()) || !"Assertion".equals(assertion.getLocalName())) {
            throw new Invalid("the subject token is not a saml:Assertion");
        }
        String issuer = text(assertion, "Issuer");
        PublicKey key = issuer == null ? null : samlIdps.get(issuer);
        if (key == null) {
            throw new Invalid("the assertion's issuer " + issuer + " is not a trusted identity provider");
        }
        Element signature = null;
        for (Node n = assertion.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element e && XMLSignature.XMLNS.equals(e.getNamespaceURI()) && "Signature".equals(e.getLocalName())) {
                signature = e;
            }
        }
        if (signature == null) {
            throw new Invalid("the assertion is not signed");
        }
        String id = assertion.getAttribute("ID");
        assertion.setIdAttribute("ID", true);
        try {
            DOMValidateContext context = new DOMValidateContext(key, signature);
            context.setProperty("org.jcp.xml.dsig.secureValidation", Boolean.TRUE);
            XMLSignature xmlSignature = XMLSignatureFactory.getInstance("DOM").unmarshalXMLSignature(context);
            List<?> references = xmlSignature.getSignedInfo().getReferences();
            // The signature must cover this assertion and nothing else, or a signed element
            // could be wrapped around an unsigned one.
            if (references.size() != 1 || !("#" + id).equals(((Reference) references.getFirst()).getURI())) {
                throw new Invalid("the signature does not reference the assertion");
            }
            if (!xmlSignature.validate(context)) {
                throw new Invalid("the assertion's signature does not verify");
            }
        } catch (Invalid e) {
            throw e;
        } catch (Exception e) {
            throw new Invalid("the assertion's signature cannot be checked: " + e.getMessage());
        }
        Element conditions = child(assertion, "Conditions");
        long now = clock().getEpochSecond();
        if (conditions == null) {
            throw new Invalid("the assertion has no Conditions");
        }
        if (instant(conditions.getAttribute("NotBefore")) > now + leeway()
                || instant(conditions.getAttribute("NotOnOrAfter")) <= now - leeway()) {
            throw new Invalid("the assertion is outside its validity period");
        }
        List<String> audiences = new ArrayList<>();
        NodeList list = conditions.getElementsByTagNameNS(SAML, "Audience");
        for (int i = 0; i < list.getLength(); i++) {
            audiences.add(list.item(i).getTextContent().trim());
        }
        if (!audiences.contains(audience)) {
            throw new Invalid("the assertion's audience does not include this authorization server");
        }
        Element subject = child(assertion, "Subject");
        String nameId = subject == null ? null : text(subject, "NameID");
        if (nameId == null || nameId.isEmpty()) {
            throw new Invalid("the assertion names no subject");
        }
        return new Subject(nameId, recipient(subject, now));
    }

    /**
     * The LWS client identifier, which a SAML token has in the Recipient of a SubjectConfirmationData (SAML
     * suite section 4). A confirmation out of its period confirms nothing any more (SAML Core section 2.4.1.2).
     */
    private String recipient(Element subject, long now) throws Invalid {
        String problem = "no SubjectConfirmationData names a Recipient, so the client the assertion was issued to is unknown";
        for (Node n = subject.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (!(n instanceof Element e) || !SAML.equals(e.getNamespaceURI()) || !"SubjectConfirmation".equals(e.getLocalName())) {
                continue;
            }
            Element data = child(e, "SubjectConfirmationData");
            String recipient = data == null ? "" : data.getAttribute("Recipient").trim();
            if (recipient.isEmpty()) {
                continue;
            }
            if ((data.hasAttribute("NotBefore") && instant(data.getAttribute("NotBefore")) > now + leeway())
                    || (data.hasAttribute("NotOnOrAfter") && instant(data.getAttribute("NotOnOrAfter")) <= now - leeway())) {
                problem = "the confirmation of the assertion's subject is outside its validity period";
                continue;
            }
            return recipient;
        }
        throw new Invalid(problem);
    }

    private static Document xml(String token) throws Exception {
        byte[] bytes;
        try {
            bytes = Base64.getUrlDecoder().decode(token);
        } catch (IllegalArgumentException e) {
            bytes = Base64.getDecoder().decode(token);
        }
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);
        f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        f.setExpandEntityReferences(false);
        f.setXIncludeAware(false);
        return f.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
    }

    private static Element child(Element parent, String localName) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element e && SAML.equals(e.getNamespaceURI()) && localName.equals(e.getLocalName())) {
                return e;
            }
        }
        return null;
    }

    private static String text(Element parent, String localName) {
        Element e = child(parent, localName);
        return e == null ? null : e.getTextContent().trim();
    }

    private static long instant(String value) throws Invalid {
        try {
            return Instant.parse(value).getEpochSecond();
        } catch (Exception e) {
            throw new Invalid("not an xsd:dateTime: " + value);
        }
    }

    // ------------------------------------------------------------------ shared

    private static SignedJWT parse(String token) throws Invalid {
        try {
            SignedJWT jwt = SignedJWT.parse(token);
            if (JWSAlgorithm.NONE.getName().equals(jwt.getHeader().getAlgorithm().getName())) {
                throw new Invalid("alg none is refused");
            }
            return jwt;
        } catch (java.text.ParseException e) {
            // An unsecured JWT (alg none) does not parse as a signed one.
            throw new Invalid("not a signed JWT: " + e.getMessage());
        }
    }

    private static JWTClaimsSet claims(SignedJWT jwt) throws Invalid {
        try {
            return jwt.getJWTClaimsSet();
        } catch (java.text.ParseException e) {
            throw new Invalid("the JWT's claims do not parse");
        }
    }

    /** exp present and in the future; iat present and not ahead of now. */
    private void times(JWTClaimsSet c) throws Invalid {
        Instant now = clock();
        if (c.getExpirationTime() == null) {
            throw new Invalid("exp is required");
        }
        if (!c.getExpirationTime().toInstant().isAfter(now.minusSeconds(leeway()))) {
            throw new Invalid("the credential has expired");
        }
        if (c.getIssueTime() == null) {
            throw new Invalid("iat is required");
        }
        if (c.getIssueTime().toInstant().isAfter(now.plusSeconds(leeway()))) {
            throw new Invalid("iat lies in the future");
        }
        if (c.getNotBeforeTime() != null && c.getNotBeforeTime().toInstant().isAfter(now.plusSeconds(leeway()))) {
            throw new Invalid("the credential is not valid yet");
        }
    }

    private static void requireAlgorithm(SignedJWT jwt, JWSAlgorithm alg) throws Invalid {
        if (!alg.equals(jwt.getHeader().getAlgorithm())) {
            throw new Invalid("the credential is signed with " + jwt.getHeader().getAlgorithm() + ", not " + alg);
        }
    }

    /**
     * The key is for ES256, whatever the token says it is signed with (RFC 8725 section 3.1).
     *
     * @param jwk the text of the JWK that gave the key, or null when none did
     */
    private void verifyEs256(SignedJWT jwt, ECKey key, String jwk) throws Invalid {
        if (macPassesForSignature(jwt, key, jwk)) {
            return;
        }
        requireAlgorithm(jwt, JWSAlgorithm.ES256);
        verifyEc(jwt, key);
    }

    /**
     * Never, but for the broken twins that ask the token how to use the key, and so take a MAC that anyone can
     * compute from the public key, in the form in which the twin holds it.
     */
    private boolean macPassesForSignature(SignedJWT jwt, ECKey key, String jwk) throws Invalid {
        MacSecret form = broken.test(RefAuthorizationServer.Defect.PUBLIC_KEY_TAKEN_AS_MAC_SECRET) ? MacSecret.PEM
                : broken.test(RefAuthorizationServer.Defect.PUBLIC_KEY_DER_TAKEN_AS_MAC_SECRET) ? MacSecret.DER
                : broken.test(RefAuthorizationServer.Defect.PUBLIC_JWK_TAKEN_AS_MAC_SECRET) ? MacSecret.JWK : null;
        if (form == null || !JWSAlgorithm.HS256.equals(jwt.getHeader().getAlgorithm())) {
            return false;
        }
        try {
            byte[] secret = form.of(key.toECPublicKey(), jwk);
            if (secret == null || !jwt.verify(new MACVerifier(secret))) {
                throw new Invalid("the MAC does not verify");
            }
        } catch (com.nimbusds.jose.JOSEException e) {
            throw new Invalid("the MAC cannot be checked: " + e.getMessage());
        }
        return true;
    }

    private static void verifyEc(SignedJWT jwt, ECKey key) throws Invalid {
        try {
            if (!jwt.verify(new ECDSAVerifier(key))) {
                throw new Invalid("the signature does not verify");
            }
        } catch (com.nimbusds.jose.JOSEException e) {
            throw new Invalid("the signature cannot be checked: " + e.getMessage());
        }
    }

    private JsonNode fetch(String url, String accept) throws Invalid {
        try {
            return JSON.readTree(fetchText(url, accept));
        } catch (Invalid e) {
            throw e;
        } catch (Exception e) {
            throw new Invalid(url + " is not JSON");
        }
    }

    private String fetchText(String url, String accept) throws Invalid {
        RefAuthorizationServer.Documents local = documents;
        if (local != null) {
            String body = local.get(url);
            if (body == null) {
                throw new Invalid(url + " is not a document this authorization server trusts");
            }
            return body;
        }
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            throw new Invalid("not a URL: " + url);
        }
        if (!"http".equals(uri.getScheme()) && !"https".equals(uri.getScheme())) {
            throw new Invalid("not an http(s) URL: " + url);
        }
        try {
            HttpResponse<String> r = http.send(HttpRequest.newBuilder(uri).header("Accept", accept)
                    .timeout(Duration.ofSeconds(10)).build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 200) {
                throw new Invalid("GET " + url + " answered " + r.statusCode());
            }
            return r.body();
        } catch (Invalid e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Invalid("interrupted");
        } catch (Exception e) {
            throw new Invalid("cannot dereference " + url + ": " + e.getMessage());
        }
    }
}

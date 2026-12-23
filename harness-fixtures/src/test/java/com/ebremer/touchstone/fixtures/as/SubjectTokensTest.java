package com.ebremer.touchstone.fixtures.as;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

import javax.xml.crypto.dsig.CanonicalizationMethod;
import javax.xml.crypto.dsig.DigestMethod;
import javax.xml.crypto.dsig.SignatureMethod;
import javax.xml.crypto.dsig.Transform;
import javax.xml.crypto.dsig.XMLSignature;
import javax.xml.crypto.dsig.XMLSignatureFactory;
import javax.xml.crypto.dsig.dom.DOMSignContext;
import javax.xml.crypto.dsig.spec.C14NMethodParameterSpec;
import javax.xml.crypto.dsig.spec.TransformParameterSpec;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import com.ebremer.touchstone.core.engine.SamlAssertions;
import com.ebremer.touchstone.fixtures.ssi.Base58;
import com.ebremer.touchstone.fixtures.ssi.DidKey;
import com.ebremer.touchstone.fixtures.ssi.SelfIssuedJwt;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.bouncycastle.crypto.signers.Ed25519Signer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/**
 * What the reference authorization server takes as a subject token, and what it refuses: each token refused
 * here differs in one thing from one that is exchanged. A refusal is always RFC 6749's JSON error.
 */
class SubjectTokensTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String STORAGE = "https://storage.example/";
    private static final String CLIENT = "https://client.example/id";
    private static final String OP = "https://op.example";
    private static final String IDP = "https://idp.example";
    private static final Map<String, String> DOCUMENTS = new ConcurrentHashMap<>();
    private static RefAuthorizationServer as;
    private static HttpClient http;
    private static ECKey opKey;
    private static KeyPair idp;

    @BeforeAll
    static void start() throws Exception {
        as = RefAuthorizationServer.start(0);
        as.addResource(STORAGE);
        as.dereferenceOnly(DOCUMENTS::get);
        http = HttpClient.newHttpClient();
        opKey = new ECKeyGenerator(Curve.P_256).keyID("op-1").generate();
        DOCUMENTS.put(OP + "/.well-known/openid-configuration", "{\"issuer\":\"" + OP + "\",\"jwks_uri\":\"" + OP + "/jwks\"}");
        DOCUMENTS.put(OP + "/jwks", "{\"keys\":[" + opKey.toPublicJWK().toJSONString() + "]}");
        KeyPairGenerator rsa = KeyPairGenerator.getInstance("RSA");
        rsa.initialize(2048);
        idp = rsa.generateKeyPair();
        as.trustSamlIdentityProvider(IDP, idp.getPublic());
    }

    @AfterAll
    static void stop() {
        as.close();
    }

    // ------------------------------------------------------------------ OpenID Connect

    /** OpenID suite section 5: "with an id value equal to the subject identifier". */
    @Test
    void anIdTokenIsRefusedWhenTheSubjectsDocumentIsAboutAnother() throws Exception {
        String agent = agent("one", null);
        issued(exchange(SubjectTokens.ID_TOKEN, idToken(agent, List.of(CLIENT, as.issuer()))));
        refused(exchange(SubjectTokens.ID_TOKEN, idToken(agent("two", agent), List.of(CLIENT, as.issuer()))), "names another id");
        refused(exchange(SubjectTokens.ID_TOKEN, idToken(agent("three", ""), List.of(CLIENT, as.issuer()))), "names another id");
    }

    /** OpenID suite section 4: "The aud claim MUST include the client identifier and any additional target audience". */
    @Test
    void anIdTokenIsRefusedWhenItsAudienceLeavesOutTheClientOrTheServer() throws Exception {
        String agent = agent("four", null);
        refused(exchange(SubjectTokens.ID_TOKEN, idToken(agent, List.of(as.issuer()))), "aud does not include the client " + CLIENT);
        refused(exchange(SubjectTokens.ID_TOKEN, idToken(agent, List.of("https://other.example/", as.issuer()))), "aud does not include the client");
        refused(exchange(SubjectTokens.ID_TOKEN, idToken(agent, List.of(CLIENT))), "aud does not include this authorization server");
    }

    /** An agent whose document names the provider, and {@code id}: its own URL when null, none when empty. */
    private static String agent(String name, String id) {
        String url = "https://id.example/" + name;
        String about = id == null ? url : id;
        DOCUMENTS.put(url, "{" + (about.isEmpty() ? "" : "\"id\":\"" + about + "\",")
                + "\"service\":[{\"type\":\"https://www.w3.org/ns/lws#OpenIdProvider\",\"serviceEndpoint\":\"" + OP + "\"}]}");
        return url;
    }

    private static String idToken(String subject, List<String> audience) throws Exception {
        Instant now = Instant.now();
        return signed(opKey, new JWTClaimsSet.Builder().issuer(OP).subject(subject).audience(audience).claim("azp", CLIENT)
                .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(300))).build());
    }

    private static String signed(ECKey key, JWTClaimsSet claims) throws Exception {
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES256).type(JOSEObjectType.JWT).keyID(key.getKeyID())
                .build(), claims);
        jwt.sign(new ECDSASigner(key));
        return jwt.serialize();
    }

    // ------------------------------------------------------------------ did:key

    @Test
    void anEd25519CredentialNamesTheAlgorithmItIsSignedWith() throws Exception {
        DidKey key = DidKey.generate();
        String kid = key.verificationMethodId();
        issued(exchange(SubjectTokens.JWT, SelfIssuedJwt.signEdDsa(kid, selfIssued(key.did()), key.privateKey())));
        issued(exchange(SubjectTokens.JWT, ed25519("EdDSA", kid, key)));
        issued(exchange(SubjectTokens.JWT, ed25519("Ed25519", kid, key)));
        refused(exchange(SubjectTokens.JWT, ed25519("RS256", kid, key)), "signed with RS256");
        refused(exchange(SubjectTokens.JWT, ed25519("ES256", kid, key)), "signed with ES256");
    }

    /** Without its z, the identifier's value names no base, so it is not the did:key of any key. */
    @Test
    void aDidKeyIsMultibase() throws Exception {
        ECKey key = new ECKeyGenerator(Curve.P_256).generate();
        byte[] x = key.getX().decode();
        byte[] multicodec = new byte[35];
        multicodec[0] = (byte) 0x80;
        multicodec[1] = 0x24;
        multicodec[2] = (byte) (key.getY().decode()[31] & 1 | 2);
        System.arraycopy(x, 0, multicodec, 3, 32);
        String value = Base58.encode(multicodec);
        issued(exchange(SubjectTokens.JWT, p256("did:key:z" + value, key)));
        for (String did : List.of("did:key:" + value, "did:key:m" + value, "did:key:", "did:key:z", "did:key:z0OIl",
                "did:key:z" + value.substring(4), "did:key:z" + "2".repeat(5_000))) {
            refused(exchange(SubjectTokens.JWT, p256(did, key)), "did:key");
        }
    }

    /** The CID suite's validation, for a did:key and for an HTTPS subject: each credential refused has one fault. */
    @Test
    void aSelfIssuedCredentialIsRefusedForAnyOneFault() throws Exception {
        DidKey ed = DidKey.generate();
        String foreign = DidKey.generate().verificationMethodId();
        issued(exchange(SubjectTokens.JWT, SelfIssuedJwt.signEdDsa(ed.verificationMethodId(), selfIssued(ed.did()), ed.privateKey())));
        refused(exchange(SubjectTokens.JWT, SelfIssuedJwt.unsecured(ed.verificationMethodId(), selfIssued(ed.did()))), "");
        refused(exchange(SubjectTokens.JWT, SelfIssuedJwt.signEdDsa(ed.verificationMethodId(), selfIssued(ed.did()),
                DidKey.generate().privateKey())), "does not verify");
        refused(exchange(SubjectTokens.JWT, SelfIssuedJwt.signEdDsa(foreign, selfIssued(ed.did()), ed.privateKey())), "names no verification method");
        for (var fault : FAULTS.entrySet()) {
            refused(exchange(SubjectTokens.JWT, SelfIssuedJwt.signEdDsa(ed.verificationMethodId(), fault.getKey().apply(selfIssued(ed.did())),
                    ed.privateKey())), fault.getValue());
        }

        String agent = "https://id.example/self";
        ECKey key = new ECKeyGenerator(Curve.P_256).keyID(agent + "#key").generate();
        DOCUMENTS.put(agent, "{\"id\":\"" + agent + "\",\"authentication\":[{\"id\":\"" + agent + "#key\",\"type\":\"JsonWebKey\",\"controller\":\""
                + agent + "\",\"publicKeyJwk\":" + key.toPublicJWK().toJSONString() + "}]}");
        issued(exchange(SubjectTokens.JWT, signed(key, JWTClaimsSet.parse(selfIssued(agent)))));
        refused(exchange(SubjectTokens.JWT, SelfIssuedJwt.unsecured(agent + "#key", selfIssued(agent))), "");
        refused(exchange(SubjectTokens.JWT, signed(new ECKeyGenerator(Curve.P_256).keyID(agent + "#key").generate(),
                JWTClaimsSet.parse(selfIssued(agent)))), "verif");
        refused(exchange(SubjectTokens.JWT, signed(new ECKey.Builder(key).keyID(agent + "#other").build(), JWTClaimsSet.parse(selfIssued(agent)))),
                "names no authentication method");
        for (var fault : FAULTS.entrySet()) {
            refused(exchange(SubjectTokens.JWT, signed(key, JWTClaimsSet.parse(fault.getKey().apply(selfIssued(agent))))), fault.getValue());
        }
    }

    /** One fault each in a self-issued credential's claims, and what is said of it. */
    private static final Map<UnaryOperator<String>, String> FAULTS = Map.of(
            claims -> claims.replaceFirst("\"iss\":\"[^\"]*\"", "\"iss\":\"https://someone-else.example/\""), "iss",
            claims -> claims.replaceFirst("\"client_id\":\"[^\"]*\"", "\"client_id\":\"https://someone-else.example/\""), "client_id",
            claims -> claims.replaceFirst("\"aud\":\\[[^]]*]", "\"aud\":[\"https://not-the-as.example/\"]"), "aud",
            claims -> claims.replaceFirst("\"exp\":\\d+", "\"exp\":" + (Instant.now().getEpochSecond() - 3_600)), "exp");

    @Test
    void aDidKeyGivesBackTheKeyItWasMadeFrom() {
        DidKey key = DidKey.generate();
        assertThat(DidKey.publicKeyFromDid(key.did()).getEncoded()).isEqualTo(key.publicKey().getEncoded());
    }

    private static String p256(String did, ECKey key) throws Exception {
        JWTClaimsSet claims = JWTClaimsSet.parse(selfIssued(did));
        return signed(new ECKey.Builder(key).keyID(did + "#" + did.substring("did:key:".length())).build(), claims);
    }

    private static String selfIssued(String did) {
        long now = Instant.now().getEpochSecond();
        return "{\"sub\":\"" + did + "\",\"iss\":\"" + did + "\",\"client_id\":\"" + did + "\",\"aud\":[\"" + as.issuer()
                + "\"],\"iat\":" + now + ",\"exp\":" + (now + 300) + "}";
    }

    private static String ed25519(String alg, String kid, DidKey key) {
        Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
        String input = b64.encodeToString(("{\"alg\":\"" + alg + "\",\"kid\":\"" + kid + "\"}").getBytes(StandardCharsets.UTF_8))
                + "." + b64.encodeToString(selfIssued(key.did()).getBytes(StandardCharsets.UTF_8));
        Ed25519Signer signer = new Ed25519Signer();
        signer.init(true, key.privateKey());
        byte[] bytes = input.getBytes(StandardCharsets.US_ASCII);
        signer.update(bytes, 0, bytes.length);
        return input + "." + b64.encodeToString(signer.generateSignature());
    }

    // ------------------------------------------------------------------ SAML 2.0

    /** SAML suite section 4: the Recipient is the LWS client identifier, which every credential needs. */
    @Test
    void anAssertionNamesItsClientInAConfirmationStillInForce() throws Exception {
        String agent = "https://id.example/five";
        issued(exchange(SubjectTokens.SAML2, assertion(agent, data -> { })));
        issued(exchange(SubjectTokens.SAML2, assertion(agent, data -> data.removeAttribute("NotOnOrAfter"))));
        refused(exchange(SubjectTokens.SAML2, assertion(agent, data -> data.removeAttribute("Recipient"))), "names a Recipient");
        refused(exchange(SubjectTokens.SAML2, assertion(agent, data -> data.getParentNode().removeChild(data))), "names a Recipient");
        refused(exchange(SubjectTokens.SAML2, assertion(agent, data -> data.setAttribute("NotOnOrAfter",
                Instant.now().minusSeconds(600).toString()))), "outside its validity period");
        refused(exchange(SubjectTokens.SAML2, assertion(agent, data -> data.setAttribute("NotBefore",
                Instant.now().plusSeconds(600).toString()))), "outside its validity period");
        refused(exchange(SubjectTokens.SAML2, assertion(agent, data -> data.setAttribute("NotOnOrAfter", "tomorrow"))),
                "not an xsd:dateTime");
    }

    /** An assertion of the identity provider's, its SubjectConfirmationData changed before it is signed. */
    private static String assertion(String subject, Consumer<Element> change) throws Exception {
        Instant now = Instant.now();
        String valid = SamlAssertions.issue(IDP, subject, CLIENT, List.of(CLIENT, as.issuer()), now.minusSeconds(60),
                now.plusSeconds(300), idp.getPrivate(), idp.getPublic());
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);
        Document doc = f.newDocumentBuilder().parse(new ByteArrayInputStream(Base64.getUrlDecoder().decode(valid)));
        Element assertion = doc.getDocumentElement();
        Element old = (Element) doc.getElementsByTagNameNS(XMLSignature.XMLNS, "Signature").item(0);
        org.w3c.dom.Node after = old.getNextSibling();
        assertion.removeChild(old);
        change.accept((Element) doc.getElementsByTagNameNS("*", "SubjectConfirmationData").item(0));

        assertion.setIdAttribute("ID", true);
        XMLSignatureFactory fac = XMLSignatureFactory.getInstance("DOM");
        var reference = fac.newReference("#" + assertion.getAttribute("ID"), fac.newDigestMethod(DigestMethod.SHA256, null),
                List.of(fac.newTransform(Transform.ENVELOPED, (TransformParameterSpec) null),
                        fac.newTransform(CanonicalizationMethod.EXCLUSIVE, (TransformParameterSpec) null)), null, null);
        fac.newXMLSignature(fac.newSignedInfo(
                fac.newCanonicalizationMethod(CanonicalizationMethod.EXCLUSIVE, (C14NMethodParameterSpec) null),
                fac.newSignatureMethod(SignatureMethod.RSA_SHA256, null), List.of(reference)), null)
                .sign(new DOMSignContext(idp.getPrivate(), assertion, after));
        Transformer t = TransformerFactory.newInstance().newTransformer();
        t.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
        StringWriter out = new StringWriter();
        t.transform(new DOMSource(doc), new StreamResult(out));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(out.toString().getBytes(StandardCharsets.UTF_8));
    }

    // ------------------------------------------------------------------ malformed requests

    /** RFC 6749 section 5.2: a JSON error, whatever the request is made of; never a 500. */
    @Test
    void aMalformedTokenRequestGetsAJsonError() throws Exception {
        String grant = "grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Atoken-exchange";
        refused(post(grant + "&subject_token=%zz"), "not a form");
        refused(post(grant + "&subject_token=%"), "not a form");
        refused(post(grant + "&%zz=1"), "not a form");
        for (String type : List.of(SubjectTokens.JWT, SubjectTokens.ID_TOKEN, SubjectTokens.SAML2, "urn:x")) {
            for (String token : List.of("x", "..", "a.b.c", "e30.e30.", "e30.e30.e30", "eyJhbGciOiJFUzI1NiJ9.e30.AA", "PGEvPg", "\u0000", "é")) {
                refused(exchange(type, token), "");
            }
        }
        // Claims of the wrong kind, signed or not.
        for (String claims : List.of("[]", "null", "{\"sub\":1}", "{\"sub\":\"did:key:\",\"aud\":{}}",
                "{\"sub\":\"https://id.example/one\",\"iss\":\"https://id.example/one\",\"client_id\":\"https://id.example/one\",\"exp\":\"x\"}")) {
            DidKey key = DidKey.generate();
            refused(exchange(SubjectTokens.JWT, SelfIssuedJwt.signEdDsa(key.verificationMethodId(), claims, key.privateKey())), "");
        }
    }

    private static HttpResponse<String> exchange(String type, String token) throws Exception {
        return post("grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Atoken-exchange&resource="
                + URLEncoder.encode(STORAGE, StandardCharsets.UTF_8) + "&subject_token_type="
                + URLEncoder.encode(type, StandardCharsets.UTF_8) + "&subject_token=" + URLEncoder.encode(token, StandardCharsets.UTF_8));
    }

    private static HttpResponse<String> post(String form) throws Exception {
        URI endpoint = as.tokenEndpoint();
        return http.send(HttpRequest.newBuilder(endpoint).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static void issued(HttpResponse<String> r) throws Exception {
        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        SignedJWT token = SignedJWT.parse(JSON.readTree(r.body()).path("access_token").asText());
        assertThat(token.getJWTClaimsSet().getStringClaim("client_id")).isNotBlank();
    }

    private static void refused(HttpResponse<String> r, String because) throws Exception {
        assertThat(r.statusCode()).as(r.body()).isEqualTo(400);
        assertThat(r.headers().firstValue("Content-Type")).hasValue("application/json");
        JsonNode body = JSON.readTree(r.body());
        assertThat(body.path("error").asText()).isEqualTo("invalid_request");
        assertThat(body.path("error_description").asText()).contains(because);
    }
}

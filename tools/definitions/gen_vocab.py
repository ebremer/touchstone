"""Checks 5 of definitions/README.md, "Validating": the vocabulary.

Generates definitions/lws10/vocab.yamlld, the RDFS definition of every lwst: term, from the
table below, and asserts it covers exactly the lwst: terms of context.jsonld: no term
undefined, and no definition without a term. vocab.yamlld is generated, so edit the table,
not the file.

    python gen_vocab.py           regenerate vocab.yamlld
    python gen_vocab.py --check   fail if vocab.yamlld is not what the table generates
"""
import json
import sys
import textwrap

from _paths import LWS10

CTX = LWS10 / "context.jsonld"
OUT = LWS10 / "vocab.yamlld"

C, P, I = "rdfs:Class", "rdf:Property", "individual"

# (term, kind, class-of-individual, label, comment, domain, range)
V = [
    # ---- classes
    ("ValidationTest", C, None, "Validation test", "A test whose steps exercise behaviour the specification requires and assert the responses a conforming server gives.", None, None),
    ("NegativeTest", C, None, "Negative test", "A test whose point is a refusal: at least one step expects a 4xx response, and the test also checks that the refused request had no effect.", None, None),
    ("ObservationTest", C, None, "Observation test", "A client rule (format 0.8.0, OBSERVATION.md): it judges the exchanges an LWS client sends to a client session. Every exchange its observe condition selects is a trial, and a trial passes when its expect condition holds.", None, None),
    ("Task", C, None, "Task", "Something a developer is asked to do with their client during a client session, so that a rule needing intent or a fault can be tried.", None, None),
    ("ExchangeCondition", C, None, "Exchange condition", "A condition on one recorded exchange of a client session: on the request the client sent, the status the session answered, and the recorder's annotations. Every term present must hold.", None, None),
    ("Polling", C, None, "Polling", "How long and how often a step is re-sent while its expectations do not yet hold (EXECUTION.md section 4.4). Only the attempt that is judged leaves captures and cleanup behind.", None, None),
    ("Step", C, None, "Step", "One HTTP exchange of a test: a request, the expectations on its response, and the variables it captures. Steps run in order; a test fails at its first failing step.", None, None),
    ("Request", C, None, "Request", "What the harness sends in a step.", None, None),
    ("ResponseExpectation", C, None, "Response expectation", "What the harness checks in the response to a step's request. Every expectation present must hold.", None, None),
    ("LinkExpectation", C, None, "Link expectation", "A condition on the Link header field (RFC 8288) of a response, or a Link value to send in a request.", None, None),
    ("HeaderExpectation", C, None, "Header expectation", "A condition on one header field of a response, or a header to send in a request.", None, None),
    ("ChallengeExpectation", C, None, "Challenge expectation", "A condition on the WWW-Authenticate header field, parsed into challenges per RFC 9110 section 11.6.1.", None, None),
    ("ParameterExpectation", C, None, "Parameter expectation", "A condition on one auth-param of a challenge. Parameter names compare case-insensitively.", None, None),
    ("JsonExpectation", C, None, "JSON expectation", "A condition on the value a JSON Pointer (RFC 6901) selects in a JSON response body, a JWT header or a JWT claims set.", None, None),
    ("JwtExpectation", C, None, "JWT expectation", "Conditions on a JWT captured earlier: its signature verifies against a JWKS and its header and claims satisfy JSON expectations.", None, None),
    ("LocationExpectation", C, None, "Location expectation", "The response carries a Location header; its value, resolved against the request URL, is captured.", None, None),
    ("Prerequisites", C, None, "Prerequisites", "The state a test needs before its first step: resources the engine creates, as alice, and the access it grants on them. A failure to establish it is setup, not a finding: the outcome is cantTell, or inapplicable for access the target cannot grant.", None, None),
    ("PrerequisiteResource", C, None, "Prerequisite resource", "A container or data resource the engine creates inside ${test.container}, or inside an earlier entry, before the test runs. The server chooses its URI; the entry's container or dataResource names the variable bound to it.", None, None),
    ("ResourceAuthorization", C, None, "Resource authorization", "Access the engine grants on a prerequisite resource through the storage's access grant service, by LWS action. alice, who creates the resource, needs no grant.", None, None),
    ("ConnegExpectation", C, None, "Content-negotiation expectation", "Refetching the same URL once per listed media type yields responses with byte-identical bodies whose Content-Type echoes the type requested.", None, None),
    ("IdentityRegistry", C, None, "Identity registry", "The document listing every identity tests may name.", None, None),
    ("Identity", C, None, "Identity", "An abstract agent and the credential the harness produces for it. Tests name identities, never credentials.", None, None),
    ("Level", C, None, "Requirement level", "The BCP 14 strength of what a test asserts. A test has exactly one level.", None, None),
    ("Trait", C, None, "Trait", "A facet of what a test exercises, used to select and group tests.", None, None),
    ("Capability", C, None, "Capability", "Something the harness or the target deployment must provide that the server under test cannot reveal about itself. A test requiring a capability the target lacks is inapplicable.", None, None),
    ("IdentityKind", C, None, "Identity kind", "How an identity's credential is used.", None, None),
    ("Fault", C, None, "Credential fault", "The single defect that distinguishes a fault identity from its basis identity.", None, None),

    # ---- levels
    ("MUST", I, "Level", "MUST", "Failing the test means the server does not conform.", None, None),
    ("SHOULD", I, "Level", "SHOULD", "Failing the test is reported as advisory; it does not decide conformance.", None, None),
    ("MAY", I, "Level", "MAY", "An optional behaviour; failing the test is reported as advisory.", None, None),

    # ---- traits
    ("Get", I, "Trait", "GET", "Uses the GET method.", None, None),
    ("Head", I, "Trait", "HEAD", "Uses the HEAD method.", None, None),
    ("Post", I, "Trait", "POST", "Uses the POST method.", None, None),
    ("Put", I, "Trait", "PUT", "Uses the PUT method.", None, None),
    ("Patch", I, "Trait", "PATCH", "Uses the PATCH method.", None, None),
    ("Delete", I, "Trait", "DELETE", "Uses the DELETE method.", None, None),
    ("Container", I, "Trait", "Container", "Exercises containers.", None, None),
    ("DataResource", I, "Trait", "Data resource", "Exercises data resources.", None, None),
    ("Linkset", I, "Trait", "Linkset", "Exercises linkset resources.", None, None),
    ("StorageDescription", I, "Trait", "Storage description", "Exercises the storage description resource.", None, None),
    ("Discovery", I, "Trait", "Discovery", "Exercises discovery through links, challenges or metadata.", None, None),
    ("Authn", I, "Trait", "Authentication", "Exercises authentication.", None, None),
    ("Authz", I, "Trait", "Authorization", "Exercises authorization decisions.", None, None),
    ("Public", I, "Trait", "Public", "Exercises resources readable without credentials.", None, None),
    ("Private", I, "Trait", "Private", "Exercises resources that require credentials.", None, None),
    ("Conditional", I, "Trait", "Conditional requests", "Exercises entity tags and preconditions.", None, None),
    ("Conneg", I, "Trait", "Content negotiation", "Exercises content negotiation.", None, None),
    ("Range", I, "Trait", "Range requests", "Exercises byte-range requests.", None, None),
    ("TokenExchange", I, "Trait", "Token exchange", "Exercises the authorization server's RFC 8693 token exchange.", None, None),
    ("AccessGrants", I, "Trait", "Access requests and grants", "Exercises access requests and grants.", None, None),
    ("Notifications", I, "Trait", "Notifications", "Exercises notifications.", None, None),

    # ---- capabilities
    ("Authentication", I, "Capability", "Authentication enforced", "The target storage enforces authentication on the run root: an anonymous request is challenged, and alice and bob are distinct authenticated agents.", None, None),
    ("HarnessIssuedTokens", I, "Capability", "Harness-issued access tokens", "The storage trusts an authorization server whose signing key the harness holds, so the harness can mint otherwise-valid access tokens with one chosen defect.", None, None),
    ("ReachableFixtures", I, "Capability", "Reachable fixtures", "The target can reach the harness fixture host at ${fixtures.baseUrl} (identity documents, OpenID Provider, JWKS, and since format 0.4.0 the per-test inbox ${test.inbox} that notification deliveries are POSTed to).", None, None),
    ("SamlTrust", I, "Capability", "SAML trust", "The target's authorization server trusts the harness SAML identity provider's signing certificate.", None, None),

    # ---- identity kinds
    ("NoCredential", I, "IdentityKind", "No credential", "Requests carry no Authorization header.", None, None),
    ("StorageAccessToken", I, "IdentityKind", "Storage access token", "Requests made as this identity carry Authorization: Bearer with an access token for the storage.", None, None),
    ("SubjectCredential", I, "IdentityKind", "Subject credential", "The identity's credential is a subject_token presented at the token endpoint; it is never sent as a storage access token.", None, None),

    # ---- faults
    ("SignatureCorrupted", I, "Fault", "Signature corrupted", "The signature no longer verifies: the last byte of a JWS signature is flipped, or a signed SAML element is altered after signing. Header and claims are unchanged.", None, None),
    ("AlgNone", I, "Fault", "Unsigned (alg none)", "The JWS header alg is \"none\" and the signature part is empty. Claims are unchanged.", None, None),
    ("UnknownKeyId", I, "Fault", "Unknown key", "Signed by a key the verifier cannot find: a fresh key whose kid is \"touchstone-unknown-kid\", which appears in no published JWKS or controlled identifier document.", None, None),
    ("Expired", I, "Fault", "Expired", "iat is now minus 3900 s and exp is now minus 3600 s (SAML: NotOnOrAfter an hour past); validly signed.", None, None),
    ("NotYetValid", I, "Fault", "Not yet valid", "nbf is now plus 3600 s; validly signed.", None, None),
    ("IssuedInFuture", I, "Fault", "Issued in the future", "iat is now plus 3600 s and exp now plus 3900 s; validly signed.", None, None),
    ("WrongAudience", I, "Fault", "Wrong audience", "aud is [\"https://not-this-storage.invalid/\"]; validly signed.", None, None),
    ("MultipleAudiences", I, "Fault", "Multiple audiences", "aud is [the storage realm, \"https://another-storage.invalid/\"]; validly signed.", None, None),
    ("WrongIssuer", I, "Fault", "Wrong issuer", "iss is \"https://untrusted-issuer.invalid/\"; signed by the key the storage trusts.", None, None),
    ("AudienceExcludesAuthorizationServer", I, "Fault", "Audience excludes the authorization server", "aud is [\"https://not-the-authorization-server.invalid/\"]; validly signed.", None, None),
    ("ClientIdMismatch", I, "Fault", "client_id mismatch", "client_id is \"https://other-client.invalid/\" while sub and iss are unchanged; validly signed.", None, None),
    ("MissingExpiration", I, "Fault", "Missing exp", "The exp claim is removed; validly signed.", None, None),
    ("MissingIssuedAt", I, "Fault", "Missing iat", "The iat claim is removed; validly signed.", None, None),
    ("MissingAuthorizedParty", I, "Fault", "Missing azp", "The azp claim is removed; validly signed.", None, None),
    ("UntrustedIssuer", I, "Fault", "Untrusted OpenID Provider", "Issued and validly signed by a second harness OpenID Provider at ${fixtures.baseUrl}rogue-op, which publishes discovery and JWKS but is not named in the subject's controlled identifier document.", None, None),
    ("Unsigned", I, "Fault", "Unsigned assertion", "The SAML assertion carries no ds:Signature.", None, None),
    ("HmacWithPublicKey", I, "Fault", "MAC keyed with the public key", "The JWS header alg is \"HS256\", and the signature part is an HMAC with SHA-256 whose key is the octets of the signer's public key as PEM (EXECUTION.md section 5.3), which anyone can compute. The rest of the header and the claims are unchanged. For a JWT credential (format 0.23.0) or an access token (format 0.25.0).", None, None),
    ("HmacWithPublicKeyDer", I, "Fault", "MAC keyed with the public key, DER", "As HmacWithPublicKey, but the MAC's key is the octets that the PEM text encodes, the DER SubjectPublicKeyInfo (format 0.25.0).", None, None),
    ("HmacWithPublicKeyJwk", I, "Fault", "MAC keyed with the public key, JWK", "As HmacWithPublicKey, but the MAC's key is the JSON text of the JWK in the document that publishes the key, without whitespace. Not for a did:key subject, whose key no document gives as a JWK (format 0.25.0).", None, None),

    # ---- manifest and test properties
    ("specification", P, None, "specification", "A dated specification snapshot the manifest's tests were checked against.", "mf:Manifest", "rdfs:Resource"),
    ("identities", P, None, "identities", "An identity in the registry.", "lwst:IdentityRegistry", "lwst:Identity"),
    ("level", P, None, "level", "The test's requirement level.", "mf:ManifestEntry", "lwst:Level"),
    ("traits", P, None, "traits", "A facet the test exercises.", "mf:ManifestEntry", "lwst:Trait"),
    ("requires", P, None, "requires", "A capability the test (or identity) needs; absent on the target, the test is inapplicable.", None, "lwst:Capability"),
    ("as", P, None, "as", "Name of the identity whose credential authorizes the step's request (on a test, the default for its steps). Unset means alice.", None, "xsd:string"),
    ("steps", P, None, "steps", "The test's ordered steps.", "mf:ManifestEntry", "lwst:Step"),
    ("precondition", P, None, "precondition", "When true, a failing expectation in this step makes the test inapplicable instead of failed, and no later step runs.", "lwst:Step", "xsd:boolean"),
    ("poll", P, None, "poll", "Re-send the step until its expectations hold or the time runs out, then judge the last attempt (format 0.4.0).", "lwst:Step", "lwst:Polling"),
    ("within", P, None, "within", "Seconds, from the first attempt, after which a polled step is judged on its last attempt; at most 120.", "lwst:Polling", "xsd:integer"),
    ("every", P, None, "every", "Seconds to wait between attempts of a polled step; at least 1 and at most within.", "lwst:Polling", "xsd:integer"),
    ("otherwise", P, None, "otherwise", "What a test is when the time of a polled step runs out, instead of failed: cantTell, where no specification says how long the server may take (format 0.28.0).", "lwst:Polling", None),
    ("pages", P, None, "pages", "Read the step's paged result whole: follow rel=next with GET, up to this many pages in all, and let the json expectations read the first page with the items of every page (format 0.13.0, EXECUTION.md section 4.6). From 2 to 20.", "lwst:Step", "xsd:integer"),
    ("request", P, None, "request", "The request a step sends. Directly on a test, with response, it is shorthand for a test of exactly one step.", None, "lwst:Request"),
    ("response", P, None, "response", "The expectations on the step's response. Directly on a test, with request, it is shorthand for a test of exactly one step.", None, "lwst:ResponseExpectation"),
    ("prereqs", P, None, "prereqs", "The state the test needs before its first step; the engine establishes it (EXECUTION.md section 4.3).", "mf:ManifestEntry", "lwst:Prerequisites"),
    ("hierarchy", P, None, "hierarchy", "The resources to create, in order; an entry is created before any entry inside it.", "lwst:Prerequisites", "lwst:PrerequisiteResource"),
    ("advertises", P, None, "advertises", "The services and capabilities the storage description must advertise for the test to apply, each by its type and optionally one more member's value (since 0.20.0). The engine checks it before any resource is created; when the description does not advertise one, the test is inapplicable.", "lwst:Prerequisites", "rdf:JSON"),
    ("container", P, None, "container", "Creates a container and binds the variable this names to the URI the server assigns.", "lwst:PrerequisiteResource", "xsd:string"),
    ("dataResource", P, None, "dataResource", "Creates a data resource with the entry's content and binds the variable this names to the URI the server assigns.", "lwst:PrerequisiteResource", "xsd:string"),
    ("in", P, None, "in", "The variable of an earlier container entry to create this resource in. Unset means ${test.container}.", "lwst:PrerequisiteResource", "xsd:string"),
    ("authorization", P, None, "authorization", "Access to grant on the resource once it exists.", "lwst:PrerequisiteResource", "lwst:ResourceAuthorization"),
    ("read", P, None, "read", "An identity granted the read action (GET, HEAD). anonymous means the public: the assignee is foaf:Agent.", "lwst:ResourceAuthorization", "xsd:string"),
    ("modify", P, None, "modify", "An identity granted the modify action (PUT, PATCH). anonymous means the public.", "lwst:ResourceAuthorization", "xsd:string"),
    ("create", P, None, "create", "An identity granted the create action (POST into a container). anonymous means the public.", "lwst:ResourceAuthorization", "xsd:string"),
    ("delete", P, None, "delete", "An identity granted the delete action (DELETE). anonymous means the public.", "lwst:ResourceAuthorization", "xsd:string"),

    # ---- request properties
    ("method", P, None, "method", "The HTTP method, in upper case: the one a request sends, or, in an exchange condition, one the request used (several values mean any of them).", None, "xsd:string"),
    ("url", P, None, "url", "Template for the target URL; a relative reference is resolved against ${target.baseUrl}.", "lwst:Request", "xsd:string"),
    ("contentType", P, None, "contentType", "On a request or a prerequisite, the Content-Type to send, a template. On a response, the media type expected: type/subtype compared case-insensitively, parameters ignored; it may be a media variable such as ${media.lws}, whose essence is expected (format 0.18.0).", None, "xsd:string"),
    ("accept", P, None, "accept", "The Accept header value to send, a template, so it may name a media variable such as ${media.lws} (format 0.18.0).", "lwst:Request", "xsd:string"),
    ("ifMatch", P, None, "ifMatch", "If-Match value to send, a template; the literal current means HEAD the URL first, as the same identity, and send the ETag it returns (no If-Match if it returns none).", "lwst:Request", "xsd:string"),
    ("linkHeaders", P, None, "linkHeaders", "A Link value to send, or a condition on the response's Link values.", None, "lwst:LinkExpectation"),
    ("rel", P, None, "rel", "A link relation type: a registered name compared case-insensitively, or an extension relation URI compared exactly.", "lwst:LinkExpectation", "xsd:string"),
    ("href", P, None, "href", "Template for a link target, compared after resolving both sides against the request URL.", "lwst:LinkExpectation", "xsd:string"),
    ("mediaType", P, None, "mediaType", "The expected (or sent) type target attribute of a link.", "lwst:LinkExpectation", "xsd:string"),
    ("otherHeaders", P, None, "otherHeaders", "A header to send, or a condition on one response header.", None, "lwst:HeaderExpectation"),
    ("headerName", P, None, "headerName", "The header field name, compared case-insensitively.", "lwst:HeaderExpectation", "xsd:string"),
    ("headerValue", P, None, "headerValue", "Template for the value to send, or the exact expected value of some field line.", "lwst:HeaderExpectation", "xsd:string"),
    ("differsFrom", P, None, "differsFrom", "Template; the header must be present and no field line may equal this value.", "lwst:HeaderExpectation", "xsd:string"),
    ("body", P, None, "body", "Template for a body sent as UTF-8 text: a request's, or a prerequisite data resource's content.", None, "xsd:string"),
    ("bodyURL", P, None, "bodyURL", "A fixture file, relative to the definition document: the bytes to send, or the bytes the response body must equal exactly.", None, "rdfs:Resource"),
    ("bodyJSON", P, None, "bodyJSON", "A JSON value sent as a body (a request's, or a prerequisite data resource's content); string members are templates. Content-Type defaults to application/json.", None, "rdf:JSON"),
    ("bodyForm", P, None, "bodyForm", "A JSON object of string templates sent as application/x-www-form-urlencoded; members appear in document order.", "lwst:Request", "rdf:JSON"),

    # ---- response properties
    ("statusCode", P, None, "statusCode", "An acceptable status: an integer, or a class string such as \"4xx\". Several values mean any of them. In an exchange condition, the status the session answered.", None, "rdfs:Literal"),
    ("location", P, None, "location", "The response must carry Location.", "lwst:ResponseExpectation", "lwst:LocationExpectation"),
    ("authenticationChallenge", P, None, "authenticationChallenge", "Some challenge in WWW-Authenticate must satisfy this expectation.", "lwst:ResponseExpectation", "lwst:ChallengeExpectation"),
    ("wwwAuthenticate", P, None, "wwwAuthenticate", "The challenge's auth-scheme, compared case-insensitively (lws-test-suite's term).", "lwst:ChallengeExpectation", "xsd:string"),
    ("asUri", P, None, "asUri", "The challenge's as_uri auth-param: a template it must equal exactly, or a parameter expectation (present, matches, capture).", "lwst:ChallengeExpectation", None),
    ("realm", P, None, "realm", "The challenge's realm auth-param: a template it must equal exactly, or a parameter expectation (present, matches, capture).", "lwst:ChallengeExpectation", None),
    ("params", P, None, "params", "A condition on one of the challenge's auth-params.", "lwst:ChallengeExpectation", "lwst:ParameterExpectation"),
    ("paramName", P, None, "paramName", "The auth-param name.", "lwst:ParameterExpectation", "xsd:string"),
    ("paramValue", P, None, "paramValue", "Template for the exact expected auth-param value, after unquoting.", "lwst:ParameterExpectation", "xsd:string"),
    ("bodyEmpty", P, None, "bodyEmpty", "When true, the response has no content.", "lwst:ResponseExpectation", "xsd:boolean"),
    ("bodyMatches", P, None, "bodyMatches", "A regular expression (portable dialect) that must find a match in the body decoded as UTF-8: the response's, or in an exchange condition the request's.", None, "xsd:string"),
    ("json", P, None, "json", "A condition on the body parsed as JSON: the response's, or in an exchange condition the request's.", None, "lwst:JsonExpectation"),
    ("pointer", P, None, "pointer", "An RFC 6901 JSON Pointer; the empty pointer selects the whole value.", "lwst:JsonExpectation", "xsd:string"),
    ("optional", P, None, "optional", "When true, the expectation holds vacuously if the pointer selects nothing.", "lwst:JsonExpectation", "xsd:boolean"),
    ("asArray", P, None, "asArray", "When true, a selected value that is not an array counts as an array with that one element, as JSON-LD reads it (since format 0.27.0).", "lwst:JsonExpectation", "xsd:boolean"),
    ("some", P, None, "some", "The selected value is an array with at least one element satisfying every nested expectation (pointers relative to the element).", "lwst:JsonExpectation", "lwst:JsonExpectation"),
    ("every", P, None, "every", "The selected value is an array whose every element satisfies every nested expectation.", "lwst:JsonExpectation", "lwst:JsonExpectation"),
    ("none", P, None, "none", "The selected value is an array with no element satisfying all of the nested expectations.", "lwst:JsonExpectation", "lwst:JsonExpectation"),
    ("jwt", P, None, "jwt", "Conditions on a compact-serialized JWT.", "lwst:ResponseExpectation", "lwst:JwtExpectation"),
    ("token", P, None, "token", "Template yielding the JWT to check, usually a variable captured in the same step.", "lwst:JwtExpectation", "xsd:string"),
    ("jwks", P, None, "jwks", "Template yielding a JWKS URL; the JWT's signature must verify with the key its kid names there.", "lwst:JwtExpectation", "xsd:string"),
    ("header", P, None, "header", "A condition on the decoded JWT header: of the token a jwt expectation names, or of a client's credential.", "lwst:JwtExpectation", "lwst:JsonExpectation"),
    ("claims", P, None, "claims", "A condition on the decoded JWT claims set: of the token a jwt expectation names, or of a client's credential.", "lwst:JwtExpectation", "lwst:JsonExpectation"),
    ("connegEquivalent", P, None, "connegEquivalent", "The step's URL serves one document under several media types.", "lwst:ResponseExpectation", "lwst:ConnegExpectation"),
    ("accepts", P, None, "accepts", "The media types to request, in order.", "lwst:ConnegExpectation", "xsd:string"),
    ("rdfIsomorphicWith", P, None, "rdfIsomorphicWith", "A media type: the step's URL, fetched again with it as Accept, answers 200 with a representation whose RDF dataset is isomorphic to this response's (format 0.14.0, EXECUTION.md section 7.11). Each is read as RDF by its own Content-Type. It may be a media variable such as ${media.lws} (format 0.18.0).", "lwst:ResponseExpectation", "xsd:string"),

    # ---- operators
    ("present", P, None, "present", "When true, the header or auth-param is present; when false, it is absent.", None, "xsd:boolean"),
    ("absent", P, None, "absent", "On a link expectation: no Link value satisfies its other conditions (a header's absence is present: false). On a prerequisite resource: the engine does not create it, and binds its variable to a fresh URI inside its parent that names nothing.", None, "xsd:boolean"),
    ("equals", P, None, "equals", "The selected JSON value equals this one (deep equality; strings are templates).", None, "rdf:JSON"),
    ("equalsIri", P, None, "equalsIri", "Template for an absolute IRI; the selected string, resolved against the request URL, equals it.", None, "xsd:string"),
    ("sameOrigin", P, None, "sameOrigin", "Template for an absolute URI; the selected string or auth-param, resolved against the request URL, has its scheme and authority (format 0.14.0).", None, "xsd:string"),
    ("matches", P, None, "matches", "A regular expression in the portable dialect of EXECUTION.md (unanchored search; a leading (?i) makes it case-insensitive). On a header, some field line or the combined value matches; on JSON, a string value matches, any other value is matched as its compact JSON text.", None, "xsd:string"),
    ("hasValue", P, None, "hasValue", "The selected value equals this one, or is an array containing an element equal to it (strings are templates).", None, "rdf:JSON"),
    ("exists", P, None, "exists", "When true, the pointer selects a value; when false, it selects nothing.", None, "xsd:boolean"),
    ("count", P, None, "count", "The selected array has this many elements (an object, this many members).", None, "xsd:integer"),
    ("jsonType", P, None, "jsonType", "The selected value's JSON type: string, number, boolean, null, array or object.", None, "xsd:string"),
    ("minimum", P, None, "minimum", "The selected number, less the number minus selects where minus is given, is at least this (since format 0.19.0).", None, "xsd:decimal"),
    ("maximum", P, None, "maximum", "The selected number, less the number minus selects where minus is given, is at most this (since format 0.19.0).", None, "xsd:decimal"),
    ("minus", P, None, "minus", "A JSON pointer into the same document as pointer, to a number subtracted from the selected one before minimum and maximum compare it (since format 0.19.0).", None, "xsd:string"),
    ("capture", P, None, "capture", "Binds a variable, for later steps, to the value this expectation located: a Link target (absolute), a header value, an auth-param value, the Location (absolute), or a JSON value. (A prerequisite resource binds its variable through container or dataResource.)", None, "xsd:string"),
    ("captureIri", P, None, "captureIri", "Like capture, of a URL: the header value or the selected string is a URI reference, resolved against the request URL, as equalsIri resolves it (format 0.26.0).", None, "xsd:string"),
    ("cleanup", P, None, "cleanup", "When true, the captured Location is deleted, as the same identity, when the test ends.", "lwst:LocationExpectation", "xsd:boolean"),

    # ---- client rules (format 0.8.0, OBSERVATION.md)
    ("area", P, None, "area", "The area of a client session the rule belongs to: core, authentication, notifications or index. A developer can declare an area out of scope, which makes its rules inapplicable.", "lwst:ObservationTest", "xsd:string"),
    ("observe", P, None, "observe", "Selects the rule's trials: every exchange of the session satisfying this condition, or with after the first one following each trigger.", "lwst:ObservationTest", "lwst:ExchangeCondition"),
    ("expect", P, None, "expect", "What must hold of each trial for it to pass.", "lwst:ObservationTest", "lwst:ExchangeCondition"),
    ("after", P, None, "after", "A trigger: an earlier exchange satisfying this condition. Each trigger selects at most one trial, the first later exchange satisfying the rest of observe.", "lwst:ExchangeCondition", "lwst:ExchangeCondition"),
    ("sameTarget", P, None, "sameTarget", "On a trigger: when true, the trial must request the trigger's URL (fragments ignored).", "lwst:ExchangeCondition", "xsd:boolean"),
    ("guidance", P, None, "guidance", "How a client fixes a failure of the rule. Advice shown with failures; it never affects an outcome.", "lwst:ObservationTest", "xsd:string"),
    ("anyOf", P, None, "anyOf", "At least one of these holds: conditions on an exchange, in a client rule, or expectations on header fields, on a response (since format 0.27.0).", None, None),
    ("server", P, None, "server", "Which server of the session the request addressed: storage, authorizationServer, openidProvider or identityHost. Several values mean any of them.", "lwst:ExchangeCondition", "xsd:string"),
    ("role", P, None, "role", "What the request addressed, as the session's server found it (OBSERVATION.md section 4.2), such as container, page, linkset, typeSearch or unknown. Several values mean any of them.", "lwst:ExchangeCondition", "xsd:string"),
    ("issued", P, None, "issued", "Whether the session had handed out the request's URL before the request (fragment ignored): when false, the client built it.", "lwst:ExchangeCondition", "xsd:boolean"),
    ("builtBy", P, None, "builtBy", "For a URL the session never handed out, how it relates to one it did: query (the same URL with another query) or path (a path extending, or sibling to, a handed-out URL's path).", "lwst:ExchangeCondition", "xsd:string"),
    ("builtFromRole", P, None, "builtFromRole", "For a built URL, the role of the handed-out URL it was built from.", "lwst:ExchangeCondition", "xsd:string"),
    ("presentation", P, None, "presentation", "Where the request carried a credential: bearer (Authorization: Bearer), otherScheme, query, form, otherHeader, or none.", "lwst:ExchangeCondition", "xsd:string"),
    ("methodAdvertised", P, None, "methodAdvertised", "Whether the request's method was listed in the Allow header of the session's last answer for this URL before the request.", "lwst:ExchangeCondition", "xsd:boolean"),
    ("patchFormatAdvertised", P, None, "patchFormatAdvertised", "Whether the request's Content-Type was listed in the Accept-Patch header of the session's last answer for this URL before the request.", "lwst:ExchangeCondition", "xsd:boolean"),
    ("queryFormatAdvertised", P, None, "queryFormatAdvertised", "Whether the request's Content-Type was listed in the Accept-Query header of the session's last answer for this URL before the request.", "lwst:ExchangeCondition", "xsd:boolean"),

    ("repeat", P, None, "repeat", "Whether the request has the method, Content-Type and body of the previous request to the same URL (format 0.9.0).", "lwst:ExchangeCondition", "xsd:boolean"),
    ("containerEmpty", P, None, "containerEmpty", "Whether the request addressed a container that had no members when it arrived (format 0.9.0).", "lwst:ExchangeCondition", "xsd:boolean"),
    ("task", P, None, "task", "What the developer is asked to do so that the rule can be tried. Without after, each start of the task selects the next exchange observe holds of as a trial (format 0.9.0).", "lwst:ObservationTest", "lwst:Task"),
    ("prompt", P, None, "prompt", "The task as the developer reads it.", "lwst:Task", "xsd:string"),
    ("arm", P, None, "arm", "A fault the session arms when the task starts: methodNotAllowed, lostCreateResponse, pageGone, tokenExpired, or a forged notification (OBSERVATION.md section 6.2).", "lwst:Task", "xsd:string"),
    ("drive", P, None, "drive", "The steps Touchstone's client driver runs through the client's adapter so that the rule is tried: operations of driver/PROTOCOL.md, the start of the rule's task, and pauses. It asserts nothing (format 0.16.0, OBSERVATION.md section 12).", "lwst:ObservationTest", "rdf:JSON"),

    ("form", P, None, "form", "A condition on an application/x-www-form-urlencoded request body, seen as a JSON object of each parameter's first value (format 0.10.0).", "lwst:ExchangeCondition", "lwst:JsonExpectation"),
    ("credential", P, None, "credential", "Conditions on the header and claims of the JWT a token request presents as its subject token (format 0.10.0).", "lwst:ExchangeCondition", "lwst:JwtExpectation"),
    ("credentialSource", P, None, "credentialSource", "Where a token request's subject token came from: selfIssued, openidProvider, samlIdentityProvider, authorizationServer or other (format 0.10.0; samlIdentityProvider since 0.12.0).", "lwst:ExchangeCondition", "xsd:string"),
    ("audienceIncludesAs", P, None, "audienceIncludesAs", "Whether the aud claim of a token request's subject token names the session's authorization server (format 0.10.0).", "lwst:ExchangeCondition", "xsd:boolean"),
    ("identifiersAgree", P, None, "identifiersAgree", "Whether the sub, iss and client_id claims of a token request's subject token are the same string (format 0.10.0).", "lwst:ExchangeCondition", "xsd:boolean"),
    ("discoveryValid", P, None, "discoveryValid", "Whether a token request's resource is a storage the session named, in the Link of a 401, for a URL whose discovery checks of the LWS OAuth Profile's section 5.2.3 (lws10-core's until the drafts of 23 November 2026) passed (format 0.14.0, in place of 0.10.0's realmContainsRequest).", "lwst:ExchangeCondition", "xsd:boolean"),
    ("deliverySignature", P, None, "deliverySignature", "For a delivery, the session's request to a client's inbox, how its signature was made: genuine, or the forgery it carries (unpublishedKey, alteredBody, keyidWithoutFragment, foreignKeyDocument) (format 0.11.0).", "lwst:ExchangeCondition", "xsd:string"),
    ("inboxShared", P, None, "inboxShared", "For a subscription request, whether a subscription the storage holds already delivers to the inbox it names (format 0.11.0).", "lwst:ExchangeCondition", "xsd:boolean"),

    # ---- identity properties
    ("kind", P, None, "kind", "The identity's kind.", "lwst:Identity", "lwst:IdentityKind"),
    ("suite", P, None, "suite", "The authentication suite specification the credential follows.", "lwst:Identity", "rdfs:Resource"),
    ("tokenType", P, None, "tokenType", "The RFC 8693 token type URI the credential is presented with.", "lwst:Identity", "rdfs:Resource"),
    ("algorithm", P, None, "algorithm", "The signature algorithm the credential is signed with (a JOSE alg, or an XML-DSig algorithm URI for SAML).", "lwst:Identity", "xsd:string"),
    ("cidUrl", P, None, "cidUrl", "Template for the CID URL of a harness-hosted identity, its agent IRI; ${identity.<name>.cidUrl} resolves to it (format 0.15.0).", "lwst:Identity", "xsd:string"),
    ("webid", P, None, "webid", "Deprecated since format 0.15.0: the earlier name of cidUrl, still accepted, but not beside it; ${identity.<name>.webid} still resolves.", "lwst:Identity", "xsd:string"),
    ("basis", P, None, "basis", "The identity a fault identity is derived from.", "lwst:Identity", "xsd:string"),
    ("fault", P, None, "fault", "The single defect of a fault identity.", "lwst:Identity", "lwst:Fault"),
    ("credentialHeader", P, None, "credentialHeader", "Template for the JOSE header of a JWT credential.", "lwst:Identity", "rdf:JSON"),
    ("credentialClaims", P, None, "credentialClaims", "Template for the claims set of a JWT credential.", "lwst:Identity", "rdf:JSON"),
    ("identityDocument", P, None, "identityDocument", "Template for the controlled identifier document the harness serves at the identity's CID URL.", "lwst:Identity", "rdf:JSON"),
    ("samlAssertion", P, None, "samlAssertion", "The fields of the SAML assertion the harness IdP issues for the identity.", "lwst:Identity", "rdf:JSON"),
]


def lwst_terms():
    ctx = json.load(open(CTX, encoding="utf-8"))["@context"]
    out = set()
    for k, v in ctx.items():
        iri = v if isinstance(v, str) else v.get("@id", "") if isinstance(v, dict) else ""
        if isinstance(iri, str) and iri.startswith("lwst:"):
            out.add(iri[5:])
    return out


def q(s):
    return '"' + s.replace("\\", "\\\\").replace('"', '\\"') + '"'


defined = {t[0] for t in V}
structural = {"Task", "ExchangeCondition", "Prerequisites", "PrerequisiteResource", "ResourceAuthorization", "Step", "Polling", "Request", "ResponseExpectation", "LinkExpectation", "HeaderExpectation", "ChallengeExpectation",
              "ParameterExpectation", "JsonExpectation", "JwtExpectation", "LocationExpectation", "ConnegExpectation",
              "Level", "Trait", "Capability", "IdentityKind", "Fault"}
ctx_terms = lwst_terms()
missing = ctx_terms - defined
extra = defined - ctx_terms - structural
assert not missing, f"vocab lacks context terms: {sorted(missing)}"
assert not extra, f"vocab defines terms the context lacks: {sorted(extra)}"

L = []
L.append("# The LWS test vocabulary: every lwst: class, property and individual used by the")
L.append("# definitions, with its meaning. EXECUTION.md is the operational contract; this is the")
L.append("# RDF view of the same terms, and the document the lwst: namespace should serve.")
L.append('"@context":')
for pfx, iri in [("rdf", "http://www.w3.org/1999/02/22-rdf-syntax-ns#"), ("rdfs", "http://www.w3.org/2000/01/rdf-schema#"),
                 ("owl", "http://www.w3.org/2002/07/owl#"), ("xsd", "http://www.w3.org/2001/XMLSchema#"),
                 ("dcterms", "http://purl.org/dc/terms/"), ("mf", "http://www.w3.org/2001/sw/DataAccess/tests/test-manifest#"),
                 ("lwst", "https://www.w3.org/ns/lws-tests/v1#")]:
    L.append(f"  {pfx}: {iri}")
L.append('  id: "@id"')
L.append('  type: "@type"')
L.append("  label: rdfs:label")
L.append("  comment: rdfs:comment")
for t in ("subClassOf", "domain", "range", "isDefinedBy"):
    L.append(f'  {t}: {{"@id": rdfs:{t}, "@type": "@id"}}')
L.append('"@graph":')
L.append("  - id: https://www.w3.org/ns/lws-tests/v1")
L.append("    type: owl:Ontology")
L.append("    label: LWS test vocabulary")
L.append("    comment: >-")
L.append("      Terms for declarative conformance tests of the Linked Web Storage Protocol 1.0 and its")
L.append("      authentication suites. Test manifests use the W3C test-manifest vocabulary (mf:) for")
L.append("      manifests and entries and the RDF test vocabulary (rdft:) for approval status. The")
L.append("      namespace is the one lws-test-suite uses; it is not yet published by W3C.")
for term, kind, cls, label, comment, dom, rng in V:
    L.append(f"  - id: lwst:{term}")
    if kind == I:
        L.append(f"    type: lwst:{cls}")
    else:
        L.append(f"    type: {kind}")
    if term in ("ValidationTest", "ObservationTest"):
        L.append("    subClassOf: mf:ManifestEntry")
    if term == "NegativeTest":
        L.append("    subClassOf: mf:ManifestEntry")
    L.append(f"    label: {q(label)}")
    L.append("    comment: >-")
    for line in textwrap.wrap(comment, 84):
        L.append(f"      {line}")
    if dom:
        L.append(f"    domain: {dom}")
    if rng:
        L.append(f"    range: {rng}")
    L.append("    isDefinedBy: https://www.w3.org/ns/lws-tests/v1")
text = "\n".join(L) + "\n"
if "--check" in sys.argv:
    current = OUT.read_text(encoding="utf-8") if OUT.exists() else ""
    if current != text:
        print(f"vocab.yamlld is out of date: run python {__file__} and commit it")
        sys.exit(1)
    print("vocab.yamlld is up to date")
else:
    with open(OUT, "w", encoding="utf-8", newline="\n") as fh:
        fh.write(text)
print(f"vocab: {len(V)} terms ({sum(1 for v in V if v[1] == C)} classes, {sum(1 for v in V if v[1] == P)} properties, "
      f"{sum(1 for v in V if v[1] == I)} individuals); context lwst terms covered: {len(ctx_terms)}")

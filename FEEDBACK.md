# Errors and gaps in the LWS drafts

What Touchstone found in the specifications themselves while testing against them. The specification decides what a test
asks; where it is wrong, contradicts itself or leaves something open, that is recorded here, for the working group, and a
test is to ask no more than the text does. **Nothing here has been posted.**

Checked on 24 December 2026 against the core Working Draft of 18 December, the OpenID (3 December), SAML and CID
(16 November) Working Drafts, and the editor's drafts of the OAuth Profile, access requests and grants, ODRL access
profile, index services and webhook suite as published on 21 December. An entry goes when the text is corrected.

## A. Errors and contradictions

### 1. The context URL is not served
- **Where:** every draft; core sections 5 to 11. Documents name `https://www.w3.org/ns/lws/v1`, and those with access policies `https://www.w3.org/ns/lws/odrl/v1`.
- **Problem:** both answer 404, for any `Accept`. A JSON-LD processor that fetches the context fails on every LWS document. The group's build is at
  `https://w3c.github.io/lws-protocol/lws10-vocab/vocabulary.context.jsonld`, and not at the URL that documents name. That build has also changed meaning without a new URL: `format` and `size` left `DataResource` with #277.
- **Suggestion:** serve both URLs, and say whether their content may change before the specification is final.

### 2. Conditional requests: SHOULD in the core, MUST in HTTP
- **Where:** core 9.2 and 9.4, "Servers SHOULD support conditional requests"; core 2.3, an LWS server is an HTTP server.
- **Problem:** RFC 9110 section 13.1.1 has no choice: an origin server "MUST evaluate the If-Match condition" and "MUST NOT perform the requested method if the condition evaluates to false". The 412 differs too: "MAY" in
  RFC 9110, "MUST" in core 9.3 for a linkset, and no keyword for a resource ("the server responds with 412").
- **Suggestion:** require that a failed `If-Match` changes nothing, and use one keyword for the 412 of resources and linksets.

### 3. `grant_types_supported` may be left out, and then says that token exchange is not supported
- **Where:** OAuth Profile 5.2.4 and 5.2.5.1.
- **Problem:** the token endpoint "MUST support" token exchange, but the metadata is RFC 8414's, where the member is OPTIONAL and defaults to `["authorization_code", "implicit"]`. A conforming server may publish metadata that denies what the profile requires.
- **Suggestion:** make the member REQUIRED, with the token exchange grant type in it.

### 4. `conformsTo` is a set in the text and not in the context
- **Where:** core 5.1.1, "its value MUST be a set of URIs", where `type` is "a string or a set of strings"; #317.
- **Problem:** the context has no `"@container": "@set"` for the term, so compaction writes a set of one as a string, which the text does not allow. The same is true of `access`, "a collection of one or more", in the access draft.
- **Suggestion:** add `@set` to these terms, or allow the bare value.

### 5. `properties` is a boolean in the vocabulary
- **Where:** core 5.1.3.2, "Its value MUST be a set of IRIs"; #323.
- **Problem:** the context types `https://www.w3.org/ns/lws#properties` as `xsd:boolean`, so the IRIs a server lists expand to boolean literals.
- **Suggestion:** range `rdfs:Resource`, and `"@type": "@id"` with `"@container": "@set"` in the context.

### 6. The index draft's example filters on a relation that clients cannot set
- **Where:** index services, Example 9, `describedby`; core 8.1.1.
- **Problem:** the core now reserves `describedby` for the server's own description resource, exactly one for each linkset, and has a client's attempt to change it refused. A client cannot make the link that the example looks for.
- **Suggestion:** use a relation in the example that a client may add.

### 7. `decribedBy`
- **Where:** core 8.1.1, among the relation types a linkset MUST have.
- **Problem:** a misspelling inside a MUST. RFC 8288's registry has `describedby`.

### 8. The move section relies on a requirement that section 8 no longer has
- **Where:** core 9.5, "As required by 8. Metadata, servers MUST support application/json-patch+json".
- **Problem:** section 8 says nothing about PATCH since #323.
- **Suggestion:** point at 9.3, or restore the requirement.

### 9. A server MUST support `Move`, and only SHOULD send it
- **Where:** core 10.2.3 and 9.5.
- **Problem:** a server that announces a move as a Delete and a Create breaks no MUST, so nothing is left of "MUST support".
- **Suggestion:** one keyword for both, or say what "support" means for a server that sends activities.

### 10. Client identifiers in the ODRL profile
- **Where:** ODRL profile 9, "A rightOperand value that is a URI MUST be expressed as a node object containing an id property"; the `client` examples (9.2).
- **Problem:** the examples write the client identifier, a URI, as a plain string.
- **Suggestion:** change the examples, or exempt `client`.

### 11. The `kid` of the examples is not what CID 1.0 looks up
- **Where:** CID suite, section on validation; its example has `"kid": "c1f52577"`.
- **Problem:** the verifier MUST use the `kid` "to identify a verification method", by "[CID-1.0] Section 3.3", which starts from the URL of the method. The draft does not say how a bare value becomes one.
- **Suggestion:** say that the `kid` is the method's URL, or that a bare value is a fragment of the subject's.

### 12. Which sections a conforming server has to follow
- **Where:** core 2.3.
- **Problem:** all of the text is normative, a server complies with "all of the relevant MUST statements", and then "Specifically" with those of sections 9 and 4. That leaves open whether the MUSTs of sections 5 to 8, 10 and 11 count.
- **Suggestion:** drop the second sentence.

## B. Rules without a keyword

A server is held to the "MUST" statements (core 2.3), so none of these can be more than advice as written.

### 13. The status codes
- **Where:** core 9.6, the table, and 9.1 to 9.3. Only DELETE (9.4) has a MUST for 401 and 403.
- **Problem:** nothing says that a request without a token is answered 401, though a client finds the authorization server by that answer only (OAuth Profile 5.2.1). For a valid token without permission the profile has "MUST reject", and no status.
- **Suggestion:** "A server MUST use the status code the table gives for each response."

### 14. What a subscription covers, and one that is malformed
- **Where:** core 10.3.1 and 10.3.2.
- **Problem:** "A subscription to a container is recursive" has no keyword. The required fields bind the client; no text has the server refuse a request without them, or with a type it does not advertise.
- **Suggestion:** a MUST for each.

### 15. Delivery
- **Where:** webhook suite 7, "The server sends an HTTP POST request"; core 10, "timely updates".
- **Problem:** no text requires that a notification is sent at all, or says how late it may be.
- **Suggestion:** a MUST to attempt delivery, and a bound, or a place where the server states its own.

## C. What the drafts leave open

### 16. How a client authenticates at the token endpoint
- **Where:** OAuth Profile 5.2.4 and 5.2.5.
- **Problem:** RFC 8693 section 2.1 leaves it to the authorization server whether it takes unidentified clients, and RFC 8414 has `token_endpoint_auth_methods_supported` default to `client_secret_basic`. The profile says neither what a client
  without a registration does, nor where it could register. The example metadata leaves the member out.
- **Suggestion:** say whether `none` has to be supported, and have the metadata say so.

### 17. Which algorithms have to work
- **Where:** the CID and OpenID suites, the OAuth Profile, the webhook suite 5.
- **Problem:** no draft names a signature algorithm that a verifier has to accept, or a kind of key. Two conforming implementations may have none in common.
- **Suggestion:** one mandatory algorithm; the examples use ES256.

### 18. Whom an authorization server may turn away
- **Where:** OAuth Profile 5.2.5.
- **Problem:** it is not said whether it may serve registered agents only, or whether the `sub` of the access token may be another URI of the agent's than the credential's.

### 19. Whose permission a recursive delete needs
- **Where:** core 9.4. Only an example says "the client has permissions for all contents".
- **Problem:** a delete of a container may remove a member that the client may not delete. Seen with Factoidal 0.40.0.
- **Suggestion:** "A server MUST NOT perform a recursive delete unless the client is authorized to delete every resource it would remove."

### 20. How a request names relations
- **Where:** core 9.2, `PreferLinkRelations`, "to include or omit specific relations".
- **Problem:** the syntax for naming them is not given, so what a server sends back cannot be tested.

### 21. Access requests and grants
- **Where:** the access draft and the ODRL profile.
- **Problem:** a grant has no member for the request it answers. It is not said where a storage controller is told of a new request, when a grant has to take effect, nor what a server does with an `inbox` that is no URI. `uid` "is subject to the requirements" of ODRL, which has it as a MUST, without a keyword here.

### 22. URIs that identify a service's specification
- **Where:** core 5.1.4, "Each additional service SHOULD include a conformsTo property identifying the specifications that define it".
- **Problem:** the index draft defines no such URI. The access draft uses the same property for access profiles, so it is not clear whether the draft's own URI belongs beside them.

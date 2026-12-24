package com.ebremer.touchstone.fixtures.definitions;

import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.ebremer.touchstone.core.catalog.CatalogRepository;
import com.ebremer.touchstone.core.catalog.Requirement;
import com.ebremer.touchstone.core.definitions.DefinitionLoader;
import com.ebremer.touchstone.core.definitions.Definitions;
import com.ebremer.touchstone.core.definitions.TestDefinition;
import com.ebremer.touchstone.core.engine.Engine;
import com.ebremer.touchstone.core.exec.ProvisioningException;
import com.ebremer.touchstone.core.exec.Target;
import com.ebremer.touchstone.core.results.Outcome;
import com.ebremer.touchstone.core.results.Results;
import com.ebremer.touchstone.core.results.RunResult;
import com.ebremer.touchstone.core.results.TestResult;
import com.ebremer.touchstone.fixtures.ReferenceScenario;
import com.ebremer.touchstone.fixtures.ReferenceScenario.Kind;
import com.ebremer.touchstone.fixtures.as.RefAuthorizationServer;
import com.ebremer.touchstone.fixtures.lws.Choice;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The opposite of {@link BrokenTwinsSelfTest} (D-0172): a deployment that does otherwise than the
 * reference what the drafts leave to a server ({@link Choice}) is as compliant as the reference, so no MUST
 * definition may fail against it. A broken twin shows that a definition catches what is forbidden; this
 * shows that it lets through what is allowed.
 *
 * <p>For each choice the definitions it bears on have a known outcome: passed, or inapplicable where the
 * storage chose what leaves the definition nothing to judge. A SHOULD the choice misses fails.
 */
class LegalChoicesSelfTest {

    /** A deployment that makes choices, and the outcome of each definition they bear on. */
    record Legal(String name, Consumer<ReferenceScenario> chooses, Map<String, Outcome> outcomes,
                 Function<ReferenceScenario, Map<String, String>> properties) {

        Legal(String name, Consumer<ReferenceScenario> chooses, Map<String, Outcome> outcomes) {
            this(name, chooses, outcomes, s -> Map.of());
        }
    }

    /** The target's properties for {@link RefAuthorizationServer.Choice#CLIENTS_AUTHENTICATE}: the client it knows, and that its origin may have the secret. */
    private static Function<ReferenceScenario, Map<String, String>> knownClient(String method) {
        return s -> Map.of("client.id", RefAuthorizationServer.CLIENT_ID, "client.secret", RefAuthorizationServer.CLIENT_SECRET,
                "client.auth", method, "origins", s.authorizationServer().tokenEndpoint().toString());
    }

    @SafeVarargs
    private static Legal asKnownClient(String method, Map.Entry<String, Outcome>... outcomes) {
        return new Legal("AS CLIENTS_AUTHENTICATE, by " + method,
                s -> s.authorizationServer().choose(RefAuthorizationServer.Choice.CLIENTS_AUTHENTICATE), Map.ofEntries(outcomes),
                knownClient(method));
    }

    @SafeVarargs
    private static Legal storage(Choice choice, Map.Entry<String, Outcome>... outcomes) {
        return new Legal(choice.name(), s -> s.storage().choose(choice), Map.ofEntries(outcomes));
    }

    @SafeVarargs
    private static Legal as(RefAuthorizationServer.Choice choice, Map.Entry<String, Outcome>... outcomes) {
        return new Legal("AS " + choice, s -> s.authorizationServer().choose(choice), Map.ofEntries(outcomes));
    }

    private static Map.Entry<String, Outcome> passes(String id) {
        return entry(id, Outcome.PASSED);
    }

    private static Map.Entry<String, Outcome> doesNotApply(String id) {
        return entry(id, Outcome.INAPPLICABLE);
    }

    /** What the harness cannot check it does not hold against a server. */
    private static Map.Entry<String, Outcome> cannotTell(String id) {
        return entry(id, Outcome.CANT_TELL);
    }

    /** Only a SHOULD may be missed: {@link #noMustDefinitionIsExpectedToFail} holds this list to it. */
    private static Map.Entry<String, Outcome> misses(String id) {
        return entry(id, Outcome.FAILED);
    }

    private static final String CONTAINERS = "core/containers#";
    private static final String DATA = "core/data_resources#";
    private static final String MOVING = "core/moving#";
    private static final String NOTIFICATIONS = "core/notifications#";
    private static final String STORAGE_AUTHZ = "oauth/storage_authorization#";
    private static final String AS = "oauth/authorization_server#";
    private static final String CONDITIONAL = "core/conditional_requests#";
    private static final String DISCOVERY = "core/discovery#";
    private static final String LINKSETS = "core/linksets#";
    private static final String WEBHOOK = "notifications/webhook/manifest#";
    private static final String GRANTS = "access/manifest#";
    private static final String ODRL = "access/odrl/manifest#";
    private static final String INDEX = "index/manifest#";
    private static final String PAGINATION = "core/pagination#";
    private static final String CID = "auth/cid/manifest#";
    private static final String OIDC = "auth/oidc/manifest#";
    private static final String SAML = "auth/saml/manifest#";

    static final List<Legal> CHOICES = List.of(
            // First, since it takes the longest: its definitions wait a minute for the index.
            storage(Choice.TYPE_INDEX_LAGS, doesNotApply(INDEX + "type-index-lists-readable-types"),
                    doesNotApply(INDEX + "type-index-omits-unreadable-type"),
                    doesNotApply(INDEX + "type-search-content-types-identical"),
                    misses(INDEX + "type-index-reflects-create")),
            storage(Choice.DELIVERIES_TAKE_A_WHILE, cannotTell(NOTIFICATIONS + "notification-delivered-create"),
                    cannotTell(NOTIFICATIONS + "notification-delivered-update"),
                    cannotTell(NOTIFICATIONS + "notification-delivered-delete"),
                    cannotTell(NOTIFICATIONS + "notification-delivered-in-subcontainer"),
                    cannotTell(NOTIFICATIONS + "notification-scope-data-resource-only"),
                    cannotTell(NOTIFICATIONS + "notification-actor-omitted"),
                    cannotTell(NOTIFICATIONS + "notification-not-delivered-for-unreadable-resource"),
                    cannotTell(NOTIFICATIONS + "notification-stops-after-revocation"),
                    doesNotApply(NOTIFICATIONS + "notification-subscription-survives-partial-revocation"),
                    doesNotApply(MOVING + "move-notification"), cannotTell(MOVING + "move-announced-as-one-activity"),
                    cannotTell(WEBHOOK + "webhook-delivery-lws-profile"), cannotTell(WEBHOOK + "webhook-delivery-signed"),
                    cannotTell(WEBHOOK + "webhook-signature-components"),
                    cannotTell(WEBHOOK + "webhook-signing-key-published"),
                    cannotTell(WEBHOOK + "webhook-signature-verifies")),
            storage(Choice.GRANTS_TAKE_A_WHILE, cannotTell(GRANTS + "access-grant-revoke"),
                    cannotTell(GRANTS + "access-grant-incomplete-refused"),
                    cannotTell(GRANTS + "access-grant-extra-properties-accepted"),
                    cannotTell(GRANTS + "access-grant-extensions-accepted"),
                    cannotTell(ODRL + "getContainer-public-read"), cannotTell(ODRL + "readDataResource-public-read"),
                    cannotTell(ODRL + "access-grant-authenticated-agent"),
                    cannotTell(ODRL + "access-grant-container-target-not-contents"),
                    cannotTell(ODRL + "access-grant-asset-collection"),
                    cannotTell(ODRL + "access-grant-constraints-all-satisfied"),
                    cannotTell(ODRL + "access-grant-refinement-format"), cannotTell(ODRL + "access-grant-refinement-type"),
                    cannotTell(ODRL + "access-grant-constraint-client"),
                    cannotTell(CONTAINERS + "container-listing-filtered-metadata"),
                    cannotTell(MOVING + "move-needs-create-in-destination"),
                    cannotTell(MOVING + "move-needs-delete-of-resource"),
                    cannotTell(MOVING + "move-container-needs-delete-of-subtree"),
                    doesNotApply(NOTIFICATIONS + "subscription-unreadable-topic-refused")),
            storage(Choice.FORGED_LINKSET_LINK_REFUSED,
                    doesNotApply(DATA + "create-server-managed-links-protected")),
            storage(Choice.ANONYMOUS_DELETE_ANSWERED_404, passes(STORAGE_AUTHZ + "deleteDataResource-unauthorized")),
            storage(Choice.PUT_IN_ANOTHER_TYPE_REFUSED,
                    doesNotApply(CONTAINERS + "contained-resource-format-after-replace")),
            storage(Choice.GRANTS_REFUSED,
                    doesNotApply(GRANTS + "access-grant-create"),
                    doesNotApply(GRANTS + "access-request-create"),
                    doesNotApply(GRANTS + "access-grant-document-shape"),
                    doesNotApply(GRANTS + "access-grant-incomplete-refused"),
                    doesNotApply(GRANTS + "access-grant-extra-properties-accepted"),
                    doesNotApply(GRANTS + "access-grant-extensions-accepted"),
                    doesNotApply(ODRL + "getContainer-public-read"),
                    doesNotApply(ODRL + "readDataResource-public-read"),
                    doesNotApply(ODRL + "access-grant-authenticated-agent"),
                    doesNotApply(ODRL + "access-grant-container-target-not-contents"),
                    doesNotApply(ODRL + "access-grant-asset-collection"),
                    doesNotApply(ODRL + "access-grant-constraints-all-satisfied"),
                    doesNotApply(ODRL + "access-grant-left-operands-accepted"),
                    doesNotApply(ODRL + "access-grant-refinement-format"),
                    doesNotApply(ODRL + "access-grant-refinement-type"),
                    doesNotApply(ODRL + "access-grant-constraint-client"),
                    doesNotApply(INDEX + "type-search-revoked-not-shown"),
                    doesNotApply(INDEX + "type-search-content-types-identical"),
                    doesNotApply(WEBHOOK + "webhook-subscription-listed"),
                    doesNotApply(GRANTS + "access-grant-revoke"),
                    doesNotApply(NOTIFICATIONS + "subscription-after-revocation-refused"),
                    doesNotApply(NOTIFICATIONS + "notification-stops-after-revocation"),
                    doesNotApply(NOTIFICATIONS + "notification-subscription-survives-partial-revocation")),
            storage(Choice.GRANTS_NOT_DELETABLE, misses(GRANTS + "access-grant-revoke"),
                    doesNotApply(INDEX + "type-search-revoked-not-shown"),
                    doesNotApply(NOTIFICATIONS + "subscription-after-revocation-refused"),
                    doesNotApply(NOTIFICATIONS + "notification-stops-after-revocation"),
                    doesNotApply(NOTIFICATIONS + "notification-subscription-survives-partial-revocation")),
            storage(Choice.MOVES_OF_A_TYPE_OF_ITS_OWN, passes(MOVING + "discovery-move-capability"),
                    passes(MOVING + "move-data-resource"), passes(MOVING + "move-container")),
            storage(Choice.ONLY_CONTAINERS_MOVE, passes(MOVING + "discovery-move-capability"),
                    passes(MOVING + "move-container"), passes(MOVING + "move-invalid-destination-refused"),
                    doesNotApply(MOVING + "move-container-refused-without-container-support"),
                    doesNotApply(MOVING + "move-refused-without-capability"),
                    doesNotApply(MOVING + "move-data-resource"), doesNotApply(MOVING + "move-updates-container-etags"),
                    doesNotApply(MOVING + "move-updates-container-totals"),
                    doesNotApply(MOVING + "move-keeps-identifier-content-and-links"),
                    doesNotApply(MOVING + "move-preserves-identifier"), doesNotApply(MOVING + "move-notification"),
                    doesNotApply(MOVING + "move-announced-as-one-activity")),
            new Legal("ONLY_CONTAINERS_MOVE, and get new identifiers", s -> {
                s.storage().moveCapability(true, false);
                s.storage().choose(Choice.ONLY_CONTAINERS_MOVE);
            }, Map.of(MOVING + "move-new-identifier-response", Outcome.INAPPLICABLE,
                    MOVING + "move-old-identifier-redirects", Outcome.INAPPLICABLE,
                    MOVING + "move-old-linkset-redirects", Outcome.INAPPLICABLE,
                    MOVING + "move-redirect-access-controlled", Outcome.INAPPLICABLE,
                    MOVING + "move-linkset-redirect-access-controlled", Outcome.INAPPLICABLE)),
            storage(Choice.A_CAPABILITY_FOR_EACH_KIND_OF_MOVE, passes(MOVING + "discovery-move-capability"),
                    passes(MOVING + "move-data-resource"), passes(MOVING + "move-container"),
                    passes(MOVING + "move-keeps-identifier-content-and-links"),
                    doesNotApply(MOVING + "move-container-refused-without-container-support")),
            storage(Choice.MOVES_ANNOUNCED_WITHOUT_CONTAINERS, passes(MOVING + "move-notification"),
                    passes(MOVING + "move-announced-as-one-activity")),
            storage(Choice.MOVES_ANNOUNCED_AS_DELETE_AND_CREATE, doesNotApply(MOVING + "move-notification"),
                    misses(MOVING + "move-announced-as-one-activity")),
            storage(Choice.WEAK_ENTITY_TAGS, passes(CONDITIONAL + "conditional-get-304"),
                    passes(CONDITIONAL + "conditional-put-stale-if-match-412"),
                    passes(CONDITIONAL + "conditional-put-stale-if-match-writes-nothing"),
                    passes(CONDITIONAL + "conditional-delete-stale-if-match-412"),
                    passes(CONDITIONAL + "conditional-delete-stale-if-match-deletes-nothing"),
                    passes(CONDITIONAL + "conditional-patch-stale-if-match-412"),
                    passes(CONDITIONAL + "conditional-patch-stale-if-match-writes-nothing"),
                    doesNotApply(CONDITIONAL + "conditional-get-stale-validator-200"),
                    doesNotApply(CONDITIONAL + "update-changes-strong-etag"),
                    doesNotApply(CONDITIONAL + "delete-updates-parent-strong-etag"),
                    passes(DATA + "updateDataResource"), passes(DATA + "deleteDataResource"),
                    passes(DATA + "patch-json-patch-baseline"), passes(CONTAINERS + "delete-empty-container"),
                    passes(CONTAINERS + "delete-non-empty-container-409"),
                    passes(LINKSETS + "linkset-replaced-by-combined-update"), passes(LINKSETS + "linkset-conditional-412"),
                    passes(MOVING + "move-data-resource"), passes(NOTIFICATIONS + "notification-delivered-update")),
            storage(Choice.MEMBERS_LISTED_BY_RELATIVE_REFERENCES, passes(MOVING + "move-container"),
                    passes("core/pagination#pagination-next-page")),
            new Legal(Choice.MOVE_ANSWERED_WITH_RELATIVE_REFERENCES.name(), s -> {
                s.storage().moveCapability(true, false);
                s.storage().choose(Choice.MOVE_ANSWERED_WITH_RELATIVE_REFERENCES);
            }, Map.of(MOVING + "move-new-identifier-response", Outcome.PASSED)),
            storage(Choice.LINKS_OF_A_CREATE_ANCHORED, passes(CONTAINERS + "createContainer"),
                    passes(CONTAINERS + "createContainer-type-link"), passes(DATA + "createDataResource"),
                    passes(DATA + "createDataResource-type-link"), passes(LINKSETS + "linkset-ready-at-create"),
                    passes(CONTAINERS + "delete-container-recursive-deep")),
            storage(Choice.NOTIFICATIONS_IN_A_REALM_OF_THEIR_OWN,
                    passes(STORAGE_AUTHZ + "notification-service-challenge"),
                    passes(NOTIFICATIONS + "subscription-create"),
                    passes(NOTIFICATIONS + "subscription-missing-type-refused"),
                    passes(NOTIFICATIONS + "subscription-unreadable-topic-refused"),
                    passes(NOTIFICATIONS + "notification-delivered-create"),
                    passes(NOTIFICATIONS + "notification-stops-after-revocation"),
                    passes(MOVING + "move-notification"), passes(WEBHOOK + "webhook-subscription-listed"),
                    passes(WEBHOOK + "webhook-subscription-get-delete")),
            storage(Choice.CLOCK_SKEW_OF_FIVE_MINUTES, passes(STORAGE_AUTHZ + "authz-expired-token-rejected")),
            storage(Choice.ACCESS_PROFILE_OF_ITS_OWN, passes(GRANTS + "access-grant-endpoint-is-container"),
                    doesNotApply(GRANTS + "access-grant-create"), doesNotApply(GRANTS + "access-request-create"),
                    doesNotApply(GRANTS + "access-grant-document-shape"),
                    doesNotApply(GRANTS + "access-grant-incomplete-refused"),
                    doesNotApply(GRANTS + "access-grant-extra-properties-accepted"),
                    doesNotApply(GRANTS + "access-grant-extensions-accepted"),
                    doesNotApply(ODRL + "getContainer-public-read"),
                    doesNotApply(ODRL + "readDataResource-public-read"),
                    doesNotApply(ODRL + "access-grant-authenticated-agent"),
                    doesNotApply(ODRL + "access-grant-container-target-not-contents"),
                    doesNotApply(ODRL + "access-grant-asset-collection"),
                    doesNotApply(ODRL + "access-grant-constraints-all-satisfied"),
                    doesNotApply(ODRL + "access-grant-left-operands-accepted"),
                    doesNotApply(ODRL + "access-grant-refinement-format"),
                    doesNotApply(ODRL + "access-grant-refinement-type"),
                    doesNotApply(ODRL + "access-grant-constraint-client"),
                    doesNotApply(GRANTS + "access-grant-revoke"), doesNotApply(GRANTS + "access-request-cancel"),
                    doesNotApply(GRANTS + "access-grant-inbox-notified"),
                    doesNotApply(INDEX + "type-search-revoked-not-shown"),
                    doesNotApply(INDEX + "type-search-content-types-identical"),
                    doesNotApply(WEBHOOK + "webhook-subscription-listed")),
            storage(Choice.GRANTS_TAKE_A_MOMENT, passes(GRANTS + "access-grant-create"),
                    passes(GRANTS + "access-request-create"), passes(GRANTS + "access-grant-document-shape"),
                    passes(GRANTS + "access-grant-incomplete-refused"),
                    passes(GRANTS + "access-grant-extra-properties-accepted"),
                    passes(GRANTS + "access-grant-extensions-accepted"), passes(ODRL + "getContainer-public-read"),
                    passes(ODRL + "readDataResource-public-read"), passes(ODRL + "access-grant-authenticated-agent"),
                    passes(ODRL + "access-grant-container-target-not-contents"),
                    passes(ODRL + "access-grant-asset-collection"),
                    passes(ODRL + "access-grant-constraints-all-satisfied"),
                    passes(ODRL + "access-grant-left-operands-accepted"),
                    passes(ODRL + "access-grant-refinement-format"), passes(ODRL + "access-grant-refinement-type"),
                    passes(ODRL + "access-grant-constraint-client"), passes(GRANTS + "access-grant-revoke"),
                    passes(INDEX + "type-search-revoked-not-shown"),
                    passes(INDEX + "type-search-content-types-identical"),
                    passes(WEBHOOK + "webhook-subscription-listed"),
                    passes(INDEX + "type-index-lists-readable-types"),
                    passes(INDEX + "type-index-omits-unreadable-type"),
                    passes(INDEX + "type-search-authorization-filtered"),
                    passes(INDEX + "type-search-extension-format-filtered"),
                    passes(NOTIFICATIONS + "subscription-unreadable-topic-refused"),
                    passes(NOTIFICATIONS + "subscription-after-revocation-refused"),
                    passes(MOVING + "move-needs-create-in-destination"),
                    passes(MOVING + "move-needs-delete-of-resource"),
                    passes(MOVING + "move-container-needs-delete-of-subtree")),
            storage(Choice.CLOSED_WINDOWS_REFUSED, passes(ODRL + "access-grant-constraints-all-satisfied"),
                    passes(ODRL + "access-grant-left-operands-accepted")),
            storage(Choice.INCOMPLETE_GRANTS_COMPLETED, passes(GRANTS + "access-grant-incomplete-refused"),
                    passes(GRANTS + "access-grant-document-shape")),
            storage(Choice.IS_ANY_OF_REFUSED, passes(ODRL + "access-grant-left-operands-accepted"),
                    passes(ODRL + "access-grant-refinement-format")),
            storage(Choice.ONLY_THE_OWNER_SUBSCRIBES, passes(WEBHOOK + "webhook-subscription-get-delete"),
                    doesNotApply(WEBHOOK + "webhook-subscription-listed"),
                    doesNotApply(NOTIFICATIONS + "subscription-unreadable-topic-refused")),
            storage(Choice.CANCELLATIONS_TAKE_A_MOMENT, passes(WEBHOOK + "webhook-subscription-get-delete")),
            storage(Choice.COMPLEX_FILTERS_REFUSED_IN_TEXT, passes(INDEX + "type-search-too-complex")),
            storage(Choice.SEARCH_WITHOUT_A_COUNT, passes(INDEX + "type-search-extension-format-filtered"),
                    passes(INDEX + "type-search-authorization-filtered")),
            storage(Choice.SEARCH_ITEMS_WITHOUT_DECLARED_TYPES, passes(INDEX + "type-search-by-type"),
                    passes(INDEX + "type-search-next-page")),
            storage(Choice.TYPE_INDEX_IN_PAGES, passes(INDEX + "type-index-reflects-create"),
                    passes(INDEX + "type-index-lists-readable-types"),
                    passes(INDEX + "type-index-omits-unreadable-type"),
                    passes(INDEX + "type-search-content-types-identical")),
            storage(Choice.DESCRIBEDBY_LINK_REFUSED, passes(INDEX + "type-search-relations-not-enumerated")),
            storage(Choice.ALTERED_PAGE_LINKS_ARE_BAD_REQUESTS, passes(INDEX + "type-search-unrecognized-page-link")),
            storage(Choice.POLICIES_WITHOUT_UID_REFUSED, passes(GRANTS + "access-request-create"),
                    passes(GRANTS + "access-grant-document-shape"), passes(ODRL + "access-grant-asset-collection"),
                    passes(INDEX + "type-search-revoked-not-shown"),
                    passes(NOTIFICATIONS + "subscription-after-revocation-refused"),
                    passes(NOTIFICATIONS + "notification-stops-after-revocation"),
                    passes(GRANTS + "access-grant-create"), passes(ODRL + "getContainer-public-read"),
                    passes(WEBHOOK + "webhook-subscription-listed")),
            storage(Choice.COLLECTIONS_OF_ONE_BARE, passes(GRANTS + "access-grant-create"),
                    passes(GRANTS + "access-grant-document-shape"), passes(GRANTS + "access-request-create"),
                    passes(GRANTS + "access-grant-extra-properties-accepted"),
                    passes(GRANTS + "access-grant-extensions-accepted")),
            storage(Choice.INDEX_RESPONSES_MARKED_BY_VARY, passes(INDEX + "type-index-not-shared"),
                    passes(INDEX + "type-search-not-shared")),
            storage(Choice.SUBSCRIPTIONS_OF_A_DAY_AT_MOST, passes(WEBHOOK + "webhook-subscription-expires-supported")),
            storage(Choice.SIGNS_WITH_A_P384_MULTIKEY, passes(WEBHOOK + "webhook-signature-verifies"),
                    passes(WEBHOOK + "webhook-signing-key-published"), passes(WEBHOOK + "webhook-signature-components")),
            storage(Choice.SIGNS_WITH_A_BLS_MULTIKEY, cannotTell(WEBHOOK + "webhook-signature-verifies"),
                    passes(WEBHOOK + "webhook-signing-key-published"), passes(WEBHOOK + "webhook-signature-components")),
            storage(Choice.SIGNED_BY_A_GATEWAY_TOO, passes(WEBHOOK + "webhook-signature-verifies"),
                    passes(WEBHOOK + "webhook-signing-key-published"), passes(WEBHOOK + "webhook-signature-components")),
            storage(Choice.ONLY_CONTAINERS_CHALLENGE, passes(DISCOVERY + "discovery-unauthorized-response-headers"),
                    passes(STORAGE_AUTHZ + "getContainer-private-unauthorized"),
                    passes(STORAGE_AUTHZ + "protected-resource-metadata"),
                    doesNotApply(STORAGE_AUTHZ + "protected-resource-metadata-data-resource"),
                    passes(STORAGE_AUTHZ + "createDataResource-unauthorized"),
                    passes(STORAGE_AUTHZ + "updateDataResource-unauthorized"),
                    passes(STORAGE_AUTHZ + "deleteDataResource-unauthorized"),
                    doesNotApply(STORAGE_AUTHZ + "anonymous-write-challenge"),
                    misses(STORAGE_AUTHZ + "anonymous-requests-answered-401"),
                    passes(ODRL + "access-grant-authenticated-agent")),
            storage(Choice.DENIALS_ANSWERED_401, passes(STORAGE_AUTHZ + "authz-non-owner-read-rejected"),
                    passes(STORAGE_AUTHZ + "authz-non-owner-write-rejected"),
                    passes(STORAGE_AUTHZ + "authz-non-owner-delete-rejected"),
                    misses(STORAGE_AUTHZ + "authz-denial-answered-403-or-404"),
                    passes(GRANTS + "access-grant-incomplete-refused"),
                    passes(ODRL + "access-grant-authenticated-agent"),
                    passes(ODRL + "access-grant-container-target-not-contents"),
                    passes(ODRL + "access-grant-asset-collection"),
                    passes(ODRL + "access-grant-constraints-all-satisfied"),
                    passes(ODRL + "access-grant-refinement-format"), passes(ODRL + "access-grant-refinement-type"),
                    passes(ODRL + "access-grant-constraint-client"),
                    passes(NOTIFICATIONS + "subscription-after-revocation-refused"),
                    passes(NOTIFICATIONS + "notification-not-delivered-for-unreadable-resource"),
                    passes(NOTIFICATIONS + "notification-stops-after-revocation")),
            storage(Choice.STALE_WRITES_ANSWERED_409,
                    passes(CONDITIONAL + "conditional-put-stale-if-match-writes-nothing"),
                    passes(CONDITIONAL + "conditional-delete-stale-if-match-deletes-nothing"),
                    passes(CONDITIONAL + "conditional-patch-stale-if-match-writes-nothing"),
                    passes(LINKSETS + "linkset-conditional-412"),
                    misses(CONDITIONAL + "conditional-put-stale-if-match-412"),
                    misses(CONDITIONAL + "conditional-delete-stale-if-match-412"),
                    misses(CONDITIONAL + "conditional-delete-container-if-match-412"),
                    misses(CONDITIONAL + "conditional-patch-stale-if-match-412")),
            storage(Choice.ONE_ENTRY_A_PAGE, passes(CONTAINERS + "container-lws-profile-ld-json"),
                    passes(CONTAINERS + "delete-container-recursive-needs-every-member"),
                    passes(CONTAINERS + "container-listing-filtered-metadata"),
                    passes(PAGINATION + "pagination-next-page"), passes(INDEX + "type-search-next-page"),
                    passes(INDEX + "type-search-authorization-filtered"), passes(INDEX + "type-search-relation-cnf"),
                    passes(INDEX + "type-search-relation-from-link-header"),
                    passes(INDEX + "type-search-extension-format-filtered")),
            storage(Choice.PAGES_OVERLAP, passes(CONTAINERS + "container-lws-profile-ld-json"),
                    passes(CONTAINERS + "delete-container-recursive-needs-every-member"),
                    passes(PAGINATION + "pagination-next-page"), passes(INDEX + "type-search-next-page")),
            storage(Choice.AN_EMPTY_PAGE_LAST, passes(CONTAINERS + "container-lws-profile-ld-json"),
                    passes(PAGINATION + "pagination-next-page"), passes(PAGINATION + "pagination-last-page"),
                    passes(PAGINATION + "pagination-single-page"),
                    passes(INDEX + "type-search-next-page")),
            storage(Choice.RANGES_WITHOUT_A_LENGTH, passes(DATA + "data-resource-range-request")),
            storage(Choice.ANOTHER_CONTEXT_FIRST, passes(LINKSETS + "getLinkset"),
                    passes(LINKSETS + "linkset-anchors-explicit"), passes(LINKSETS + "linkset-server-links"),
                    passes(LINKSETS + "linkset-from-create-links"),
                    doesNotApply(LINKSETS + "linkset-unconditional-patch"),
                    doesNotApply(LINKSETS + "linkset-up-not-redirected"),
                    doesNotApply(LINKSETS + "linkset-patch-json-patch"),
                    doesNotApply(LINKSETS + "linkset-replaced-by-combined-update"),
                    doesNotApply(LINKSETS + "linkset-unchanged-by-content-update"),
                    doesNotApply(LINKSETS + "linkset-unchanged-by-content-patch"),
                    doesNotApply(LINKSETS + "linkset-read-only-links-refused"),
                    doesNotApply(LINKSETS + "read-links-from-linkset"), doesNotApply(MOVING + "move-data-resource"),
                    doesNotApply(INDEX + "type-search-relation-filter"),
                    doesNotApply(INDEX + "type-search-relation-cnf"),
                    doesNotApply(INDEX + "type-search-relation-from-link-header")),
            storage(Choice.ROOT_METADATA_PRIVATE, doesNotApply(LINKSETS + "linkset-root-without-up")),
            storage(Choice.METADATA_OF_NOTHING_FORBIDDEN, passes(LINKSETS + "linkset-removed-with-resource"),
                    passes(LINKSETS + "description-removed-with-resource"),
                    passes(CONTAINERS + "delete-container-recursive-deep")),
            storage(Choice.OWN_INBOX_REFUSED, doesNotApply(NOTIFICATIONS + "subscription-create"),
                    passes(NOTIFICATIONS + "notification-delivered-create")),
            storage(Choice.CONDITIONS_REQUIRED, passes(DATA + "patch-json-patch-baseline"),
                    passes(DATA + "patch-json-patch-atomic"), passes(DATA + "deleteDataResource"),
                    passes(LINKSETS + "linkset-unconditional-patch"), passes(LINKSETS + "linkset-up-not-redirected"),
                    passes(LINKSETS + "linkset-patch-stays-linkset"), passes(ODRL + "access-grant-authenticated-agent"),
                    passes(INDEX + "type-search-reflects-delete")),
            storage(Choice.ONLY_READERS_SEARCH, passes(INDEX + "type-search-content-types-identical"),
                    passes(INDEX + "type-search-revoked-not-shown"),
                    passes(INDEX + "type-index-omits-unreadable-type")),
            storage(Choice.OTHER_TYPES_REFUSED, doesNotApply(CONTAINERS + "contained-resource-extra-types-are-uris"),
                    passes(DATA + "createDataResource"), passes(LINKSETS + "linkset-from-create-links"),
                    doesNotApply(INDEX + "type-index-lists-readable-types"),
                    doesNotApply(INDEX + "type-index-reflects-create"),
                    doesNotApply(INDEX + "type-index-omits-unreadable-type"),
                    doesNotApply(INDEX + "type-search-by-type"),
                    doesNotApply(INDEX + "type-search-and-or"),
                    doesNotApply(INDEX + "type-search-native-classes"),
                    doesNotApply(INDEX + "type-search-duplicate-groups"),
                    doesNotApply(INDEX + "type-search-at-members-ignored"),
                    doesNotApply(INDEX + "type-search-empty-key-absent"),
                    doesNotApply(INDEX + "type-search-unindexed-relation"),
                    doesNotApply(INDEX + "type-search-structural-relation-not-indexed"),
                    doesNotApply(INDEX + "type-search-authorization-filtered"),
                    doesNotApply(INDEX + "type-search-revoked-not-shown"),
                    doesNotApply(INDEX + "type-search-type-from-link-header"),
                    doesNotApply(INDEX + "type-search-reflects-update"),
                    doesNotApply(INDEX + "type-search-reflects-delete"),
                    doesNotApply(INDEX + "type-search-safe"),
                    doesNotApply(INDEX + "type-search-next-page"),
                    doesNotApply(INDEX + "type-search-relation-filter"),
                    doesNotApply(INDEX + "type-search-relation-cnf"),
                    doesNotApply(INDEX + "type-search-relation-from-link-header"),
                    doesNotApply(INDEX + "type-search-too-complex"),
                    doesNotApply(INDEX + "type-search-content-location-protected"),
                    doesNotApply(INDEX + "type-search-relations-not-enumerated"),
                    doesNotApply(INDEX + "type-search-extension-format-filtered"),
                    doesNotApply(INDEX + "type-search-result-item-metadata"),
                    passes(INDEX + "type-search-type-from-content")),
            storage(Choice.OTHER_TYPES_LEFT_OUT, doesNotApply(CONTAINERS + "contained-resource-extra-types-are-uris"),
                    misses(INDEX + "type-search-type-from-link-header"), passes(INDEX + "type-search-by-type")),
            as(RefAuthorizationServer.Choice.RESOURCES_LOOKED_UP, passes(AS + "authz-token-exchange-valid"),
                    passes(CID + "authn-cid-valid-credential")),
            as(RefAuthorizationServer.Choice.NO_JWT_CREDENTIALS, doesNotApply(AS + "authz-token-exchange-valid"),
                    doesNotApply(AS + "authz-token-exchange-missing-resource"),
                    doesNotApply(AS + "authz-issued-token-accepted-by-storage"),
                    doesNotApply(CID + "authn-cid-didkey-valid-credential"),
                    doesNotApply(CID + "authn-cid-valid-credential"), passes(OIDC + "authn-oidc-valid-id-token")),
            as(RefAuthorizationServer.Choice.METADATA_WITHOUT_GRANT_TYPES,
                    passes(AS + "authz-server-metadata-well-known"), passes(AS + "authz-token-exchange-valid")),
            as(RefAuthorizationServer.Choice.CLIENTS_AUTHENTICATE, doesNotApply(AS + "authz-token-exchange-valid"),
                    doesNotApply(AS + "authz-token-exchange-missing-resource"),
                    doesNotApply(AS + "authz-issued-token-accepted-by-storage"),
                    doesNotApply(CID + "authn-cid-valid-credential"), doesNotApply(CID + "authn-cid-bad-signature"),
                    doesNotApply(CID + "authn-cid-didkey-alg-none"), doesNotApply(OIDC + "authn-oidc-valid-id-token"),
                    doesNotApply(OIDC + "authn-oidc-expired-id-token"), doesNotApply(SAML + "authn-saml-valid-assertion"),
                    doesNotApply(SAML + "authn-saml-unsigned"), passes(AS + "authz-server-metadata-well-known")),
            asKnownClient("client_secret_basic", passes(AS + "authz-token-exchange-valid"),
                    passes(AS + "authz-token-exchange-missing-resource"), passes(AS + "authz-issued-token-accepted-by-storage"),
                    passes(CID + "authn-cid-valid-credential"), passes(CID + "authn-cid-bad-signature"),
                    passes(OIDC + "authn-oidc-valid-id-token"), passes(SAML + "authn-saml-unsigned")),
            asKnownClient("client_secret_post", passes(AS + "authz-token-exchange-valid"),
                    passes(AS + "authz-token-exchange-missing-resource"), passes(AS + "authz-issued-token-accepted-by-storage"),
                    passes(CID + "authn-cid-valid-credential"), passes(CID + "authn-cid-bad-signature"),
                    passes(OIDC + "authn-oidc-valid-id-token"), passes(SAML + "authn-saml-unsigned")),
            as(RefAuthorizationServer.Choice.ONLY_HTTPS_SUBJECTS, doesNotApply(CID + "authn-cid-valid-credential"),
                    doesNotApply(CID + "authn-cid-referenced-method"), doesNotApply(OIDC + "authn-oidc-valid-id-token"),
                    doesNotApply(SAML + "authn-saml-valid-assertion"), passes(CID + "authn-cid-didkey-valid-credential")),
            as(RefAuthorizationServer.Choice.TOKENS_WITHOUT_KID, passes(CID + "authn-cid-valid-credential"),
                    passes(CID + "authn-cid-referenced-method"), passes(CID + "authn-cid-didkey-valid-credential"),
                    passes(OIDC + "authn-oidc-valid-id-token"), passes(SAML + "authn-saml-valid-assertion"),
                    passes(AS + "authz-token-exchange-valid"), passes(AS + "authz-issued-token-accepted-by-storage")),
            as(RefAuthorizationServer.Choice.MISSING_RESOURCE_IS_INVALID_TARGET,
                    passes(AS + "authz-token-exchange-missing-resource")),
            as(RefAuthorizationServer.Choice.ONLY_DID_KEY_SUBJECTS_AND_UNLISTED,
                    passes(AS + "authz-issued-token-accepted-by-storage"), doesNotApply(CID + "authn-cid-valid-credential"),
                    doesNotApply(CID + "authn-cid-referenced-method"), doesNotApply(OIDC + "authn-oidc-valid-id-token")),
            as(RefAuthorizationServer.Choice.PROVIDER_METADATA_CHECKED, passes(OIDC + "authn-oidc-valid-id-token")),
            as(RefAuthorizationServer.Choice.SERVICES_WITHOUT_ID_IGNORED, passes(OIDC + "authn-oidc-valid-id-token")),
            as(RefAuthorizationServer.Choice.CLOCK_BEHIND, passes(CID + "authn-cid-valid-credential"),
                    passes(OIDC + "authn-oidc-valid-id-token"), passes(SAML + "authn-saml-valid-assertion"),
                    passes(DATA + "createDataResource")));

    /** How many deployments run at once; each is a storage and an authorization server of its own. */
    private static final int PARALLEL = 6;

    private static Definitions definitions;

    @BeforeAll
    static void load() {
        Set<String> catalog = CatalogRepository.load(Path.of("..", "catalog")).stream()
                .map(Requirement::iri).collect(Collectors.toSet());
        definitions = DefinitionLoader.load(Path.of("..", "definitions"), catalog);
    }

    @Test
    void eachDefinitionLetsTheChoicesItBearsOnThrough() throws Exception {
        Map<String, TestDefinition> byId = definitions.tests().stream()
                .collect(Collectors.toMap(TestDefinition::id, Function.identity()));
        List<Future<List<String>>> runs = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(PARALLEL)) {
            for (Legal legal : CHOICES) {
                runs.add(pool.submit(() -> {
                    List<String> out = new ArrayList<>();
                    legal.outcomes().keySet().stream().filter(id -> !byId.containsKey(id))
                            .forEach(id -> out.add(legal.name() + ": there is no definition " + id));
                    RunResult run;
                    try {
                        run = run(legal.chooses(), legal.properties(),
                                legal.outcomes().keySet().stream().sorted().filter(byId::containsKey).map(byId::get).toList());
                    } catch (com.ebremer.touchstone.core.exec.ProvisioningException e) {
                        return List.of(legal.name() + ": there is no run: " + e.getMessage());
                    }
                    for (TestResult r : run.results()) {
                        Outcome expected = legal.outcomes().get(r.testId());
                        if (r.outcome() != expected) {
                            out.add(legal.name() + ": " + r.testId() + " was " + r.outcome() + ", not " + expected + "\n"
                                    + Results.describe(r));
                        }
                    }
                    return out;
                }));
            }
        }
        List<String> surprises = new ArrayList<>();
        for (Future<List<String>> run : runs) {
            surprises.addAll(run.get());
        }
        assertThat(surprises).as("definitions with another outcome than the choice should give them:\n"
                + surprises.stream().map(x -> x.lines().findFirst().orElse("")).sorted().collect(Collectors.joining("\n")))
                .isEmpty();
    }

    /**
     * Every choice that can be made with the others, made at once, against every definition: none
     * fails, those no choice above names included, but for a SHOULD that a choice made is known to miss.
     */
    @Test
    void noDefinitionFailsWhateverTheDeploymentChooses() {
        Set<Choice> choices = EnumSet.allOf(Choice.class);
        // These leave the others nothing to do, or say the opposite of one of them.
        choices.removeAll(EnumSet.of(Choice.GRANTS_REFUSED, Choice.GRANTS_NOT_DELETABLE, Choice.ACCESS_PROFILE_OF_ITS_OWN,
                Choice.TYPE_INDEX_LAGS, Choice.DELIVERIES_TAKE_A_WHILE, Choice.GRANTS_TAKE_A_WHILE, Choice.ONLY_THE_OWNER_SUBSCRIBES, Choice.SIGNS_WITH_A_BLS_MULTIKEY,
                Choice.ONLY_CONTAINERS_MOVE, Choice.MOVES_ANNOUNCED_AS_DELETE_AND_CREATE, Choice.ANOTHER_CONTEXT_FIRST,
                Choice.OWN_INBOX_REFUSED, Choice.CONDITIONS_REQUIRED, Choice.OTHER_TYPES_REFUSED, Choice.OTHER_TYPES_LEFT_OUT));
        Set<RefAuthorizationServer.Choice> servers = EnumSet.complementOf(EnumSet.of(
                RefAuthorizationServer.Choice.ONLY_DID_KEY_SUBJECTS_AND_UNLISTED, RefAuthorizationServer.Choice.ONLY_HTTPS_SUBJECTS,
                RefAuthorizationServer.Choice.NO_JWT_CREDENTIALS));
        RunResult run = run(s -> {
            choices.forEach(s.storage()::choose);
            servers.forEach(s.authorizationServer()::choose);
        }, knownClient("client_secret_basic"), definitions.tests());

        Map<String, Outcome> undecided = new TreeMap<>();
        Set<String> made = Stream.concat(choices.stream().map(Choice::name), servers.stream().map(c -> "AS " + c))
                .collect(Collectors.toSet());
        Set<String> missed = CHOICES.stream().filter(c -> made.contains(c.name())).flatMap(c -> c.outcomes().entrySet().stream())
                .filter(e -> e.getValue() == Outcome.FAILED).map(Map.Entry::getKey).collect(Collectors.toSet());
        run.results().stream().filter(r -> r.outcome() == Outcome.FAILED && !missed.contains(r.testId())
                        || r.outcome() == Outcome.CANT_TELL)
                .forEach(r -> undecided.put(r.testId(), r.outcome()));
        assertThat(undecided).as(details(run.results())).isEmpty();
        assertThat(run.conformant()).isTrue();
    }

    /** A choice is legal, so it can miss no more than a SHOULD; and every choice is one some definition is held to. */
    @Test
    void noMustDefinitionIsExpectedToFail() {
        Set<String> missed = CHOICES.stream().flatMap(c -> c.outcomes().entrySet().stream())
                .filter(e -> e.getValue() == Outcome.FAILED).map(Map.Entry::getKey).collect(Collectors.toSet());
        assertThat(definitions.tests()).filteredOn(t -> missed.contains(t.id()))
                .extracting(TestDefinition::level).containsOnly("SHOULD");
        assertThat(CHOICES).extracting(Legal::name).contains(
                java.util.Arrays.stream(Choice.values()).map(Choice::name).toArray(String[]::new)).contains(
                java.util.Arrays.stream(RefAuthorizationServer.Choice.values()).map(c -> "AS " + c).toArray(String[]::new));
    }

    private static RunResult run(Consumer<ReferenceScenario> chooses,
                                 Function<ReferenceScenario, Map<String, String>> more, List<TestDefinition> tests) {
        // As in BrokenTwinsSelfTest: another deployment's server may take the fixture host's port first (D-0125).
        for (int attempt = 1; ; attempt++) {
            try (ReferenceScenario scenario = ReferenceScenario.start(Kind.SECURED)) {
                chooses.accept(scenario);
                Map<String, String> properties = new TreeMap<>(scenario.properties());
                properties.putAll(more.apply(scenario));
                Target target = new Target("legal", scenario.storageBaseUri(), "env", properties,
                        new LinkedHashSet<>(scenario.capabilities()));
                return Engine.run(target, definitions, tests, Engine.ProgressListener.NONE);
            } catch (ProvisioningException e) {
                if (attempt == 3 || !String.valueOf(e.getMessage()).contains("Address already in use")) {
                    throw e;
                }
            }
        }
    }

    private static String details(Collection<TestResult> results) {
        return results.stream().filter(r -> r.outcome() == Outcome.FAILED || r.outcome() == Outcome.CANT_TELL)
                .map(Results::describe).collect(Collectors.joining("\n\n"));
    }
}

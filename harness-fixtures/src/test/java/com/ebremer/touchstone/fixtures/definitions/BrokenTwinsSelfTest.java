package com.ebremer.touchstone.fixtures.definitions;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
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
import com.ebremer.touchstone.fixtures.lws.Defect;
import com.ebremer.touchstone.fixtures.lws.RefLwsServer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The broken twins of the reference deployment (DESIGN.md section 8, D-0017, D-0117): each is the
 * compliant reference with one defect, or a legal variant of it that does not do what a SHOULD asks
 * (D-0121), and the definitions written to catch that defect must fail against it. A definition that only ever passes has not shown it can catch anything, so every
 * server definition must be caught here or by one of {@link DefinitionsSelfTest}'s whole-run twins.
 *
 * <p>Against a twin only the definitions aimed at its defect run, and each must be <em>failed</em>:
 * not inapplicable, not cantTell. The same definitions pass against the compliant deployment
 * ({@link DefinitionsSelfTest}), so the defect is what fails them. Twins run in parallel, each on its
 * own storage and authorization server.
 */
class BrokenTwinsSelfTest {

    /** How the twin's storage is deployed before it is broken: the compliant reference, or a legal variant of it. */
    enum Deployment {
        /** The compliant deployment of {@link Kind#SECURED}. */
        SECURED,
        /** A storage that describes no MoveResource capability. */
        NO_MOVES,
        /** A storage that moves data resources only, and says nothing of identifiers. */
        DATA_MOVES_ONLY,
        /** A storage that gives a moved resource a new identifier, and says so. */
        RENAMING,
        /** A storage that pages listings at eight members, and links the one page of a short listing. */
        ONE_PAGE,
        /** A storage that sends a subscription's notifications in batches. */
        BATCHING,
        /** A storage that refuses with 428 to change anything without a condition. */
        CONDITIONAL_ONLY;

        void apply(RefLwsServer storage) {
            switch (this) {
                case NO_MOVES -> storage.moves(false);
                case DATA_MOVES_ONLY -> storage.moveCapability(false, null);
                case RENAMING -> storage.moveCapability(true, false);
                case ONE_PAGE -> storage.paging(8, true);
                case BATCHING -> storage.batchNotifications(true);
                case CONDITIONAL_ONLY -> storage.choose(Choice.CONDITIONS_REQUIRED);
                default -> {
                }
            }
        }
    }

    /** A broken twin: a deployment, what breaks it, and the definitions that must fail against it. */
    record Twin(String name, Deployment deployment, Consumer<ReferenceScenario> breaks, List<String> catches, Outcome as) {

        Twin(String name, Deployment deployment, Consumer<ReferenceScenario> breaks, List<String> catches) {
            this(name, deployment, breaks, catches, Outcome.FAILED);
        }
    }

    /**
     * A twin that never does what a definition waits for. No specification says how long that may take, so the
     * definition is cantTell, and the run is not conformant all the same (EXECUTION.md section 4.4, D-0178).
     */
    private static Twin never(Defect defect, String... catches) {
        return new Twin(defect.name() + ", never", Deployment.SECURED, s -> s.storage().inject(defect), List.of(catches), Outcome.CANT_TELL);
    }

    private static Twin storage(Defect defect, String... catches) {
        return in(Deployment.SECURED, defect, catches);
    }

    private static Twin in(Deployment deployment, Defect defect, String... catches) {
        return new Twin(defect.name(), deployment, s -> s.storage().inject(defect), List.of(catches));
    }

    /** A legal deployment, nothing in it broken, that does not do what the definitions it catches ask (D-0121). */
    private static Twin deployment(Deployment deployment, String... catches) {
        return new Twin(deployment.name(), deployment, s -> { }, List.of(catches));
    }

    private static Twin as(RefAuthorizationServer.Defect defect, String... catches) {
        return new Twin("AS " + defect.name(), Deployment.SECURED, s -> s.authorizationServer().inject(defect),
                List.of(catches));
    }

    private static final String CONDITIONAL = "core/conditional_requests#";
    private static final String CONTAINERS = "core/containers#";
    private static final String DATA = "core/data_resources#";
    private static final String DISCOVERY = "core/discovery#";
    private static final String LINKSETS = "core/linksets#";
    private static final String MOVING = "core/moving#";
    private static final String PAGINATION = "core/pagination#";
    private static final String NOTIFICATIONS = "core/notifications#";
    private static final String GRANTS = "access/manifest#";
    private static final String ODRL = "access/odrl/manifest#";
    private static final String STORAGE_AUTHZ = "oauth/storage_authorization#";
    private static final String AS = "oauth/authorization_server#";
    private static final String INDEX = "index/manifest#";
    private static final String WEBHOOK = "notifications/webhook/manifest#";

    static final List<Twin> TWINS = List.of(
            // conditional requests
            storage(Defect.IGNORES_IF_NONE_MATCH, CONDITIONAL + "conditional-get-304",
                    CONDITIONAL + "conditional-get-container-304"),
            storage(Defect.NOT_MODIFIED_FOR_ANY_TAG, CONDITIONAL + "conditional-get-stale-validator-200"),
            storage(Defect.IGNORES_IF_MODIFIED_SINCE, CONDITIONAL + "conditional-get-if-modified-since-304"),
            storage(Defect.IGNORES_IF_UNMODIFIED_SINCE, CONDITIONAL + "conditional-get-if-unmodified-since-412"),
            storage(Defect.IGNORES_IF_MATCH, CONDITIONAL + "conditional-put-stale-if-match-412",
                    CONDITIONAL + "conditional-put-stale-if-match-writes-nothing",
                    CONDITIONAL + "conditional-delete-stale-if-match-412",
                    CONDITIONAL + "conditional-delete-stale-if-match-deletes-nothing",
                    CONDITIONAL + "conditional-delete-container-if-match-412"),
            storage(Defect.PATCH_IGNORES_IF_MATCH, CONDITIONAL + "conditional-patch-stale-if-match-412",
                    CONDITIONAL + "conditional-patch-stale-if-match-writes-nothing"),
            storage(Defect.WRITES_IGNORE_DATE_AND_NONE_MATCH, CONDITIONAL + "conditional-put-if-unmodified-since-412",
                    CONDITIONAL + "conditional-put-if-none-match-412"),
            storage(Defect.ETAG_UNCHANGED_BY_UPDATE, CONDITIONAL + "update-changes-strong-etag",
                    CONDITIONAL + "conditional-get-stale-validator-200"),
            storage(Defect.CONTAINER_ETAG_UNCHANGED_BY_DELETE, CONDITIONAL + "delete-updates-parent-strong-etag"),
            // containers
            storage(Defect.CONTAINER_WITHOUT_ETAG, CONTAINERS + "getContainer", CONTAINERS + "container-head-parity",
                    STORAGE_AUTHZ + "getContainer-authenticated-owner"),
            storage(Defect.CREATE_WITHOUT_SERVER_LINKS, CONTAINERS + "createContainer", DATA + "createDataResource",
                    LINKSETS + "linkset-ready-at-create"),
            storage(Defect.CREATE_WITHOUT_TYPE_LINK, CONTAINERS + "createContainer-type-link",
                    DATA + "createDataResource-type-link"),
            storage(Defect.CREATED_NOT_LISTED, CONTAINERS + "getContainer-containmentIntegrity",
                    CONTAINERS + "containment-hierarchy-consistent"),
            storage(Defect.TOTAL_ITEMS_COUNTS_DELETED, CONTAINERS + "container-total-items-accurate"),
            storage(Defect.LISTING_MISTYPES_CONTAINERS, CONTAINERS + "contained-resource-type-values"),
            storage(Defect.LISTING_WITHOUT_REPRESENTATIONS, CONTAINERS + "contained-resource-format",
                    CONTAINERS + "contained-resource-size-modified"),
            storage(Defect.LISTING_KEEPS_FIRST_FORMAT, CONTAINERS + "contained-resource-format-after-replace"),
            storage(Defect.CONTAINER_PROFILE_DROPPED, CONTAINERS + "container-conneg"),
            storage(Defect.NO_VARY_ACCEPT, CONTAINERS + "container-conneg-vary",
                    DISCOVERY + "discovery-storage-description-vary"),
            storage(Defect.CONVERTED_DATA_WITHOUT_VARY, DATA + "data-resource-conneg-vary"),
            storage(Defect.EXTRA_REPRESENTATIONS_UNSIZED, CONTAINERS + "contained-representations-sized"),
            storage(Defect.LISTS_UNSERVED_REPRESENTATION, CONTAINERS + "contained-representation-producible"),
            storage(Defect.LISTING_EXTRA_TYPES_NOT_URIS, CONTAINERS + "contained-resource-extra-types-are-uris"),
            storage(Defect.ACCEPT_WEIGHTS_IGNORED, CONTAINERS + "container-conneg-weighted"),
            storage(Defect.HEAD_WITHOUT_LINKS, CONTAINERS + "container-head-parity", DATA + "data-resource-head-parity",
                    DISCOVERY + "discovery-get-links-storageDescription"),
            storage(Defect.DELETED_STILL_LISTED, CONTAINERS + "delete-empty-container", DATA + "deleteDataResource"),
            storage(Defect.DELETES_NON_EMPTY_CONTAINERS, CONTAINERS + "delete-non-empty-container-409"),
            storage(Defect.RECURSIVE_DELETE_ORPHANS_MEMBERS, CONTAINERS + "delete-container-recursive",
                    CONTAINERS + "delete-container-recursive-deep"),
            storage(Defect.RECURSIVE_DELETE_UNCHECKED, CONTAINERS + "delete-container-recursive-needs-every-member"),
            storage(Defect.RECURSIVE_DELETE_PARTIAL, CONTAINERS + "delete-container-recursive-needs-every-member"),
            storage(Defect.UP_LINK_NAMES_STORAGE_ROOT, CONTAINERS + "containment-hierarchy-consistent"),
            storage(Defect.LISTING_WITHOUT_CONTEXT, CONTAINERS + "container-lws-profile-ld-json"),
            storage(Defect.TURTLE_LISTING_INCOMPLETE, CONTAINERS + "container-lws-profile-turtle"),
            // data resources
            storage(Defect.CONTENT_TYPE_LOST, DATA + "createDataResource", DATA + "readDataResource",
                    ODRL + "readDataResource-public-read"),
            storage(Defect.SAME_BODY_SAME_RESOURCE, DATA + "create-post-twice-distinct"),
            storage(Defect.CLIENT_LINKSET_LINK_HONOURED, DATA + "create-server-managed-links-protected"),
            storage(Defect.RANGES_IGNORED, DATA + "data-resource-range-request", DATA + "data-resource-range-unsatisfiable"),
            storage(Defect.NO_ACCEPT_RANGES, DATA + "data-resource-accept-ranges"),
            storage(Defect.PUT_IGNORED, DATA + "updateDataResource"),
            storage(Defect.JSON_PATCH_REFUSED, DATA + "patch-json-patch-baseline"),
            storage(Defect.PATCH_NOT_ATOMIC, DATA + "patch-json-patch-atomic"),
            in(Deployment.CONDITIONAL_ONLY, Defect.PATCH_NOT_ATOMIC, DATA + "patch-json-patch-atomic"),
            in(Deployment.CONDITIONAL_ONLY, Defect.LINKSET_PATCH_UNCHECKED, LINKSETS + "linkset-patch-stays-linkset"),
            in(Deployment.CONDITIONAL_ONLY, Defect.UP_LINK_FORGEABLE, LINKSETS + "linkset-up-not-redirected"),
            storage(Defect.METHOD_NOT_ALLOWED_WITHOUT_ALLOW, DATA + "post-to-non-container-405"),
            storage(Defect.ERRORS_WITHOUT_PROBLEM_DETAILS, DATA + "error-problem-details", DATA + "error-problem-details-405",
                    DATA + "error-problem-details-409", DATA + "error-problem-details-412",
                    DATA + "error-problem-details-415", DATA + "error-problem-details-416",
                    DATA + "error-problem-details-401", DATA + "error-problem-details-403",
                    DATA + "error-problem-details-406"),
            // discovery
            storage(Defect.STORAGE_LINK_MISSING_ON_DATA_RESOURCES, DISCOVERY + "discovery-link-storage-on-data-resource"),
            storage(Defect.DESCRIPTION_WITHOUT_CID_CONTEXT, DISCOVERY + "discovery-storage-description"),
            storage(Defect.DESCRIPTION_DEFAULTS_TO_JSON, DISCOVERY + "discovery-storage-description-default-media-type"),
            storage(Defect.DESCRIPTION_ONLY_AS_LWS_CID, DISCOVERY + "discovery-storage-description",
                    DISCOVERY + "discovery-storage-description-default-media-type"),
            storage(Defect.STORAGE_ROOT_NOT_A_CONTAINER, DISCOVERY + "discovery-storage-root-is-container"),
            storage(Defect.DESCRIPTION_IDS_NOT_URIS, DISCOVERY + "discovery-storage-description-ids-are-uris"),
            storage(Defect.STORAGE_ROOT_WITHOUT_CONFORMS_TO, DISCOVERY + "discovery-storage-root-conforms-to"),
            storage(Defect.STORAGE_ROOT_NAMES_DATED_DRAFT, DISCOVERY + "discovery-storage-root-conforms-to"),
            storage(Defect.SERVICE_CONFORMS_TO_NOT_A_SET, DISCOVERY + "discovery-conforms-to-uris"),
            storage(Defect.CAPABILITY_CONFORMS_TO_NOT_URIS, DISCOVERY + "discovery-conforms-to-uris"),
            storage(Defect.INDEX_SERVICES_WITHOUT_CONFORMS_TO, DISCOVERY + "discovery-additional-services-conform-to"),
            // linksets
            storage(Defect.LINKSET_SERVED_AS_JSON, LINKSETS + "getLinkset", LINKSETS + "linkset-ready-at-create"),
            storage(Defect.LINKSET_IGNORES_IF_MATCH, LINKSETS + "linkset-conditional-412"),
            storage(Defect.LINKSET_WITHOUT_VARY, LINKSETS + "linkset-conneg-vary"),
            storage(Defect.UNCONDITIONAL_LINKSET_PATCH_412, LINKSETS + "linkset-unconditional-patch"),
            storage(Defect.LINKSET_OUTLIVES_RESOURCE, LINKSETS + "linkset-removed-with-resource",
                    CONTAINERS + "delete-container-recursive-deep"),
            storage(Defect.LINKSET_CREATED_LAZILY, LINKSETS + "linkset-ready-at-create"),
            storage(Defect.UP_LINK_FORGEABLE, LINKSETS + "linkset-up-not-redirected"),
            storage(Defect.LINKSET_PATCH_UNCHECKED, LINKSETS + "linkset-patch-stays-linkset"),
            storage(Defect.SERVER_LINKS_DROPPED_BY_PATCH, LINKSETS + "linkset-patch-preserves-server-links"),
            storage(Defect.LINKSET_PATCH_DISCARDED, LINKSETS + "linkset-patch-json-patch"),
            storage(Defect.CREATE_LINKS_NOT_KEPT, LINKSETS + "linkset-from-create-links"),
            storage(Defect.COMBINED_UPDATE_CONTENT_ONLY, LINKSETS + "linkset-replaced-by-combined-update"),
            storage(Defect.COMBINED_UPDATE_ADDS_LINKS, LINKSETS + "linkset-replaced-by-combined-update"),
            storage(Defect.CONTENT_UPDATE_ADDS_LINKS, LINKSETS + "linkset-unchanged-by-content-update"),
            storage(Defect.CONTENT_UPDATE_CLEARS_LINKS, LINKSETS + "linkset-unchanged-by-content-update"),
            storage(Defect.CONTENT_PATCH_ADDS_LINKS, LINKSETS + "linkset-unchanged-by-content-patch"),
            storage(Defect.CONTENT_PATCH_CLEARS_LINKS, LINKSETS + "linkset-unchanged-by-content-patch"),
            storage(Defect.TYPE_LINK_WRITABLE, MOVING + "move-capability-keeps-type-link"),
            storage(Defect.PREFER_LINK_RELATIONS_REFUSED, LINKSETS + "prefer-link-relations-tolerated"),
            storage(Defect.READ_ONLY_LINKS_MISSING, LINKSETS + "linkset-server-links",
                    LINKSETS + "linkset-read-only-links-refused"),
            storage(Defect.READ_ONLY_LINKS_WRITABLE, LINKSETS + "linkset-read-only-links-refused"),
            storage(Defect.ROOT_LINKSET_HAS_UP, LINKSETS + "linkset-root-without-up"),
            storage(Defect.LINKSET_CONTEXT_WITHOUT_ANCHOR, LINKSETS + "linkset-anchors-explicit"),
            storage(Defect.LINKSET_LINKS_NOT_IN_HEADERS, LINKSETS + "read-links-from-linkset"),
            // auxiliary description resources
            storage(Defect.DESCRIPTION_RESOURCE_UNSERVED, LINKSETS + "description-resource-served",
                    LINKSETS + "description-removed-with-resource"),
            storage(Defect.DESCRIPTION_OUTLIVES_RESOURCE, LINKSETS + "description-removed-with-resource"),
            storage(Defect.EXPOSED_METADATA_MALFORMED, LINKSETS + "discovery-exposed-metadata-capability"),
            // moving
            storage(Defect.MOVE_CAPABILITY_MALFORMED, MOVING + "discovery-move-capability"),
            storage(Defect.MOVE_IGNORED, MOVING + "move-data-resource", MOVING + "move-container",
                    MOVING + "move-keeps-identifier-content-and-links"),
            storage(Defect.MOVE_KEEPS_CONTAINER_ETAGS, MOVING + "move-updates-container-etags"),
            storage(Defect.MOVE_LEAVES_TOTALS, MOVING + "move-updates-container-totals"),
            storage(Defect.MOVE_DROPS_LINKS, MOVING + "move-keeps-identifier-content-and-links"),
            storage(Defect.MOVE_ACCEPTS_ANY_DESTINATION, MOVING + "move-invalid-destination-refused"),
            storage(Defect.MOVE_CONTAINER_LOSES_MEMBERS, MOVING + "move-container"),
            storage(Defect.MOVE_ALLOWS_CYCLES, MOVING + "move-container-into-itself-refused"),
            in(Deployment.DATA_MOVES_ONLY, Defect.CONTAINER_MOVES_WITHOUT_CAPABILITY,
                    MOVING + "move-container-refused-without-container-support"),
            in(Deployment.NO_MOVES, Defect.MOVES_WITHOUT_CAPABILITY, MOVING + "move-refused-without-capability"),
            never(Defect.MOVE_NOT_ANNOUNCED, MOVING + "move-announced-as-one-activity"),
            storage(Defect.MOVE_NAMES_CONTAINERS_REVERSED, MOVING + "move-notification"),
            storage(Defect.MOVE_CHECKS_ONLY_THE_CONTAINER, MOVING + "move-container-needs-delete-of-subtree"),
            storage(Defect.MOVE_APPLIED_PARTIALLY, MOVING + "move-container-needs-delete-of-subtree"),
            in(Deployment.RENAMING, Defect.RENAMING_MOVE_ANSWERS_204, MOVING + "move-new-identifier-response"),
            in(Deployment.RENAMING, Defect.OLD_IDENTIFIERS_FORGOTTEN, MOVING + "move-old-identifier-redirects"),
            in(Deployment.RENAMING, Defect.OLD_LINKSETS_FORGOTTEN, MOVING + "move-old-linkset-redirects"),
            in(Deployment.RENAMING, Defect.REDIRECTS_DISCLOSED, MOVING + "move-redirect-access-controlled",
                    MOVING + "move-linkset-redirect-access-controlled"),
            deployment(Deployment.RENAMING, MOVING + "move-preserves-identifier"),
            deployment(Deployment.DATA_MOVES_ONLY, MOVING + "move-capability-declares-preserves-identifier"),
            // pagination
            storage(Defect.FIRST_PAGE_LINKS_BACK, PAGINATION + "pagination-first-page"),
            storage(Defect.PAGES_REPEAT_THE_FIRST, PAGINATION + "pagination-next-page"),
            storage(Defect.LAST_PAGE_LINKS_ON, PAGINATION + "pagination-last-page"),
            in(Deployment.ONE_PAGE, Defect.LAST_PAGE_LINKS_ON, PAGINATION + "pagination-single-page"),
            storage(Defect.TOTAL_ITEMS_PER_PAGE, PAGINATION + "pagination-totalitems-all-pages"),
            // notifications
            storage(Defect.NOTIFICATION_SERVICE_WITHOUT_TYPES, NOTIFICATIONS + "notification-service-advertised"),
            storage(Defect.SUBSCRIPTION_ANSWERED_AS_JSON, NOTIFICATIONS + "subscription-create"),
            storage(Defect.SUBSCRIPTION_REQUESTS_UNCHECKED, NOTIFICATIONS + "subscription-missing-type-refused",
                    NOTIFICATIONS + "subscription-unadvertised-type-refused", NOTIFICATIONS + "subscription-missing-topic-refused"),
            storage(Defect.SUBSCRIBE_WITHOUT_READ_CHECK, NOTIFICATIONS + "subscription-after-revocation-refused"),
            never(Defect.CREATES_NOT_ANNOUNCED, NOTIFICATIONS + "notification-delivered-create"),
            never(Defect.UPDATES_NOT_ANNOUNCED, NOTIFICATIONS + "notification-delivered-update"),
            never(Defect.DELETES_NOT_ANNOUNCED, NOTIFICATIONS + "notification-delivered-delete"),
            storage(Defect.ACTOR_DISCLOSED, NOTIFICATIONS + "notification-actor-omitted"),
            storage(Defect.ENVELOPE_WITHOUT_STORAGE, NOTIFICATIONS + "notification-delivered-create"),
            in(Deployment.BATCHING, Defect.BATCHED_ACTIVITIES_MALFORMED,
                    NOTIFICATIONS + "notification-batched-activities-well-formed"),
            never(Defect.TOPICS_SHALLOW, NOTIFICATIONS + "notification-delivered-in-subcontainer"),
            storage(Defect.TOPICS_COVER_SIBLINGS, NOTIFICATIONS + "notification-scope-data-resource-only"),
            never(Defect.GRANT_INBOX_IGNORED, GRANTS + "access-grant-inbox-notified"),
            storage(Defect.SUBSCRIPTION_ENDED_ON_REVOCATION,
                    NOTIFICATIONS + "notification-subscription-survives-partial-revocation"),
            // access grants and requests
            storage(Defect.GRANT_SERVICE_NOT_A_CONTAINER, GRANTS + "access-grant-endpoint-is-container"),
            storage(Defect.GRANT_READ_BACK_INCOMPLETE, GRANTS + "access-grant-create", GRANTS + "access-grant-document-shape",
                    GRANTS + "access-request-create"),
            never(Defect.PUBLIC_GRANTS_IGNORED, ODRL + "getContainer-public-read", ODRL + "readDataResource-public-read"),
            storage(Defect.UNKNOWN_GRANT_PROPERTIES_REFUSED, GRANTS + "access-grant-extra-properties-accepted"),
            storage(Defect.ACCESS_EXTENSIONS_REFUSED, GRANTS + "access-grant-extensions-accepted"),
            storage(Defect.ACCESS_REQUESTS_NOT_CANCELLABLE, GRANTS + "access-request-cancel"),
            storage(Defect.REQUEST_SERVICE_WITHOUT_CONFORMS_TO, GRANTS + "access-service-conforms-to",
                    DISCOVERY + "discovery-additional-services-conform-to"),
            storage(Defect.PURPOSE_CONSTRAINTS_REFUSED, ODRL + "access-grant-left-operands-accepted"),
            storage(Defect.CONTAINER_GRANTS_REACH_CONTENTS, ODRL + "access-grant-container-target-not-contents"),
            never(Defect.ASSET_COLLECTIONS_IGNORED, ODRL + "access-grant-asset-collection",
                    ODRL + "access-grant-refinement-format", ODRL + "access-grant-refinement-type"),
            storage(Defect.GRANT_ASSIGNEE_NOT_REQUIRED, GRANTS + "access-grant-incomplete-refused"),
            storage(Defect.FILTERED_LISTING_WITHOUT_METADATA, CONTAINERS + "container-listing-filtered-metadata"),
            // access tokens
            storage(Defect.AUDIENCE_UNCHECKED, STORAGE_AUTHZ + "authz-token-wrong-audience-rejected"),
            storage(Defect.ISSUER_UNCHECKED, STORAGE_AUTHZ + "authz-token-wrong-issuer-rejected"),
            storage(Defect.NOT_BEFORE_UNCHECKED, STORAGE_AUTHZ + "authz-token-not-yet-valid-rejected"),
            storage(Defect.ISSUED_AT_UNCHECKED, STORAGE_AUTHZ + "authz-token-issued-in-future-rejected"),
            storage(Defect.PUBLIC_KEY_TAKEN_AS_MAC_SECRET, STORAGE_AUTHZ + "authz-token-hmac-public-key-rejected"),
            storage(Defect.PUBLIC_KEY_DER_TAKEN_AS_MAC_SECRET, STORAGE_AUTHZ + "authz-token-hmac-public-key-rejected"),
            storage(Defect.PUBLIC_JWK_TAKEN_AS_MAC_SECRET, STORAGE_AUTHZ + "authz-token-hmac-public-key-rejected"),
            storage(Defect.CHALLENGE_WITHOUT_REALM, DISCOVERY + "discovery-unauthorized-response-headers",
                    STORAGE_AUTHZ + "notification-service-challenge"),
            storage(Defect.WRITES_WITHOUT_CHALLENGE, STORAGE_AUTHZ + "anonymous-write-challenge"),
            // type index and type search
            storage(Defect.INDEX_SERVICE_WITHOUT_ENDPOINT, INDEX + "index-services-advertised"),
            storage(Defect.TYPE_INDEX_EMPTY, INDEX + "type-index-reflects-create"),
            storage(Defect.TYPE_INDEX_FOR_THE_OWNER_ONLY, INDEX + "type-index-lists-readable-types"),
            storage(Defect.INDEX_RESPONSES_SHAREABLE, INDEX + "type-index-not-shared", INDEX + "type-search-not-shared"),
            storage(Defect.SEARCH_PROFILE_DROPPED, INDEX + "type-search-by-type"),
            storage(Defect.TYPE_GROUPS_ORED, INDEX + "type-search-and-or"),
            storage(Defect.NATIVE_CLASSES_IGNORED, INDEX + "type-search-native-classes"),
            storage(Defect.NO_MATCH_IS_404, INDEX + "type-search-no-match", INDEX + "type-search-unindexed-relation",
                    INDEX + "type-search-structural-relation-not-indexed"),
            storage(Defect.DUPLICATE_GROUPS_REFUSED, INDEX + "type-search-duplicate-groups"),
            storage(Defect.AT_MEMBERS_CONSTRAIN, INDEX + "type-search-at-members-ignored"),
            storage(Defect.EMPTY_KEYS_MATCH_NOTHING, INDEX + "type-search-empty-key-absent"),
            storage(Defect.FILTER_GRAMMAR_UNCHECKED, INDEX + "type-search-empty-group-rejected",
                    INDEX + "type-search-type-not-array-rejected", INDEX + "type-search-bad-element-rejected",
                    INDEX + "type-search-relative-iri-rejected"),
            storage(Defect.MALFORMED_QUERY_ACCEPTED, INDEX + "type-search-malformed-json-rejected"),
            storage(Defect.QUERY_WITHOUT_CONTENT_TYPE_ACCEPTED, INDEX + "type-search-missing-content-type-rejected"),
            storage(Defect.ANY_QUERY_FORMAT_ACCEPTED, INDEX + "type-search-unsupported-format-rejected",
                    INDEX + "type-search-unsupported-format-accept-query"),
            storage(Defect.NO_ACCEPT_QUERY, INDEX + "type-search-unsupported-format-accept-query",
                    INDEX + "type-search-accept-query-advertised"),
            storage(Defect.SEARCH_IGNORES_ACCEPT, INDEX + "type-search-not-acceptable"),
            storage(Defect.STRUCTURAL_RELATIONS_INDEXED, INDEX + "type-search-structural-relation-not-indexed"),
            storage(Defect.UNINDEXED_RELATIONS_IGNORED, INDEX + "type-search-unindexed-relation"),
            storage(Defect.SEARCH_REMEMBERS_REVOKED, INDEX + "type-search-revoked-not-shown"),
            storage(Defect.LINK_TYPES_NOT_INDEXED, INDEX + "type-search-type-from-link-header"),
            storage(Defect.CONTENT_TYPES_NOT_INDEXED, INDEX + "type-search-type-from-content"),
            storage(Defect.INDEX_STALE_AFTER_UPDATE, INDEX + "type-search-reflects-update"),
            storage(Defect.INDEX_KEEPS_DELETED, INDEX + "type-search-reflects-delete"),
            storage(Defect.SEARCH_VARY_WITHOUT_ACCEPT, INDEX + "type-search-vary-accept"),
            storage(Defect.SEARCH_NOT_SAFE, INDEX + "type-search-safe"),
            storage(Defect.SEARCH_PAGES_REPEAT, INDEX + "type-search-next-page"),
            storage(Defect.LINKSET_RELATIONS_NOT_INDEXED, INDEX + "type-search-relation-filter"),
            storage(Defect.RELATION_GROUPS_ORED, INDEX + "type-search-relation-cnf"),
            storage(Defect.LINK_HEADER_RELATIONS_NOT_INDEXED, INDEX + "type-search-relation-from-link-header"),
            storage(Defect.COMPLEX_FILTERS_NARROWED, INDEX + "type-search-too-complex"),
            storage(Defect.UNKNOWN_PAGE_LINKS_ANSWERED, INDEX + "type-search-unrecognized-page-link"),
            storage(Defect.DESCRIPTION_ENUMERATES_RELATIONS, INDEX + "type-search-relations-not-enumerated"),
            storage(Defect.EXTENSION_FORMAT_UNFILTERED, INDEX + "type-search-extension-format-filtered"),
            storage(Defect.SEARCH_ITEM_METADATA_MALFORMED, INDEX + "type-search-result-item-metadata"),
            // webhook subscriptions and deliveries
            storage(Defect.NOTIFICATION_SERVICE_OMITS_SUITE, WEBHOOK + "webhook-service-conforms-to"),
            storage(Defect.SUBSCRIPTION_MISTYPED, WEBHOOK + "webhook-subscription-response"),
            storage(Defect.EXPIRES_REFUSED, WEBHOOK + "webhook-subscription-expires-supported"),
            storage(Defect.SUBSCRIPTIONS_UNLISTED, WEBHOOK + "webhook-subscription-listed"),
            storage(Defect.CANCELLED_SUBSCRIPTIONS_KEPT, WEBHOOK + "webhook-subscription-get-delete"),
            storage(Defect.DELIVERIES_AS_PLAIN_JSON, WEBHOOK + "webhook-delivery-lws-profile"),
            storage(Defect.DELIVERIES_UNSIGNED, WEBHOOK + "webhook-delivery-signed"),
            storage(Defect.SIGNATURE_OMITS_DIGEST, WEBHOOK + "webhook-signature-components"),
            storage(Defect.KEYID_WITHOUT_FRAGMENT, WEBHOOK + "webhook-signing-key-published"),
            never(Defect.DELIVERIES_NOT_RETRIED, WEBHOOK + "webhook-delivery-retried"),
            storage(Defect.SUBSCRIPTIONS_NEVER_DEACTIVATED, WEBHOOK + "webhook-subscription-deactivated"),
            // the authorization server
            as(RefAuthorizationServer.Defect.METADATA_WITHOUT_TOKEN_EXCHANGE, AS + "authz-server-metadata-well-known"),
            as(RefAuthorizationServer.Defect.METADATA_WITHOUT_TOKEN_TYPES, AS + "authz-metadata-subject-token-types"),
            as(RefAuthorizationServer.Defect.METADATA_TOKEN_TYPES_NOT_URIS, AS + "authz-metadata-subject-token-types-are-uris"),
            as(RefAuthorizationServer.Defect.METADATA_WITHOUT_IDENTIFIER_TYPES, AS + "authz-metadata-subject-identifier-types"),
            as(RefAuthorizationServer.Defect.METADATA_IDENTIFIER_TYPES_WITHOUT_HTTPS, AS + "authz-metadata-subject-identifier-types-include-https"),
            as(RefAuthorizationServer.Defect.ACCESS_TOKENS_LONG_LIVED, AS + "authz-access-token-short-lived"),
            as(RefAuthorizationServer.Defect.MISSING_PARAMETERS_MISREPORTED, AS + "authz-token-exchange-missing-resource",
                    AS + "authz-token-exchange-missing-subject-token"),
            as(RefAuthorizationServer.Defect.SUBJECT_BLAMED_ON_THE_CLIENT, "auth/cid/manifest#authn-cid-bad-signature",
                    "auth/cid/manifest#authn-cid-didkey-alg-none", "auth/oidc/manifest#authn-oidc-expired-id-token",
                    "auth/saml/manifest#authn-saml-unsigned"),
            as(RefAuthorizationServer.Defect.ID_TOKEN_DOCUMENT_ID_UNCHECKED, "auth/oidc/manifest#authn-oidc-document-id-mismatch"),
            as(RefAuthorizationServer.Defect.ID_TOKEN_CLIENT_NOT_IN_AUDIENCE, "auth/oidc/manifest#authn-oidc-audience-excludes-client"),
            as(RefAuthorizationServer.Defect.PUBLIC_KEY_TAKEN_AS_MAC_SECRET, "auth/cid/manifest#authn-cid-hmac-public-key",
                    "auth/cid/manifest#authn-cid-didkey-hmac-public-key", "auth/oidc/manifest#authn-oidc-hmac-public-key"),
            as(RefAuthorizationServer.Defect.PUBLIC_KEY_DER_TAKEN_AS_MAC_SECRET, "auth/cid/manifest#authn-cid-hmac-public-key",
                    "auth/cid/manifest#authn-cid-didkey-hmac-public-key", "auth/oidc/manifest#authn-oidc-hmac-public-key"),
            as(RefAuthorizationServer.Defect.PUBLIC_JWK_TAKEN_AS_MAC_SECRET, "auth/cid/manifest#authn-cid-hmac-public-key",
                    "auth/oidc/manifest#authn-oidc-hmac-public-key"),
            as(RefAuthorizationServer.Defect.ACCESS_TOKENS_FOR_WRONG_AUDIENCE, AS + "authz-token-exchange-valid",
                    AS + "authz-issued-token-accepted-by-storage", "auth/cid/manifest#authn-cid-valid-credential",
                    "auth/cid/manifest#authn-cid-didkey-valid-credential", "auth/oidc/manifest#authn-oidc-valid-id-token",
                    "auth/saml/manifest#authn-saml-valid-assertion"),
            as(RefAuthorizationServer.Defect.ACCESS_TOKEN_SUBJECT_REWRITTEN, "auth/cid/manifest#authn-cid-valid-credential",
                    "auth/cid/manifest#authn-cid-referenced-method", "auth/cid/manifest#authn-cid-didkey-valid-credential",
                    "auth/oidc/manifest#authn-oidc-valid-id-token", "auth/saml/manifest#authn-saml-valid-assertion"));

    /** Twins run at once; most of their time is spent waiting on a poll that never succeeds. */
    private static final int PARALLEL_TWINS = 24;

    private static Definitions definitions;

    @BeforeAll
    static void load() {
        Set<String> catalog = CatalogRepository.load(Path.of("..", "catalog")).stream()
                .map(Requirement::iri).collect(Collectors.toSet());
        definitions = DefinitionLoader.load(Path.of("..", "definitions"), catalog);
    }

    @Test
    void everyTwinFailsTheDefinitionsAimedAtIt() throws Exception {
        Map<String, TestDefinition> byId = definitions.tests().stream()
                .collect(Collectors.toMap(TestDefinition::id, t -> t));
        List<String> unknown = TWINS.stream().flatMap(t -> t.catches().stream()).filter(id -> !byId.containsKey(id))
                .distinct().toList();
        assertThat(unknown).as("definitions a twin names that do not exist").isEmpty();

        List<Future<List<String>>> runs = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(PARALLEL_TWINS)) {
            for (Twin twin : TWINS) {
                runs.add(pool.submit(() -> misses(twin, twin.catches().stream().map(byId::get).toList())));
            }
        }
        List<String> misses = new ArrayList<>();
        for (Future<List<String>> run : runs) {
            misses.addAll(run.get());
        }
        // Why each twin failed each definition, for a reviewer to check it failed for the right reason.
        java.nio.file.Files.writeString(Path.of("target", "broken-twins.txt"), String.join("\n\n", FAILURES));
        assertThat(misses).as("definitions a twin should have failed and did not").isEmpty();
    }

    private static final List<String> FAILURES = java.util.Collections.synchronizedList(new ArrayList<>());

    /** What went otherwise than failing, against {@code twin}, of the {@code tests} aimed at it. */
    private static List<String> misses(Twin twin, List<TestDefinition> tests) {
        // The fixture host binds a port the scenario found free a moment before, and with twins in
        // parallel another twin's server can take it first: such a twin runs again, on a new port (D-0125).
        for (int attempt = 1; ; attempt++) {
            try {
                return attempt(twin, tests);
            } catch (ProvisioningException e) {
                if (attempt == 3 || !String.valueOf(e.getMessage()).contains("Address already in use")) {
                    return List.of(twin.name() + ": " + e);
                }
            } catch (RuntimeException e) {
                return List.of(twin.name() + ": " + e);
            }
        }
    }

    private static List<String> attempt(Twin twin, List<TestDefinition> tests) {
        try (ReferenceScenario scenario = ReferenceScenario.start(Kind.SECURED)) {
            twin.deployment().apply(scenario.storage());
            twin.breaks().accept(scenario);
            Target target = new Target("twin", scenario.storageBaseUri(), "env", scenario.properties(),
                    new LinkedHashSet<>(scenario.capabilities()));
            RunResult run = Engine.run(target, definitions, tests, Engine.ProgressListener.NONE);
            List<String> out = new ArrayList<>();
            for (TestResult r : run.results()) {
                if (r.outcome() == twin.as()) {
                    FAILURES.add("== " + twin.name() + " (" + twin.deployment() + "): " + Results.describe(r));
                }
                if (r.outcome() != twin.as()) {
                    out.add(twin.name() + " (" + twin.deployment() + "): " + r.testId() + " was " + r.outcome()
                            + "\n" + Results.describe(r));
                }
            }
            return out;
        }
    }

    /**
     * Every server definition is caught by some twin: one here, or a whole-run twin of
     * {@link DefinitionsSelfTest}. A new definition needs a twin that fails it.
     */
    @Test
    void everyServerDefinitionIsCaughtBySomeTwin() {
        Set<String> caught = Stream.concat(TWINS.stream().flatMap(t -> t.catches().stream()),
                DefinitionsSelfTest.caughtByWholeRunTwins(definitions).stream()).collect(Collectors.toSet());
        Set<String> uncaught = definitions.tests().stream().map(TestDefinition::id).filter(id -> !caught.contains(id))
                .collect(Collectors.toCollection(TreeSet::new));
        assertThat(uncaught).as("server definitions no broken twin fails").isEmpty();
    }
}

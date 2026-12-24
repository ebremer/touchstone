package com.ebremer.touchstone.fixtures.definitions;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

import com.ebremer.touchstone.core.catalog.CatalogRepository;
import com.ebremer.touchstone.core.catalog.Requirement;
import com.ebremer.touchstone.core.definitions.DefinitionLoader;
import com.ebremer.touchstone.core.definitions.Definitions;
import com.ebremer.touchstone.core.definitions.TestDefinition;
import com.ebremer.touchstone.core.engine.Engine;
import com.ebremer.touchstone.core.exec.Target;
import com.ebremer.touchstone.core.results.Outcome;
import com.ebremer.touchstone.core.results.Results;
import com.ebremer.touchstone.core.results.RunResult;
import com.ebremer.touchstone.core.results.TestResult;
import com.ebremer.touchstone.fixtures.ReferenceScenario;
import com.ebremer.touchstone.fixtures.ReferenceScenario.Kind;
import com.ebremer.touchstone.fixtures.lws.Defect;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The self-test loop (DESIGN.md section 8) for the YAML-LD definitions: every definition runs
 * through the engine against the reference deployment, and against its broken twins.
 *
 * <p>Against the compliant deployment every test passes, except those whose precondition
 * describes another storage: one that presents a five-member container as one page, or that
 * moves no resources, or data resources only (D-0100). The trapped and the open deployments are
 * such storages, so each move test passes against one of the three. Against each broken twin
 * the tests that exist to catch its defect fail, and nothing else does: that is what shows they
 * can fail, which a test that only ever passes never shows (D-0017).
 */
class DefinitionsSelfTest {

    /**
     * The reference splits the five-member container into pages, so the test for a server that
     * presents it as one page does not apply to it; every other definition does.
     */
    private static final String SINGLE_PAGE = "core/pagination#pagination-single-page";
    /** The reference exposes no description properties in listings, so it describes no ExposedMetadata capability (D-0130). */
    private static final String NO_EXPOSED_METADATA = "core/linksets#discovery-exposed-metadata-capability";
    /** For a storage that describes no MoveResource capability: the open deployment. */
    private static final String NO_MOVES = "core/moving#move-refused-without-capability";
    /** For a storage that moves data resources but not containers: the trapped deployment. */
    private static final String NO_CONTAINER_MOVES = "core/moving#move-container-refused-without-container-support";
    /**
     * For a storage that moves containers, or says that it keeps identifiers: the compliant
     * deployment, not the trapped one.
     */
    private static final List<String> FULL_MOVES = List.of("core/moving#move-keeps-identifier-content-and-links",
            "core/moving#move-container", "core/moving#move-container-into-itself-refused",
            "core/moving#move-container-needs-delete-of-subtree");
    /** Every test that needs a MoveResource capability and nothing the open deployment lacks. */
    private static final List<String> ANY_MOVES = List.of("core/moving#discovery-move-capability",
            "core/moving#move-data-resource", "core/moving#move-updates-container-etags",
            "core/moving#move-invalid-destination-refused", "core/moving#move-capability-keeps-type-link",
            "core/moving#move-capability-declares-preserves-identifier", "core/moving#move-updates-container-totals",
            "core/moving#move-preserves-identifier");
    /** For a storage that says a moved resource gets a new identifier: the renaming deployment (D-0117). */
    private static final List<String> RENAMING_MOVES = List.of("core/moving#move-new-identifier-response",
            "core/moving#move-old-identifier-redirects", "core/moving#move-old-linkset-redirects",
            "core/moving#move-redirect-access-controlled",
            "core/moving#move-linkset-redirect-access-controlled");
    /** For a storage that sends notifications in batches: the batching deployment (D-0118). */
    private static final String BATCHES = "core/notifications#notification-batched-activities-well-formed";
    /** For a storage that says it keeps identifiers: every deployment but the renaming one. */
    private static final String KEEPS_IDENTIFIERS = "core/moving#move-keeps-identifier-content-and-links";
    /** The SHOULD the renaming deployment does not do: a moved resource keeps its identifier (D-0121). */
    private static final String PRESERVES_IDENTIFIERS = "core/moving#move-preserves-identifier";
    /** The SHOULD the trapped deployment does not do: its MoveResource says whether identifiers are kept (D-0121). */
    private static final String DECLARES_IDENTIFIERS = "core/moving#move-capability-declares-preserves-identifier";
    /** What the storage twin that never challenges and never forbids must fail. */
    static final List<String> BROKEN_STORAGE_CATCHES = List.of(
            "core/discovery#discovery-unauthorized-response-headers",
            "oauth/storage_authorization#getContainer-private-unauthorized",
            "oauth/storage_authorization#protected-resource-metadata",
            "oauth/storage_authorization#protected-resource-metadata-data-resource",
            "oauth/storage_authorization#notification-service-challenge",
            "oauth/storage_authorization#createDataResource-unauthorized",
            "oauth/storage_authorization#updateDataResource-unauthorized",
            "oauth/storage_authorization#deleteDataResource-unauthorized",
            "oauth/storage_authorization#anonymous-requests-answered-401",
            "oauth/storage_authorization#authz-denial-answered-403-or-404",
            "oauth/storage_authorization#authz-non-owner-read-rejected",
            "oauth/storage_authorization#authz-non-owner-write-rejected",
            "oauth/storage_authorization#authz-non-owner-delete-rejected",
            "oauth/storage_authorization#authz-expired-token-rejected",
            "oauth/storage_authorization#authz-token-bad-signature-rejected",
            "oauth/storage_authorization#authz-token-alg-none-rejected",
            "oauth/storage_authorization#authz-token-unknown-key-rejected",
            "access/manifest#access-grant-revoke",
            "access/odrl/manifest#access-grant-authenticated-agent",
            "access/manifest#access-grant-incomplete-refused",
            "access/odrl/manifest#access-grant-constraints-all-satisfied",
            "access/odrl/manifest#access-grant-refinement-format",
            "access/odrl/manifest#access-grant-refinement-type",
            "access/odrl/manifest#access-grant-container-target-not-contents",
            "access/odrl/manifest#access-grant-asset-collection",
            "access/odrl/manifest#access-grant-constraint-client",
            "core/moving#move-needs-create-in-destination",
            "core/moving#move-needs-delete-of-resource",
            "core/notifications#subscription-unreadable-topic-refused",
            "index/manifest#type-index-omits-unreadable-type",
            "index/manifest#type-search-authorization-filtered",
            "index/manifest#type-search-content-types-identical",
            "index/manifest#type-search-content-location-protected",
            "index/manifest#type-search-extension-format-filtered");
    /** What the storage twin that tells every subscriber everything, signed with a key it never published, must fail. */
    static final List<String> LEAKING_NOTIFICATIONS_CATCHES = List.of(
            "core/notifications#notification-not-delivered-for-unreadable-resource",
            "core/notifications#notification-stops-after-revocation",
            "notifications/webhook/manifest#webhook-signature-verifies");

    /**
     * Applies only where the server does not trust the harness's OpenID Provider beforehand, which one that
     * exchanges anything seems to (D-0162). It has a twin of its own in {@link BrokenTwinsSelfTest}.
     */
    private static final String NEEDS_NO_PRIOR_TRUST = "auth/oidc/manifest#authn-oidc-document-id-mismatch";

    /**
     * What the authorization server twin that exchanges anything must fail: every negative test of the suites
     * but one, and one more.
     */
    static Set<String> brokenAuthorizationServerCatches(Definitions definitions) {
        Set<String> expected = definitions.tests().stream()
                .filter(t -> t.module().equals("auth") && t.type().equals("NegativeTest"))
                .map(TestDefinition::id).collect(Collectors.toCollection(TreeSet::new));
        expected.remove(NEEDS_NO_PRIOR_TRUST);
        expected.add("oauth/authorization_server#authz-token-exchange-invalid-resource");
        return expected;
    }

    /** Every definition a whole-run twin of this class fails (BrokenTwinsSelfTest#everyServerDefinitionIsCaughtBySomeTwin). */
    static Set<String> caughtByWholeRunTwins(Definitions definitions) {
        Set<String> caught = new TreeSet<>(brokenAuthorizationServerCatches(definitions));
        caught.addAll(BROKEN_STORAGE_CATCHES);
        caught.addAll(LEAKING_NOTIFICATIONS_CATCHES);
        return caught;
    }

    private static Definitions definitions;

    @BeforeAll
    static void load() {
        Set<String> catalog = CatalogRepository.load(Path.of("..", "catalog")).stream()
                .map(Requirement::iri).collect(Collectors.toSet());
        definitions = DefinitionLoader.load(Path.of("..", "definitions"), catalog);
    }

    @Test
    void everyDefinitionPassesAgainstTheReferenceDeployment() {
        try (ReferenceScenario scenario = ReferenceScenario.start(Kind.SECURED)) {
            RunResult run = run(scenario);

            assertThat(run.results()).hasSize(definitions.tests().size());
            Set<String> expected = new TreeSet<>(RENAMING_MOVES);
            expected.addAll(List.of(SINGLE_PAGE, NO_EXPOSED_METADATA, NO_MOVES, NO_CONTAINER_MOVES, BATCHES));
            assertThat(notPassed(run).keySet()).as(details(run)).isEqualTo(expected);
            assertThat(notPassed(run).values()).containsOnly(Outcome.INAPPLICABLE);
            assertThat(run.conformant()).isTrue();
            // Every test container, grant and access request is gone, and the run root with them.
            assertThat(scenario.storage().residue()).as("left on the storage").isEmpty();
        }
    }

    /**
     * The traps a client session sets (CLIENT-TESTING.md section 6.1) are behaviour the drafts
     * allow, so a MUST definition that fails against them assumes what the drafts leave open. One
     * trap takes away an optional feature, combined updates, so the two tests that need them do not
     * apply: they are inapplicable, never failed (D-0089). Another does not do what a SHOULD asks:
     * the storage that moves only data resources does not say whether it keeps their identifiers,
     * so that SHOULD fails and the run is still conformant (D-0121).
     */
    @Test
    void everyDefinitionPassesAgainstATrappedReferenceDeployment() {
        try (ReferenceScenario scenario = ReferenceScenario.start(Kind.TRAPPED)) {
            RunResult run = run(scenario);

            Set<String> expected = new TreeSet<>(FULL_MOVES);
            expected.addAll(RENAMING_MOVES);
            expected.addAll(List.of(SINGLE_PAGE, NO_EXPOSED_METADATA, NO_MOVES, BATCHES,
                    "index/manifest#type-search-reflects-update", "core/linksets#linkset-replaced-by-combined-update"));
            assertNotPassed(run, expected, Set.of(DECLARES_IDENTIFIERS));
            assertThat(run.results()).filteredOn(r -> r.testId().endsWith("#type-search-reflects-update"))
                    .singleElement().extracting(TestResult::reason).asString().contains("Preference-Applied");
            assertThat(scenario.storage().residue()).as("left on the storage").isEmpty();
        }
    }

    @Test
    void anOpenStorageMakesEveryAuthenticationTestInapplicable() {
        try (ReferenceScenario scenario = ReferenceScenario.start(Kind.OPEN)) {
            RunResult run = run(scenario);

            // It declares no capability: neither Authentication nor a fixture host it can reach.
            Set<String> needAuthentication = definitions.tests().stream()
                    .filter(t -> t.requires().contains("Authentication") || t.requires().contains("ReachableFixtures"))
                    .map(TestDefinition::id).collect(Collectors.toCollection(TreeSet::new));
            Set<String> expected = new TreeSet<>(needAuthentication);
            expected.add(SINGLE_PAGE);
            expected.add(NO_EXPOSED_METADATA);
            // It moves nothing, so only the test of a storage that moves nothing applies.
            expected.addAll(ANY_MOVES);
            expected.addAll(FULL_MOVES);
            expected.addAll(RENAMING_MOVES);
            expected.add(NO_CONTAINER_MOVES);
            assertThat(notPassed(run).keySet()).as(details(run)).isEqualTo(expected);
            assertThat(notPassed(run).values()).containsOnly(Outcome.INAPPLICABLE);
            assertThat(scenario.storage().residue()).isEmpty();
        }
    }

    /**
     * A storage that gives a moved resource a new identifier, and says so, is as compliant as one
     * that keeps it (lws10-core section 8.6): every definition passes against it, those of a
     * storage that keeps identifiers aside (D-0117), but the SHOULD that it keep them (D-0121).
     */
    @Test
    void everyDefinitionPassesAgainstARenamingReferenceDeployment() {
        try (ReferenceScenario scenario = ReferenceScenario.start(Kind.SECURED)) {
            scenario.storage().moveCapability(true, false);
            RunResult run = run(scenario);

            assertNotPassed(run, Set.of(SINGLE_PAGE, NO_EXPOSED_METADATA, NO_MOVES, NO_CONTAINER_MOVES,
                    KEEPS_IDENTIFIERS, BATCHES),
                    Set.of(PRESERVES_IDENTIFIERS));
            assertThat(scenario.storage().residue()).as("left on the storage").isEmpty();
        }
    }

    /**
     * A storage that sends a subscription's notifications in batches is as compliant as one that
     * sends them one by one (lws10-core section 9.2.4): every definition passes against it, those
     * the secured deployment leaves inapplicable aside, and the batching definition applies (D-0118).
     */
    @Test
    void everyDefinitionPassesAgainstABatchingReferenceDeployment() {
        try (ReferenceScenario scenario = ReferenceScenario.start(Kind.SECURED)) {
            scenario.storage().batchNotifications(true);
            RunResult run = run(scenario);

            Set<String> expected = new TreeSet<>(RENAMING_MOVES);
            expected.addAll(List.of(SINGLE_PAGE, NO_EXPOSED_METADATA, NO_MOVES, NO_CONTAINER_MOVES));
            assertThat(notPassed(run).keySet()).as(details(run)).isEqualTo(expected);
            assertThat(notPassed(run).values()).containsOnly(Outcome.INAPPLICABLE);
            assertThat(scenario.storage().residue()).as("left on the storage").isEmpty();
        }
    }

    /**
     * A storage that pages at eight members and still links the one page of a five-member listing:
     * the single-page definition applies to it and passes, and those of a listing split into pages
     * do not apply (D-0117).
     */
    @Test
    void theSinglePageDefinitionPassesAgainstAStorageWithLongPages() {
        try (ReferenceScenario scenario = ReferenceScenario.start(Kind.SECURED)) {
            scenario.storage().paging(8, true);
            List<TestDefinition> pagination = definitions.tests().stream()
                    .filter(t -> t.id().startsWith("core/pagination#")).toList();
            Target target = new Target("reference", scenario.storageBaseUri(), "env", scenario.properties(),
                    new LinkedHashSet<>(scenario.capabilities()));
            RunResult run = Engine.run(target, definitions, pagination, Engine.ProgressListener.NONE);

            assertThat(run.results()).filteredOn(r -> r.outcome() == Outcome.PASSED).extracting(TestResult::testId)
                    .as(details(run)).containsExactly(SINGLE_PAGE);
            assertThat(notPassed(run).values()).containsOnly(Outcome.INAPPLICABLE);
        }
    }

    /**
     * A storage that serves its description only as application/lws+cid, the media type before the
     * 23 November 2026 draft, and answers a request for application/cid alone with its root container
     * (RFC 9110 section 12.5.1 lets a server disregard Accept), as lwsd 0.0.7 does. The root container
     * describes no capability, which says nothing of the storage's: the reference still moves
     * resources and describes a MoveResource capability, so the definition for a storage that
     * describes none must not apply, where it once failed (D-0125). No moving definition fails it.
     */
    @Test
    void aRootContainerIsNotTakenForAStorageDescriptionThatDescribesNoMoves() {
        try (ReferenceScenario scenario = ReferenceScenario.start(Kind.SECURED)) {
            scenario.storage().inject(Defect.DESCRIPTION_ONLY_AS_LWS_CID);
            List<TestDefinition> moving = definitions.tests().stream()
                    .filter(t -> t.id().startsWith("core/moving#")).toList();
            Target target = new Target("reference", scenario.storageBaseUri(), "env", scenario.properties(),
                    new LinkedHashSet<>(scenario.capabilities()));
            RunResult run = Engine.run(target, definitions, moving, Engine.ProgressListener.NONE);

            assertThat(notPassed(run)).as(details(run)).containsEntry(NO_MOVES, Outcome.INAPPLICABLE);
            assertThat(failed(run)).as(details(run)).isEmpty();
            assertThat(notPassed(run)).as(details(run)).doesNotContainValue(Outcome.CANT_TELL);
        }
    }

    /**
     * An authorization server that keeps an OpenID Provider's JWKS and does not fetch it again for a
     * {@code kid} it lacks, over two runs. The harness's provider has a new key in each, so the second
     * run's valid ID Token is refused, which is no fault of the server's; with the key pinned by the
     * target ({@code oidc.opKey}, D-0166) both runs pass, and its negative tests with them. The fixture host is at
     * {@code http}, so that the refusal is no finding whatever its reason (EXECUTION.md section 5.3, D-0175).
     */
    @Test
    void aPinnedProviderKeyServesAVerifierThatKeepsTheProvidersKeys() throws Exception {
        List<TestDefinition> openid = definitions.tests().stream()
                .filter(t -> t.id().startsWith("auth/oidc/")).toList();
        for (boolean pinned : List.of(false, true)) {
            try (ReferenceScenario scenario = ReferenceScenario.start(Kind.SECURED)) {
                scenario.authorizationServer().keepProviderKeys();
                Map<String, String> properties = new LinkedHashMap<>(scenario.properties());
                if (pinned) {
                    properties.put("oidc.opKey", new ECKeyGenerator(Curve.P_256).generate().toJSONString());
                }
                Target target = new Target("reference", scenario.storageBaseUri(), "env", properties,
                        new LinkedHashSet<>(scenario.capabilities()));
                RunResult first = Engine.run(target, definitions, openid, Engine.ProgressListener.NONE);
                RunResult second = Engine.run(target, definitions, openid, Engine.ProgressListener.NONE);

                assertThat(notPassed(first)).as(details(first)).isEmpty();
                assertThat(notPassed(second)).as(details(second)).isEqualTo(
                        pinned ? Map.of() : Map.of("auth/oidc/manifest#authn-oidc-valid-id-token", Outcome.INAPPLICABLE));
            }
        }
    }

    /** A token endpoint that exchanges anything: every credential defect goes unnoticed. */
    @Test
    void theAuthenticationNegativeTestsFailAgainstABrokenAuthorizationServer() {
        try (ReferenceScenario scenario = ReferenceScenario.start(Kind.BROKEN_AUTHORIZATION_SERVER)) {
            RunResult run = run(scenario);

            Set<String> expected = brokenAuthorizationServerCatches(definitions);
            assertThat(failed(run)).as(details(run)).isEqualTo(expected);
            assertThat(expected).hasSize(31);
            assertThat(notPassed(run)).as(details(run)).containsEntry(NEEDS_NO_PRIOR_TRUST, Outcome.INAPPLICABLE);
            assertThat(notPassed(run)).as(details(run)).doesNotContainValue(Outcome.CANT_TELL);
        }
    }

    /** A storage that never challenges and never forbids: every access-control test notices. */
    @Test
    void theAccessControlTestsFailAgainstABrokenStorage() {
        try (ReferenceScenario scenario = ReferenceScenario.start(Kind.BROKEN_STORAGE)) {
            RunResult run = run(scenario);

            assertThat(failed(run)).as(details(run)).containsExactlyInAnyOrderElementsOf(BROKEN_STORAGE_CATCHES);
            // It reveals no authorization server, so everything that needs one is inapplicable,
            // not failed: the harness cannot tell what it cannot reach.
            assertThat(notPassed(run)).as(details(run)).doesNotContainValue(Outcome.CANT_TELL);
        }
    }

    /**
     * A storage that delivers notifications to subscribers who may not read the resource, and
     * signs them with a key it does not publish: the delivery-time authorization tests and the
     * signature verification test notice, and nothing else does.
     */
    @Test
    void theDeliveryAuthorizationTestsFailAgainstALeakingStorage() {
        try (ReferenceScenario scenario = ReferenceScenario.start(Kind.BROKEN_NOTIFICATIONS)) {
            RunResult run = run(scenario);

            assertThat(failed(run)).as(details(run)).containsExactlyInAnyOrderElementsOf(LEAKING_NOTIFICATIONS_CATCHES);
            assertThat(notPassed(run)).as(details(run)).doesNotContainValue(Outcome.CANT_TELL);
        }
    }

    private static RunResult run(ReferenceScenario scenario) {
        Target target = new Target("reference", scenario.storageBaseUri(), "env", scenario.properties(),
                new LinkedHashSet<>(scenario.capabilities()));
        return Engine.run(target, definitions, definitions.tests(), Engine.ProgressListener.NONE);
    }

    /**
     * Every definition passed but those {@code inapplicable}, which did not apply, and the
     * {@code missedShoulds}, SHOULD definitions a legal deployment does not do and fails (D-0121);
     * the run is conformant.
     */
    private static void assertNotPassed(RunResult run, Set<String> inapplicable, Set<String> missedShoulds) {
        Map<String, Outcome> expected = new TreeMap<>();
        inapplicable.forEach(id -> expected.put(id, Outcome.INAPPLICABLE));
        missedShoulds.forEach(id -> expected.put(id, Outcome.FAILED));
        assertThat(new TreeMap<>(notPassed(run))).as(details(run)).isEqualTo(expected);
        assertThat(run.results()).filteredOn(r -> missedShoulds.contains(r.testId()))
                .allSatisfy(r -> assertThat(r.decidesConformance()).isFalse());
        assertThat(run.conformant()).isTrue();
    }

    private static Map<String, Outcome> notPassed(RunResult run) {
        Map<String, Outcome> out = new LinkedHashMap<>();
        run.results().stream().filter(r -> r.outcome() != Outcome.PASSED)
                .forEach(r -> out.put(r.testId(), r.outcome()));
        return out;
    }

    private static Set<String> failed(RunResult run) {
        return run.results().stream().filter(r -> r.outcome() == Outcome.FAILED)
                .map(TestResult::testId).collect(Collectors.toCollection(TreeSet::new));
    }

    private static String details(RunResult run) {
        List<String> lines = run.results().stream().filter(r -> r.outcome() != Outcome.PASSED)
                .map(Results::describe).toList();
        return String.join("\n\n", lines);
    }
}

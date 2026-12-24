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
    record Legal(String name, Consumer<ReferenceScenario> chooses, Map<String, Outcome> outcomes) {
    }

    @SafeVarargs
    private static Legal storage(Choice choice, Map.Entry<String, Outcome>... outcomes) {
        return new Legal(choice.name(), s -> s.storage().choose(choice), Map.ofEntries(outcomes));
    }

    private static Map.Entry<String, Outcome> passes(String id) {
        return entry(id, Outcome.PASSED);
    }

    private static Map.Entry<String, Outcome> doesNotApply(String id) {
        return entry(id, Outcome.INAPPLICABLE);
    }

    /** Only a SHOULD may be missed: {@link #noMustDefinitionIsExpectedToFail} holds this list to it. */
    private static Map.Entry<String, Outcome> misses(String id) {
        return entry(id, Outcome.FAILED);
    }

    private static final String CONTAINERS = "core/containers#";
    private static final String DATA = "core/data_resources#";
    private static final String MOVING = "core/moving#";
    private static final String NOTIFICATIONS = "core/notifications#";
    private static final String STORAGE_AUTHZ = "core/storage_authorization#";
    private static final String AS = "core/authorization_server#";
    private static final String CONDITIONAL = "core/conditional_requests#";
    private static final String LINKSETS = "core/linksets#";
    private static final String WEBHOOK = "notifications/webhook/manifest#";

    static final List<Legal> CHOICES = List.of(
            storage(Choice.FORGED_LINKSET_LINK_REFUSED,
                    doesNotApply(DATA + "create-server-managed-links-protected")),
            storage(Choice.ANONYMOUS_DELETE_ANSWERED_404, passes(STORAGE_AUTHZ + "deleteDataResource-unauthorized")),
            storage(Choice.PUT_IN_ANOTHER_TYPE_REFUSED,
                    doesNotApply(CONTAINERS + "contained-resource-format-after-replace")),
            storage(Choice.GRANTS_REFUSED,
                    doesNotApply(NOTIFICATIONS + "subscription-after-revocation-refused"),
                    doesNotApply(NOTIFICATIONS + "notification-stops-after-revocation"),
                    doesNotApply(NOTIFICATIONS + "notification-subscription-survives-partial-revocation")),
            storage(Choice.GRANTS_NOT_DELETABLE,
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
                    passes(CONDITIONAL + "conditional-delete-stale-if-match-412"),
                    passes(CONDITIONAL + "conditional-patch-stale-if-match-412"),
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
            new Legal("AS " + RefAuthorizationServer.Choice.MISSING_RESOURCE_IS_INVALID_TARGET,
                    s -> s.authorizationServer().choose(RefAuthorizationServer.Choice.MISSING_RESOURCE_IS_INVALID_TARGET),
                    Map.of(AS + "authz-token-exchange-missing-resource", Outcome.PASSED)));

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
                    RunResult run = run(legal.chooses(),
                            legal.outcomes().keySet().stream().sorted().filter(byId::containsKey).map(byId::get).toList());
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
     * Every choice that can be made with the others, made at once, against all of {@code core/}: no MUST
     * definition fails, those no choice above names included.
     */
    @Test
    void noMustDefinitionOfTheCoreFailsWhateverTheStorageChooses() {
        Set<Choice> choices = EnumSet.allOf(Choice.class);
        // These leave the others nothing to do, or say the opposite of one of them.
        choices.removeAll(EnumSet.of(Choice.GRANTS_REFUSED, Choice.ONLY_CONTAINERS_MOVE,
                Choice.MOVES_ANNOUNCED_AS_DELETE_AND_CREATE));
        RunResult run = run(s -> {
            choices.forEach(s.storage()::choose);
            s.authorizationServer().choose(RefAuthorizationServer.Choice.MISSING_RESOURCE_IS_INVALID_TARGET);
        }, definitions.tests().stream().filter(t -> t.id().startsWith("core/")).toList());

        Map<String, Outcome> undecided = new TreeMap<>();
        run.results().stream().filter(r -> r.outcome() == Outcome.FAILED || r.outcome() == Outcome.CANT_TELL)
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
                java.util.Arrays.stream(Choice.values()).map(Choice::name).toArray(String[]::new));
    }

    private static RunResult run(Consumer<ReferenceScenario> chooses, List<TestDefinition> tests) {
        // As in BrokenTwinsSelfTest: another deployment's server may take the fixture host's port first (D-0125).
        for (int attempt = 1; ; attempt++) {
            try (ReferenceScenario scenario = ReferenceScenario.start(Kind.SECURED)) {
                chooses.accept(scenario);
                Target target = new Target("legal", scenario.storageBaseUri(), "env", scenario.properties(),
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

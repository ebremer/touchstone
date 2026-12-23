package com.ebremer.touchstone.clients;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.ebremer.touchstone.fixtures.lws.Traps;
import org.junit.jupiter.api.Test;

/** What the session page has words for, against what the session API can say. */
class SessionPageTest {

    /** A trap without a text is one the page keeps from the client's developer. */
    @Test
    void thePageHasATextForEveryTrap() throws Exception {
        Set<String> traps = Arrays.stream(Traps.class.getRecordComponents()).map(RecordComponent::getName)
                .collect(Collectors.toCollection(TreeSet::new));
        // Said with its number of seconds, and one that is no setting of the storage's.
        traps.remove("indexLag");
        traps.add("linksetPutOnlyForDataResources");
        assertThat(keys("TRAPS")).isEqualTo(traps);
    }

    /** The API refuses to start the task of a rule the session cannot judge, whichever the reason: the page offers none. */
    @Test
    void thePageOffersNoTaskItsSessionRefuses() throws Exception {
        Set<String> reasons = new TreeSet<>(Session.unavailable(TestRules.RULES, true, false).values());
        reasons.addAll(Session.unavailable(TestRules.RULES, false, false).values());
        assertThat(reasons).containsExactly("origin", "proxy");
        assertThat(keys("NOT_HERE")).isEqualTo(reasons);
    }

    /** The members of an object literal of the page's script. */
    private static Set<String> keys(String name) throws Exception {
        String script;
        try (var in = ClientLab.class.getResourceAsStream("static/session.js")) {
            script = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        var literal = Pattern.compile("const " + name + " = \\{\\n(.*?)\\n  \\};", Pattern.DOTALL).matcher(script);
        assertThat(literal.find()).as(name).isTrue();
        List<String> lines = literal.group(1).lines().toList();
        return lines.stream().map(l -> l.strip().split(":", 2)[0]).collect(Collectors.toCollection(TreeSet::new));
    }
}

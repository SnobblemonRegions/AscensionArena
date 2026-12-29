package com.ascensionlib.arena;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class RulesTest {
    private static final List<Integer> COUNTS = List.of(1, 3, 6), LEGENDS = List.of(0, 1, Rules.ANY);

    private static List<Boolean> party(String letters) { return letters.chars().mapToObj(c -> c == 'L').toList(); }

    private static Rules rules(int count, int legends) { return new Rules(50, count, legends, 90, "classic", false); }

    @Test void onlyTheChoicesOnThePageCanBeMade() {
        assertEquals(100, Rules.LOBBY.with("level", "100").level());
        assertEquals("volcano", Rules.LOBBY.with("gym", "volcano").gym());
        for (var wrong : List.of(List.of("level", "101"), List.of("count", "7"), List.of("count", "0"), List.of("legends", "-1"), List.of("turn", "1"), List.of("gym", "../x"), List.of("gym", ""), List.of("", "")))
            assertEquals(Rules.LOBBY, Rules.LOBBY.with(wrong.get(0), wrong.get(1)));
    }

    @Test void aDraftNeedsNoPartyAndLendsAtALevel() {
        var draft = Rules.LOBBY.with("level", "0").with("teams", "draft");
        assertTrue(draft.draft());
        assertEquals(50, draft.level());
        assertEquals(draft, draft.with("level", "0"));
        assertEquals("", draft.refuses(List.of()));
        assertTrue(draft.with("count", "6").with("legends", "1").with("turn", "45").with("gym", "volcano").with("level", "100").draft());
        assertFalse(draft.with("teams", "own").draft());
    }

    @Test void aPartyThatCannotFightHearsWhy() {
        assertEquals("", Rules.NORMAL.refuses(party("LLLLLL")));
        assertEquals("Put 6 Pokémon in your party first. You have 5.", Rules.NORMAL.refuses(party("nnnnn")));
        assertEquals("", Rules.RANKED.refuses(party("Lnnnnn")));
        assertEquals("Only 1 legendary Pokémon is allowed. You need 5 others.", Rules.RANKED.refuses(party("LLnnnn")));
        assertEquals("", rules(3, 1).refuses(party("LLLLnn")));
        assertNotEquals("", rules(3, 0).refuses(party("LLLLnn")));
        assertNotEquals("", rules(1, 0).refuses(party("L")));
    }

    @Test void picking() {
        var party = party("nnLLnn");
        assertEquals(List.of(0, 1, 2), rules(3, 1).first(party));
        assertEquals(List.of(0, 1, 4), rules(3, 0).first(party));
        assertEquals(List.of(1, 2), rules(3, 1).press(List.of(0, 1, 2), 0, party), "a second press takes it out");
        assertEquals(List.of(0, 1, 3), rules(3, 1).press(List.of(0, 1, 2), 3, party), "the legendary one makes room");
        assertEquals(List.of(0, 1, 5), rules(3, 1).press(List.of(0, 1, 2), 5, party), "a full team gives up its last");
        assertEquals(List.of(0, 1, 4), rules(3, 0).press(List.of(0, 1, 4), 2, party), "not allowed at all");
        assertEquals(List.of(4, 0, 1, 2, 3, 5), rules(6, Rules.ANY).press(List.of(0, 1, 2, 3, 4, 5), 4, party), "everybody goes: this one first");
    }

    /** Whatever is pressed, the team that goes in the end is allowed. */
    @Test void noPressBreaksTheRules() {
        var random = new Random(3);
        for (int round = 0; round < 20_000; round++) {
            var party = new ArrayList<Boolean>();
            for (int i = random.nextInt(6); i >= 0; i--) party.add(random.nextInt(3) == 0);
            var rules = rules(COUNTS.get(random.nextInt(3)), LEGENDS.get(random.nextInt(3)));
            if (!rules.refuses(party).isEmpty()) continue;
            var picks = rules.first(party);
            for (int press = 0; press < 8; press++) {
                var team = rules.fill(picks, party);
                assertEquals(rules.count(), team.size(), rules + " " + party + " " + picks);
                assertEquals(team.size(), new HashSet<>(team).size());
                assertTrue(team.stream().filter(party::get).count() <= rules.legends(), rules + " " + party + " " + picks);
                picks = rules.press(picks, random.nextInt(8) - 1, party);
            }
        }
    }

    @Test void theHostDecidesWhetherOthersMayWatchAndNoOtherRuleChangesThat() {
        assertTrue(Rules.LOBBY.watch() && Rules.NORMAL.watch() && Rules.DRAFT_RANKED.watch());
        var closed = Rules.LOBBY.with("watch", "no");
        assertFalse(closed.watch());
        for (var one : List.of(List.of("teams", "draft"), List.of("teams", "own"), List.of("level", "100"), List.of("count", "6"), List.of("legends", "1"), List.of("turn", "0"), List.of("gym", "volcano")))
            assertFalse(closed.with(one.get(0), one.get(1)).watch(), one.toString());
        assertEquals(Rules.LOBBY, closed.with("watch", "yes"));
        assertEquals(closed, closed.with("watch", "maybe"));
    }
}

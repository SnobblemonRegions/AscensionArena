package com.ascensionlib.arena;

import static org.junit.jupiter.api.Assertions.*;

import com.ascensionlib.arena.Matchmaker.Mode;
import com.ascensionlib.arena.Matchmaker.Ticket;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MatchmakerTest {
    private static final Matchmaker.Tired NEVER = (mode, a, b) -> false, ALWAYS = (mode, a, b) -> true;
    private static final Set<Mode> BOTH = Set.of(Mode.NORMAL, Mode.RANKED), NORMAL = Set.of(Mode.NORMAL), RANKED = Set.of(Mode.RANKED);

    private static Ticket ticket(Set<Mode> modes, int level, long since) { return ticket(modes.stream().collect(java.util.stream.Collectors.toMap(mode -> mode, mode -> level)), since); }

    private static Ticket ticket(java.util.Map<Mode, Integer> levels, long since) { return new Ticket(UUID.randomUUID(), levels, since); }

    @Test void nobodyFightsAloneOrInDifferentModes() {
        assertNull(Matchmaker.find(List.of(), 0, NEVER));
        assertNull(Matchmaker.find(List.of(ticket(BOTH, 0, 0)), 0, NEVER));
        assertNull(Matchmaker.find(List.of(ticket(NORMAL, 0, 0), ticket(RANKED, 0, 0)), 999_999, NEVER));
        assertEquals(Mode.NORMAL, Matchmaker.find(List.of(ticket(NORMAL, 0, 0), ticket(BOTH, 0, 0)), 0, NEVER).mode());
        assertEquals(Mode.RANKED, Matchmaker.find(List.of(ticket(BOTH, 0, 0), ticket(BOTH, 0, 0)), 0, NEVER).mode());
    }

    @Test void theClosestRankComesFirstThenWhoWaitedLongest() {
        var me = ticket(RANKED, 1000, 0);
        var near = ticket(RANKED, 1050, 0);
        var far = ticket(RANKED, 1190, 0);
        assertEquals(Set.of(me, near), pair(List.of(far, me, near), 0));
        var late = ticket(RANKED, 1000, 5_000);
        var early = ticket(RANKED, 1000, 1_000);
        var soon = ticket(RANKED, 1000, 2_000);
        assertEquals(Set.of(early, soon), pair(List.of(early, soon), 6_000));
        assertTrue(pair(List.of(late, soon, early), 6_000).contains(early));
    }

    private static Set<Ticket> pair(List<Ticket> all, long now) {
        var match = Matchmaker.find(all, now, NEVER);
        return Set.of(match.one(), match.other());
    }

    @Test void standardAndDraftKeepTheirOwnRanks() {
        assertNull(Matchmaker.find(List.of(ticket(RANKED, 0, 0), ticket(Set.of(Mode.DRAFT_RANKED), 0, 0)), 999_999, NEVER));
        var one = ticket(java.util.Map.of(Mode.RANKED, 1000, Mode.DRAFT_RANKED, 300), 0);
        assertEquals(Mode.DRAFT_RANKED, Matchmaker.find(List.of(one, ticket(java.util.Map.of(Mode.RANKED, 1100, Mode.DRAFT_RANKED, 350), 0)), 0, NEVER).mode(), "where they are closer");
        assertEquals(Mode.RANKED, Matchmaker.find(List.of(one, ticket(java.util.Map.of(Mode.RANKED, 1100, Mode.DRAFT_RANKED, 900), 0)), 0, NEVER).mode());
        assertEquals(Mode.DRAFT_RANKED, Matchmaker.find(List.of(one, ticket(java.util.Map.of(Mode.RANKED, 1000, Mode.DRAFT_RANKED, 300), 0)), 0, (mode, a, b) -> mode == Mode.RANKED).mode(), "tired of each other in one only");
        var all = Set.of(Mode.NORMAL, Mode.RANKED, Mode.DRAFT, Mode.DRAFT_RANKED);
        assertEquals(Mode.RANKED, Matchmaker.find(List.of(ticket(all, 0, 0), ticket(all, 0, 2)), 5, NEVER).mode());
        assertEquals(Mode.DRAFT_RANKED, Matchmaker.find(List.of(ticket(all, 0, 0), ticket(all, 0, 1)), 5, NEVER).mode());
    }

    @Test void theSearchGetsWiderEveryFifteenSeconds() {
        var all = List.of(ticket(RANKED, 0, 0), ticket(RANKED, 600, 100_000));
        assertEquals(200, Matchmaker.reach(14_999));
        assertEquals(400, Matchmaker.reach(15_000));
        assertNull(Matchmaker.find(all, 29_999, NEVER));
        assertNotNull(Matchmaker.find(all, 30_000, NEVER));
        assertNotNull(Matchmaker.find(List.of(ticket(RANKED, 0, 0), ticket(RANKED, 9000, 0)), 120_000, NEVER));
    }

    @Test void twoWhoFoughtEnoughTodayMeetInNormalOrLast() {
        assertEquals(Mode.NORMAL, Matchmaker.find(List.of(ticket(BOTH, 0, 0), ticket(BOTH, 0, 0)), 0, ALWAYS).mode());
        var ranked = List.of(ticket(RANKED, 0, 0), ticket(RANKED, 0, 0));
        assertNull(Matchmaker.find(ranked, 44_999, ALWAYS));
        assertEquals(Mode.RANKED, Matchmaker.find(ranked, 45_000, ALWAYS).mode());
    }
}

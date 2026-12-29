package com.ascensionlib.arena;

import static org.junit.jupiter.api.Assertions.*;

import com.ascensionlib.arena.Draft.Card;
import com.ascensionlib.arena.Draft.Turn;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class DraftTest {
    /** The first two are legendary. */
    private static List<Card> cards() {
        var out = new ArrayList<Card>();
        for (int i = 0; i < Draft.CARDS; i++) out.add(new Card("mon" + i, i < 2));
        return out;
    }

    private static Draft past(Draft draft) {
        draft.press(0, 18); draft.press(0, 19); assertTrue(draft.lock(0));
        draft.press(1, 16); draft.press(1, 17); assertTrue(draft.lock(1));
        return draft;
    }

    @Test void theTurnsAreThoseOfTheMock() {
        assertEquals(List.of(new Turn(0, 2, true), new Turn(1, 2, true), new Turn(1, 1, false), new Turn(0, 2, false), new Turn(1, 2, false), new Turn(0, 2, false), new Turn(1, 2, false), new Turn(0, 2, false), new Turn(1, 1, false)), Draft.turns(6));
        for (int count : new int[] {1, 3, 6}) for (int side = 0; side < 2; side++) {
            int who = side;
            assertEquals(count, Draft.turns(count).stream().filter(turn -> !turn.ban() && turn.side() == who).mapToInt(Turn::count).sum());
        }
    }

    @Test void whatIsTakenOrBannedIsGone() {
        var draft = past(new Draft(cards(), 6, 1));
        assertTrue(draft.banned(18));
        draft.press(1, 18);
        assertEquals(List.of(), draft.marked());
        draft.press(1, 5);
        assertTrue(draft.lock(1));
        draft.press(0, 5);
        assertEquals(List.of(), draft.marked());
        assertEquals(List.of(5), draft.team(1));
        assertTrue(draft.team(0).isEmpty());
    }

    @Test void onlyTheSideWhoseTurnItIsCanChoose() {
        var draft = new Draft(cards(), 6, 1);
        draft.press(1, 4);
        assertEquals(List.of(), draft.marked());
        draft.press(0, 4);
        assertFalse(draft.lock(0), "one is missing");
        draft.press(0, 5);
        assertFalse(draft.lock(1));
        draft.press(0, 6);
        assertEquals(List.of(5, 6), draft.marked(), "one too many replaces the oldest");
        draft.press(0, 6);
        assertEquals(1, draft.missing());
        draft.press(0, -1);
        draft.press(0, 20);
        assertEquals(1, draft.missing());
    }

    @Test void aTeamGetsOneLegendaryAndBansAnyNumber() {
        var draft = new Draft(cards(), 6, 1);
        draft.press(0, 0); draft.press(0, 1);
        assertEquals(List.of(0, 1), draft.marked(), "both may be banned");
        draft = past(new Draft(cards(), 6, 1));
        draft.press(1, 9); draft.lock(1);
        draft.press(0, 0); draft.press(0, 1);
        assertEquals(List.of(1), draft.marked(), "the second replaces the first");
        draft.press(0, 3); draft.lock(0);
        assertEquals(1, draft.legend(0));
        draft.press(1, 4); draft.press(1, 5); draft.lock(1);
        assertTrue(draft.barred(0, 0));
        assertFalse(draft.barred(1, 0));
        draft.press(0, 0);
        assertEquals(List.of(), draft.marked());
        draft = past(new Draft(cards(), 6, Rules.ANY));
        draft.press(1, 9); draft.lock(1);
        draft.press(0, 0); draft.press(0, 1);
        assertEquals(List.of(0, 1), draft.marked());
    }

    @Test void whoeverWalksAwayStillGetsATeam() {
        var random = new Random(7);
        for (int run = 0; run < 3000; run++) {
            int count = List.of(1, 3, 6).get(run % 3), legends = List.of(0, 1, 6).get(run / 3 % 3);
            var draft = new Draft(Draft.deal(LentPokemon.all(), legends, random), count, legends);
            while (!draft.done()) {
                int side = draft.turn().side();
                for (int i = random.nextInt(8); i > 0; i--) draft.press(side, random.nextInt(Draft.CARDS));
                if (random.nextBoolean()) draft.lock(side);
                else draft.auto(random);
            }
            var all = new HashSet<>(draft.team(0));
            all.addAll(draft.team(1));
            assertEquals(2 * count, all.size());
            for (int side = 0; side < 2; side++) {
                assertEquals(count, draft.team(side).size());
                assertTrue(draft.team(side).stream().filter(card -> draft.cards.get(card).legend()).count() <= legends);
            }
        }
    }

    @Test void theCardsAreTwentyDifferentOnes() {
        for (int seed = 0; seed < 300; seed++) for (int legends : new int[] {0, 1, 6}) {
            var cards = Draft.deal(LentPokemon.all(), legends, new Random(seed));
            assertEquals(Draft.CARDS, cards.stream().map(Card::species).distinct().count());
            assertEquals(legends == 0 ? 0 : 2, cards.stream().filter(Card::legend).count());
        }
    }
}

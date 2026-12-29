package com.ascensionlib.arena;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.store.ProgressionStore.ArenaStanding;
import com.cobbleascend.store.ProgressionStore.Duel;
import com.cobbleascend.store.ProgressionStore.Ranked;
import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The words and numbers on the pages around a fight. */
class DuelsTest {
    private static ArenaStanding at(int total, int shield, double strength) { return new ArenaStanding(total, 0, shield, total, strength, 36, 21, 5, 5, true); }

    private static Duels.After ranked(ArenaStanding mine, ArenaStanding theirs, boolean won) {
        var mineAfter = Ladder.after(mine, theirs, won, 9);
        var theirsAfter = Ladder.after(theirs, mine, !won, 9);
        var duel = won ? new Duel(true, mine, mineAfter, theirs, theirsAfter) : new Duel(true, theirs, theirsAfter, mine, mineAfter);
        return Duels.after(Matchmaker.Mode.RANKED, won ? 1 : -1, "", "Mira", mine, theirs, duel, won);
    }

    @Test void aPromotionReadsLikeTheMock() {
        var after = ranked(at(1182, 0, 1355), at(1250, 0, 1410), true);
        assertEquals("up", after.scene());
        assertEquals("You are Emerald!", after.title());
        assertEquals("+24 TP", after.change());
        assertEquals(List.of("22 for the win", "2 more because Mira is stronger"), after.why());
        assertEquals("gold", after.old());
        assertEquals("Emerald IV", after.rank().name());
        assertEquals("6 of 100 TP", after.rank().points());
        assertEquals("Your next 3 losses cannot drop you back to Gold.", after.shield());
    }

    @Test void aLossSaysWhyAndWhatTheShieldDid() {
        var after = ranked(at(1182, 0, 1355), at(1250, 0, 1410), false);
        assertEquals("-17 TP", after.change());
        assertEquals(List.of("19 for the loss", "2 less because Mira is stronger"), after.why());
        assertEquals("You lost", after.title());
        after = ranked(at(1205, 2, 1360), at(1205, 0, 1360), false);
        assertEquals("-5 TP", after.change());
        assertTrue(after.why().contains("Your shield kept you in Emerald."), after.why().toString());
        assertEquals("Your next loss cannot drop you back to Gold.", after.shield());
        assertEquals("Back to Gold", ranked(at(1205, 0, 1360), at(1205, 0, 1360), false).title());
        assertTrue(ranked(at(5, 0, 1200), at(5, 0, 1200), false).why().contains("You cannot go below Bronze IV."));
    }

    @Test void theReasonsAlwaysAddUp() {
        for (int total = 0; total < 2600; total += 130) for (int mine = 900; mine < 1900; mine += 90) for (int foe = 900; foe < 1900; foe += 110) for (boolean won : new boolean[] {true, false}) {
            var after = ranked(at(total, 0, mine), at(total, 0, foe), won);
            if (after.why().getFirst().startsWith("You")) continue;
            int sum = 0;
            for (String line : after.why()) sum += Integer.parseInt(line.substring(0, line.indexOf(' '))) * (line.contains(" less ") ? -1 : 1);
            assertEquals(after.change(), (won ? "+" : "-") + sum + " TP", total + " " + mine + " " + foe + " " + after.why());
        }
    }

    @Test void nobodyWonOrNothingWasAtStake() {
        assertEquals("Nobody won", Duels.after(Matchmaker.Mode.RANKED, 0, "", "Mira", at(5, 0, 1200), at(5, 0, 1200), null, false).title());
        assertEquals("", Duels.after(Matchmaker.Mode.NORMAL, 1, "", "Mira", at(5, 0, 1200), at(5, 0, 1200), null, true).change());
        assertEquals(List.of("Lobby fights bring no TP."), Duels.after(Matchmaker.Mode.LOBBY, 1, "", "Mira", at(5, 0, 1200), at(5, 0, 1200), null, true).why());
    }

    @Test void theBarSaysWhatComesNext() {
        assertEquals("82 TP, 18 more to Emerald", Duels.rank(at(1182, 0, 0)).line());
        assertEquals("50 TP, 50 more to III", Duels.rank(at(50, 0, 0)).line());
        assertEquals("99 TP, 1 more to Master", Duels.rank(at(1999, 0, 0)).line());
        assertEquals("140 TP, 60 more to 200", Duels.rank(at(2140, 0, 0)).line());
        assertEquals("21 won, 15 lost, 58% wins", Duels.rank(at(50, 0, 0)).record());
        assertEquals("0 of 5 fights", Duels.rank(Ladder.fresh()).points());
    }

    @Test void aFullBoardFitsInOneMessage() {
        var board = new ArrayList<Ranked>();
        for (int i = 0; i < 300; i++) board.add(new Ranked(UUID.randomUUID(), "Sixteen_Letters_", i + 1, at(Math.max(0, 2900 - i * 10), 0, 1200)));
        var lines = Duels.lines(Ranks.STANDARD, board, board.get(3).playerId());
        assertTrue(lines.getFirst().head().equals("Master"));
        assertEquals(50, lines.stream().filter(line -> line.head().isEmpty()).count());
        assertTrue(new Gson().toJson(lines).length() < 20_000, "" + new Gson().toJson(lines).length());
    }
}

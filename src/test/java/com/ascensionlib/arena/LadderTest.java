package com.ascensionlib.arena;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.store.ProgressionStore.ArenaStanding;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class LadderTest {
    private static final long DAY = 86_400_000L, NOW = 1_800_000_000_000L;

    private static ArenaStanding at(int total) { return at(total, 0, 0, NOW); }

    private static ArenaStanding at(int total, int crown, int shield, long last) { return new ArenaStanding(total, crown, shield, total, 1200, 20, 10, last, last, true); }

    private static ArenaStanding strong(int total, double strength) { return new ArenaStanding(total, 0, 0, total, strength, 20, 10, NOW, NOW, true); }

    @Test void oneNumberIsRankStepAndPoints() {
        assertEquals("Bronze IV", Ladder.name(at(0)));
        assertEquals("Gold I", Ladder.name(at(1182)));
        assertEquals(82, Ladder.points(at(1182)));
        assertEquals("Diamond I", Ladder.name(at(1999)));
        assertEquals("Master", Ladder.name(at(2000)));
        assertEquals(340, Ladder.points(at(2340)));
        assertEquals("Challenger", Ladder.name(at(2600, 2, 0, NOW)));
        assertEquals("Unranked", Ladder.name(Ladder.fresh()));
    }

    @Test void aNewSeasonBeginsWithACleanRecord() {
        var s = Ladder.season(at(1450), NOW);
        assertEquals("", Ladder.winRate(s));
        assertEquals("100%", Ladder.winRate(Ladder.after(s, at(1450), true, NOW)));
        assertEquals("50%", Ladder.winRate(at(5)));
    }

    @Test void theExampleOnTheMockScreen() {
        // a little stronger opponent: +24 or -17, and 82 + 24 is Emerald IV with 6
        var me = strong(1182, 1355);
        var mira = strong(1250, 1410);
        assertEquals(24, Ladder.win(me, mira));
        assertEquals(2, Ladder.winExtra(me, mira));
        assertEquals(17, Ladder.loss(me, mira));
        var up = Ladder.after(me, mira, true, NOW);
        assertEquals("Emerald IV", Ladder.name(up));
        assertEquals(6, Ladder.points(up));
        assertEquals(Ladder.SHIELD, up.shield());
    }

    @Test void amountsStayInTheirRanges() {
        assertEquals(22, Ladder.win(at(607), at(900)), "the opponent's rank does not count, their strength does");
        assertEquals(19, Ladder.loss(at(607), at(607)));
        assertEquals(30, Ladder.win(at(100), at(100)), "plays above their rank");
        assertEquals(27, Ladder.loss(at(1500), at(1500)), "plays below it");
        for (int d = -2000; d <= 2000; d += 25) {
            var me = strong(500, 1200);
            var other = strong(500, 1200 + d);
            int win = Ladder.win(me, other), loss = Ladder.loss(me, other);
            assertTrue(win >= 15 && win <= 35 && loss >= 10 && loss <= 30, d + ": " + win + " " + loss);
        }
        assertEquals(35, Ladder.win(strong(500, 1200), strong(500, 3200)));
        assertEquals(30, Ladder.loss(strong(1700, 1500), strong(500, 700)));
    }

    @Test void aNewRankHoldsForThreeLossesAndOnlyOnce() {
        var s = Ladder.after(at(395), at(395), true, NOW);
        assertEquals("Silver IV", Ladder.name(s));
        for (int i = 0; i < 3; i++) {
            s = Ladder.after(s, strong(400, s.strength()), false, NOW);
            assertEquals("Silver IV", Ladder.name(s));
        }
        assertEquals(400, s.total());
        s = Ladder.after(s, strong(400, s.strength()), false, NOW);
        assertEquals("Bronze I", Ladder.name(s));
        for (int i = 0; i < 2 && s.total() < 400; i++) s = Ladder.after(s, strong(400, s.strength()), true, NOW);
        assertEquals("Silver IV", Ladder.name(s));
        assertEquals(0, s.shield());
        assertEquals("Bronze I", Ladder.name(Ladder.after(s, strong(400, s.strength()), false, NOW)));
    }

    @Test void nobodyFallsBelowNothing() { assertEquals(0, Ladder.after(at(5), at(5), false, NOW).total()); }

    @Test void leavingMasterTakesTheCrownAway() {
        var s = Ladder.after(at(2005, 1, 0, NOW), at(2005), false, NOW);
        assertEquals("Diamond I", Ladder.name(s));
        assertEquals(0, s.crown());
    }

    @Test void fiveFightsPlaceAPlayerAndGoldOneIsTheMost() {
        for (int wins = 0; wins <= 5; wins++) {
            var s = Ladder.fresh();
            for (int i = 0; i < 5; i++) {
                assertEquals("Unranked", Ladder.name(s));
                s = Ladder.after(s, Ladder.fresh(), i < wins, NOW);
            }
            assertTrue(Ladder.placed(s));
            assertEquals(0, Ladder.points(s));
            if (wins == 0) assertEquals("Bronze", Ladder.RANKS.get(Ladder.rank(s)));
            if (wins == 5) assertEquals("Gold I", Ladder.name(s));
        }
        assertEquals(1100, Ladder.placement(4000));
        assertEquals(0, Ladder.placement(0));
    }

    @Test void idlePlayersLosePointsFromDiamondOnAndStayInIt() {
        assertEquals(1700, Ladder.idle(at(1700, 0, 0, NOW - 7 * DAY + 1), NOW).total());
        assertEquals(1675, Ladder.idle(at(1700, 0, 0, NOW - 7 * DAY), NOW).total());
        assertEquals(1600, Ladder.idle(at(1610, 0, 0, NOW - 30 * DAY), NOW).total());
        assertEquals(1599, Ladder.idle(at(1599, 0, 0, NOW - 30 * DAY), NOW).total());
    }

    @Test void theNightCrownsTheBest() {
        var all = new ArrayList<ArenaStanding>();
        for (int i = 0; i < 12; i++) all.add(at(2000 + 700 - i * 40));
        var after = Ladder.night(all, NOW);
        assertEquals(3, after.stream().filter(s -> s.crown() == 2).count());
        assertEquals(7, after.stream().filter(s -> s.crown() == 1).count());
        assertEquals("Master", Ladder.name(after.get(10)));
        // few players: the points still have to be there
        assertEquals(List.of("Grandmaster", "Master"), Ladder.night(List.of(at(2499), at(2199, 2, 0, NOW)), NOW).stream().map(Ladder::name).toList());
    }

    @Test void aSeasonBeginsOneRankLower() {
        assertEquals("Gold II", Ladder.name(Ladder.season(at(1450), NOW)));
        assertEquals("Bronze IV", Ladder.name(Ladder.season(at(300), NOW)));
        assertEquals("Diamond IV", Ladder.name(Ladder.season(at(2150), NOW)));
        assertEquals("Master", Ladder.name(Ladder.season(at(2600, 2, 0, NOW), NOW)));
        assertFalse(Ladder.placed(Ladder.season(Ladder.fresh(), NOW)));
    }

    /** 200 players of different real strength, always against somebody close: the ladder must sort them, and must not carry everybody to the top. */
    @Test void aSeasonOfFightsSortsPlayersByStrength() {
        var random = new Random(7);
        int n = 200;
        var real = new double[n];
        var all = new ArenaStanding[n];
        for (int i = 0; i < n; i++) {
            real[i] = 1200 + random.nextGaussian() * 200;
            all[i] = Ladder.fresh();
        }
        for (int fight = 0; fight < n * 80; fight++) {
            if (fight == n * 40) assertTrue(java.util.Arrays.stream(all).anyMatch(s -> s.total() >= Ladder.DIAMOND), "Diamond is within reach of 80 fights");
            int a = random.nextInt(n), b = -1;
            for (int t = 0; t < 12; t++) {
                int c = random.nextInt(n);
                if (c != a && (b < 0 || Math.abs(Ladder.level(all[c]) - Ladder.level(all[a])) < Math.abs(Ladder.level(all[b]) - Ladder.level(all[a])))) b = c;
            }
            boolean won = random.nextDouble() < Ladder.chance(real[a], real[b]);
            var x = all[a];
            all[a] = Ladder.after(x, all[b], won, NOW);
            all[b] = Ladder.after(all[b], x, !won, NOW);
        }
        double strong = 0, weak = 0;
        int strongs = 0, weaks = 0, masters = 0;
        var ranks = new int[8];
        for (int i = 0; i < n; i++) {
            if (real[i] > 1350) { strong += all[i].total(); strongs++; }
            if (real[i] < 1050) { weak += all[i].total(); weaks++; }
            if (all[i].total() >= Ladder.MASTER) masters++;
            ranks[Ladder.rank(all[i])]++;
        }
        System.out.println("ladder after 160 fights each: " + java.util.Arrays.toString(ranks));
        assertTrue(strong / strongs > weak / weaks + 600, strong / strongs + " against " + weak / weaks);
        assertTrue(masters >= 1 && masters < n / 10, masters + " masters");
    }
}

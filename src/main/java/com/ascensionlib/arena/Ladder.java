package com.ascensionlib.arena;

import com.cobbleascend.store.ProgressionStore.ArenaStanding;
import java.util.ArrayList;
import java.util.List;

/**
 * The rules of the ranks (docs/gym-league/README.md), without a game around them. A standing is one number, {@link ArenaStanding#total}: 100 Trainer Points to a step and four steps to a rank from
 * Bronze IV at 0 to Diamond I at 1900. From {@link #MASTER} on there are no steps, and the night decides who of the Masters is Grandmaster or Challenger ({@link ArenaStanding#crown}).
 */
final class Ladder {
    static final List<String> RANKS = List.of("Bronze", "Silver", "Gold", "Emerald", "Diamond", "Master", "Grandmaster", "Challenger");
    private static final List<String> STEPS = List.of("IV", "III", "II", "I");
    static final int STEP = 100, RANK = 400, DIAMOND = 1600, MASTER = 2000;
    static final int PLACEMENTS = 5, SHIELD = 3, SAME_OPPONENT = 3;
    static final int GRANDMASTER_TP = 200, GRANDMASTERS = 10, CHALLENGER_TP = 500, CHALLENGERS = 3;
    static final int IDLE_DAYS = 7, IDLE_LOSS = 25;
    static final int EVEN_WIN = 22, EVEN_LOSS = 19;
    private static final int PULL = 8, BEST_PLACEMENT = 1100;
    static final double START = 1200;

    private Ladder() {}

    static ArenaStanding fresh() { return new ArenaStanding(0, 0, 0, 0, START, 0, 0, 0, 0, false); }

    static boolean placed(ArenaStanding s) { return s.placed(); }

    /** Which of {@link #RANKS}. */
    static int rank(ArenaStanding s) { return s.total() >= MASTER ? 5 + s.crown() : s.total() / RANK; }

    private static int floor(int total) { return total >= MASTER ? MASTER : total / RANK * RANK; }

    /** "Emerald IV", "Master", or "Unranked" before the placement fights are done. */
    static String name(ArenaStanding s) {
        if (!placed(s)) return "Unranked";
        return RANKS.get(rank(s)) + (s.total() >= MASTER ? "" : " " + STEPS.get(s.total() % RANK / STEP));
    }

    /** "58%", or "" before the first fight. */
    static String winRate(ArenaStanding s) { return s.fights() == 0 ? "" : Math.round(s.wins() * 100f / s.fights()) + "%"; }

    static String emblem(ArenaStanding s) { return placed(s) ? RANKS.get(rank(s)).toLowerCase(java.util.Locale.ROOT) : "unranked"; }

    /** The points as shown: within the step, or all of them from Master on. */
    static int points(ArenaStanding s) { return s.total() >= MASTER ? s.total() - MASTER : s.total() % STEP; }

    /** How likely {@code strength} beats {@code other}, 0 to 1. */
    static double chance(double strength, double other) { return 1 / (1 + Math.pow(10, (other - strength) / 400)); }

    /** Where on the ladder somebody of this strength belongs. */
    static int home(double strength) { return (int) Math.round((strength - 1063) / 270 * 1000 + 100); }

    /** Whoever plays above their rank gains a little more and loses a little less until they are where they belong, and the other way round. Without it a season is too short to sort anybody. */
    static int pull(ArenaStanding s) { return clamp((home(s.strength()) - s.total()) / 50.0, -PULL, PULL); }

    /** How much of a win is down to who the opponent is. */
    static int winExtra(ArenaStanding mine, ArenaStanding other) { return clamp(26 * (.5 - chance(mine.strength(), other.strength())), -7, 13); }

    static int lossExtra(ArenaStanding mine, ArenaStanding other) { return clamp(22 * (chance(mine.strength(), other.strength()) - .5), -9, 11); }

    /** What a win against this opponent brings: 22 between equals who are where they belong, 15 to 35. */
    static int win(ArenaStanding mine, ArenaStanding other) { return clamp(EVEN_WIN + winExtra(mine, other) + pull(mine), 15, 35); }

    /** What a loss costs: 19 between equals who are where they belong, 10 to 30. */
    static int loss(ArenaStanding mine, ArenaStanding other) { return clamp(EVEN_LOSS + lossExtra(mine, other) - pull(mine), 10, 30); }

    private static int clamp(double value, int least, int most) { return (int) Math.max(least, Math.min(most, Math.round(value))); }

    /** One fight of a player's that counts. */
    static ArenaStanding after(ArenaStanding s, ArenaStanding other, boolean won, long now) {
        double pace = placed(s) ? 40 : 64, strength = s.strength() + pace * ((won ? 1 : 0) - chance(s.strength(), other.strength()));
        int fights = s.fights() + 1, wins = s.wins() + (won ? 1 : 0);
        if (!placed(s)) {
            int start = fights < PLACEMENTS ? 0 : placement(strength);
            return new ArenaStanding(start, 0, SHIELD, start, strength, fights, wins, now, now, fights >= PLACEMENTS);
        }
        int total, shield = s.shield();
        if (won) total = s.total() + win(s, other);
        else {
            total = Math.max(0, s.total() - loss(s, other));
            if (shield > 0) {
                total = Math.max(total, floor(s.total()));
                shield--;
            } else if (floor(total) < floor(s.total())) shield = 0;
        }
        // a rank is new once: going down and up again brings no second shield
        if (floor(total) > floor(s.best())) shield = SHIELD;
        return new ArenaStanding(total, total < MASTER ? 0 : s.crown(), shield, Math.max(s.best(), total), strength, fights, wins, now, now, true);
    }

    /** Where the placement fights put a player: five lost Bronze, five won against equals Gold I, which is as high as it goes. Always the start of a step. */
    static int placement(double strength) { return clamp(home(strength), 0, BEST_PLACEMENT) / STEP * STEP; }

    /** How far up somebody plays, for finding them an equal; before the placement fights are done, where they would be put. */
    static int level(ArenaStanding s) { return placed(s) ? s.total() : placement(s.strength()); }

    /** Points are lost for every day past the seventh without a ranked fight, from Diamond on and never out of it. {@code dayStart}: when the day that is being settled began. */
    static ArenaStanding idle(ArenaStanding s, long dayStart) {
        if (!placed(s) || s.total() <= DIAMOND || dayStart - s.lastFight() < IDLE_DAYS * 86_400_000L) return s;
        int total = Math.max(DIAMOND, s.total() - IDLE_LOSS);
        return new ArenaStanding(total, total < MASTER ? 0 : s.crown(), s.shield(), s.best(), s.strength(), s.fights(), s.wins(), s.lastFight(), s.reached(), true);
    }

    /** The night: idle players lose points, then the best Masters are crowned. {@code best}: everybody, best first; the answer is in the same order. */
    static List<ArenaStanding> night(List<ArenaStanding> best, long dayStart) {
        var idled = best.stream().map(s -> idle(s, dayStart)).toList();
        var order = new ArrayList<Integer>();
        for (int i = 0; i < idled.size(); i++) if (placed(idled.get(i)) && idled.get(i).total() >= MASTER) order.add(i);
        order.sort((a, b) -> compare(idled.get(a), idled.get(b)));
        var out = new ArrayList<>(idled);
        for (int place = 0; place < order.size(); place++) {
            var s = idled.get(order.get(place));
            int points = points(s), crown = place < CHALLENGERS && points >= CHALLENGER_TP ? 2 : place < GRANDMASTERS && points >= GRANDMASTER_TP ? 1 : 0;
            out.set(order.get(place), new ArenaStanding(s.total(), crown, s.shield(), s.best(), s.strength(), s.fights(), s.wins(), s.lastFight(), s.reached(), true));
        }
        return out;
    }

    /** Best first; of two with the same points the one who had them first. The store's leaderboard has the same order. */
    static int compare(ArenaStanding a, ArenaStanding b) { return a.total() != b.total() ? Integer.compare(b.total(), a.total()) : Long.compare(a.reached(), b.reached()); }

    /** A new season: one rank lower, with the same step. The crowned become Masters. Whoever was still being placed begins again. */
    static ArenaStanding season(ArenaStanding s, long now) {
        if (!placed(s)) return new ArenaStanding(0, 0, 0, 0, s.strength(), 0, 0, 0, 0, false);
        int total = s.crown() > 0 ? MASTER : s.total() >= MASTER ? DIAMOND : Math.max(0, s.total() - RANK) / STEP * STEP;
        return new ArenaStanding(total, 0, SHIELD, total, s.strength(), 0, 0, now, now, true);
    }
}

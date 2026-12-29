package com.ascensionlib.arena;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Who fights whom: the closest rank first, and further away the longer somebody has waited. */
final class Matchmaker {
    enum Mode {
        NORMAL("Standard Normal"), RANKED("Standard Ranked"), LOBBY("Custom fight");

        final String word;

        Mode(String word) { this.word = word; }
    }

    /** Somebody looking for a fight. {@code level}: {@link Ladder#level}. {@code since}: when they began, in milliseconds. */
    record Ticket(UUID player, Set<Mode> modes, int level, long since) {
        Ticket { modes = Set.copyOf(modes); }
    }

    record Match(Ticket one, Ticket other, Mode mode) {}

    /** Whether two players have had all the ranked fights that count today. */
    interface Tired { boolean test(UUID one, UUID other); }

    /** How far apart two may be at first, how much further after every {@link #WIDER} milliseconds, and when anybody will do. */
    static final int NEAR = 200, MORE = 200;
    static final long WIDER = 15_000, ANYBODY = 120_000, TIRED = 45_000;

    private Matchmaker() {}

    /** How far from their own level a player is matched by now. */
    static int reach(long waited) { return waited >= ANYBODY ? Integer.MAX_VALUE : NEAR + MORE * (int) (Math.max(0, waited) / WIDER); }

    /** The best fight that can start now, or null. Of two just as close the one that waited longest. */
    static Match find(Collection<Ticket> looking, long now, Tired tired) {
        var all = List.copyOf(looking);
        Match best = null;
        int bestGap = 0;
        long bestSince = 0;
        for (int i = 0; i < all.size(); i++) for (int j = i + 1; j < all.size(); j++) {
            Ticket one = all.get(i), other = all.get(j);
            long since = Math.min(one.since, other.since);
            int gap = Math.abs(one.level - other.level);
            if (gap > reach(now - since) || best != null && (gap > bestGap || gap == bestGap && since >= bestSince)) continue;
            Mode mode = null;
            // a fight that would bring no Trainer Points is the last choice
            if (one.modes.contains(Mode.RANKED) && other.modes.contains(Mode.RANKED) && (now - since >= TIRED || !tired.test(one.player, other.player))) mode = Mode.RANKED;
            else if (one.modes.contains(Mode.NORMAL) && other.modes.contains(Mode.NORMAL)) mode = Mode.NORMAL;
            if (mode == null) continue;
            best = new Match(one, other, mode);
            bestGap = gap;
            bestSince = since;
        }
        return best;
    }
}

package com.ascensionlib.arena;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Who fights whom: the closest rank first, and further away the longer somebody has waited. */
final class Matchmaker {
    enum Mode {
        NORMAL("Standard Normal", Rules.NORMAL, false), RANKED("Standard Ranked", Rules.RANKED, true), DRAFT("Draft Normal", Rules.DRAFT, false), DRAFT_RANKED("Draft Ranked", Rules.DRAFT_RANKED, true),
        /** By the rules of its host. */
        LOBBY("Custom fight", null, false),
        /** Against the next bot of the {@link Campaign}. */
        CAMPAIGN("Campaign", null, false);

        final String word;
        final Rules rules;
        final boolean ranked;

        Mode(String word, Rules rules, boolean ranked) {
            this.word = word;
            this.rules = rules;
            this.ranked = ranked;
        }
    }

    /** Somebody looking for a fight. {@code levels}: the modes they play, each with their {@link Ladder#level} in it. {@code since}: when they began, in milliseconds. */
    record Ticket(UUID player, Map<Mode, Integer> levels, long since) {
        Ticket { levels = Map.copyOf(levels); }

        Set<Mode> modes() { return levels.keySet(); }
    }

    record Match(Ticket one, Ticket other, Mode mode) {}

    /** Whether two players have had all the ranked fights that count today. */
    interface Tired { boolean test(Mode mode, UUID one, UUID other); }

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
            var mode = mode(one, other, now - since, tired);
            if (mode == null) continue;
            int gap = gap(one, other, mode);
            if (best != null && (gap > bestGap || gap == bestGap && since >= bestSince)) continue;
            best = new Match(one, other, mode);
            bestGap = gap;
            bestSince = since;
        }
        return best;
    }

    private static int gap(Ticket one, Ticket other, Mode mode) { return Math.abs(one.levels.get(mode) - other.levels.get(mode)); }

    /** What these two would play now, or null: ranked before normal, then where they are closer. When Standard and Draft are as good, it is one as often as the other. */
    private static Mode mode(Ticket one, Ticket other, long waited, Tired tired) {
        var able = new ArrayList<Mode>();
        for (var mode : Mode.values()) {
            if (!one.levels.containsKey(mode) || !other.levels.containsKey(mode) || gap(one, other, mode) > reach(waited)) continue;
            // a fight that would bring no Trainer Points is the last choice
            if (!mode.ranked || waited >= TIRED || !tired.test(mode, one.player, other.player)) able.add(mode);
        }
        int coin = (one.since + other.since) % 2 == 0 ? 1 : -1;
        return able.stream().min(Comparator.comparing((Mode mode) -> !mode.ranked).thenComparing(mode -> gap(one, other, mode)).thenComparing(mode -> coin * mode.ordinal())).orElse(null);
    }
}

package com.ascensionlib.arena;

import com.ascensionlib.AscensionApi;
import com.cobbleascend.store.ProgressionStore.ArenaStanding;
import com.cobbleascend.store.ProgressionStore.Duel;
import com.cobbleascend.store.ProgressionStore.Fighter;
import com.cobbleascend.store.ProgressionStore.Ranked;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Everybody's standing on both ladders: the store's rows under {@link Ladder}'s rules, and the board kept at hand. Only used from the server thread. */
final class Ranks {
    static final String STANDARD = "standard", DRAFT = "draft";
    static final List<String> LADDERS = List.of(STANDARD, DRAFT);
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Arena");

    private static final Map<String, List<Ranked>> BOARDS = new HashMap<>();
    private static final Map<String, Map<UUID, List<String>>> USED = new HashMap<>();
    private static long settledDay = Long.MIN_VALUE;

    private Ranks() {}

    /** A day begins at midnight where the server is. */
    static int today() { return (int) LocalDate.now().toEpochDay(); }

    /** The ladder of fights by these rules. */
    static String ladder(Rules rules) { return rules.draft() ? DRAFT : STANDARD; }

    static ArenaStanding of(String ladder, UUID player) { return AscensionApi.store().flatMap(store -> store.arenaStanding(ladder, player)).orElse(Ladder.fresh()); }

    static int season() { return AscensionApi.store().map(store -> store.arenaSeason()).orElse(1); }

    /** Everybody who has a rank, best first. */
    static List<Ranked> board(String ladder) {
        if (BOARDS.containsKey(ladder)) return BOARDS.get(ladder);
        var store = AscensionApi.store().orElse(null);
        if (store == null) return List.of();
        USED.put(ladder, store.arenaUsed(ladder));
        BOARDS.put(ladder, store.arenaBoard(ladder));
        return BOARDS.get(ladder);
    }

    /** What a player brings most, as picture keys. */
    static List<String> uses(String ladder, UUID player) { return USED.getOrDefault(ladder, Map.of()).getOrDefault(player, List.of()).stream().limit(3).toList(); }

    /** Place on the board, 0 for none yet. */
    static int place(String ladder, UUID player) { return board(ladder).stream().filter(one -> one.playerId().equals(player)).mapToInt(Ranked::place).findFirst().orElse(0); }

    /** Whether these two have had all the fights that count today. */
    static boolean tired(String ladder, UUID one, UUID other) { return AscensionApi.store().map(store -> store.arenaDuels(ladder, one, other, today()) >= Ladder.SAME_OPPONENT).orElse(false); }

    /** Settles a ranked fight; empty when it could not be, and then nobody won or lost anything. */
    static Optional<Duel> settle(String ladder, UUID fight, Fighter winner, Fighter loser) {
        long now = System.currentTimeMillis();
        try {
            return AscensionApi.store().flatMap(store -> store.arenaDuel(fight, ladder, today(), winner, loser, Ladder.fresh(), Ladder.SAME_OPPONENT, now,
                    (mine, other, won) -> Ladder.after(mine, other, won, now)));
        } catch (RuntimeException failure) {
            LOG.error("Ranked fight {} could not be saved", fight, failure);
            return Optional.empty();
        } finally {
            BOARDS.clear();
        }
    }

    /** Once a minute: settles every night that has passed since the last one, also those the server slept through. */
    static void night() {
        int today = today();
        if (settledDay == today) return;
        var store = AscensionApi.store().orElse(null);
        if (store == null) return;
        try {
            int nights = store.arenaNights(LADDERS, today, (all, day) -> Ladder.night(all, start(day)));
            settledDay = today;
            BOARDS.clear();
            if (nights > 0) LOG.info("The Arena's ranks were settled for {} night(s)", nights);
        } catch (RuntimeException failure) {
            LOG.error("The Arena's ranks could not be settled; trying again in a minute", failure);
        }
    }

    private static long start(int day) { return LocalDate.ofEpochDay(day).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(); }

    /** Ends the season for everybody. Returns the new one's number. */
    static int nextSeason() {
        long now = Instant.now().toEpochMilli();
        int season = AscensionApi.store().orElseThrow().arenaNextSeason(LADDERS, s -> Ladder.season(s, now));
        BOARDS.clear();
        return season;
    }

    static void forget() {
        BOARDS.clear();
        settledDay = Long.MIN_VALUE;
    }
}

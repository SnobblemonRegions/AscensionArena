package com.ascensionlib.arena;

import com.ascensionlib.AscensionApi;
import com.cobbleascend.store.ProgressionStore.ArenaStanding;
import com.cobbleascend.store.ProgressionStore.Duel;
import com.cobbleascend.store.ProgressionStore.Fighter;
import com.cobbleascend.store.ProgressionStore.Ranked;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Everybody's standing on the Standard ladder: the store's rows under {@link Ladder}'s rules, and the board kept at hand. Only used from the server thread. */
final class Ranks {
    /** The ladders. Draft gets one of its own. */
    static final String STANDARD = "standard";
    private static final List<String> LADDERS = List.of(STANDARD);
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Arena");

    private static List<Ranked> board;
    private static Map<UUID, List<String>> used = Map.of();
    private static long settledDay = Long.MIN_VALUE;

    private Ranks() {}

    /** A day begins at midnight where the server is. */
    static int today() { return (int) LocalDate.now().toEpochDay(); }

    static ArenaStanding of(UUID player) { return AscensionApi.store().flatMap(store -> store.arenaStanding(STANDARD, player)).orElse(Ladder.fresh()); }

    static int season() { return AscensionApi.store().map(store -> store.arenaSeason()).orElse(1); }

    /** Everybody who has a rank, best first. */
    static List<Ranked> board() {
        if (board != null) return board;
        var store = AscensionApi.store().orElse(null);
        if (store == null) return List.of();
        used = store.arenaUsed(STANDARD);
        return board = store.arenaBoard(STANDARD);
    }

    /** What a player brings most, as picture keys. */
    static List<String> uses(UUID player) { return used.getOrDefault(player, List.of()).stream().limit(3).toList(); }

    /** Place on the board, 0 for none yet. */
    static int place(UUID player) { return board().stream().filter(one -> one.playerId().equals(player)).mapToInt(Ranked::place).findFirst().orElse(0); }

    /** Whether these two have had all the fights that count today. */
    static boolean tired(UUID one, UUID other) { return AscensionApi.store().map(store -> store.arenaDuels(STANDARD, one, other, today()) >= Ladder.SAME_OPPONENT).orElse(false); }

    /** Settles a ranked fight; empty when it could not be, and then nobody won or lost anything. */
    static Optional<Duel> settle(UUID fight, Fighter winner, Fighter loser) {
        long now = System.currentTimeMillis();
        try {
            return AscensionApi.store().flatMap(store -> store.arenaDuel(fight, STANDARD, today(), winner, loser, Ladder.fresh(), Ladder.SAME_OPPONENT, now,
                    (mine, other, won) -> Ladder.after(mine, other, won, now)));
        } catch (RuntimeException failure) {
            LOG.error("Ranked fight {} could not be saved", fight, failure);
            return Optional.empty();
        } finally {
            board = null;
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
            board = null;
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
        board = null;
        return season;
    }

    static void forget() {
        board = null;
        settledDay = Long.MIN_VALUE;
    }
}

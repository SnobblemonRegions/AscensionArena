package com.ascensionlib.arena;

import com.ascensionlib.net.RateLimit;
import com.ascensionlib.npc.TrainerLooks;
import com.ascensionlib.web.WebUi;
import com.cobblemon.mod.common.CobblemonNetwork;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.net.messages.client.battle.BattleEndPacket;
import com.cobblemon.mod.common.net.messages.client.battle.BattleInitializePacket;
import com.cobblemon.mod.common.net.messages.client.battle.BattleMusicPacket;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Watching a fight from the stands. A watcher is one of Cobblemon's own spectators, so they are only told what the other side of the fight would see: no moves to choose from, and health as a share. Their
 * body stays where it was on the island; the stand is a picture. What Cobblemon does not tell (who watches, who they cheer for, how many Pokemon are left) comes from here.
 */
final class Watch {
    /** Names shown in the stand; everybody is counted. */
    static final int SEATS = 24;
    private static final int LOOK = 10, LINGER = 80;

    private static final class Seat {
        final Duel duel;
        /** Whom they cheer for: 0 the first side, 1 the second, -1 nobody. */
        int cheer = -1;
        String told = "";

        private Seat(Duel duel) { this.duel = duel; }
    }

    /** In the order they came. */
    private static final Map<UUID, Seat> STAND = new LinkedHashMap<>();
    /** Fights that are over, and how long the watchers have seen that. */
    private static final Map<Duel, Integer> OVER = new LinkedHashMap<>();
    private static int ticks;

    private Watch() {}

    static void register() {
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> stop(handler.getPlayer()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            STAND.clear();
            OVER.clear();
        });
        ServerTickEvents.END_SERVER_TICK.register(Watch::tick);
    }

    /** The fights one can watch now, the longest first: that order never changes while they last. */
    static List<Duel> live() { return Duel.all().stream().filter(Duel::watchable).sorted(java.util.Comparator.comparingInt((Duel duel) -> -duel.lasted()).thenComparing(duel -> duel.id)).toList(); }

    static boolean watching(UUID player) { return STAND.containsKey(player); }

    /** How many watch a fight. Staff who made themselves invisible are not given away. */
    static int count(MinecraftServer server, Duel duel) { return seen(server, duel).size(); }

    private static List<ServerPlayer> seen(MinecraftServer server, Duel duel) {
        var out = new ArrayList<ServerPlayer>();
        for (var one : STAND.entrySet()) if (one.getValue().duel == duel && server.getPlayerList().getPlayer(one.getKey()) instanceof ServerPlayer player && Lobby.visible(player)) out.add(player);
        return out;
    }

    /** Takes a player to the stand of a fight. Why not, or "". */
    static String start(ServerPlayer player, String fight) {
        var id = player.getUUID();
        if (!ArenaWorld.here(player.level()) || !ArenaWorld.allowed(player)) return "The Arena is not open yet.";
        if (Duel.busy(id) || BattleRegistry.getBattleByParticipatingPlayer(player) != null) return "Finish your battle first.";
        var duel = live().stream().filter(one -> one.id.toString().equals(fight)).findFirst().orElse(null);
        if (duel == null) return "That fight is over.";
        stop(player);
        var seat = new Seat(duel);
        STAND.put(id, seat);
        var o = new JsonObject();
        o.addProperty("stage", duel.stadium);
        var watch = new JsonObject();
        watch.addProperty("mode", duel.mode.word);
        var sides = new JsonArray();
        for (var side : duel.sides) {
            var one = new JsonObject();
            one.addProperty("name", side.name);
            one.addProperty("rank", side.bot != null ? side.bot.leads().word + " bot" : Duels.rank(side.standing).name());
            sides.add(one);
        }
        watch.add("sides", sides);
        o.add("watch", watch);
        o.add("crowd", crowd(player.getServer(), duel, seat));
        // a bot is always the second
        if (duel.sides.getLast().bot != null && TrainerLooks.picture(duel.sides.getLast().bot.skin()) instanceof byte[] skin) o.addProperty("skin", Base64.getEncoder().encodeToString(skin));
        Duels.shut(player);
        if (!WebUi.battleStage(player, o.toString())) {
            STAND.remove(id);
            return "Update the Snobblemon Client to watch.";
        }
        var battle = duel.battle();
        battle.getSpectators().add(id);
        // no side of their own: both are strangers to them
        CobblemonNetwork.INSTANCE.sendPacket(player, new BattleInitializePacket(battle, null));
        for (var actor : battle.getActors()) if (actor instanceof PlayerBattleActor one && one.getBattleTheme() != null) {
            CobblemonNetwork.INSTANCE.sendPacket(player, new BattleMusicPacket(one.getBattleTheme(), 1, 1, true));
            break;
        }
        return "";
    }

    /** The player leaves the stand; nothing happens when they are in none. */
    static void stop(ServerPlayer player) {
        var seat = STAND.remove(player.getUUID());
        if (seat == null) return;
        var battle = seat.duel.battle();
        battle.getSpectators().remove(player.getUUID());
        // in a battle of their own by now: that one is not to be closed
        if (BattleRegistry.getBattleByParticipatingPlayer(player) != null) return;
        if (!battle.getEnded()) CobblemonNetwork.INSTANCE.sendPacket(player, new BattleEndPacket());
        CobblemonNetwork.INSTANCE.sendPacket(player, new BattleMusicPacket());
    }

    /** The button of the stand: back to the list of fights. */
    static void leave(ServerPlayer player) {
        if (!watching(player.getUUID())) return;
        stop(player);
        Duels.open(player, "watch");
    }

    /** Cheers for a side. For the same one again: no longer. */
    static void cheer(ServerPlayer player, int side) {
        var seat = STAND.get(player.getUUID());
        if (seat == null || side < 0 || side > 1 || !RateLimit.allow(player.getUUID(), "cheer", 6, 2)) return;
        seat.cheer = seat.cheer == side ? -1 : side;
        for (var one : STAND.entrySet()) if (one.getValue().duel == seat.duel && player.getServer().getPlayerList().getPlayer(one.getKey()) instanceof ServerPlayer watcher) tell(watcher, one.getValue());
    }

    private static void tick(MinecraftServer server) {
        if (++ticks % Show.EVERY == 0) {
            for (var player : server.getPlayerList().getPlayers()) Duels.refreshList(player);
            Show.tick(server);
        }
        if (ticks % LOOK != 0 || STAND.isEmpty()) return;
        for (var one : List.copyOf(STAND.entrySet())) {
            var player = server.getPlayerList().getPlayer(one.getKey());
            var seat = one.getValue();
            if (player == null) {
                STAND.remove(one.getKey());
                continue;
            }
            // somebody who left the island or has a fight of their own, or whom Cobblemon's own button took out of the stand
            if (!ArenaWorld.here(player.level()) || Duel.busy(one.getKey()) || seat.duel.watchable() && !seat.duel.battle().getSpectators().contains(one.getKey())) stop(player);
            else if (seat.duel.watchable()) tell(player, seat);
            else OVER.putIfAbsent(seat.duel, ticks);
        }
        for (var one : List.copyOf(OVER.entrySet())) {
            if (ticks - one.getValue() < LINGER) continue;                  // the winner's moment
            OVER.remove(one.getKey());
            for (var seat : List.copyOf(STAND.entrySet())) {
                if (seat.getValue().duel != one.getKey() || !(server.getPlayerList().getPlayer(seat.getKey()) instanceof ServerPlayer player)) continue;
                stop(player);
                Duels.watched(player, ending(one.getKey()));
            }
        }
    }

    private static String ending(Duel duel) {
        for (var side : duel.sides) if (duel.outcome(side) > 0) return side.name + " beat " + duel.other(side).name + ".";
        return "Nobody won that one.";
    }

    private static void tell(ServerPlayer player, Seat seat) {
        var o = new JsonObject();
        o.add("crowd", crowd(player.getServer(), seat.duel, seat));
        String text = o.toString();
        if (text.equals(seat.told)) return;
        seat.told = text;
        WebUi.battleStage(player, text);
    }

    /** {@code left}: how many Pokemon each side still has, of how many. {@code fans}: id, name, and whom they cheer for. */
    private static JsonObject crowd(MinecraftServer server, Duel duel, Seat own) {
        var o = new JsonObject();
        var seen = seen(server, duel);
        int[] cheers = new int[2];
        var fans = new JsonArray();
        for (var player : seen) {
            int cheer = STAND.get(player.getUUID()).cheer;
            if (cheer >= 0) cheers[cheer]++;
            if (fans.size() == SEATS) continue;
            var fan = new JsonArray();
            fan.add(player.getUUID().toString());
            fan.add(player.getGameProfile().getName());
            fan.add(cheer);
            fans.add(fan);
        }
        o.addProperty("turn", duel.turn());
        o.addProperty("watching", seen.size());
        o.add("left", pair(duel.standing(0), duel.standing(1)));
        o.addProperty("team", duel.rules.count());
        o.add("cheers", pair(cheers[0], cheers[1]));
        o.addProperty("you", own.cheer);
        o.add("fans", fans);
        return o;
    }

    private static JsonArray pair(int one, int other) {
        var out = new JsonArray();
        out.add(one);
        out.add(other);
        return out;
    }
}

package com.ascensionlib.arena;

import com.cobblemon.mod.common.battles.BattleRegistry;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffects;

/**
 * A fight by a player's own rules: the host picks them ({@link Rules}) and invites somebody, or practises against a bot. It stays after the fight, until the host closes it or leaves The Arena. No Trainer
 * Points. The page is {@link Duels}'.
 */
final class Lobby {
    /** How long an invitation is good for, how soon the same player can be asked again, and how long somebody who accepted may take to get here, in milliseconds. */
    static final long GOOD = 300_000, AGAIN = 30_000, COMING = 60_000;
    private static final int LISTED = 60;
    private static final Map<UUID, Lobby> IN = new HashMap<>();
    /** Who was invited by whom and when. */
    private static final Map<Invited, Long> INVITED = new HashMap<>();

    private record Invited(UUID host, UUID guest) {}

    final UUID host;
    final String hostName;
    UUID guest;
    String guestName = "";
    Gym bot;
    /** The guest agrees to the rules as they are now. */
    boolean ready;
    Rules rules = Rules.LOBBY;
    private long seated;
    private boolean here;

    private Lobby(ServerPlayer host) {
        this.host = host.getUUID();
        hostName = host.getGameProfile().getName();
    }

    static Lobby of(UUID player) { return IN.get(player); }

    static void clear() {
        IN.clear();
        INVITED.clear();
    }

    boolean hosts(ServerPlayer player) { return host.equals(player.getUUID()); }

    // ------------------------------------------------------------------ coming and going
    /** The lobby this player is in, or a new one of their own. */
    static Lobby open(ServerPlayer player) {
        Duels.stop(player.getUUID());
        return IN.computeIfAbsent(player.getUUID(), id -> new Lobby(player));
    }

    /** The host leaving closes it. */
    static void leave(ServerPlayer player) {
        var lobby = IN.get(player.getUUID());
        if (lobby == null) return;
        if (lobby.hosts(player)) lobby.close(player.getServer(), lobby.hostName + " closed the lobby.");
        else lobby.unseat(player.getServer(), lobby.guestName + " left the lobby.", "");
    }

    private void close(MinecraftServer server, String why) {
        IN.remove(host, this);
        if (guest != null) unseat(server, "", why);
    }

    /** Empties the second seat. Either may be told why. */
    private void unseat(MinecraftServer server, String tellHost, String tellGuest) {
        var gone = guest;
        guest = null;
        guestName = "";
        bot = null;
        ready = false;
        if (gone != null) {
            IN.remove(gone, this);
            tell(server, gone, tellGuest);
        }
        tell(server, host, tellHost);
    }

    /** On their page, and in chat when they are not looking at it. */
    private static void tell(MinecraftServer server, UUID id, String text) {
        var player = server.getPlayerList().getPlayer(id);
        if (player != null) Duels.say(player, text);
    }

    /** A bot, or nobody, takes the second seat. */
    void seat(ServerPlayer player, Gym.Leads leads) {
        if (!hosts(player) || guest != null && leads != null) return;
        if (leads == null) unseat(player.getServer(), "", hostName + " gave your seat away.");
        if (leads != null) bot = Gym.ALL.stream().filter(gym -> gym.leads() == leads).findFirst().orElse(null);
    }

    void rule(ServerPlayer player, String rule, String value) {
        var next = rules.with(rule, value);
        if (!hosts(player) || next.equals(rules)) return;
        rules = next;
        ready = false;                                                      // nobody fights by rules they have not seen
        refreshOther(player);
    }

    void ready(ServerPlayer player) {
        if (!player.getUUID().equals(guest)) return;
        String refusal = ready ? "" : Duel.refuses(player, rules);
        if (refusal.isEmpty()) ready = !ready;
        else Duels.say(player, refusal);
        refreshOther(player);
    }

    private void refreshOther(ServerPlayer player) {
        var other = hosts(player) ? guest : host;
        if (other != null) Duels.refresh(player.getServer().getPlayerList().getPlayer(other));
    }

    // ------------------------------------------------------------------ inviting
    /** {@code state}: invite, invited or busy. */
    record Guest(String id, String name, String line, String state) {}

    /** Whom the host can ask. Staff who made themselves invisible are not given away. */
    static List<Guest> guests(ServerPlayer host) {
        var out = new ArrayList<Guest>();
        long now = System.currentTimeMillis();
        for (var player : host.getServer().getPlayerList().getPlayers()) {
            if (player == host || !visible(player) || !ArenaWorld.allowed(player)) continue;
            boolean busy = busy(player);
            long asked = INVITED.getOrDefault(new Invited(host.getUUID(), player.getUUID()), 0L);
            out.add(new Guest(player.getUUID().toString(), player.getGameProfile().getName(), busy ? "In a battle" : ArenaWorld.here(player.level()) ? "In The Arena" : "Somewhere in the world",
                    busy ? "busy" : now - asked < AGAIN ? "invited" : "invite"));
        }
        out.sort(Comparator.comparing((Guest one) -> !one.line.equals("In The Arena")).thenComparing(one -> one.name.toLowerCase(java.util.Locale.ROOT)));
        return List.copyOf(out.subList(0, Math.min(LISTED, out.size())));
    }

    private static boolean visible(ServerPlayer player) { return !player.isSpectator() && (!player.isInvisible() || player.hasEffect(MobEffects.INVISIBILITY)); }

    private static boolean busy(ServerPlayer player) { return Duel.busy(player.getUUID()) || BattleRegistry.getBattleByParticipatingPlayer(player) != null; }

    void invite(ServerPlayer player, String id) {
        if (!hosts(player) || guests(player).stream().noneMatch(one -> one.id.equals(id) && one.state.equals("invite"))) return;
        var asked = player.getServer().getPlayerList().getPlayer(UUID.fromString(id));
        INVITED.put(new Invited(host, asked.getUUID()), System.currentTimeMillis());
        asked.sendSystemMessage(Component.literal(hostName + " invites you to a fight in The Arena. ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal("[Join]").withStyle(style -> style.withColor(ChatFormatting.GREEN).withBold(true).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/arena join " + hostName)))));
        asked.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, .8f, 1.2f);
    }

    /** Takes the seat, and comes to The Arena for it. */
    static void join(ServerPlayer player, String hostName) {
        var lobby = IN.values().stream().filter(one -> one.hostName.equalsIgnoreCase(hostName)).findFirst().orElse(null);
        var invited = lobby == null ? null : new Invited(lobby.host, player.getUUID());
        String refusal = ArenaWorld.refuses(player);
        if (invited == null || System.currentTimeMillis() - INVITED.getOrDefault(invited, 0L) > GOOD) refusal = "That invitation is not good any more.";
        else if (lobby.guest != null && !lobby.guest.equals(player.getUUID())) refusal = "Somebody else took the seat.";
        else if (refusal == null && Duel.busy(player.getUUID())) refusal = "Finish your battle first.";
        if (refusal != null) {
            player.sendSystemMessage(Component.literal(refusal).withStyle(ChatFormatting.RED));
            return;
        }
        if (lobby.guest == null) {
            leave(player);
            Duels.stop(player.getUUID());
            INVITED.remove(invited);
            lobby.bot = null;
            lobby.ready = false;
            lobby.guest = player.getUUID();
            lobby.guestName = player.getGameProfile().getName();
            lobby.seated = System.currentTimeMillis();
            lobby.here = false;
            IN.put(lobby.guest, lobby);
            lobby.refreshOther(player);
            var host = player.getServer().getPlayerList().getPlayer(lobby.host);
            if (host != null) host.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, .8f, 1.5f);
        }
        ArenaWorld.enter(player);
    }

    // ------------------------------------------------------------------ the fight
    /** Why the host cannot start yet, or "". */
    String waits(MinecraftServer server) {
        if (bot != null) return "";
        if (guest == null) return "Waiting for a second player";
        var other = server.getPlayerList().getPlayer(guest);
        return other == null || !ArenaWorld.here(other.level()) ? guestName + " is on the way" : busy(other) ? guestName + " is in a battle" : ready ? "" : "Waiting for " + guestName;
    }

    /** Starts the fight, or says why not. */
    String start(ServerPlayer player) {
        var server = player.getServer();
        if (!hosts(player)) return "";
        String refusal = waits(server);
        if (refusal.isEmpty() && busy(player)) refusal = "Finish your battle first.";
        if (refusal.isEmpty()) refusal = Duel.refuses(player, rules);
        if (!refusal.isEmpty()) return refusal;
        if (bot != null) {
            Duel.practice(player, bot, rules);
            Duels.begins(List.of(player));
            return "";
        }
        var other = server.getPlayerList().getPlayer(guest);
        if (!Duel.refuses(other, rules).isEmpty()) {                         // they changed their party after they were ready
            ready = false;
            tell(server, guest, Duel.refuses(other, rules));
            return guestName + "'s party does not fit the rules.";
        }
        ready = false;
        Duel.lobby(player, other, rules);
        Duels.begins(List.of(player, other));
        return "";
    }

    /** Once a second: whoever left The Arena is not in a lobby any more. */
    static void tick(MinecraftServer server) {
        long now = System.currentTimeMillis();
        INVITED.values().removeIf(when -> now - when > GOOD);
        for (var lobby : new HashSet<>(IN.values())) {
            var host = server.getPlayerList().getPlayer(lobby.host);
            if (host == null || !ArenaWorld.here(host.level())) {
                lobby.close(server, lobby.hostName + " left, so the lobby is closed.");
                if (host != null) Duels.say(host, "You left The Arena, so your lobby is closed.");
                continue;
            }
            if (lobby.guest == null) continue;
            var guest = server.getPlayerList().getPlayer(lobby.guest);
            boolean here = guest != null && ArenaWorld.here(guest.level());
            if (here && !lobby.here) Duels.refresh(host);
            if (guest == null || !here && (lobby.here || now - lobby.seated > COMING)) lobby.unseat(server, lobby.guestName + " left the lobby.", "You left The Arena, so you left the lobby.");
            else lobby.here = here;
        }
    }
}

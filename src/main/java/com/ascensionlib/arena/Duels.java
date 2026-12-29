package com.ascensionlib.arena;

import com.ascensionlib.box.BoxWeb;
import com.ascensionlib.net.RateLimit;
import com.ascensionlib.web.GuiPresence;
import com.ascensionlib.web.WebUi;
import com.cobbleascend.store.ProgressionStore.ArenaStanding;
import com.cobbleascend.store.ProgressionStore.Ranked;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/** Finding a fight against another player, and the pages around it (native page {@code ascensionlib_duel}): the modes, the ranks, the leaderboard, a fight that was found, and how it went. */
final class Duels {
    private static final class View {
        final Set<Matchmaker.Mode> modes = EnumSet.allOf(Matchmaker.Mode.class);
        String at = "play";
        After after;
        ArenaWeb.Note note;
    }

    private static final int BOARD = 50;
    /** How often the server is told that somebody is looking, and how often by the same player, in milliseconds. */
    private static final long CALL = 180_000, CALL_AGAIN = 600_000;
    private static final Map<UUID, View> VIEWS = new ConcurrentHashMap<>();
    private static final Map<UUID, Matchmaker.Ticket> LOOKING = new LinkedHashMap<>();
    private static final Map<UUID, Long> CALLED = new HashMap<>();
    static final Map<String, WebUi.PageHandler> HANDLERS = new ConcurrentHashMap<>();
    private static long called;
    private static int ticks;

    private Duels() {}

    static void register() {
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            LOOKING.remove(handler.getPlayer().getUUID());
            VIEWS.remove(handler.getPlayer().getUUID());
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            LOOKING.clear();
            VIEWS.clear();
            CALLED.clear();
            called = 0;
            Ranks.forget();
        });
        ServerTickEvents.END_SERVER_TICK.register(Duels::tick);
        on("ready", (p, v, o) -> {});
        for (String at : List.of("play", "ranks", "board")) on(at, (p, v, o) -> {
            v.at = at;
            v.after = null;
        });
        on("mode", (p, v, o) -> {
            if (LOOKING.containsKey(p.getUUID())) return;
            var mode = WebUi.str(o, "m", 8).equals("ranked") ? Matchmaker.Mode.RANKED : Matchmaker.Mode.NORMAL;
            if (!v.modes.remove(mode)) v.modes.add(mode);
        });
        on("find", (p, v, o) -> {
            v.at = "play";
            v.after = null;
            String refusal = look(p, v);
            if (!refusal.isEmpty()) v.note = new ArenaWeb.Note(false, refusal);
        });
        on("stop", (p, v, o) -> stop(p.getUUID()));
        on("lead", (p, v, o) -> {
            String n = WebUi.str(o, "n", 1);
            var duel = Duel.of(p.getUUID());
            if (duel != null && !duel.side(p.getUUID()).ready && n.matches("[0-5]")) duel.side(p.getUUID()).lead = Integer.parseInt(n);
        });
        on("go", (p, v, o) -> {
            var duel = Duel.of(p.getUUID());
            if (duel == null) return;
            duel.side(p.getUUID()).ready = true;
            refresh(p.getServer().getPlayerList().getPlayer(duel.other(duel.side(p.getUUID())).player));
        });
        on("home", (p, v, o) -> {
            v.after = null;
            v.at = "play";
            if (Duel.of(p.getUUID()) == null) ArenaWeb.home(p);
        });
    }

    private interface Action { void run(ServerPlayer player, View view, JsonObject message); }

    private static void on(String name, Action action) {
        WebUi.PageHandler handler = (player, o) -> {
            var id = player.getUUID();
            if (!RateLimit.allow(id, "duel", 30, 15) || !ArenaWorld.here(player.level()) || ArenaFight.of(id) != null) return;
            var duel = Duel.of(id);
            if (duel != null && duel.phase != Duel.Phase.FOUND) return;
            var view = view(id);
            if (!name.equals("ready")) view.note = null;
            action.run(player, view, o);
            if (!name.equals("home") || duel != null) refresh(player);
        };
        HANDLERS.put("ascension_duel_" + name, handler);
        WebUi.listen("ascension_duel_" + name, handler);
    }

    private static View view(UUID player) { return VIEWS.computeIfAbsent(player, k -> new View()); }

    static boolean open(ServerPlayer player) {
        if (!ArenaWorld.here(player.level())) return false;
        return WebUi.open(player, "duel.html", "duel", Duels::open);
    }

    /** Opens one of play, ranks and board. */
    static void open(ServerPlayer player, String at) {
        var view = view(player.getUUID());
        view.at = at;
        view.after = null;
        view.note = null;
        open(player);
    }

    /** Shows a player the fight that was found for them; false when there is none. */
    static boolean show(ServerPlayer player) {
        var duel = Duel.of(player.getUUID());
        return duel != null && duel.phase == Duel.Phase.FOUND && open(player);
    }

    /** Minecraft's own message for closing a chest closes whatever screen is open. */
    static void shut(ServerPlayer player) { player.connection.send(new net.minecraft.network.protocol.game.ClientboundContainerClosePacket(0)); }

    static void refresh(ServerPlayer player) {
        if (player != null && GuiPresence.isOpen(player.getUUID()) && ArenaWorld.here(player.level())) WebUi.emit(player, "duelView", page(player));
    }

    // ------------------------------------------------------------------ looking
    static boolean looking(UUID player) { return LOOKING.containsKey(player); }

    static int looking() { return LOOKING.size(); }

    static void stop(UUID player) { LOOKING.remove(player); }

    /** Why this player cannot look for a fight now, or "". */
    private static String refuses(ServerPlayer player, Set<Matchmaker.Mode> modes) {
        if (!ArenaWorld.allowed(player)) return "The Arena is not open yet.";
        if (modes.isEmpty()) return "Tick Normal or Ranked first.";
        if (Duel.busy(player.getUUID()) || BattleRegistry.getBattleByParticipatingPlayer(player) != null) return "Finish your battle first.";
        return Duel.refuses(Duel.party(player), modes.contains(Matchmaker.Mode.RANKED));
    }

    private static String look(ServerPlayer player, View view) {
        if (LOOKING.containsKey(player.getUUID())) return "";
        String refusal = refuses(player, view.modes);
        if (!refusal.isEmpty()) return refusal;
        LOOKING.put(player.getUUID(), new Matchmaker.Ticket(player.getUUID(), view.modes, Ladder.level(Ranks.of(player.getUUID())), System.currentTimeMillis()));
        call(player);
        return "";
    }

    /** Tells the others that somebody is looking, not who: nobody should wait for a weak opponent, or hide from a strong one. */
    private static void call(ServerPlayer player) {
        long now = System.currentTimeMillis();
        if (LOOKING.size() > 1 || now - called < CALL || now - CALLED.getOrDefault(player.getUUID(), 0L) < CALL_AGAIN) return;
        called = now;
        CALLED.put(player.getUUID(), now);
        var line = Component.literal("Somebody is looking for a fight in The Arena. ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal("[Join]").withStyle(style -> style.withColor(ChatFormatting.GREEN).withBold(true).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/arena"))));
        for (var other : player.getServer().getPlayerList().getPlayers()) if (other != player && ArenaWorld.allowed(other) && !Duel.busy(other.getUUID())) other.sendSystemMessage(line);
    }

    private static void tick(MinecraftServer server) {
        if (++ticks % 1200 == 1) Ranks.night();
        if (ticks % 20 != 0 || LOOKING.isEmpty()) return;
        for (var ticket : List.copyOf(LOOKING.values())) {
            var player = server.getPlayerList().getPlayer(ticket.player());
            String refusal = player == null ? "gone" : !ArenaWorld.here(player.level()) ? "You left The Arena." : refuses(player, ticket.modes());
            if (refusal.isEmpty()) continue;
            stop(ticket.player());
            if (player == null) continue;
            view(ticket.player()).note = new ArenaWeb.Note(false, refusal);
            player.sendSystemMessage(Component.literal("You stopped looking for a fight. " + refusal).withStyle(ChatFormatting.RED));
            if (view(ticket.player()).at.equals("play")) refresh(player);
        }
        for (Matchmaker.Match match; (match = Matchmaker.find(LOOKING.values(), System.currentTimeMillis(), Ranks::tired)) != null; ) {
            stop(match.one().player());
            stop(match.other().player());
            var one = server.getPlayerList().getPlayer(match.one().player());
            var other = server.getPlayerList().getPlayer(match.other().player());
            Duel.found(one, other, match.mode());
            for (var player : List.of(one, other)) {
                view(player.getUUID()).after = null;
                view(player.getUUID()).note = null;
                player.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, .7f, 1.3f);
                open(player);
            }
        }
        for (UUID id : LOOKING.keySet()) refresh(server.getPlayerList().getPlayer(id));
    }

    // ------------------------------------------------------------------ after a fight
    /**
     * {@code scene}: up, won, lost or none. {@code old}: the emblem of the rank that was left, "" when the rank is the same. {@code change}: "" when no Trainer Points were at stake.
     */
    record After(String scene, String title, String line, boolean ranked, String old, String oldName, Rank rank, String change, boolean gain, List<String> why, String shield) {}

    static void after(ServerPlayer player, Duel duel, Duel.Side side) {
        var view = view(player.getUUID());
        view.after = after(duel.mode, duel.outcome(side), duel.reason(), duel.other(side).name, side.standing, duel.other(side).standing, duel.result().orElse(null), duel.outcome(side) > 0);
        view.note = null;
        if (!open(player)) player.sendSystemMessage(Component.literal(view.after.title + ". " + view.after.line));
    }

    static After after(Matchmaker.Mode mode, int outcome, String reason, String foe, ArenaStanding mine, ArenaStanding theirs, com.cobbleascend.store.ProgressionStore.Duel result, boolean won) {
        String title = outcome > 0 ? "You won!" : outcome < 0 ? "You lost" : "Nobody won", line = !reason.isEmpty() ? reason : outcome > 0 ? "You beat " + foe + "." : outcome < 0 ? foe + " won this one." : "It counts for nothing.";
        String scene = outcome > 0 ? "won" : outcome < 0 ? "lost" : "none";
        if (mode != Matchmaker.Mode.RANKED) return new After(scene, title, line, false, "", "", null, "", false, List.of("Normal fights bring no TP."), "");
        if (outcome == 0 || result == null)
            return new After(scene, title, line, true, "", "", rank(mine), "", false, List.of(outcome == 0 ? "No TP won or lost." : "The result could not be saved. Your TP stays as it was."), "");
        var before = won ? result.winnerBefore() : result.loserBefore();
        var after = won ? result.winnerAfter() : result.loserAfter();
        var other = won ? result.loserBefore() : result.winnerBefore();
        if (!result.counted()) return new After(scene, title, line, true, "", "", rank(after), "", false, List.of("Only your first " + Ladder.SAME_OPPONENT + " fights a day", "against the same player bring TP."), "");
        if (!Ladder.placed(after)) return new After(scene, title, line, true, "", "", rank(after), "", false, List.of("This fight counts for your rank."), "");
        String name = Ladder.RANKS.get(Ladder.rank(after));
        if (!Ladder.placed(before)) return new After("up", "You are " + name + "!", line, true, "", "", rank(after), "", true, List.of("Your " + Ladder.PLACEMENTS + " placement fights are done."), shield(after));
        int change = after.total() - before.total(), extra = won ? Ladder.winExtra(before, other) : Ladder.lossExtra(before, other);
        int base = won ? Ladder.EVEN_WIN : Ladder.EVEN_LOSS, whole = won ? Ladder.win(before, other) : Ladder.loss(before, other), own = whole - base - extra;     // what is left is the pull, inside the range
        var why = new ArrayList<String>();
        if (!won && -change < whole) why.add(before.total() < whole ? "You cannot go below Bronze IV." : "Your shield kept you in " + name + ".");
        else {
            why.add(base + (won ? " for the win" : " for the loss"));
            if (extra != 0) why.add(Math.abs(extra) + (extra > 0 ? " more" : " less") + " because " + foe + " is " + (won == extra > 0 ? "stronger" : "weaker"));
            if (own != 0) why.add(Math.abs(own) + (own > 0 ? " more" : " less") + " because you play " + (won == own > 0 ? "above" : "below") + " your rank");
        }
        boolean moved = Ladder.rank(after) != Ladder.rank(before), up = after.total() > before.total();
        if (moved) title = up ? "You are " + name + "!" : "Back to " + name;
        return new After(moved && up ? "up" : scene, title, line, true, moved ? Ladder.emblem(before) : "", moved ? Ladder.name(before) : "", rank(after), (change < 0 ? "-" : "+") + Math.abs(change) + " TP", change >= 0 && won, why, shield(after));
    }

    private static String shield(ArenaStanding s) {
        if (s.shield() == 0 || s.total() < Ladder.RANK) return "";
        String below = Ladder.RANKS.get(Math.min(5, s.total() / Ladder.RANK) - 1);
        return s.shield() == 1 ? "Your next loss cannot drop you back to " + below + "." : "Your next " + s.shield() + " losses cannot drop you back to " + below + ".";
    }

    // ------------------------------------------------------------------ what the pages show
    /** {@code step}: 0 to 3 for IV to I, -1 where there are none. {@code part}: how full the bar is, 0 to 100. */
    record Rank(String emblem, String name, String points, String line, int part, int step, String record) {}

    static Rank rank(ArenaStanding s) {
        String record = s.wins() + " won, " + (s.fights() - s.wins()) + " lost" + (s.fights() == 0 ? "" : ", " + Ladder.winRate(s) + " wins");
        if (!Ladder.placed(s)) return new Rank("unranked", "Unranked", s.fights() + " of " + Ladder.PLACEMENTS + " fights", (Ladder.PLACEMENTS - s.fights()) + (Ladder.PLACEMENTS - s.fights() == 1 ? " more fight" : " more fights") + " to get a rank", s.fights() * 100 / Ladder.PLACEMENTS, -1, record);
        int points = Ladder.points(s);
        if (s.total() >= Ladder.MASTER) {
            int goal = points < Ladder.GRANDMASTER_TP ? Ladder.GRANDMASTER_TP : Ladder.CHALLENGER_TP;
            String line = points >= Ladder.CHALLENGER_TP ? points + " TP" : points + " TP, " + (goal - points) + " more to " + (goal == Ladder.GRANDMASTER_TP ? "200" : "500");
            return new Rank(Ladder.emblem(s), Ladder.name(s), points + " TP", line, Math.min(100, points * 100 / goal), -1, record);
        }
        var next = new ArenaStanding(s.total() / Ladder.STEP * Ladder.STEP + Ladder.STEP, 0, 0, 0, 0, 0, 0, 0, 0, true);
        String to = Ladder.rank(next) == Ladder.rank(s) ? Ladder.name(next).substring(Ladder.name(next).lastIndexOf(' ') + 1) : Ladder.RANKS.get(Ladder.rank(next));
        int step = s.total() % Ladder.RANK / Ladder.STEP;
        return new Rank(Ladder.emblem(s), Ladder.name(s), points + " of 100 TP", points + " TP, " + (Ladder.STEP - points) + " more to " + to, points, step, record);
    }

    record Mon(String sprite, String name, boolean legend) {}

    /** What the menu says about fighting other players. */
    record Dock(Rank rank, List<Mon> team, String problem, String others, String place, boolean looking, int season) {}

    static Dock dock(ServerPlayer player) {
        var party = Duel.party(player);
        var team = new ArrayList<Mon>();
        for (var mon : party) team.add(new Mon(BoxWeb.sprite(mon), mon.getDisplayName(false).getString(), Duel.legend(mon)));
        while (team.size() < Duel.TEAM) team.add(new Mon("", "", false));
        boolean mine = looking(player.getUUID());
        int place = Ranks.place(player.getUUID()), others = looking() - (mine ? 1 : 0);
        return new Dock(rank(Ranks.of(player.getUUID())), team, Duel.refuses(party, false), others == 0 ? mine ? "Nobody else is looking yet" : "Be the first to look" : others == 1 ? "1 player looking now" : others + " players looking now",
                place == 0 ? "See the best players" : "You're number " + place, mine, Ranks.season());
    }

    /** {@code win} and {@code loss}: the Trainer Points at stake, "" when there are none and {@code stake} says why. */
    record Found(String line, String win, String loss, String stake, String stakeLine, String rule, int seconds, boolean ready, boolean otherReady, Fighter you, Fighter other, List<Pick> team) {}
    record Fighter(String id, String name, Rank rank, List<Mon> team) {}
    record Pick(int n, String sprite, String name, boolean lead) {}
    /** {@code head}: the rank a row opens, "" for the rows below it. */
    record Line(String head, String headLine, int place, String id, String name, String points, int won, int lost, String rate, List<String> uses, boolean you) {}
    record Above(String id, String name, String line, String gap) {}
    record Looking(String time, String wide) {}
    record Page(String at, Dock dock, boolean normal, boolean ranked, String ticked, String rule, Looking looking, Found found, After after, List<Line> board, Above above, int place, ArenaWeb.Note note) {}

    private static Fighter fighter(Duel.Side side) { return new Fighter(side.player.toString(), side.name, rank(side.standing), side.shown.stream().map(one -> new Mon(one.sprite(), one.name(), false)).toList()); }

    private static Found found(Duel duel, UUID player) {
        var side = duel.side(player);
        var other = duel.other(side);
        String win = "", loss = "", stake = "No TP at stake", stakeLine = duel.mode == Matchmaker.Mode.RANKED ? "You had your " + Ladder.SAME_OPPONENT + " today." : "Just for fun.";
        if (duel.mode == Matchmaker.Mode.RANKED && duel.counts) {
            if (Ladder.placed(side.standing)) {
                win = "+" + Ladder.win(side.standing, other.standing) + " TP";
                loss = "-" + Ladder.loss(side.standing, other.standing) + " TP";
            } else {
                stake = "Fight " + (side.standing.fights() + 1) + " of " + Ladder.PLACEMENTS;
                stakeLine = "They decide your rank.";
            }
        }
        var team = new ArrayList<Pick>();
        for (int i = 0; i < side.shown.size(); i++) team.add(new Pick(i, side.shown.get(i).sprite(), side.shown.get(i).name(), side.lead == i));
        return new Found(duel.mode.word + (duel.gym.isEmpty() ? " in the stadium" : " at " + duel.gym) + ". All Pokémon are level " + LentPokemon.LEVEL + ".", win, loss, stake, stakeLine,
                duel.mode != Matchmaker.Mode.RANKED ? "Leaving counts as a loss." : duel.counts ? "Leaving counts as a loss." : "You two had your " + Ladder.SAME_OPPONENT + " fights for TP today.",
                duel.seconds(), side.ready, other.ready, fighter(side), fighter(other), team);
    }

    static List<Line> lines(List<Ranked> board, UUID player) {
        var out = new ArrayList<Line>();
        String last = "";
        for (var one : board.subList(0, Math.min(BOARD, board.size()))) {
            var s = one.standing();
            String rank = Ladder.RANKS.get(Ladder.rank(s));
            if (!rank.equals(last)) out.add(new Line(rank, switch (rank) {
                case "Challenger" -> "Top " + Ladder.CHALLENGERS + ", from " + Ladder.CHALLENGER_TP + " TP";
                case "Grandmaster" -> "Top " + Ladder.GRANDMASTERS + ", from " + Ladder.GRANDMASTER_TP + " TP";
                case "Master" -> "Past Diamond I";
                default -> "";
            }, 0, "", "", "", 0, 0, "", List.of(), false));
            last = rank;
            String step = s.total() >= Ladder.MASTER ? "" : Ladder.name(s).substring(rank.length() + 1) + ", ";
            out.add(new Line("", "", one.place(), one.playerId().toString(), one.name(), step + Ladder.points(s), s.wins(), s.fights() - s.wins(), Ladder.winRate(s), Ranks.uses(one.playerId()).stream().map(k -> "s:" + k + ":0").toList(), one.playerId().equals(player)));
        }
        return out;
    }

    private static Page page(ServerPlayer player) {
        var id = player.getUUID();
        var view = view(id);
        var duel = Duel.of(id);
        String at = duel != null ? "found" : view.after != null ? "after" : view.at;
        var ticket = LOOKING.get(id);
        long waited = ticket == null ? 0 : (System.currentTimeMillis() - ticket.since()) / 1000;
        int reach = ticket == null ? 0 : Matchmaker.reach(waited * 1000);
        var looking = ticket == null ? null : new Looking(waited / 60 + ":" + (waited % 60 < 10 ? "0" : "") + waited % 60,
                reach == Integer.MAX_VALUE ? "Anybody will do by now." : reach < Ladder.RANK ? "Players close to your rank first." : "Players up to " + reach / Ladder.RANK + (reach / Ladder.RANK == 1 ? " rank" : " ranks") + " away.");
        boolean normal = view.modes.contains(Matchmaker.Mode.NORMAL), ranked = view.modes.contains(Matchmaker.Mode.RANKED);
        var board = at.equals("board") ? Ranks.board() : List.<Ranked>of();
        int place = at.equals("board") ? Ranks.place(id) : 0;
        Above above = null;
        if (place > 1) {
            var next = board.get(place - 2);
            int gap = next.standing().total() - board.get(place - 1).standing().total() + 1;
            above = new Above(next.playerId().toString(), next.name(), rank(next.standing()).name() + ", " + Ladder.points(next.standing()) + " TP", gap + " TP more puts you ahead.");
        }
        return new Page(at, dock(player), normal, ranked, normal && ranked ? "2 modes ticked" : normal || ranked ? "1 mode ticked" : "Nothing ticked", Duel.refuses(Duel.party(player), ranked), looking, duel == null ? null : found(duel, id), view.after,
                lines(board, id), above, place, view.note);
    }
}

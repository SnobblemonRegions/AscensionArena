package com.ascensionlib.arena;

import com.ascensionlib.box.BoxWeb;
import com.ascensionlib.net.RateLimit;
import com.ascensionlib.web.GuiPresence;
import com.ascensionlib.web.WebUi;
import com.cobbleascend.store.ProgressionStore.ArenaStanding;
import com.cobbleascend.store.ProgressionStore.Ranked;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.EnumMap;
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

/** Finding a fight against another player, and the pages around it (native page {@code ascensionlib_duel}): the modes, the ranks, the leaderboard, a {@link Lobby}, a {@link Draft}, a fight that was found, and how it went. */
final class Duels {
    private static final class View {
        final Set<Matchmaker.Mode> modes = EnumSet.of(Matchmaker.Mode.NORMAL, Matchmaker.Mode.RANKED);
        String at = "play";
        /** The ladder whose ranks and leaderboard they look at. */
        String ladder = Ranks.STANDARD;
        After after;
        /** The fight of the campaign they look at, -1 for the next one. */
        int bout = -1;
        /** How the fight they watched ended. */
        String watched = "";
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
            Lobby.clear();
            called = 0;
            Ranks.forget();
        });
        ServerTickEvents.END_SERVER_TICK.register(Duels::tick);
        on("ready", (p, v, o) -> {});
        for (String at : List.of("play", "ranks", "board")) on(at, (p, v, o) -> {
            v.at = at;
            v.after = null;
        });
        on("campaign", (p, v, o) -> {
            v.at = "campaign";
            v.after = null;
        });
        on("watch", (p, v, o) -> {
            v.at = "watch";
            v.after = null;
            v.watched = "";
        });
        on("seat", (p, v, o) -> {
            String refusal = Watch.start(p, WebUi.str(o, "id", 36));
            if (!refusal.isEmpty()) v.note = new ArenaWeb.Note(false, refusal);
        });
        on("league", (p, v, o) -> {
            if (Duel.of(p.getUUID()) == null) ArenaWeb.league(p);
        });
        on("bout", (p, v, o) -> {
            String n = WebUi.str(o, "n", 2);
            if (n.matches("[0-9]{1,2}") && Integer.parseInt(n) < Campaign.FIGHTS) v.bout = Integer.parseInt(n);
        });
        on("fight", (p, v, o) -> {
            v.after = null;
            v.at = "campaign";
            int bout = bout(v, ArenaWeb.campaign(p.getUUID()));
            String refusal = refusesBout(p, bout);
            if (!refusal.isEmpty()) {
                v.note = new ArenaWeb.Note(false, refusal);
                return;
            }
            stop(p.getUUID());
            v.bout = bout;
            Duel.campaign(p, bout);
            begins(List.of(p));
        });
        on("mode", (p, v, o) -> {
            if (LOOKING.containsKey(p.getUUID())) return;
            String word = WebUi.str(o, "m", 16);
            for (var mode : Matchmaker.Mode.values()) if (mode.rules != null && mode.name().equalsIgnoreCase(word) && !v.modes.remove(mode)) v.modes.add(mode);
        });
        on("ladder", (p, v, o) -> {
            String ladder = WebUi.str(o, "l", 16);
            if (Ranks.LADDERS.contains(ladder)) v.ladder = ladder;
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
            if (duel != null && duel.phase == Duel.Phase.FOUND && n.matches("[0-5]")) duel.press(duel.side(p.getUUID()), Integer.parseInt(n));
        });
        on("card", (p, v, o) -> {
            String n = WebUi.str(o, "n", 2);
            var duel = Duel.of(p.getUUID());
            if (duel != null && duel.phase == Duel.Phase.DRAFT && n.matches("[0-9]{1,2}")) duel.draft.press(duel.sides.indexOf(duel.side(p.getUUID())), Integer.parseInt(n));
        });
        on("lock", (p, v, o) -> {
            var duel = Duel.of(p.getUUID());
            if (duel != null && duel.phase == Duel.Phase.DRAFT) duel.lock(p.getServer(), duel.side(p.getUUID()));
        });
        on("go", (p, v, o) -> {
            var duel = Duel.of(p.getUUID());
            if (duel == null || duel.phase != Duel.Phase.FOUND) return;
            duel.ready(duel.side(p.getUUID()));
            refresh(p.getServer().getPlayerList().getPlayer(duel.other(duel.side(p.getUUID())).player));
        });
        for (String at : List.of("lobby", "practice")) on(at, (p, v, o) -> {
            if (Duel.busy(p.getUUID())) return;
            var lobby = Lobby.open(p);
            if (at.equals("practice") && lobby.guest == null && lobby.bot == null) lobby.seat(p, Gym.Leads.MEDIUM);
            v.at = "lobby";
            v.after = null;
        });
        lobby("invites", (p, l, o) -> { if (l.hosts(p) && l.guest == null) view(p.getUUID()).at = "invite"; });
        lobby("invite", (p, l, o) -> l.invite(p, WebUi.str(o, "id", 36)));
        lobby("rule", (p, l, o) -> l.rule(p, WebUi.str(o, "r", 8), WebUi.str(o, "v", 8)));
        lobby("bot", (p, l, o) -> {
            String level = WebUi.str(o, "b", 8);
            for (var leads : Gym.Leads.values()) if (leads.name().equalsIgnoreCase(level)) l.seat(p, leads);
        });
        lobby("unseat", (p, l, o) -> l.seat(p, null));
        lobby("agree", (p, l, o) -> l.ready(p));
        lobby("quit", (p, l, o) -> {
            Lobby.leave(p);
            view(p.getUUID()).at = "play";
        });
        lobby("start", (p, l, o) -> {
            String refusal = l.start(p);
            if (!refusal.isEmpty()) view(p.getUUID()).note = new ArenaWeb.Note(false, refusal);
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
            if (duel != null && !duel.preparing()) return;
            var view = view(id);
            if (!name.equals("ready")) view.note = null;
            action.run(player, view, o);
            if (!name.equals("home") && !name.equals("league") || duel != null) refresh(player);
        };
        HANDLERS.put("ascension_duel_" + name, handler);
        WebUi.listen("ascension_duel_" + name, handler);
    }

    private interface InLobby { void run(ServerPlayer player, Lobby lobby, JsonObject message); }

    private static void lobby(String name, InLobby action) {
        on(name, (p, v, o) -> { if (Lobby.of(p.getUUID()) instanceof Lobby lobby && !Duel.busy(p.getUUID())) action.run(p, lobby, o); });
    }

    private static View view(UUID player) { return VIEWS.computeIfAbsent(player, k -> new View()); }

    static boolean open(ServerPlayer player) {
        if (!ArenaWorld.here(player.level())) return false;
        return WebUi.open(player, "duel.html", "duel", Duels::open);
    }

    /** Opens one of play, campaign, ranks, board and watch. */
    static void open(ServerPlayer player, String at) {
        var view = view(player.getUUID());
        view.at = at;
        view.after = null;
        view.note = null;
        view.watched = "";
        open(player);
    }

    /** Shows a player the fight that was found for them, or the lobby they are in; false when there is neither. */
    static boolean show(ServerPlayer player) {
        var duel = Duel.of(player.getUUID());
        if (duel == null && Lobby.of(player.getUUID()) != null && !Duel.busy(player.getUUID())) {
            view(player.getUUID()).at = "lobby";
            view(player.getUUID()).after = null;
            view(player.getUUID()).note = null;
            return open(player);
        }
        return duel != null && duel.preparing() && open(player);
    }

    /** A word on the page, or in chat when no page is open. An empty one only brings the page up to date. */
    static void say(ServerPlayer player, String text) {
        if (!text.isEmpty() && GuiPresence.isOpen(player.getUUID()) && ArenaWorld.here(player.level())) view(player.getUUID()).note = new ArenaWeb.Note(false, text);
        else if (!text.isEmpty()) player.sendSystemMessage(Component.literal(text).withStyle(ChatFormatting.RED));
        refresh(player);
    }

    /** Minecraft's own message for closing a chest closes whatever screen is open. */
    static void shut(ServerPlayer player) { player.connection.send(new net.minecraft.network.protocol.game.ClientboundContainerClosePacket(0)); }

    static void refresh(ServerPlayer player) {
        if (player != null && GuiPresence.isOpen(player.getUUID()) && ArenaWorld.here(player.level())) WebUi.emit(player, "duelView", page(player));
    }

    /** The list of fights, for whoever has it open. */
    static void refreshList(ServerPlayer player) { if (VIEWS.get(player.getUUID()) instanceof View view && view.at.equals("watch") && view.after == null && !Watch.watching(player.getUUID())) refresh(player); }

    /** The fight they watched is over: back to the list, unless something else has begun for them. */
    static void watched(ServerPlayer player, String ending) {
        if (Duel.busy(player.getUUID()) || !ArenaWorld.here(player.level())) return;
        open(player, "watch");
        view(player.getUUID()).watched = ending;
        refresh(player);
    }

    // ------------------------------------------------------------------ looking
    static boolean looking(UUID player) { return LOOKING.containsKey(player); }

    static int looking() { return LOOKING.size(); }

    static void stop(UUID player) { LOOKING.remove(player); }

    /** Why this player cannot look for a fight now, or "". */
    private static String refuses(ServerPlayer player, Set<Matchmaker.Mode> modes) {
        if (!ArenaWorld.allowed(player)) return "The Arena is not open yet.";
        if (modes.isEmpty()) return "Tick a mode first.";
        if (Duel.busy(player.getUUID()) || BattleRegistry.getBattleByParticipatingPlayer(player) != null) return "Finish your battle first.";
        if (Lobby.of(player.getUUID()) != null) return "Leave your lobby first.";
        return unfit(player, modes);
    }

    /** The fight of the campaign that is looked at: the chosen one, or else the next. */
    private static int bout(View view, Campaign campaign) { return view.bout >= 0 ? view.bout : Math.min(campaign.next(), Campaign.FIGHTS - 1); }

    private static String refusesBout(ServerPlayer player, int bout) {
        var id = player.getUUID();
        if (!ArenaWorld.allowed(player)) return "The Arena is not open yet.";
        if (Duel.busy(id) || BattleRegistry.getBattleByParticipatingPlayer(player) != null) return "Finish your battle first.";
        if (Lobby.of(id) != null) return "Leave your lobby first.";
        if (!ArenaWeb.campaign(id).open(bout)) return "Win the fights before it first.";
        return Duel.refuses(player, Campaign.rules(bout));
    }

    /** Why this player's party does not fit all of these modes, or "". */
    private static String unfit(ServerPlayer player, Set<Matchmaker.Mode> modes) {
        String refusal = modes.contains(Matchmaker.Mode.RANKED) ? Duel.refuses(player, Rules.RANKED) : modes.contains(Matchmaker.Mode.NORMAL) ? Duel.refuses(player, Rules.NORMAL) : "";
        return refusal.isEmpty() ? "" : refusal + " Draft lends you a team.";
    }

    private static String look(ServerPlayer player, View view) {
        if (LOOKING.containsKey(player.getUUID())) return "";
        String refusal = refuses(player, view.modes);
        if (!refusal.isEmpty()) return refusal;
        var levels = new EnumMap<Matchmaker.Mode, Integer>(Matchmaker.Mode.class);
        for (var mode : view.modes) levels.put(mode, Ladder.level(Ranks.of(Ranks.ladder(mode.rules), player.getUUID())));
        LOOKING.put(player.getUUID(), new Matchmaker.Ticket(player.getUUID(), levels, System.currentTimeMillis()));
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
        if (ticks % 20 != 0) return;
        Lobby.tick(server);
        if (LOOKING.isEmpty()) return;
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
        for (Matchmaker.Match match; (match = Matchmaker.find(LOOKING.values(), System.currentTimeMillis(), (mode, a, b) -> Ranks.tired(Ranks.ladder(mode.rules), a, b))) != null; ) {
            stop(match.one().player());
            stop(match.other().player());
            var one = server.getPlayerList().getPlayer(match.one().player());
            var other = server.getPlayerList().getPlayer(match.other().player());
            Duel.found(one, other, match.mode());
            begins(List.of(one, other));
        }
        for (UUID id : LOOKING.keySet()) refresh(server.getPlayerList().getPlayer(id));
    }

    /** Shows these players the fight they are in now. */
    static void begins(List<ServerPlayer> players) {
        for (var player : players) {
            view(player.getUUID()).after = null;
            view(player.getUUID()).note = null;
            Watch.stop(player);
            player.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, .7f, 1.3f);
            open(player);
        }
    }

    // ------------------------------------------------------------------ after a fight
    /**
     * {@code scene}: up, won, lost or none. {@code old}: the emblem of the rank that was left, "" when the rank is the same. {@code change}: "" when no Trainer Points were at stake.
     */
    record After(String scene, String title, String line, boolean ranked, String old, String oldName, Rank rank, String change, boolean gain, List<String> why, String shield, Prize prize) {
        After(String scene, String title, String line, boolean ranked, String old, String oldName, Rank rank, String change, boolean gain, List<String> why, String shield) {
            this(scene, title, line, ranked, old, oldName, rank, change, gain, why, shield, null);
        }
    }
    /** After a fight of the campaign. {@code art}: the decoration it opened, "" for none. {@code button}: what comes next. */
    record Prize(List<Boolean> stars, String line, String art, String button) {}

    static void after(ServerPlayer player, Duel duel, Duel.Side side) {
        var view = view(player.getUUID());
        view.after = after(duel.mode, duel.outcome(side), duel.reason(side), duel.other(side).name, side.standing, duel.other(side).standing, duel.result().orElse(null), duel.outcome(side) > 0);
        view.note = null;
        if (duel.bout >= 0) view.after = after(view, duel, side, view.after);
        if (duel.mode.ranked) view.ladder = Ranks.ladder(duel.rules);
        if (!open(player)) player.sendSystemMessage(Component.literal(view.after.title + ". " + view.after.line));
    }

    private static After after(View view, Duel duel, Duel.Side side, After plain) {
        boolean won = duel.outcome(side) > 0;
        var campaign = ArenaWeb.campaign(side.player);
        var league = Campaign.league(duel.bout);
        int next = campaign.next();
        // a win leads on to the next fight, unless it was a second try at an old one
        boolean on = won && next == duel.bout + 1 && next < Campaign.FIGHTS;
        view.bout = on ? next : duel.bout;
        String line = duel.unsaved ? "Your stars could not be saved. Try again later." : duel.opened ? "New in My Gym: " + GymEditor.TITLES.get(league.prize())
                : !won ? "You can try again as often as you like." : Campaign.leader(duel.bout) && on ? "The " + Campaign.league(next).name() + " League is open!"
                : duel.stars == Campaign.STARS ? "All 3 stars!" : "Lose " + (duel.stars == 1 ? Campaign.SECOND + " Pokémon or fewer for 2 stars." : Campaign.THIRD + " Pokémon or none for 3 stars.");
        String title = won && Campaign.leader(duel.bout) ? "You won the " + league.name() + " League!" : plain.title();
        return new After(plain.scene(), title, plain.line(), false, "", "", null, "", false, List.of(), "", new Prize(java.util.stream.IntStream.range(0, Campaign.STARS).mapToObj(i -> i < duel.stars).toList(), line,
                duel.opened ? prize(league) : "", on ? "Fight " + Campaign.bot(next).name() : won ? "Fight again" : "Try again"));
    }

    static After after(Matchmaker.Mode mode, int outcome, String reason, String foe, ArenaStanding mine, ArenaStanding theirs, com.cobbleascend.store.ProgressionStore.Duel result, boolean won) {
        String title = outcome > 0 ? "You won!" : outcome < 0 ? "You lost" : "Nobody won", line = !reason.isEmpty() ? reason : outcome > 0 ? "You beat " + foe + "." : outcome < 0 ? foe + " won this one." : "It counts for nothing.";
        String scene = outcome > 0 ? "won" : outcome < 0 ? "lost" : "none";
        if (!mode.ranked) return new After(scene, title, line, false, "", "", null, "", false, List.of(mode == Matchmaker.Mode.LOBBY ? "Lobby fights bring no TP." : "Normal fights bring no TP."), "");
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
    record Dock(Rank rank, List<Mon> team, String problem, String others, String place, String live, boolean looking, boolean lobby, int season, Show show) {}

    /** The menu shows the ladder this player has come further on. */
    static Dock dock(ServerPlayer player) {
        ArenaStanding standard = Ranks.of(Ranks.STANDARD, player.getUUID()), draft = Ranks.of(Ranks.DRAFT, player.getUUID());
        boolean better = Ladder.placed(draft) != Ladder.placed(standard) ? Ladder.placed(draft) : Ladder.placed(draft) ? draft.total() > standard.total() : draft.fights() > standard.fights();
        return dock(player, better ? Ranks.DRAFT : Ranks.STANDARD);
    }

    private static Dock dock(ServerPlayer player, String ladder) {
        var party = Duel.party(player);
        var team = new ArrayList<Mon>();
        for (var mon : party) team.add(new Mon(BoxWeb.sprite(mon), mon.getDisplayName(false).getString(), Duel.legend(mon)));
        while (team.size() < Rules.PARTY) team.add(new Mon("", "", false));
        boolean mine = looking(player.getUUID());
        int place = Ranks.place(ladder, player.getUUID()), others = looking() - (mine ? 1 : 0);
        return new Dock(rank(Ranks.of(ladder, player.getUUID())), team, Duel.refuses(player, Rules.NORMAL), others == 0 ? mine ? "Nobody else is looking yet" : "Be the first to look" : others == 1 ? "1 player looking now" : others + " players looking now",
                place == 0 ? "See the best players" : "You're number " + place, live(Watch.live().size()), mine, Lobby.of(player.getUUID()) != null, Ranks.season(), Show.of(player));
    }

    private static String live(int fights) { return fights == 0 ? "No fight right now" : fights == 1 ? "1 fight right now" : fights + " fights right now"; }

    /** A fight one can watch. {@code left}: Pokemon that still stand, as "5 of 6 left". */
    record Live(String id, Fighter one, Fighter other, String oneLeft, String otherLeft, String mode, String turn, String watching) {}
    /** {@code ending}: how the one ended that was watched, "" for none. */
    record Stands(List<Live> fights, String ending) {}

    private static Stands stands(ServerPlayer player, View view) {
        return new Stands(Watch.live().stream().map(duel -> {
            int watching = Watch.count(player.getServer(), duel);
            return new Live(duel.id.toString(), fighter(duel.sides.getFirst()), fighter(duel.sides.getLast()), duel.standing(0) + " of " + duel.rules.count() + " left", duel.standing(1) + " of " + duel.rules.count() + " left", duel.mode.word,
                    "Turn " + duel.turn(), watching == 0 ? "Nobody watching yet" : watching + " watching");
        }).toList(), view.watched);
    }

    /** {@code win} and {@code loss}: the Trainer Points at stake, "" when there are none and {@code stake} says why. */
    record Found(String title, String line, String win, String loss, String stake, String stakeLine, String hint, String turns, String rule, int seconds, boolean ready, boolean otherReady, Fighter you, Fighter other, List<Pick> team) {}
    /** {@code face}: the picture of a bot, "" for a player. */
    record Fighter(String id, String face, String name, Rank rank, List<Mon> team) {}
    /** {@code order}: 1st, 2nd and so on, "" for one that stays behind. {@code barred}: the rules do not allow it. */
    record Pick(int n, String sprite, String name, String order, boolean lead, boolean barred) {}
    /** {@code kind}: player, bot or empty. */
    record Seat(String kind, String id, String face, String name, String line, boolean ready) {}
    /** {@code host}: the reader makes the rules. {@code waits}: why the fight cannot start yet, "" when it can. {@code problem}: why the reader's own party does not fit. */
    record Room(boolean host, Seat first, Seat second, String teams, String level, String count, String legends, String turn, String gym, boolean watch, String bot, boolean ready, String waits, String problem, List<Lobby.Guest> guests) {}
    /** {@code head}: the rank a row opens, "" for the rows below it. */
    record Line(String head, String headLine, int place, String id, String name, String points, int won, int lost, String rate, List<String> uses, boolean you) {}
    record Above(String id, String name, String line, String gap) {}
    record Looking(String time, String wide) {}
    /** {@code state}: free, marked, yours, foe, banned or barred. {@code tag}: whose it is. */
    record Tile(int n, String sprite, String name, String type, String line, String moves, String state, String tag) {}
    /** {@code state}: taken, next or empty. */
    record Place(String sprite, String name, String state) {}
    /** {@code state}: past, now or later. */
    record Step(String text, boolean yours, boolean ban, String state) {}
    /** {@code missing}: cards still to mark, -1 when it is the other's turn. */
    record Drafting(String title, String line, String clock, int missing, boolean ban, String hint, String more, Fighter you, Fighter other, List<Place> yours, List<Place> theirs, List<Tile> cards, List<Step> steps) {}
    /** {@code state}: done, now or locked; the same for a bot. */
    record LeagueRow(int n, String emblem, String name, String line, String state, boolean on) {}
    record BotRow(int n, String face, String name, String line, List<Boolean> stars, String state, boolean on) {}
    /** The fight that is looked at. {@code problem}: why it cannot be fought, "" when it can. */
    record Bout(String name, String place, String teamLine, List<Mon> team, List<Boolean> stars, String prize, String prizeLine, String button, String problem) {}
    record Trail(String total, String league, String leagueStars, List<LeagueRow> leagues, List<BotRow> bots, Bout bout) {}

    static String stars(int have, int all) { return have + " of " + all + " stars"; }

    /** The picture of a decoration. */
    private static String prize(Campaign.League league) { return league.prize(); }

    private static List<Boolean> filled(int stars) { return java.util.stream.IntStream.range(0, Campaign.STARS).mapToObj(i -> i < stars).toList(); }

    private static Trail trail(ServerPlayer player, View view) {
        var campaign = ArenaWeb.campaign(player.getUUID());
        int bout = bout(view, campaign), at = bout / Campaign.EACH, next = campaign.next(), all = Campaign.EACH * Campaign.STARS;
        var leagues = new ArrayList<LeagueRow>();
        for (int i = 0; i < Campaign.LEAGUES.size(); i++) {
            var one = Campaign.LEAGUES.get(i);
            boolean open = i * Campaign.EACH <= next;
            leagues.add(new LeagueRow(Math.min(Math.max(i * Campaign.EACH, next), i * Campaign.EACH + Campaign.EACH - 1), one.name().toLowerCase(java.util.Locale.ROOT), one.name(), open ? campaign.won(i) + " of " + Campaign.EACH + " won" : "After " + Campaign.LEAGUES.get(i - 1).name(),
                    !open ? "locked" : campaign.full(i) ? "done" : "now", i == at));
        }
        var league = Campaign.LEAGUES.get(at);
        var bots = new ArrayList<BotRow>();
        for (int i = at * Campaign.EACH; i < at * Campaign.EACH + Campaign.EACH; i++) {
            var bot = Campaign.bot(i);
            bots.add(new BotRow(i, bot.name().toLowerCase(java.util.Locale.ROOT), bot.name(), i == next ? Campaign.leader(i) ? "Next: the league leader" : "Next fight" : Campaign.leader(i) ? "League leader" : bot.leads().line, filled(campaign.stars().get(i)),
                    i > next ? "locked" : "open", i == bout));
        }
        var bot = Campaign.bot(bout);
        String title = GymEditor.TITLES.get(league.prize());
        return new Trail(stars(campaign.total(), Campaign.FIGHTS * Campaign.STARS), league.name() + " League", stars(campaign.total(at), all), leagues, bots, new Bout(bot.name(), league.place(), bot.name() + "'s team, level " + LentPokemon.LEVEL,
                bot.team().stream().map(species -> new Mon(ArenaWeb.sprite(species), ArenaWeb.name(species), false)).toList(), filled(campaign.stars().get(bout)), prize(league),
                campaign.full(at) ? "Open in My Gym: " + title : "All " + all + " stars: " + title + " for My Gym", "Fight " + bot.name(), refusesBout(player, bout)));
    }

    /** {@code dock} has the rank on {@code ladder}; {@code draftRank} is for the page with both. */
    record Page(String at, Dock dock, String ladder, Rank draftRank, boolean normal, boolean ranked, boolean draft, boolean draftRanked, String ticked, String rule, Looking looking, Drafting drafting, Found found, After after, List<Line> board, Above above, int place, Room lobby, Trail trail, Stands stands, ArenaWeb.Note note) {}

    /** The picture of a gym leader. */
    private static String face(Gym bot) { return bot.leader().toLowerCase(java.util.Locale.ROOT); }

    private static Room room(Lobby lobby, ServerPlayer player, boolean inviting) {
        boolean host = lobby.hosts(player);
        var rules = lobby.rules;
        var second = lobby.bot != null ? new Seat("bot", "", face(lobby.bot), lobby.bot.leader(), lobby.bot.leads().word + " bot. " + lobby.bot.leads().line, true)
                : lobby.guest == null ? new Seat("empty", "", "", "Empty seat", "Invite a player or add a bot", false)
                : new Seat("player", lobby.guest.toString(), "", host ? lobby.guestName : "You", host ? lobby.waits(player.getServer()).endsWith("on the way") ? "On the way" : "Your guest" : "Guest", lobby.ready);
        return new Room(host, new Seat("player", lobby.host.toString(), "", host ? "You" : lobby.hostName, host ? "Your lobby" : "Makes the rules", true), second, rules.draft() ? "draft" : "own", "" + rules.level(), "" + rules.count(), "" + rules.legends(), "" + rules.turn(), rules.gym(), rules.watch(),
                lobby.bot == null ? "" : lobby.bot.leads().name().toLowerCase(java.util.Locale.ROOT), lobby.ready, lobby.waits(player.getServer()), Duel.refuses(player, rules), inviting ? Lobby.guests(player) : List.of());
    }

    private static Fighter fighter(Duel.Side side) {
        var rank = side.bot == null ? rank(side.standing) : new Rank("unranked", side.bot.leads().word + " bot", side.bot.leads().line, "", 0, -1, "Lent Pokémon");
        return new Fighter(side.player.toString(), side.bot == null ? "" : face(side.bot), side.name, rank, side.shown.stream().map(one -> new Mon(one.sprite(), one.name(), false)).toList());
    }

    private static final List<String> ORDER = List.of("1st", "2nd", "3rd", "4th", "5th", "6th");

    /** What a lent Pokemon's card says. */
    private static Tile tile(int n, String species, String state, String tag) {
        var lent = LentPokemon.of(species);
        String moves = String.join(", ", lent.moves().stream().map(Moves::getByName).filter(java.util.Objects::nonNull).map(move -> move.getDisplayName().getString()).toList());
        return new Tile(n, ArenaWeb.sprite(species), ArenaWeb.name(species), lent.types().getFirst(), String.join(", ", lent.types().stream().map(ArenaWeb::capital).toList()) + ". " + lent.word(), moves, state, tag);
    }

    private static List<Place> places(Draft draft, int side, int count) {
        var out = new ArrayList<Place>();
        for (int card : draft.team(side)) out.add(new Place(ArenaWeb.sprite(draft.cards.get(card).species()), ArenaWeb.name(draft.cards.get(card).species()), "taken"));
        int next = draft.turnOf(side) && !draft.turn().ban() ? draft.turn().count() : 0;
        while (out.size() < count) out.add(new Place("", "", next-- > 0 ? "next" : "empty"));
        return out;
    }

    private static Drafting drafting(Duel duel, UUID player) {
        var draft = duel.draft;
        var side = duel.side(player);
        int me = duel.sides.indexOf(side);
        String foe = duel.other(side).name;
        var turn = draft.turn();
        boolean mine = turn.side() == me;
        var cards = new ArrayList<Tile>();
        for (int i = 0; i < draft.cards.size(); i++) {
            String state = draft.banned(i) ? "banned" : draft.has(me, i) ? "yours" : draft.has(1 - me, i) ? "foe" : draft.barred(me, i) ? "barred" : mine && draft.marked().contains(i) ? "marked" : "free";
            cards.add(tile(i, draft.cards.get(i).species(), state, switch (state) {
                case "banned" -> "Banned";
                case "yours" -> "Yours";
                case "foe" -> foe;
                default -> "";
            }));
        }
        var steps = new ArrayList<Step>();
        for (int i = 0; i < draft.turns.size(); i++) {
            var one = draft.turns.get(i);
            steps.add(new Step(one.ban() ? "Ban " + one.count() : "" + one.count(), one.side() == me, one.ban(), i < draft.at() ? "past" : i == draft.at() ? "now" : "later"));
        }
        int legend = draft.legend(me), missing = draft.missing();
        String hint = turn.ban() ? "Nobody can pick a banned card." : duel.rules.legends() == 1 ? legend < 0 ? "Each team can have 1 legendary." : ArenaWeb.name(draft.cards.get(legend).species()) + " is your 1 legendary." : duel.rules.legends() == 0 ? "There are no legendaries." : "You can take any legendary.";
        String more = !mine ? foe + (turn.ban() ? " is banning." : " is picking.") : missing > 0 ? (turn.ban() ? "Ban " : "Pick ") + missing + " more" + (missing == 1 ? " card." : " cards.") : "Lock in when you are sure.";
        return new Drafting((mine ? "Your turn: " + (turn.ban() ? "ban " : "pick ") : foe + (turn.ban() ? " bans " : " picks ")) + turn.count(), duel.mode.word + ". What you take, " + foe + " cannot have.",
                duel.seconds() + (duel.seconds() == 1 ? " second" : " seconds"), mine ? missing : -1, turn.ban(), hint, more, fighter(side), fighter(duel.other(side)), places(draft, me, duel.rules.count()), places(draft, 1 - me, duel.rules.count()), cards, steps);
    }

    private static Found found(Duel duel, UUID player) {
        var side = duel.side(player);
        var other = duel.other(side);
        String win = "", loss = "", stake = "No TP at stake", stakeLine = duel.bout >= 0 ? "Up to 3 stars." : duel.mode.ranked ? "You had your " + Ladder.SAME_OPPONENT + " today." : "Just for fun.";
        if (duel.mode.ranked && duel.counts) {
            if (Ladder.placed(side.standing)) {
                win = "+" + Ladder.win(side.standing, other.standing) + " TP";
                loss = "-" + Ladder.loss(side.standing, other.standing) + " TP";
            } else {
                stake = "Fight " + (side.standing.fights() + 1) + " of " + Ladder.PLACEMENTS;
                stakeLine = "They decide your rank.";
            }
        }
        var team = new ArrayList<Pick>();
        var rules = duel.rules;
        boolean all = side.team.size() == rules.count();
        for (int i = 0; i < side.shown.size(); i++) {
            int place = side.picks.indexOf(i);
            team.add(new Pick(i, side.shown.get(i).sprite(), side.shown.get(i).name(), place < 0 || all && place > 0 ? "" : ORDER.get(place), place >= 0 && (place == 0 || !all), side.legend.get(i) && rules.legends() == 0));
        }
        String where = !duel.gym.isEmpty() ? " at " + duel.gym : rules.gym().isEmpty() || rules.gym().equals("classic") ? " in the stadium" : " in the " + Character.toUpperCase(rules.gym().charAt(0)) + rules.gym().substring(1) + " Gym";
        String hint = side.ready ? "Your choice is locked in." : all ? "Press a Pokémon to send it out first." : rules.count() == 1 ? "Press the Pokémon that fights." : "Press " + rules.count() + " Pokémon in the order they go.";
        return new Found(duel.bout >= 0 ? Campaign.league(duel.bout).name() + " League" : duel.draft == null ? "Fight found!" : "Teams are ready!", duel.mode.word + where + ". " + rules.levels(), win, loss, stake, stakeLine, hint, rules.turns(),
                duel.bout >= 0 ? "Lose and try again at any time." : !duel.mode.ranked || duel.counts ? "Leaving counts as a loss." : "No more TP between you two today.",
                duel.seconds(), side.ready, other.ready, fighter(side), fighter(other), team);
    }

    static List<Line> lines(String ladder, List<Ranked> board, UUID player) {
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
            out.add(new Line("", "", one.place(), one.playerId().toString(), one.name(), step + Ladder.points(s), s.wins(), s.fights() - s.wins(), Ladder.winRate(s), Ranks.uses(ladder, one.playerId()).stream().map(k -> "s:" + k + ":0").toList(), one.playerId().equals(player)));
        }
        return out;
    }

    private static Page page(ServerPlayer player) {
        var id = player.getUUID();
        var view = view(id);
        var duel = Duel.of(id);
        var lobby = Lobby.of(id);
        // whoever was in a lobby that is gone, or was inviting for a seat that is taken, is shown the page before it
        if (view.at.equals("invite") && lobby != null && lobby.guest != null) view.at = "lobby";
        if (lobby == null && (view.at.equals("lobby") || view.at.equals("invite"))) view.at = "play";
        String at = duel != null ? duel.phase == Duel.Phase.DRAFT ? "draft" : "found" : view.after != null ? "after" : view.at;
        var ticket = LOOKING.get(id);
        long waited = ticket == null ? 0 : (System.currentTimeMillis() - ticket.since()) / 1000;
        int reach = ticket == null ? 0 : Matchmaker.reach(waited * 1000);
        var looking = ticket == null ? null : new Looking(waited / 60 + ":" + (waited % 60 < 10 ? "0" : "") + waited % 60,
                reach == Integer.MAX_VALUE ? "Anybody will do by now." : reach < Ladder.RANK ? "Players close to your rank first." : "Players up to " + reach / Ladder.RANK + (reach / Ladder.RANK == 1 ? " rank" : " ranks") + " away.");
        // the page with the modes shows both ranks; the others the ladder that was chosen
        String ladder = at.equals("ranks") || at.equals("board") ? view.ladder : Ranks.STANDARD;
        var board = at.equals("board") ? Ranks.board(ladder) : List.<Ranked>of();
        int place = at.equals("board") ? Ranks.place(ladder, id) : 0;
        Above above = null;
        if (place > 1) {
            var next = board.get(place - 2);
            int gap = next.standing().total() - board.get(place - 1).standing().total() + 1;
            above = new Above(next.playerId().toString(), next.name(), rank(next.standing()).name() + ", " + Ladder.points(next.standing()) + " TP", gap + " TP more puts you ahead.");
        }
        int ticked = view.modes.size();
        return new Page(at, dock(player, ladder), ladder, rank(Ranks.of(Ranks.DRAFT, id)), view.modes.contains(Matchmaker.Mode.NORMAL), view.modes.contains(Matchmaker.Mode.RANKED), view.modes.contains(Matchmaker.Mode.DRAFT), view.modes.contains(Matchmaker.Mode.DRAFT_RANKED),
                ticked == 0 ? "Nothing ticked" : ticked == 1 ? "1 mode ticked" : ticked + " modes ticked", unfit(player, view.modes), looking, at.equals("draft") ? drafting(duel, id) : null, at.equals("found") ? found(duel, id) : null, view.after,
                lines(ladder, board, id), above, place, lobby == null ? null : room(lobby, player, at.equals("invite")), at.equals("campaign") ? trail(player, view) : null, at.equals("watch") ? stands(player, view) : null, view.note);
    }
}

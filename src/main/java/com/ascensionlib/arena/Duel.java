package com.ascensionlib.arena;

import com.ascensionlib.battle.BattleNormalization;
import com.ascensionlib.box.BoxWeb;
import com.ascensionlib.npc.TrainerLooks;
import com.cobbleascend.store.ProgressionStore;
import com.cobbleascend.store.ProgressionStore.ArenaStanding;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.battles.BattleEndedEvent;
import com.cobblemon.mod.common.api.events.battles.BattleStartedEvent;
import com.cobblemon.mod.common.api.storage.party.NPCPartyStore;
import com.cobblemon.mod.common.battles.BattleFormat;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.BattleRules;
import com.cobblemon.mod.common.battles.BattleSide;
import com.cobblemon.mod.common.battles.ShowdownActionResponse;
import com.cobblemon.mod.common.battles.SuccessfulBattleStart;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.battles.ai.RandomBattleAI;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.npc.NPCBattleActor;
import com.cobblemon.mod.common.entity.npc.NPCEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Two players against each other, or one against a bot. In a {@link Draft} they choose their teams first. Then both see the teams and pick who goes, then they are taken to a pitch and fight by their {@link Rules}. Both sides are copies, made the moment the
 * fight is found, so nothing reaches a Pokemon anybody owns and nobody changes their team after seeing the other one. Whoever leaves from then on has lost.
 */
final class Duel {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Arena");
    /** Seconds to get ready: to say who goes first, and to pick some out of a bigger party. */
    static final int LOOK = 20, LOOK_PICKING = 40;
    static final int MISSED = 3;
    private static final int READY = 40, SLOWEST = 600, LINGER = 70, DROPPED = 5, BOT_THINKS = 40, LONGEST = 60 * 60 * 20;
    private static final String FAILED = "The fight could not start. Nobody lost anything.";

    enum Phase { DRAFT, FOUND, WALK, FIGHT, OVER }

    /** One Pokemon of a team, as the page shows it. */
    record Shown(String sprite, String name) {}

    static final class Side {
        final UUID player;
        final String name;
        final ArenaStanding standing;
        /** Who plays this side, null for a player. A bot is one of the gym leaders, with lent Pokemon. */
        final Gym bot;
        /** Empty until the draft is over. */
        List<BattlePokemon> team;
        List<Shown> shown;
        List<String> species;
        List<Boolean> legend;
        /** Places in the team: who goes, the first of them first. */
        List<Integer> picks;
        boolean ready;
        private int waited, missed;

        private Side(ServerPlayer player, Rules rules) { this(player.getUUID(), player.getGameProfile().getName(), Ranks.of(Ranks.ladder(rules), player.getUUID()), null, rules.draft() ? List.of() : party(player), rules, rules.level()); }

        private Side(UUID player, String name, ArenaStanding standing, Gym bot, List<Pokemon> party, Rules rules, int level) {
            this.player = player;
            this.name = name;
            this.standing = standing;
            this.bot = bot;
            ready = bot != null;
            bring(party, rules, level);
        }

        private void bring(List<Pokemon> party, Rules rules, int level) {
            team = party.stream().map(mon -> ArenaFight.copy(mon, level)).toList();
            shown = party.stream().map(mon -> new Shown(BoxWeb.sprite(mon), mon.getDisplayName(false).getString())).toList();
            species = party.stream().map(mon -> mon.getSpecies().getResourceIdentifier().getPath()).toList();
            legend = legends(party);
            picks = rules.first(legend);
        }

        private ProgressionStore.Fighter fighter() { return new ProgressionStore.Fighter(player, name, species); }
    }

    private static final Map<UUID, Duel> DUELS = new HashMap<>();
    /** Set while Cobblemon is being asked to start its battle. */
    private static Duel starting;

    final UUID id = UUID.randomUUID();
    final Matchmaker.Mode mode;
    final Rules rules;
    /** A bot is always the second. */
    final List<Side> sides;
    /** Whose gym it is fought in, "" for one of the stadiums. */
    final String gym;
    /** The painted stadium it is seen in from the stands: the one of the rules, or the one that gym is built in. */
    final String stadium;
    /** False when these two have had all the fights that count today. */
    final boolean counts;
    /** Null when both bring their own. */
    final Draft draft;
    Phase phase;
    private int slot = -1, left, fought, sinceEnd = -1;
    private PokemonBattle battle;
    private NPCEntity leader;
    private Side loser;
    private String reason = "";
    private boolean settled;
    private Optional<ProgressionStore.Duel> result = Optional.empty();
    /** Which fight of the campaign it is, -1 for none; the stars it brought, and whether that filled its league or could not be kept. */
    int bout = -1, stars;
    boolean opened, unsaved;

    private Duel(Matchmaker.Mode mode, Rules rules, Side one, Side other) {
        this.mode = mode;
        this.rules = rules;
        sides = List.of(one, other);
        draft = rules.draft() ? new Draft(Draft.deal(LentPokemon.all(), rules.legends(), ThreadLocalRandom.current()), rules.count(), rules.legends()) : null;
        phase = draft == null ? Phase.FOUND : Phase.DRAFT;
        left = 20 * (draft != null ? Draft.SECONDS : people().stream().anyMatch(side -> side.team.size() > rules.count()) ? LOOK_PICKING : LOOK);
        // the stage picks the same way: at home with the second side, or else with the first
        var home = !rules.gym().isEmpty() ? null : Optional.ofNullable(GymEditor.of(other.player, other.name)).orElseGet(() -> GymEditor.of(one.player, one.name));
        gym = home == null ? "" : home.get("name").getAsString();
        stadium = !rules.gym().isEmpty() ? rules.gym() : home == null ? BattleStages.CLASSIC : home.get("style").getAsString();
        counts = !mode.ranked || !Ranks.tired(Ranks.ladder(rules), one.player, other.player);
        for (var side : people()) DUELS.put(side.player, this);
    }

    static Duel of(UUID player) { return DUELS.get(player); }

    /** Whether a player is in any fight of The Arena's, or about to be. */
    static boolean busy(UUID player) { return DUELS.containsKey(player) || ArenaFight.of(player) != null; }

    /** Whether this is the bot of a fight that is on. */
    static boolean leads(Entity entity) { return DUELS.values().stream().anyMatch(duel -> duel.leader == entity); }

    /** The sides that are players. */
    private List<Side> people() { return sides.stream().filter(side -> side.bot == null).toList(); }

    Side side(UUID player) { return sides.getFirst().player.equals(player) ? sides.getFirst() : sides.getLast(); }

    Side other(Side side) { return side == sides.getFirst() ? sides.getLast() : sides.getFirst(); }

    /** Whether they are still getting ready, and the page about it is the one to show. */
    boolean preparing() { return phase == Phase.DRAFT || phase == Phase.FOUND; }

    /** Seconds until the turn of a draft is over, or until the fight begins by itself. */
    int seconds() { return Math.max(0, (left + 19) / 20); }

    // ------------------------------------------------------------------ who may
    static List<Pokemon> party(ServerPlayer player) {
        var out = new ArrayList<Pokemon>();
        for (var mon : com.cobblemon.mod.common.Cobblemon.INSTANCE.getStorage().getParty(player)) if (mon != null) out.add(mon);
        return out;
    }

    /** Mythical Pokemon count as legendary. */
    static boolean legend(Pokemon mon) { return mon.isLegendary() || mon.isMythical(); }

    private static List<Boolean> legends(List<Pokemon> party) { return party.stream().map(Duel::legend).toList(); }

    /** Why this player's party cannot fight by these rules, or "". */
    static String refuses(ServerPlayer player, Rules rules) { return rules.refuses(legends(party(player))); }

    // ------------------------------------------------------------------ from found to over
    static void register() {
        CobblemonEvents.BATTLE_STARTED_PRE.subscribe(Priority.HIGHEST, (Consumer<BattleStartedEvent.Pre>) event -> {
            if (starting == null) return;
            BattleNormalization.suppress(event.getBattle().getBattleId(), ArenaFight.OWNER);
            if (starting.staged()) starting.stage(event.getBattle());
        });
        CobblemonEvents.BATTLE_ENDED.subscribe((Consumer<BattleEndedEvent>) event -> {
            for (var duel : all()) if (duel.battle == event.getBattle()) duel.ended();
        });
        // the server stopping is nobody's loss
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (var duel : all()) duel.close(server);
            Pitches.clear();
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            var id = handler.getPlayer().getUUID();
            var duel = DUELS.get(id);
            if (duel == null) return;
            // a connection that drops ends the battle a moment before the player is gone
            if (duel.phase != Phase.OVER || duel.loser == null && duel.sinceEnd <= DROPPED) duel.lost(duel.side(id), duel.side(id).name + " left the fight.");
            DUELS.remove(id);
            // nobody is left whom the end could be shown to
            if (duel.people().stream().noneMatch(side -> DUELS.get(side.player) == duel)) duel.close(server);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> { for (var duel : all()) duel.tick(server); });
    }

    static List<Duel> all() { return DUELS.isEmpty() ? List.of() : List.copyOf(new HashSet<>(DUELS.values())); }

    /** Both are on the island and may fight: {@link Duels} has checked. */
    static void found(ServerPlayer one, ServerPlayer other, Matchmaker.Mode mode) {
        boolean swap = ThreadLocalRandom.current().nextBoolean();                       // whose gym it is
        var rules = mode.rules;
        new Duel(mode, rules, new Side(swap ? other : one, rules), new Side(swap ? one : other, rules));
    }

    /** From a lobby: {@link Lobby} has checked both. */
    static void lobby(ServerPlayer host, ServerPlayer guest, Rules rules) { new Duel(Matchmaker.Mode.LOBBY, rules, new Side(host, rules), new Side(guest, rules)); }

    /** Against a bot with lent Pokemon. When every Pokemon keeps its level, the bot's have the average of the player's. */
    static void practice(ServerPlayer player, Gym bot, Rules rules) {
        int level = rules.level() > 0 ? rules.level() : (int) Math.round(party(player).stream().mapToInt(Pokemon::getLevel).average().orElse(LentPokemon.LEVEL));
        var lent = new ArrayList<>(LentPokemon.all());
        Collections.shuffle(lent);
        var team = new ArrayList<Pokemon>();
        for (var one : lent) {
            if (rules.draft() || team.size() == rules.count()) break;
            var mon = one.make();
            if (!legend(mon) || team.stream().filter(Duel::legend).count() < rules.legends()) team.add(mon);
        }
        new Duel(Matchmaker.Mode.LOBBY, rules, new Side(player, rules), new Side(UUID.randomUUID(), bot.leader(), Ladder.fresh(), bot, team, rules, level));
    }

    /** The next bot of the campaign, or one that was beaten before: {@link Duels} has checked. */
    static void campaign(ServerPlayer player, int fight) {
        var rules = Campaign.rules(fight);
        var bot = Campaign.gym(fight);
        var team = bot.team().stream().map(species -> LentPokemon.of(species).make()).toList();
        new Duel(Matchmaker.Mode.CAMPAIGN, rules, new Side(player, rules), new Side(UUID.randomUUID(), bot.leader(), Ladder.fresh(), bot, team, rules, rules.level())).bout = fight;
    }

    // ------------------------------------------------------------------ the draft
    /** Settles what this player marked. */
    void lock(MinecraftServer server, Side side) { if (draft.lock(sides.indexOf(side))) turned(server); }

    /** The next turn has begun, or all is picked and both get to see the teams. */
    private void turned(MinecraftServer server) {
        left = 20 * Draft.SECONDS;
        if (draft.done()) {
            for (int i = 0; i < 2; i++) sides.get(i).bring(draft.team(i).stream().map(card -> LentPokemon.of(draft.cards.get(card).species()).make()).toList(), rules, rules.level());
            phase = Phase.FOUND;
            left = 20 * LOOK;
        }
        for (var side : people()) {
            var player = server.getPlayerList().getPlayer(side.player);
            if (player == null) continue;
            if (draft.done() || draft.turnOf(sides.indexOf(side))) player.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, .7f, 1.4f);
            Duels.refresh(player);
        }
    }

    /** False when somebody left, and lost by it. */
    private boolean allHere(MinecraftServer server) {
        for (var side : people()) {
            var player = server.getPlayerList().getPlayer(side.player);
            if (player != null && ArenaWorld.here(player.level())) continue;
            lost(side, side.name + " left the fight.");
            return false;
        }
        return true;
    }

    /** A press on a Pokemon of the player's own. */
    void press(Side side, int at) { if (!side.ready) side.picks = rules.press(side.picks, at, side.legend); }

    void ready(Side side) {
        side.picks = rules.fill(side.picks, side.legend);
        side.ready = true;
    }

    void setBack(ServerPlayer player) {
        if (slot < 0) ArenaWorld.arrive(player, false);
        else Pitches.place(player, slot, side(player.getUUID()) == sides.getFirst());
    }

    private void tick(MinecraftServer server) {
        switch (phase) {
            case DRAFT -> {
                if (!allHere(server)) return;
                left--;
                boolean bot = sides.get(draft.turn().side()).bot != null;
                if (left <= 0 || bot && left <= 20 * Draft.SECONDS - BOT_THINKS) {
                    draft.auto(ThreadLocalRandom.current());
                    turned(server);
                } else if (left % 20 == 0) for (var side : people()) Duels.refresh(server.getPlayerList().getPlayer(side.player));
            }
            case FOUND -> {
                if (!allHere(server)) return;
                if (--left > 0 && !sides.stream().allMatch(side -> side.ready)) {
                    if (left % 20 == 0) for (var side : people()) Duels.refresh(server.getPlayerList().getPlayer(side.player));
                    return;
                }
                if (!walk(server)) callOff(server, FAILED);
            }
            case WALK -> {
                if (--left > 0 || left > -SLOWEST && !arrived(server)) return;
                String refusal = fight(server);
                if (!refusal.isEmpty()) callOff(server, refusal);
            }
            case FIGHT -> {
                // a battle that vanished without a word counts for nothing
                if (BattleRegistry.getBattle(battle.getBattleId()) == null) ended();
                else if (++fought > LONGEST) {
                    reason = "The fight took an hour, so nobody won.";
                    battle.stop();
                } else if (rules.turn() > 0) {
                    // both looked before either loses: two players who walked away run out in the same moment
                    var out = people().stream().filter(this::clock).toList();
                    if (out.size() == 1) lost(out.getFirst(), out.getFirst().name + " ran out of time.");
                    else if (out.size() == 2) {
                        reason = "You both ran out of time.";
                        battle.stop();
                    }
                }
            }
            case OVER -> {
                if (++sinceEnd <= LINGER && battle != null) return;
                settle();
                close(server);
                for (var side : people()) {
                    var player = server.getPlayerList().getPlayer(side.player);
                    if (player == null || !ArenaWorld.here(player.level())) continue;
                    if (slot >= 0) ArenaFight.home(player);
                    Duels.after(player, this, side);
                }
            }
        }
    }

    /** To the pitch, where a bot waits already. False when there is no bot to be had. */
    private boolean walk(MinecraftServer server) {
        var level = ArenaWorld.level(server);
        var places = ArenaPitch.Place.values();
        var place = Arrays.stream(places).filter(one -> BattleStages.of(one).equals(rules.gym())).findFirst().orElse(places[ThreadLocalRandom.current().nextInt(places.length)]);
        slot = Pitches.take(level, place);
        phase = Phase.WALK;
        left = READY;
        var bot = sides.getLast().bot;
        if (bot != null) {
            leader = ArenaFight.trainer(level, slot, bot);
            if (leader == null || !level.addFreshEntity(leader)) return false;
        }
        for (var side : people()) {
            var player = server.getPlayerList().getPlayer(side.player);
            Duels.shut(player);
            Pitches.place(player, slot, side == sides.getFirst());
        }
        return true;
    }

    private boolean arrived(MinecraftServer server) {
        return (leader == null || leader.tickCount >= 5) && people().stream().allMatch(side -> Pitches.reached(server.getPlayerList().getPlayer(side.player), slot));
    }

    private void callOff(MinecraftServer server, String why) {
        close(server);
        for (var side : people()) if (server.getPlayerList().getPlayer(side.player) instanceof ServerPlayer player) {
            ArenaFight.home(player);
            ArenaWeb.say(player, false, why);
        }
    }

    private String fight(MinecraftServer server) {
        var actors = new ArrayList<BattleActor>();
        var parties = new ArrayList<ArenaFight.LentParty>();
        for (var side : sides) {
            var team = new ArrayList<>(rules.fill(side.picks, side.legend).stream().map(side.team::get).toList());
            // a Pokemon in no party counts as wild: it would drop what it holds when it faints
            if (side.bot != null) {
                var lent = new NPCPartyStore(leader);
                for (int i = 0; i < team.size(); i++) lent.set(i, team.get(i).getEffectedPokemon());
                actors.add(new NPCBattleActor(leader, team, 5, LeaderMind.of(side.bot.leads())));
                continue;
            }
            var player = server.getPlayerList().getPlayer(side.player);
            if (!ArenaWorld.here(player.level()) || BattleRegistry.getBattleByParticipatingPlayer(player) != null) return FAILED;
            parties.add(new ArenaFight.LentParty(side.player, team));
            var actor = new PlayerBattleActor(side.player, team);
            if (leader != null) actor.setBattleTheme(leader.getBattleTheme());
            actors.add(actor);
        }
        var singles = BattleFormat.Companion.getGEN_9_SINGLES();
        var clauses = new HashSet<>(singles.getRuleSet());
        clauses.add(BattleRules.BAG_CLAUSE);                                // no potions
        var format = singles.copy(singles.getMod(), singles.getBattleType(), clauses, singles.getGen(), 0);
        starting = this;
        try {
            if (!(BattleRegistry.INSTANCE.startBattle(format, new BattleSide(actors.getFirst()), new BattleSide(actors.getLast()), true) instanceof SuccessfulBattleStart begun)) return FAILED;
            battle = begun.getBattle();
        } catch (RuntimeException failure) {
            LOG.error("A fight could not start", failure);
            return FAILED;
        } finally {
            starting = null;
        }
        battle.getBattlePartyStores().addAll(parties);
        phase = Phase.FIGHT;
        return "";
    }

    /** Whether the fight that is starting right now is shown in the stadium its rules name, and not in a player's own gym ({@link BattleStages}). */
    static boolean stagedByRules() { return starting != null && starting.staged(); }

    private boolean staged() { return !rules.gym().isEmpty(); }

    private void stage(PokemonBattle battle) {
        for (var player : battle.getPlayers()) {
            var other = other(side(player.getUUID()));
            BattleStages.show(player, battle, rules.gym(), rules.count(), other.bot == null ? null : TrainerLooks.picture(other.bot.skin()));
        }
    }

    // ------------------------------------------------------------------ for those who watch
    /** The campaign is practice, and in a lobby the host decides. */
    boolean watchable() { return phase == Phase.FIGHT && !battle.getEnded() && mode != Matchmaker.Mode.CAMPAIGN && rules.watch(); }

    PokemonBattle battle() { return battle; }

    /** For how many ticks they have fought. */
    int lasted() { return fought; }

    int turn() { return battle == null ? 1 : Math.max(1, battle.getTurn()); }

    /** How many Pokemon of a side have not fainted. */
    int standing(int side) { return (int) (side == 0 ? battle.getSide1() : battle.getSide2()).getActors()[0].getPokemonList().stream().filter(mon -> mon.getHealth() > 0).count(); }

    // ------------------------------------------------------------------ the clock
    /** When the time for a turn is up, a move is picked for the player. True the {@value MISSED}rd time in a row: they are out. */
    private boolean clock(Side side) {
        var actor = battle.getActor(side.player);
        if (actor == null || !actor.getMustChoose() || actor.getRequest() == null) {
            if (side.waited > 0) side.missed = 0;                            // they chose in time
            side.waited = 0;
            return false;
        }
        side.waited++;
        int left = rules.turn() * 20 - side.waited;
        if (left == 20 * 20 || left == 10 * 20) actor.sendMessage(Component.literal(left / 20 + " seconds left to choose").withStyle(ChatFormatting.GOLD));
        if (left > 0) return false;
        if (++side.missed >= MISSED || !choose(actor)) return true;
        side.waited = 0;
        battle.broadcastChatMessage(Component.literal("Time is up. A move was picked for " + side.name + ".").withStyle(ChatFormatting.GOLD));
        return false;
    }

    private boolean choose(BattleActor actor) {
        var mind = new RandomBattleAI();
        try {
            List<ShowdownActionResponse> picked = actor.getRequest().iterate(actor.getActivePokemon(), (active, moves, switching) -> mind.choose(active, battle, actor.getSide(), moves, switching));
            actor.setActionResponses(picked);
            return true;
        } catch (RuntimeException failure) {
            LOG.warn("No move could be picked for {}", actor.getUuid(), failure);
            return false;
        }
    }

    // ------------------------------------------------------------------ the end
    /** This side has lost, whatever the battle says. */
    private void lost(Side side, String why) {
        if (settled || loser != null) return;
        loser = side;
        reason = why;
        phase = Phase.OVER;
        if (sinceEnd < 0) sinceEnd = 0;
        settle();
        if (battle != null && !battle.getEnded()) battle.stop();
    }

    private void ended() {
        if (phase == Phase.OVER) return;
        phase = Phase.OVER;
        sinceEnd = 0;
        var winners = battle.getWinners();
        if (winners.isEmpty()) return;                                      // a draw, or staff stopped it: it counts for nothing
        loser = winners.stream().anyMatch(actor -> actor.getUuid().equals(sides.getFirst().player)) ? sides.getLast() : sides.getFirst();
        if (battle.getForfeitedBy() != null) reason = loser.name + " gave up.";
        settle();
    }

    /** At once when it is known who lost, so that nothing that happens afterwards can undo it. */
    private void settle() {
        if (settled || loser == null) return;
        settled = true;
        if (mode.ranked) result = Ranks.settle(Ranks.ladder(rules), id, other(loser).fighter(), loser.fighter());
        if (bout < 0 || loser.bot == null) return;
        var me = sides.getFirst();
        stars = Campaign.earned(true, (int) me.team.stream().filter(mon -> mon.getHealth() <= 0).count());
        try {
            var before = ArenaWeb.campaign(me.player);
            var after = before.with(bout, stars);
            if (after == before) return;
            unsaved = !ArenaWeb.keep(me.player, after);
            opened = !unsaved && after.full(bout / Campaign.EACH);
        } catch (RuntimeException failure) {
            LOG.error("The stars of {} could not be saved", me.name, failure);
            unsaved = true;
        }
    }

    private void close(MinecraftServer server) {
        for (var side : sides) DUELS.remove(side.player, this);
        if (battle != null) {
            if (!battle.getEnded()) battle.stop();
            BattleNormalization.release(battle.getBattleId(), ArenaFight.OWNER);
        }
        if (leader != null && !leader.isRemoved()) leader.discard();
        if (slot >= 0) Pitches.free(ArenaWorld.level(server), slot);
    }

    /** How it went for a side: 1 won, -1 lost, 0 nobody won. */
    int outcome(Side side) { return loser == null ? 0 : loser == side ? -1 : 1; }

    /** Why it ended, as this side reads it; "" when the last Pokemon fell. */
    String reason(Side side) { return reason.startsWith(side.name + " ") ? "You" + reason.substring(side.name.length()) : reason; }

    /** What it did to the ranks; empty for a fight that was not ranked, that nobody won, or that could not be saved. */
    Optional<ProgressionStore.Duel> result() { return result; }
}

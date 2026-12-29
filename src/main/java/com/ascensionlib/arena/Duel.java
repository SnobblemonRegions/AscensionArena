package com.ascensionlib.arena;

import com.ascensionlib.battle.BattleNormalization;
import com.ascensionlib.box.BoxWeb;
import com.cobbleascend.store.ProgressionStore;
import com.cobbleascend.store.ProgressionStore.ArenaStanding;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.battles.BattleEndedEvent;
import com.cobblemon.mod.common.api.events.battles.BattleStartedEvent;
import com.cobblemon.mod.common.battles.BattleFormat;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.BattleRules;
import com.cobblemon.mod.common.battles.BattleSide;
import com.cobblemon.mod.common.battles.ShowdownActionResponse;
import com.cobblemon.mod.common.battles.SuccessfulBattleStart;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.battles.ai.RandomBattleAI;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.ArrayList;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Two players against each other: both see the teams and pick who goes first, then they are taken to a pitch and fight. Both sides are level {@value LentPokemon#LEVEL} copies, made the moment the
 * fight is found, so nothing reaches a Pokemon anybody owns and nobody changes their team after seeing the other one. Whoever leaves from then on has lost.
 */
final class Duel {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Arena");
    static final int TEAM = 6, LEGENDS = 1, LOOK = 20, TURN = 45, MISSED = 3;
    private static final int READY = 40, SLOWEST = 600, LINGER = 70, DROPPED = 5, LONGEST = 60 * 60 * 20;

    enum Phase { FOUND, WALK, FIGHT, OVER }

    /** One Pokemon of a team, as the page shows it. */
    record Shown(String sprite, String name) {}

    static final class Side {
        final UUID player;
        final String name;
        final ArenaStanding standing;
        final List<BattlePokemon> team;
        final List<Shown> shown;
        final List<String> species;
        int lead;
        boolean ready;
        private int waited, missed;

        private Side(ServerPlayer player, List<Pokemon> party) {
            this.player = player.getUUID();
            name = player.getGameProfile().getName();
            standing = Ranks.of(this.player);
            team = party.stream().map(ArenaFight::double50).toList();
            shown = party.stream().map(mon -> new Shown(BoxWeb.sprite(mon), mon.getDisplayName(false).getString())).toList();
            species = party.stream().map(mon -> mon.getSpecies().getResourceIdentifier().getPath()).toList();
        }

        private ProgressionStore.Fighter fighter() { return new ProgressionStore.Fighter(player, name, species); }
    }

    private static final Map<UUID, Duel> DUELS = new HashMap<>();
    private static boolean starting;

    final UUID id = UUID.randomUUID();
    final Matchmaker.Mode mode;
    final List<Side> sides;
    /** Whose gym it is fought in, "" for the stadium. */
    final String gym;
    /** False when these two have had all the fights that count today. */
    final boolean counts;
    Phase phase = Phase.FOUND;
    private int slot = -1, left = LOOK * 20, fought, sinceEnd = -1;
    private PokemonBattle battle;
    private Side loser;
    private String reason = "";
    private boolean settled;
    private Optional<ProgressionStore.Duel> result = Optional.empty();

    private Duel(Matchmaker.Mode mode, Side one, Side other) {
        this.mode = mode;
        sides = List.of(one, other);
        // the stage picks the same way: at home with the second side, or else with the first
        var home = Optional.ofNullable(GymEditor.of(other.player, other.name)).orElseGet(() -> GymEditor.of(one.player, one.name));
        gym = home == null ? "" : home.get("name").getAsString();
        counts = mode != Matchmaker.Mode.RANKED || !Ranks.tired(one.player, other.player);
    }

    static Duel of(UUID player) { return DUELS.get(player); }

    /** Whether a player is in any fight of The Arena's, or about to be. */
    static boolean busy(UUID player) { return DUELS.containsKey(player) || ArenaFight.of(player) != null; }

    Side side(UUID player) { return sides.getFirst().player.equals(player) ? sides.getFirst() : sides.getLast(); }

    Side other(Side side) { return side == sides.getFirst() ? sides.getLast() : sides.getFirst(); }

    /** Seconds until the fight begins by itself. */
    int seconds() { return Math.max(0, (left + 19) / 20); }

    // ------------------------------------------------------------------ who may
    static List<Pokemon> party(ServerPlayer player) {
        var out = new ArrayList<Pokemon>();
        for (var mon : com.cobblemon.mod.common.Cobblemon.INSTANCE.getStorage().getParty(player)) if (mon != null) out.add(mon);
        return out;
    }

    /** Mythical Pokemon count as legendary. */
    static boolean legend(Pokemon mon) { return mon.isLegendary() || mon.isMythical(); }

    /** Why this party cannot fight, or "". */
    static String refuses(List<Pokemon> party, boolean ranked) {
        if (party.size() < TEAM) return "Put " + TEAM + " Pokémon in your party first. You have " + party.size() + ".";
        if (ranked && party.stream().filter(Duel::legend).count() > LEGENDS) return "Ranked allows " + LEGENDS + " legendary Pokémon in a team.";
        return "";
    }

    // ------------------------------------------------------------------ from found to over
    static void register() {
        CobblemonEvents.BATTLE_STARTED_PRE.subscribe(Priority.HIGHEST, (Consumer<BattleStartedEvent.Pre>) event -> {
            if (starting) BattleNormalization.suppress(event.getBattle().getBattleId(), ArenaFight.OWNER);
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
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> { for (var duel : all()) duel.tick(server); });
    }

    private static List<Duel> all() { return DUELS.isEmpty() ? List.of() : List.copyOf(new HashSet<>(DUELS.values())); }

    /** Both are on the island and may fight: {@link Duels} has checked. */
    static Duel found(ServerPlayer one, ServerPlayer other, Matchmaker.Mode mode) {
        boolean swap = ThreadLocalRandom.current().nextBoolean();                       // whose gym it is
        var duel = new Duel(mode, new Side(swap ? other : one, party(swap ? other : one)), new Side(swap ? one : other, party(swap ? one : other)));
        for (var side : duel.sides) DUELS.put(side.player, duel);
        return duel;
    }

    void setBack(ServerPlayer player) {
        if (slot < 0) ArenaWorld.arrive(player, false);
        else Pitches.place(player, slot, side(player.getUUID()) == sides.getFirst());
    }

    private void tick(MinecraftServer server) {
        switch (phase) {
            case FOUND -> {
                for (var side : sides) {
                    var player = server.getPlayerList().getPlayer(side.player);
                    if (player == null || !ArenaWorld.here(player.level())) {
                        lost(side, side.name + " left the fight.");
                        return;
                    }
                }
                if (--left > 0 && !sides.stream().allMatch(side -> side.ready)) {
                    if (left % 20 == 0) for (var side : sides) Duels.refresh(server.getPlayerList().getPlayer(side.player));
                    return;
                }
                walk(server);
            }
            case WALK -> {
                if (--left > 0 || left > -SLOWEST && !sides.stream().allMatch(side -> Pitches.reached(server.getPlayerList().getPlayer(side.player), slot))) return;
                String refusal = fight(server);
                if (!refusal.isEmpty()) {
                    close(server);
                    for (var side : sides) if (server.getPlayerList().getPlayer(side.player) instanceof ServerPlayer player) {
                        ArenaFight.home(player);
                        ArenaWeb.say(player, false, refusal);
                    }
                }
            }
            case FIGHT -> {
                // a battle that vanished without a word counts for nothing
                if (BattleRegistry.getBattle(battle.getBattleId()) == null) ended();
                else if (++fought > LONGEST) {
                    reason = "The fight took an hour, so nobody won.";
                    battle.stop();
                } else {
                    // both looked before either loses: two players who walked away run out in the same moment
                    var out = sides.stream().filter(this::clock).toList();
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
                for (var side : sides) {
                    var player = server.getPlayerList().getPlayer(side.player);
                    if (player == null || !ArenaWorld.here(player.level())) continue;
                    if (slot >= 0) ArenaFight.home(player);
                    Duels.after(player, this, side);
                }
            }
        }
    }

    private void walk(MinecraftServer server) {
        var level = ArenaWorld.level(server);
        var places = ArenaPitch.Place.values();
        slot = Pitches.take(level, places[ThreadLocalRandom.current().nextInt(places.length)]);
        phase = Phase.WALK;
        left = READY;
        for (var side : sides) {
            var player = server.getPlayerList().getPlayer(side.player);
            Duels.shut(player);
            Pitches.place(player, slot, side == sides.getFirst());
        }
    }

    private String fight(MinecraftServer server) {
        var actors = new ArrayList<PlayerBattleActor>();
        var parties = new ArrayList<ArenaFight.LentParty>();
        for (var side : sides) {
            var player = server.getPlayerList().getPlayer(side.player);
            if (!ArenaWorld.here(player.level()) || BattleRegistry.getBattleByParticipatingPlayer(player) != null) return "The fight could not start. Nobody lost anything.";
            var team = new ArrayList<>(side.team);
            Collections.swap(team, 0, side.lead);
            // a Pokemon in no party counts as wild: it would drop what it holds when it faints
            parties.add(new ArenaFight.LentParty(side.player, team));
            actors.add(new PlayerBattleActor(side.player, team));
        }
        var singles = BattleFormat.Companion.getGEN_9_SINGLES();
        var rules = new HashSet<>(singles.getRuleSet());
        rules.add(BattleRules.BAG_CLAUSE);                                  // no potions
        var format = singles.copy(singles.getMod(), singles.getBattleType(), rules, singles.getGen(), 0);
        starting = true;
        try {
            if (!(BattleRegistry.INSTANCE.startBattle(format, new BattleSide(actors.getFirst()), new BattleSide(actors.getLast()), true) instanceof SuccessfulBattleStart begun))
                return "The fight could not start. Nobody lost anything.";
            battle = begun.getBattle();
        } catch (RuntimeException failure) {
            LOG.error("A fight between two players could not start", failure);
            return "The fight could not start. Nobody lost anything.";
        } finally {
            starting = false;
        }
        battle.getBattlePartyStores().addAll(parties);
        phase = Phase.FIGHT;
        return "";
    }

    // ------------------------------------------------------------------ the clock
    /** {@value TURN} seconds to choose. Then a move is picked for the player. True the {@value MISSED}rd time in a row: they are out. */
    private boolean clock(Side side) {
        var actor = battle.getActor(side.player);
        if (actor == null || !actor.getMustChoose() || actor.getRequest() == null) {
            if (side.waited > 0) side.missed = 0;                            // they chose in time
            side.waited = 0;
            return false;
        }
        side.waited++;
        int left = TURN * 20 - side.waited;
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
        if (mode == Matchmaker.Mode.RANKED) result = Ranks.settle(id, other(loser).fighter(), loser.fighter());
    }

    private void close(MinecraftServer server) {
        for (var side : sides) DUELS.remove(side.player, this);
        if (battle != null) {
            if (!battle.getEnded()) battle.stop();
            BattleNormalization.release(battle.getBattleId(), ArenaFight.OWNER);
        }
        if (slot >= 0) Pitches.free(ArenaWorld.level(server), slot);
    }

    /** How it went for a side: 1 won, -1 lost, 0 nobody won. */
    int outcome(Side side) { return loser == null ? 0 : loser == side ? -1 : 1; }

    String reason() { return reason; }

    /** What it did to the ranks; empty for a fight that was not ranked, that nobody won, or that could not be saved. */
    Optional<ProgressionStore.Duel> result() { return result; }
}

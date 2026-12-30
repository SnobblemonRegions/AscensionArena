package com.ascensionlib.arena;

import com.ascensionlib.web.GuiPresence;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * What stands on the 3D island of the menu: the player's own lead Pokemon, the two that face each other in a fight one may watch, the champion, and the sky over the survival world.
 * Of a fight only what its watchers see on the field: no health, no moves, nobody who has not come out, and a Pokemon in disguise as its disguise.
 */
record Show(Body lead, List<Body> fight, Champion champion, long time, boolean rain) {
    record Body(String species, List<String> aspects, String owner) {}
    record Champion(String id, String name, String rank) {}

    /** Ticks between two looks. */
    static final int EVERY = 40;
    private static final Map<UUID, Show> TOLD = new HashMap<>();

    static Show of(ServerPlayer player) {
        var party = Duel.party(player);
        var best = Ranks.board(Ranks.STANDARD).stream().findFirst().orElse(null);
        var sky = player.getServer().overworld();
        var show = new Show(party.isEmpty() ? null : body(party.getFirst(), ""), onField(), best == null ? null : new Champion(best.playerId().toString(), best.name(), Ladder.name(best.standing())),
                Math.floorMod(sky.getDayTime(), 24000L), sky.isRaining());
        TOLD.put(player.getUUID(), show);
        return show;
    }

    private static Body body(Pokemon mon, String owner) { return new Body(mon.getSpecies().getResourceIdentifier().toString(), mon.getAspects().stream().sorted().toList(), owner); }

    /** The longest fight that may be watched, once both have a Pokemon out; else empty. */
    private static List<Body> onField() {
        var duel = Watch.live().stream().findFirst().orElse(null);
        if (duel == null) return List.of();
        var out = new ArrayList<Body>();
        var seen = new java.util.HashSet<UUID>();
        for (var side : duel.sides) {
            for (var actor : duel.battle().getActors()) {
                if (!actor.getUuid().equals(side.player) && !(side.bot != null && actor.getType() != com.cobblemon.mod.common.api.battles.model.actor.ActorType.PLAYER) || !seen.add(actor.getUuid())) continue;
                for (var active : actor.getActivePokemon()) {
                    var shown = active.getIllusion() != null ? active.getIllusion() : active.getBattlePokemon();
                    if (shown == null || active.isGone()) continue;
                    out.add(body(shown.getEffectedPokemon(), side.name));
                    break;
                }
                break;
            }
        }
        return out.size() == 2 ? List.copyOf(out) : List.of();
    }

    /** Every two seconds: brings the menu up to date for whoever has it open, when something on the island has changed. */
    static void tick(MinecraftServer server) {
        TOLD.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        if (TOLD.isEmpty()) return;
        var fight = onField();
        boolean rain = server.overworld().isRaining();
        long time = Math.floorMod(server.overworld().getDayTime(), 24000L);
        for (var one : List.copyOf(TOLD.entrySet())) {
            var player = server.getPlayerList().getPlayer(one.getKey());
            var told = one.getValue();
            if (!GuiPresence.isOpen(one.getKey()) || !ArenaWorld.here(player.level())) { TOLD.remove(one.getKey()); continue; }
            // the page counts on by itself; it is only told again when the clock has jumped, as after a night slept through
            long off = Math.floorMod(time - told.time - EVERY, 24000L);
            boolean same = told.fight.equals(fight) && told.rain == rain && (off < 200 || off > 23800);
            TOLD.put(one.getKey(), new Show(told.lead, fight, told.champion, time, rain));
            if (!same) ArenaWeb.refreshHome(player);
        }
    }
}

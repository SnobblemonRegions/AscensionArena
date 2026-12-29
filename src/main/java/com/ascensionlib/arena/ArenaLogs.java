package com.ascensionlib.arena;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.battles.BattleEndedEvent;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Test seam: keeps the full Showdown log of every battle that ends in The Arena, gyms and players alike, in battle_logs/&lt;battle id&gt;.txt. Cobblemon itself only
 * keeps the logs of battles that got stuck. It does nothing unless the JVM is started with -Dascensionlib.arenaLogs=true.
 */
final class ArenaLogs {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/ArenaLogs");
    private static final boolean ENABLED = Boolean.getBoolean("ascensionlib.arenaLogs");

    private ArenaLogs() {}

    static void register() {
        if (!ENABLED) return;
        LOG.info("Arena battle logs are kept in battle_logs");
        CobblemonEvents.BATTLE_ENDED.subscribe((Consumer<BattleEndedEvent>) event -> keep(event.getBattle()));
    }

    private static void keep(PokemonBattle battle) {
        if (battle.getPlayers().stream().noneMatch(player -> ArenaWorld.here(player.level()))) return;
        try {
            battle.saveBattleLog();
        } catch (Exception failure) {
            LOG.error("The log of battle {} could not be kept", battle.getBattleId(), failure);       // a full disk must not keep the battle from ending
        }
    }
}

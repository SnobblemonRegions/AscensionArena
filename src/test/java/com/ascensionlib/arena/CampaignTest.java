package com.ascensionlib.arena;

import static org.junit.jupiter.api.Assertions.*;

import com.ascensionlib.npc.TrainerLooks;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.HashSet;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class CampaignTest {
    @BeforeAll static void game() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Campaign won(int fights, int stars) {
        var out = Campaign.FRESH;
        for (int i = 0; i < fights; i++) out = out.with(i, stars);
        return out;
    }

    @Test void everyBotCanBeFought() {
        assertEquals(Ladder.RANKS, Campaign.LEAGUES.stream().map(Campaign.League::name).toList());
        var names = new HashSet<String>();
        var skins = new HashSet<String>();
        for (int i = 0; i < Campaign.FIGHTS; i++) {
            var bot = Campaign.bot(i);
            assertTrue(names.add(bot.name()) && skins.add(bot.skin()), bot.name());
            assertEquals(1, TrainerLooks.SKINS.get(bot.skin()), bot.skin() + " looks the same every time");
            assertNotNull(TrainerLooks.picture(bot.skin()), bot.skin());
            assertNotNull(bot.leads());
            assertEquals(6, new HashSet<>(bot.team()).size(), bot.name());
            for (String species : bot.team()) assertNotNull(LentPokemon.of(species), species);
            assertEquals(bot.name(), Campaign.gym(i).leader());
        }
        for (var league : Campaign.LEAGUES) {
            assertEquals(Campaign.EACH, league.bots().size());
            assertTrue(Rules.GYMS.contains(league.place()), league.place());
        }
        assertEquals(8, new HashSet<>(Campaign.LEAGUES.stream().map(Campaign.League::prize).toList()).size());
        // a style never brings a piece that is locked
        for (String style : OwnGym.STYLES) for (String piece : OwnGym.fresh().style(style).decor()) assertNull(Campaign.FRESH.locks(piece), piece);
        for (var league : Campaign.LEAGUES) assertTrue(OwnGym.ALL.contains(league.prize()) && Campaign.FRESH.locks(league.prize()).equals(league.name()));
    }

    @Test void starsCountFallenPokemon() {
        assertEquals(List.of(3, 3, 2, 2, 1, 1), java.util.stream.IntStream.range(0, 6).mapToObj(n -> Campaign.earned(true, n)).toList());
        assertEquals(0, Campaign.earned(false, 0));
    }

    @Test void oneFightOpensTheNextAndOnlyTheBestTryCounts() {
        var one = Campaign.FRESH;
        assertTrue(one.open(0));
        assertFalse(one.open(1) || one.open(-1) || one.open(Campaign.FIGHTS));
        assertSame(one, one.with(1, 3), "not open yet");
        assertSame(one, one.with(0, 0), "a loss changes nothing");
        one = one.with(0, 2);
        assertTrue(one.open(1) && one.open(0));
        assertSame(one, one.with(0, 1));
        assertEquals(3, one.with(0, 3).total());
        var all = won(Campaign.FIGHTS, 1);
        assertEquals(Campaign.FIGHTS, all.next());
        assertTrue(all.open(Campaign.FIGHTS - 1));
        assertFalse(all.open(Campaign.FIGHTS));
    }

    @Test void allStarsOfALeagueOpenItsPrize() {
        String prize = Campaign.LEAGUES.getFirst().prize();
        assertEquals("Bronze", won(6, 2).locks(prize));
        assertNull(won(6, 3).locks(prize));
        assertEquals("Silver", won(6, 3).locks(Campaign.LEAGUES.get(1).prize()));
        assertNull(Campaign.FRESH.locks("statue"));
        assertNull(Campaign.FRESH.locks(""));
    }

    @Test void itIsKeptNextToARun() {
        var saved = JsonParser.parseString(ArenaRun.start(3).save()).getAsJsonObject();
        assertEquals(Campaign.FRESH, Campaign.load(saved));
        won(7, 3).save(saved);
        assertEquals(won(7, 3), Campaign.load(JsonParser.parseString(saved.toString()).getAsJsonObject()));
        assertEquals(3, ArenaRun.load(saved.toString()).hearts, "the run does not mind");
        assertEquals(Campaign.FRESH, Campaign.load(new JsonObject()));
        assertEquals(Campaign.FRESH, Campaign.load(JsonParser.parseString("{\"campaign\":[9]}").getAsJsonObject()));
        assertEquals(Campaign.FRESH, Campaign.load(JsonParser.parseString("{\"campaign\":\"x\"}").getAsJsonObject()));
    }
}

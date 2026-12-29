package com.ascensionlib.arena;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/**
 * The ladder of bots: eight leagues of six ({@code ascensionlib/arena/campaign.json}), one after the other, against the player's own six at level 50. A fight brings up to three stars and
 * can be tried as often as anybody likes; only the best try counts. All stars of a league open a decoration for {@link OwnGym}. Only the rules are here, so they can be tested without a server.
 */
record Campaign(List<Integer> stars) {
    /** {@code place}: the stadium its fights are in. {@code prize}: the decoration for all its stars. The last of the bots leads the league. */
    record League(String name, String place, String prize, List<Bot> bots) {}

    record Bot(String name, String skin, Gym.Leads leads, List<String> team) {}

    static final List<League> LEAGUES = List.copyOf(LentPokemon.read("campaign.json", new TypeToken<List<League>>() {}));
    static final int EACH = 6, FIGHTS = LEAGUES.size() * EACH, STARS = 3;
    /** How many Pokemon may be lost for the second star, and for the third. */
    static final int SECOND = 3, THIRD = 1;
    static final Campaign FRESH = new Campaign(java.util.Collections.nCopies(FIGHTS, 0));

    Campaign { stars = List.copyOf(stars); }

    static League league(int fight) { return LEAGUES.get(fight / EACH); }

    static Bot bot(int fight) { return league(fight).bots().get(fight % EACH); }

    static boolean leader(int fight) { return fight % EACH == EACH - 1; }

    /** The bot as somebody {@link Duel} can put on a pitch. */
    static Gym gym(int fight) {
        var bot = bot(fight);
        return new Gym("campaign_" + fight, league(fight).name(), bot.name(), bot.skin(), bot.leads(), "", "", null, bot.team(), null);
    }

    static Rules rules(int fight) { return new Rules(LentPokemon.LEVEL, Rules.PARTY, Rules.ANY, 0, league(fight).place(), false); }

    static int earned(boolean won, int fallen) { return !won ? 0 : fallen <= THIRD ? 3 : fallen <= SECOND ? 2 : 1; }

    /** The first fight that is not won yet, {@link #FIGHTS} when all are. */
    int next() { return IntStream.range(0, FIGHTS).filter(i -> stars.get(i) == 0).findFirst().orElse(FIGHTS); }

    boolean open(int fight) { return fight >= 0 && fight < FIGHTS && fight <= next(); }

    /** Keeps the better of this try and the ones before. */
    Campaign with(int fight, int earned) {
        if (!open(fight) || earned <= stars.get(fight)) return this;
        var out = new ArrayList<>(stars);
        out.set(fight, Math.min(STARS, earned));
        return new Campaign(out);
    }

    int total() { return stars.stream().mapToInt(Integer::intValue).sum(); }

    int total(int league) { return stars.subList(league * EACH, league * EACH + EACH).stream().mapToInt(Integer::intValue).sum(); }

    int won(int league) { return (int) stars.subList(league * EACH, league * EACH + EACH).stream().filter(n -> n > 0).count(); }

    boolean full(int league) { return total(league) == EACH * STARS; }

    /** The league whose stars open this decoration; null for one that everybody has, or that this player has opened. */
    String locks(String piece) {
        for (int i = 0; i < LEAGUES.size(); i++) if (LEAGUES.get(i).prize().equals(piece)) return full(i) ? null : LEAGUES.get(i).name();
        return null;
    }

    // ------------------------------------------------------------------ kept next to the Gym League's run, in the same text
    private static final String KEY = "campaign";

    static Campaign load(JsonObject saved) {
        try {
            if (saved == null || !(saved.get(KEY) instanceof JsonArray list) || list.size() != FIGHTS) return FRESH;
            var stars = list.asList().stream().map(JsonElement::getAsInt).toList();
            return stars.stream().allMatch(n -> n >= 0 && n <= STARS) ? new Campaign(stars) : FRESH;
        } catch (RuntimeException unreadable) {
            return FRESH;
        }
    }

    void save(JsonObject saved) {
        var list = new JsonArray();
        stars.forEach(list::add);
        saved.add(KEY, list);
    }
}

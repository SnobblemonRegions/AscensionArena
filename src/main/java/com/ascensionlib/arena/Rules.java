package com.ascensionlib.arena;

import java.util.ArrayList;
import java.util.List;

/**
 * What a fight between players is fought by. The host of a lobby changes them ({@link #with}); each playlist always uses the same ones ({@link Matchmaker.Mode}).
 *
 * @param level   what every copy is set to, 0 for as they are
 * @param count   how many Pokemon each side sends into the fight
 * @param legends how many of those may be legendary, {@link #ANY} for no limit
 * @param turn    seconds to choose, 0 for no limit
 * @param gym     the stadium it is fought in, "" for the gym one of the two built
 * @param draft   whether both choose from the same lent Pokemon ({@link Draft}) instead of bringing their own
 * @param watch   whether others may watch ({@link Watch})
 */
record Rules(int level, int count, int legends, int turn, String gym, boolean draft, boolean watch) {
    Rules(int level, int count, int legends, int turn, String gym, boolean draft) { this(level, count, legends, turn, gym, draft, true); }

    static final int ANY = 6, PARTY = 6;
    static final Rules NORMAL = new Rules(50, 6, ANY, 45, "", false), RANKED = new Rules(50, 6, 1, 45, "", false), LOBBY = new Rules(50, 3, ANY, 90, "classic", false);
    static final Rules DRAFT = new Rules(50, 6, ANY, 45, "", true), DRAFT_RANKED = new Rules(50, 6, 1, 45, "", true);
    static final List<String> GYMS = List.of("blossom", "glacier", "volcano", "classic");

    /** These rules with one of them changed, or the same ones when there is no such choice. */
    Rules with(String rule, String value) {
        return switch (rule + " " + value) {
            // lent Pokemon have no level of their own
            case "teams draft" -> new Rules(level == 0 ? LentPokemon.LEVEL : level, count, legends, turn, gym, true, watch);
            case "teams own" -> new Rules(level, count, legends, turn, gym, false, watch);
            case "level 50", "level 100", "level 0" -> draft && value.equals("0") ? this : new Rules(Integer.parseInt(value), count, legends, turn, gym, draft, watch);
            case "count 1", "count 3", "count 6" -> new Rules(level, Integer.parseInt(value), legends, turn, gym, draft, watch);
            case "legends 0", "legends 1", "legends 6" -> new Rules(level, count, Integer.parseInt(value), turn, gym, draft, watch);
            case "turn 45", "turn 90", "turn 0" -> new Rules(level, count, legends, Integer.parseInt(value), gym, draft, watch);
            case "watch yes", "watch no" -> new Rules(level, count, legends, turn, gym, draft, value.equals("yes"));
            default -> rule.equals("gym") && GYMS.contains(value) ? new Rules(level, count, legends, turn, value, draft, watch) : this;
        };
    }

    /** Why a party cannot fight by these rules, or "". {@code legend}: for each Pokemon in it, whether it is legendary. */
    String refuses(List<Boolean> legend) {
        if (draft) return "";
        if (legend.size() < count) return "Put " + count + " Pokémon in your party first. You have " + legend.size() + ".";
        int special = (int) legend.stream().filter(one -> one).count();
        if (legend.size() - special + Math.min(legends, special) >= count) return "";
        if (count == 1) return "Legendary Pokémon are not allowed here.";
        return legends == 0 ? "Legendary Pokémon are not allowed. You need " + count + " others." : "Only " + legends + " legendary Pokémon is allowed. You need " + (count - legends) + " others.";
    }

    /** Who goes when nobody chooses: the first of the party that may. */
    List<Integer> first(List<Boolean> legend) { return fill(List.of(), legend); }

    /** The picks, filled up from the front of the party. */
    List<Integer> fill(List<Integer> picks, List<Boolean> legend) {
        var out = new ArrayList<>(picks);
        for (int i = 0; i < legend.size() && out.size() < count; i++) if (!out.contains(i) && (!legend.get(i) || special(out, legend) < legends)) out.add(i);
        return List.copyOf(out);
    }

    /**
     * A press on a Pokemon. The first of the picks goes out first. When all of the party goes, a press sends one out first; otherwise it takes one out or puts it in, and a full team gives up its last pick,
     * or the legendary one when no more of those are allowed.
     */
    List<Integer> press(List<Integer> picks, int at, List<Boolean> legend) {
        if (at < 0 || at >= legend.size()) return picks;
        var out = new ArrayList<>(picks);
        if (legend.size() == count) {
            out.remove((Integer) at);
            out.addFirst(at);
        } else if (!out.remove((Integer) at)) {
            if (legend.get(at) && legends == 0) return picks;
            if (legend.get(at) && special(out, legend) >= legends) out.set(lastLegend(out, legend), at);
            else {
                if (out.size() == count) out.removeLast();
                out.add(at);
            }
        }
        return List.copyOf(out);
    }

    private static int special(List<Integer> picks, List<Boolean> legend) { return (int) picks.stream().filter(legend::get).count(); }

    private static int lastLegend(List<Integer> picks, List<Boolean> legend) {
        int at = picks.size() - 1;
        while (!legend.get(picks.get(at))) at--;
        return at;
    }

    String levels() { return level == 0 ? "All Pokémon keep their own level." : "All Pokémon are level " + level + "."; }

    String turns() { return turn == 0 ? "There is no time limit for a turn." : "You have " + turn + " seconds for each turn."; }
}

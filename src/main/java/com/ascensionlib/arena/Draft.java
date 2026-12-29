package com.ascensionlib.arena;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Two sides choose their teams from the same {@value #CARDS} lent Pokemon: each bans two, then they pick in turn, and what one takes the other cannot have. The side that bans last picks first. Knows
 * nothing about Minecraft; {@link Duel} runs its clock.
 */
final class Draft {
    static final int CARDS = 20, BANS = 2;
    /** Seconds for a turn. When they are up, the rest is picked by chance. */
    static final int SECONDS = 30;
    private static final int LEGENDS = 2, EPIC = 3, RARE = 5, UNCOMMON = 5;
    private static final int FREE = -1, BANNED = 2;

    record Card(String species, boolean legend) {}
    /** {@code side}: 0 or 1. */
    record Turn(int side, int count, boolean ban) {}

    final List<Card> cards;
    final List<Turn> turns;
    /** How many legendary Pokemon a team may have. */
    private final int legends;
    private final int[] owner = new int[CARDS];
    private final List<List<Integer>> teams = List.of(new ArrayList<>(), new ArrayList<>());
    /** What the side whose turn it is has chosen and not locked in. */
    private List<Integer> marked = new ArrayList<>();
    private int at;

    Draft(List<Card> cards, int count, int legends) {
        this.cards = List.copyOf(cards);
        this.legends = legends;
        turns = turns(count);
        java.util.Arrays.fill(owner, FREE);
    }

    /** For a team of six the picks go 1, 2, 2, 2, 2, 2, 1. */
    static List<Turn> turns(int count) {
        var out = new ArrayList<>(List.of(new Turn(0, BANS, true), new Turn(1, BANS, true)));
        int[] left = {count, count};
        for (int side = 1, size = 1; left[side] > 0; side = 1 - side, size = 2) {
            int now = Math.min(size, left[side]);
            out.add(new Turn(side, now, false));
            left[side] -= now;
        }
        return List.copyOf(out);
    }

    /** Twenty different cards, a few of every rarity, in no order. */
    static List<Card> deal(List<LentPokemon> lent, int legends, RandomGenerator random) {
        var pool = new ArrayList<>(lent);
        Collections.shuffle(pool, java.util.Random.from(random));
        var out = new ArrayList<Card>();
        take(out, pool, "legendary", legends == 0 ? 0 : LEGENDS);
        take(out, pool, "epic", EPIC);
        take(out, pool, "rare", RARE);
        take(out, pool, "uncommon", UNCOMMON);
        take(out, pool, "common", CARDS - out.size());
        Collections.shuffle(out, java.util.Random.from(random));
        return out;
    }

    private static void take(List<Card> out, List<LentPokemon> pool, String rarity, int count) {
        pool.stream().filter(one -> one.rarity().equals(rarity)).limit(count).forEach(one -> out.add(new Card(one.species(), rarity.equals("legendary"))));
    }

    boolean done() { return at == turns.size(); }

    int at() { return at; }

    /** Whose turn it is, null when all is picked. */
    Turn turn() { return done() ? null : turns.get(at); }

    boolean turnOf(int side) { return !done() && turn().side == side; }

    boolean banned(int card) { return owner[card] == BANNED; }

    boolean free(int card) { return owner[card] == FREE; }

    boolean has(int side, int card) { return owner[card] == side; }

    /** The cards of a side, in the order it took them. */
    List<Integer> team(int side) { return List.copyOf(teams.get(side)); }

    List<Integer> marked() { return List.copyOf(marked); }

    /** How many more cards have to be marked. */
    int missing() { return done() ? 0 : turn().count - marked.size(); }

    /** The legendary Pokemon of a team, -1 for none. */
    int legend(int side) { return teams.get(side).stream().filter(card -> cards.get(card).legend).findFirst().orElse(-1); }

    /** Whether a side's team is full of legendary Pokemon, so that it cannot take this one. Banning it is always allowed. */
    boolean barred(int side, int card) {
        return cards.get(card).legend && !(turnOf(side) && turn().ban) && teams.get(side).stream().filter(one -> cards.get(one).legend).count() >= legends;
    }

    /** Marks a card or takes the mark off. One too many replaces the oldest mark, and a legendary one too many the other legendary one. */
    void press(int side, int card) {
        if (!turnOf(side) || card < 0 || card >= cards.size() || !free(card) || marked.remove((Integer) card) || barred(side, card)) return;
        if (!turn().ban && cards.get(card).legend) {
            long have = teams.get(side).stream().filter(one -> cards.get(one).legend).count();
            var mine = marked.stream().filter(one -> cards.get(one).legend).toList();
            if (have + mine.size() >= legends) marked.remove(mine.getFirst());
        }
        marked.add(card);
        if (marked.size() > turn().count) marked.removeFirst();
    }

    /** Settles the marked cards and passes the turn on. False while too few are marked. */
    boolean lock(int side) {
        if (!turnOf(side) || missing() > 0) return false;
        for (int card : marked) {
            owner[card] = turn().ban ? BANNED : side;
            if (!turn().ban) teams.get(side).add(card);
        }
        marked = new ArrayList<>();
        at++;
        return true;
    }

    /** Fills up the marks by chance and locks them in. */
    void auto(RandomGenerator random) {
        if (done()) return;
        int side = turn().side;
        var order = new ArrayList<Integer>();
        for (int card = 0; card < cards.size(); card++) order.add(card);
        Collections.shuffle(order, java.util.Random.from(random));
        // ordinary ones are enough for any team, so chance never gives away the one legendary
        for (int card : order) if (missing() > 0 && free(card) && !cards.get(card).legend && !marked.contains(card)) press(side, card);
        lock(side);
    }
}

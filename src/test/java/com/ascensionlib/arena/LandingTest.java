package com.ascensionlib.arena;

import static org.junit.jupiter.api.Assertions.*;

import com.ascensionlib.arena.Landing.Layer;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LandingTest {
    private static final Layer WATER = new Layer(Double.NaN, true, false, false), LAVA = new Layer(Double.NaN, false, false, true), LADDER = new Layer(Double.NaN, false, true, false);
    private static Layer ground(double top) { return new Layer(top, false, false, false); }
    private static double from(double y, Map<Integer, Layer> world) { return Landing.height(y, -64, at -> world.getOrDefault(at, Layer.AIR)); }

    @Test void whoStoodGetsTheirSpotBack() {
        assertEquals(64, from(64, Map.of(63, ground(64))));
        assertEquals(63.5, from(63.5, Map.of(63, ground(63.5))), "a slab");
        assertEquals(64.5, from(64.5, Map.of(63, ground(64.5))), "a fence is taller than its block");
        assertEquals(64, from(64, Map.of(63, new Layer(64, false, false, true))), "even on hot ground, if they chose it");
    }

    @Test void aJumpIsNotAFlight() {
        assertEquals(65.2, from(65.2, Map.of(63, ground(64))));
        assertEquals(67, from(67, Map.of(63, ground(64))));
        assertEquals(64, from(67.1, Map.of(63, ground(64))));
    }

    @Test void whoFlewComesDownOnTheGround() {
        assertEquals(64, from(201, Map.of(63, ground(64))));
        assertEquals(63.5, from(201, Map.of(63, ground(63.5), 40, ground(41))), "the first ground, not the deepest");
        assertEquals(64, from(500, Map.of(63, ground(64))), "from above the world");
    }

    @Test void waterAndLaddersCarry() {
        assertEquals(60.3, from(60.3, Map.of(60, WATER)));
        assertEquals(80, from(80, Map.of(80, LADDER, 63, ground(64))));
        assertEquals(62.5, from(200, Map.of(62, WATER)));
        assertEquals(64, from(200, Map.of(90, LADDER, 63, ground(64))), "a vine far below holds nobody");
    }

    @Test void nothingSafeBelow() {
        assertTrue(Double.isNaN(from(90, Map.of())), "the void");
        assertTrue(Double.isNaN(from(90, Map.of(30, LAVA, 29, ground(30)))), "lava");
        assertTrue(Double.isNaN(from(32, Map.of(30, LAVA))), "lava close by");
    }
}

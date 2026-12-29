package com.ascensionlib.arena;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

/** The pitches far from the island: every fight that is on has one to itself. */
final class Pitches {
    private static final TicketType<BlockPos> GROUND = TicketType.create("ascensionlib_gym", Vec3i::compareTo);
    private static final Set<Integer> USED = new HashSet<>();

    private Pitches() {}

    /** The ground stays loaded until {@link #free}. Without this a slow connection arrives after it was put away again, and whoever stands on it too. */
    static int take(ServerLevel level, ArenaPitch.Place place) {
        int slot = 0;
        while (!USED.add(slot)) slot++;
        var pitch = ArenaWorld.pitch(slot);
        level.getChunkSource().addRegionTicket(GROUND, new ChunkPos(pitch), 3, pitch);
        ArenaPitch.raise(level, pitch, place);
        return slot;
    }

    static void free(ServerLevel level, int slot) {
        if (!USED.remove(slot)) return;
        var pitch = ArenaWorld.pitch(slot);
        level.getChunkSource().removeRegionTicket(GROUND, new ChunkPos(pitch), 3, pitch);
    }

    static void clear() { USED.clear(); }

    /** Whether the player's game has been sent the ground. */
    static boolean reached(ServerPlayer player, int slot) { return player.getChunkTrackingView().contains(new ChunkPos(ArenaWorld.pitch(slot))); }

    /** Puts a player on their side of the pitch, looking at the other. {@code near}: the side a gym's visitor has. */
    static void place(ServerPlayer player, int slot, boolean near) {
        var pitch = ArenaWorld.pitch(slot);
        player.stopRiding();
        player.teleportTo(ArenaWorld.level(player.getServer()), pitch.getX() + .5, pitch.getY() + 1, pitch.getZ() + .5 + (near ? ArenaPitch.STAND : -ArenaPitch.STAND), Set.of(), near ? 180f : 0f, 0f);
        player.fallDistance = 0;
    }
}

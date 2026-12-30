package com.ascensionlib.arena;

import java.util.function.IntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.pathfinder.NodeEvaluator;

/**
 * Where a player who leaves The Arena is put down. Whoever came in from the ground, water or a ladder, or may fly, gets their very spot back;
 * whoever was in the air comes down on the ground below it, for by now they may have nothing left to fly with.
 */
final class Landing {
    /** What a layer of blocks under the player's feet holds: how high its ground reaches (NaN for none), something that carries them, something that burns. */
    record Layer(double top, boolean water, boolean ladder, boolean burns) {
        static final Layer AIR = new Layer(Double.NaN, false, false, false);
    }

    /** A fall of so many blocks does not hurt. */
    private static final double HARMLESS = 3;

    private Landing() {}

    /** The height to put them down at: {@code y} itself when that is safe, NaN when nothing below is. */
    static double height(double y, int bottom, IntFunction<Layer> look) {
        int feet = Mth.floor(y);
        for (int at = feet; at >= bottom; at--) {
            var layer = look.apply(at);
            if (at == feet && (layer.water || layer.ladder)) return y;
            boolean ground = !Double.isNaN(layer.top);
            if (ground && y - layer.top < .6) return y;                 // they stood here, whatever it is
            if (layer.burns) return Double.NaN;
            if (ground) return y - layer.top <= HARMLESS ? y : layer.top;
            if (layer.water) return y - at - 1 <= HARMLESS ? y : at + .5;
        }
        return Double.NaN;
    }

    static double height(ServerPlayer player, ServerLevel level, double x, double y, double z) {
        if (player.getAbilities().mayfly) return y;
        double half = player.getBbWidth() / 2 - 1e-4;
        int x0 = Mth.floor(x - half), x1 = Mth.floor(x + half), z0 = Mth.floor(z - half), z1 = Mth.floor(z + half);
        return height(y, level.getMinBuildHeight(), at -> {
            if (level.isOutsideBuildHeight(at)) return Layer.AIR;
            double top = Double.NaN;
            boolean water = false, ladder = false, burns = false;
            for (var pos : BlockPos.betweenClosed(x0, at, z0, x1, at, z1)) {
                var state = level.getBlockState(pos);
                if (state.isAir()) continue;
                water |= state.getFluidState().is(FluidTags.WATER);
                ladder |= state.is(BlockTags.CLIMBABLE);
                burns |= NodeEvaluator.isBurningBlock(state);
                var shape = state.getCollisionShape(level, pos);
                if (!shape.isEmpty()) top = Math.max(Double.isNaN(top) ? at : top, at + shape.max(Direction.Axis.Y));
            }
            return new Layer(top, water, ladder, burns);
        });
    }
}

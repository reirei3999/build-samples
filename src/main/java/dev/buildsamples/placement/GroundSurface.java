package dev.buildsamples.placement;

import java.util.OptionalInt;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

public final class GroundSurface {
    public static final int SEARCH_DISTANCE = 32;

    private GroundSurface() {}

    public static OptionalInt find(Level level, BlockPos anchor) {
        if (!level.getWorldBorder().isWithinBounds(anchor)
                || !level.getChunkSource().hasChunk(anchor.getX() >> 4, anchor.getZ() >> 4)) {
            return OptionalInt.empty();
        }
        for (int distance = 0; distance <= SEARCH_DISTANCE; distance++) {
            if (isSurface(level, anchor.below(distance))) {
                return OptionalInt.of(anchor.getY() - distance);
            }
            if (distance > 0 && isSurface(level, anchor.above(distance))) {
                return OptionalInt.of(anchor.getY() + distance);
            }
        }
        return OptionalInt.empty();
    }

    private static boolean isSurface(Level level, BlockPos pos) {
        BlockPos below = pos.below();
        if (!level.isInWorldBounds(pos) || !level.isInWorldBounds(below)) {
            return false;
        }
        var state = level.getBlockState(pos);
        return state.canBeReplaced() && state.getFluidState().isEmpty()
                && level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
    }
}

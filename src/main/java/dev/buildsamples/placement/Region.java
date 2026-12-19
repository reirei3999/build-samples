package dev.buildsamples.placement;

import dev.buildsamples.api.BuildingSample;
import java.util.Iterator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;

record Region(BlockPos min, BlockPos max) implements Iterable<BlockPos> {
    static Region checked(ServerLevel level, BlockPos a, BlockPos b) {
        var min = new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
        var max = new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
        long width = (long) max.getX() - min.getX() + 1;
        long height = (long) max.getY() - min.getY() + 1;
        long length = (long) max.getZ() - min.getZ() + 1;
        int limit = BuildingSample.MAX_CELLS;
        if (width > limit || height > limit || length > limit || width * height * length > limit) {
            throw new IllegalArgumentException("Region exceeds " + limit + " blocks");
        }
        checkBounds(level, min);
        checkBounds(level, max);
        for (int x = SectionPos.blockToSectionCoord(min.getX()); x <= SectionPos.blockToSectionCoord(max.getX()); x++) {
            for (int z = SectionPos.blockToSectionCoord(min.getZ()); z <= SectionPos.blockToSectionCoord(max.getZ()); z++) {
                if (!level.getChunkSource().hasChunk(x, z)) {
                    throw new IllegalArgumentException("The entire region must be in loaded chunks");
                }
            }
        }
        return new Region(min, max);
    }

    static boolean isLoaded(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().hasChunk(
                SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
    }

    static void checkBounds(ServerLevel level, BlockPos pos) {
        if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)) {
            throw new IllegalArgumentException("Position is outside the world bounds: " + pos.toShortString());
        }
    }

    @Override
    public Iterator<BlockPos> iterator() {
        return BlockPos.betweenClosed(min, max).iterator();
    }
}

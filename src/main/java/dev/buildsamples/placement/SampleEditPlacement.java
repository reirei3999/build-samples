package dev.buildsamples.placement;

import dev.buildsamples.api.BuildingSample;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

public record SampleEditPlacement(BlockPos origin, BlockPos from, BlockPos to) {
    public static SampleEditPlacement beside(BuildingSample sample, BlockPos player, Direction facing) {
        var min = new BlockPos.MutableBlockPos().set(sample.cells().getFirst().offset());
        var max = new BlockPos.MutableBlockPos().set(min);
        for (var cell : sample.cells()) {
            var pos = cell.offset();
            min.set(Math.min(min.getX(), pos.getX()), Math.min(min.getY(), pos.getY()), Math.min(min.getZ(), pos.getZ()));
            max.set(Math.max(max.getX(), pos.getX()), Math.max(max.getY(), pos.getY()), Math.max(max.getZ(), pos.getZ()));
        }
        var size = max.subtract(min);
        var from = switch (facing) {
            case EAST -> player.offset(2, 0, -size.getZ() / 2);
            case WEST -> player.offset(-2 - size.getX(), 0, -size.getZ() / 2);
            case SOUTH -> player.offset(-size.getX() / 2, 0, 2);
            case NORTH -> player.offset(-size.getX() / 2, 0, -2 - size.getZ());
            default -> throw new IllegalArgumentException("Sample edit placement requires a horizontal direction");
        };
        return new SampleEditPlacement(from.subtract(min), from, from.offset(size));
    }

    public BuildEdits.Plan plan(ServerLevel level, BuildingSample sample) {
        for (BlockPos pos : Region.checked(level, from, to)) {
            if (!level.getBlockState(pos).isAir()) {
                throw new IllegalArgumentException("Face an empty area large enough for the sample before editing");
            }
        }
        return BuildEdits.planPlacement(level, sample, origin, SampleTransform.IDENTITY, List.of());
    }
}

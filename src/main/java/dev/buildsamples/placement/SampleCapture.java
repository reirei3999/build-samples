package dev.buildsamples.placement;

import dev.buildsamples.api.BuildingSample;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;

public final class SampleCapture {
    private SampleCapture() {}

    public static BuildingSample capture(ServerLevel level, Identifier id, BuildingSample.Category category,
                                         BlockPos from, BlockPos to) {
        var region = Region.checked(level, from, to);
        var cells = new ArrayList<BuildingSample.Cell>();
        for (BlockPos pos : region) {
            var state = level.getBlockState(pos);
            if (!state.isAir() && !state.hasBlockEntity()) {
                cells.add(new BuildingSample.Cell(pos.subtract(region.min()), state, category.defaultRole()));
            }
        }
        return new BuildingSample(id, category, cells).validate().getOrThrow(IllegalArgumentException::new);
    }
}

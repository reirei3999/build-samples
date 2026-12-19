package dev.buildsamples.placement;

import dev.buildsamples.api.BuildingSample;
import net.minecraft.core.BlockPos;

public record PlacementInstance(BuildingSample sample, BlockPos origin, SampleTransform transform) {
    public PlacementInstance {
        origin = origin.immutable();
    }
}

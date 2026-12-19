package dev.buildsamples.placement;

import dev.buildsamples.api.BuildingSample;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public final class RepeatPlacement {
    public static final int MAX_INSTANCES = 256;
    public static final int MAX_STRIDE = 1024;

    private RepeatPlacement() {}

    public static List<PlacementInstance> plan(BuildingSample sample, BlockPos origin,
                                                SampleTransform transform, Settings settings) {
        if (sample.cells().isEmpty()) {
            throw new IllegalArgumentException("Cannot repeat an empty sample");
        }
        Direction primary = settings.direction();
        Direction secondary = primary.getClockWise();
        int strideX = stride(sample, transform, primary, settings.strideX());
        int strideZ = stride(sample, transform, secondary, settings.strideZ());
        var result = new ArrayList<PlacementInstance>(settings.countX() * settings.countZ());
        for (int z = 0; z < settings.countZ(); z++) {
            for (int x = 0; x < settings.countX(); x++) {
                result.add(new PlacementInstance(sample,
                        origin.relative(primary, x * strideX).relative(secondary, z * strideZ), transform));
            }
        }
        return List.copyOf(result);
    }

    private static int stride(BuildingSample sample, SampleTransform transform, Direction direction, int requested) {
        if (requested != 0) {
            return requested;
        }
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        for (var cell : sample.cells()) {
            var pos = transform.offset(cell.offset());
            int coordinate = direction.getAxis().choose(pos.getX(), pos.getY(), pos.getZ());
            min = Math.min(min, coordinate);
            max = Math.max(max, coordinate);
        }
        return max - min + 1;
    }

    public record Settings(Direction direction, int countX, int countZ, int strideX, int strideZ) {
        public Settings {
            if (!direction.getAxis().isHorizontal()) {
                throw new IllegalArgumentException("Repeat direction must be horizontal");
            }
            if (countX < 1 || countZ < 1 || (long) countX * countZ > MAX_INSTANCES) {
                throw new IllegalArgumentException("Repeat requires 1 to " + MAX_INSTANCES + " instances");
            }
            if (strideX < 0 || strideX > MAX_STRIDE || strideZ < 0 || strideZ > MAX_STRIDE) {
                throw new IllegalArgumentException("Repeat strides must be between 0 (auto) and " + MAX_STRIDE);
            }
        }
    }
}

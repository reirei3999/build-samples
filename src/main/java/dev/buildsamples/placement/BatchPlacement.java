package dev.buildsamples.placement;

import dev.buildsamples.ServerBuildConfig;
import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.swap.Replacement;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

public final class BatchPlacement {
    private BatchPlacement() {}

    public static Layout layout(List<PlacementInstance> instances, int limit,
                                Function<BuildingSample, List<Replacement>> replacements) {
        var volumes = new IdentityHashMap<BuildingSample, Integer>();
        int totalVolume = 0;
        for (var instance : instances) {
            totalVolume += volumes.computeIfAbsent(instance.sample(), sample -> volume(sample, limit));
            if (totalVolume > limit) {
                throw new IllegalArgumentException("Combined sample volume exceeds " + limit + " blocks");
            }
        }
        var rules = new IdentityHashMap<BuildingSample, List<Replacement>>();
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        var overlaps = new HashSet<BlockPos>();
        for (var instance : instances) {
            var sampleRules = rules.computeIfAbsent(instance.sample(), replacements);
            for (var cell : instance.sample().cells()) {
                var pos = instance.origin().offset(instance.transform().offset(cell.offset()));
                var state = instance.transform().state(Replacement.apply(sampleRules, cell.state(), cell.role(), pos, 0L));
                if (blocks.put(pos, state) != null) {
                    overlaps.add(pos);
                }
            }
        }
        return new Layout(blocks, overlaps);
    }

    static int volume(BuildingSample sample, int limit) {
        sample.validate().getOrThrow(IllegalArgumentException::new);
        var min = new BlockPos.MutableBlockPos();
        var max = new BlockPos.MutableBlockPos();
        min.set(sample.cells().getFirst().offset());
        max.set(min);
        for (var cell : sample.cells()) {
            var pos = cell.offset();
            min.set(Math.min(min.getX(), pos.getX()), Math.min(min.getY(), pos.getY()), Math.min(min.getZ(), pos.getZ()));
            max.set(Math.max(max.getX(), pos.getX()), Math.max(max.getY(), pos.getY()), Math.max(max.getZ(), pos.getZ()));
        }
        ServerBuildConfig.checkVolume(min, max, limit, "Sample volume");
        return (max.getX() - min.getX() + 1) * (max.getY() - min.getY() + 1) * (max.getZ() - min.getZ() + 1);
    }

    public record Layout(Map<BlockPos, BlockState> blocks, Set<BlockPos> overlaps) {
        public Layout {
            blocks = Collections.unmodifiableMap(blocks);
            overlaps = Set.copyOf(overlaps);
        }
    }
}

package dev.buildsamples.client;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.client.GhostPreviewState.Bounds;
import dev.buildsamples.client.GhostPreviewState.PreviewBlock;
import dev.buildsamples.client.GhostPreviewState.PreviewSnapshot;
import dev.buildsamples.placement.SampleTransform;
import dev.buildsamples.swap.Replacement;
import dev.buildsamples.swap.ReplacementParser;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;

public final class SamplePreviewGeometry {
    private SamplePreviewGeometry() {}

    public static PreviewSnapshot resolve(BuildingSample sample, BlockPos origin, SampleTransform transform,
                                          List<String> ruleTokens, HolderLookup.Provider registries) {
        List<Replacement> rules;
        try {
            rules = ReplacementParser.parse(ruleTokens, sample, registries);
        } catch (IllegalArgumentException e) {
            rules = List.of();
        }
        var blocks = new ArrayList<PreviewBlock>(sample.cells().size());
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (var cell : sample.cells()) {
            var position = origin.offset(transform.offset(cell.offset()));
            var state = transform.state(Replacement.apply(rules, cell.state(), cell.role()));
            blocks.add(new PreviewBlock(position, state));
            minX = Math.min(minX, position.getX());
            minY = Math.min(minY, position.getY());
            minZ = Math.min(minZ, position.getZ());
            maxX = Math.max(maxX, position.getX());
            maxY = Math.max(maxY, position.getY());
            maxZ = Math.max(maxZ, position.getZ());
        }
        var bounds = blocks.isEmpty() ? null
                : new Bounds(new BlockPos(minX, minY, minZ), new BlockPos(maxX, maxY, maxZ));
        return new PreviewSnapshot(List.copyOf(blocks), bounds);
    }
}

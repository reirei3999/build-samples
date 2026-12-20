package dev.buildsamples.placement;

import dev.buildsamples.api.BuildingSample;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

public final class SampleCapture {
    private SampleCapture() {}

    public static BuildingSample capture(ServerLevel level, Identifier id, BuildingSample.Category category,
                                         BlockPos from, BlockPos to) {
        var region = Region.checked(level, from, to);
        return capture(level::getBlockState, id, category, region, region.min(), null);
    }

    public static BuildingSample captureEdit(ServerLevel level, BuildingSample original, BlockPos origin,
                                             BlockPos from, BlockPos to) {
        return captureEdit(level::getBlockState, original, origin, Region.checked(level, from, to));
    }

    static BuildingSample captureEdit(Function<BlockPos, BlockState> states, BuildingSample original,
                                      BlockPos origin, Region region) {
        return capture(states, original.id(), original.category(), region, origin, original);
    }

    private static BuildingSample capture(Function<BlockPos, BlockState> states, Identifier id, BuildingSample.Category category,
                                          Region region, BlockPos origin, BuildingSample original) {
        var originalCells = new HashMap<BlockPos, BuildingSample.Cell>();
        if (original != null) {
            original.cells().forEach(cell -> originalCells.put(cell.offset(), cell));
        }
        var cells = new ArrayList<BuildingSample.Cell>();
        for (BlockPos pos : region) {
            var state = states.apply(pos);
            if (state.isAir()) {
                continue;
            }
            var offset = pos.subtract(origin);
            var cell = originalCells.get(offset);
            if (!state.hasBlockEntity() || (cell != null && cell.state().is(state.getBlock()))) {
                cells.add(cell == null ? new BuildingSample.Cell(offset, state, category.defaultRole())
                        : new BuildingSample.Cell(offset, state, cell.role(), cell.part()));
            }
        }
        return new BuildingSample(id, category, cells).validate().getOrThrow(IllegalArgumentException::new);
    }
}

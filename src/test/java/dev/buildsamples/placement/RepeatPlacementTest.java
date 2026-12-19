package dev.buildsamples.placement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.buildsamples.api.BuildingSample;
import java.util.List;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class RepeatPlacementTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void autoStrideUsesTransformedSpanAndRowsAdvanceClockwise() {
        var transform = new SampleTransform(Rotation.CLOCKWISE_90, Mirror.FRONT_BACK);
        var settings = new RepeatPlacement.Settings(Direction.SOUTH, 3, 2, 0, 4);
        var placed = RepeatPlacement.plan(sample(), BlockPos.ZERO, transform, settings);
        assertEquals(List.of(BlockPos.ZERO, new BlockPos(0, 0, 3), new BlockPos(0, 0, 6),
                new BlockPos(-4, 0, 0), new BlockPos(-4, 0, 3), new BlockPos(-4, 0, 6)),
                placed.stream().map(PlacementInstance::origin).toList());
        assertSame(transform, placed.getLast().transform());
    }

    @Test
    void overlappingLineHasOneFinalStatePerPositionAndCountsAllInstanceVolumes() {
        var plan = RepeatPlacement.plan(sample(), BlockPos.ZERO, SampleTransform.IDENTITY,
                new RepeatPlacement.Settings(Direction.EAST, 2, 1, 2, 0));
        var layout = BatchPlacement.layout(plan, 6, sample -> List.of());
        var collision = new BlockPos(2, 0, 0);
        assertEquals(3, layout.blocks().size());
        assertEquals(Set.of(collision), layout.overlaps());
        assertSame(Blocks.STONE, layout.blocks().get(collision).getBlock());
        assertThrows(IllegalArgumentException.class, () -> BatchPlacement.layout(plan, 5, sample -> List.of()));
    }

    @Test
    void rejectsEmptySampleInvalidDirectionCountsAndStrides() {
        var settings = new RepeatPlacement.Settings(Direction.EAST, 1, 1, 0, 0);
        assertThrows(IllegalArgumentException.class, () -> RepeatPlacement.plan(
                new BuildingSample(Identifier.parse("test:empty"), BuildingSample.Category.OTHER, List.of()),
                BlockPos.ZERO, SampleTransform.IDENTITY, settings));
        assertThrows(IllegalArgumentException.class, () -> new RepeatPlacement.Settings(Direction.UP, 1, 1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new RepeatPlacement.Settings(Direction.EAST, 0, 1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new RepeatPlacement.Settings(Direction.EAST, 17, 17, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new RepeatPlacement.Settings(Direction.EAST, 1, 2, -1, 0));
    }

    private static BuildingSample sample() {
        return new BuildingSample(Identifier.parse("test:repeat"), BuildingSample.Category.FLOOR,
                List.of(new BuildingSample.Cell(BlockPos.ZERO, Blocks.STONE.defaultBlockState(), ""),
                        new BuildingSample.Cell(new BlockPos(2, 0, 0), Blocks.COBBLESTONE.defaultBlockState(), "")));
    }
}

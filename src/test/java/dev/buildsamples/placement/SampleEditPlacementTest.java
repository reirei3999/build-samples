package dev.buildsamples.placement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.buildsamples.api.BuildingSample;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class SampleEditPlacementTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void captureCoversAllOffsetsWithoutPlacingBlocksOnThePlayer() {
        var min = new BlockPos(-3, -2, -5);
        var max = new BlockPos(5, 0, 3);
        var sample = new BuildingSample(Identifier.parse("test:sample"), BuildingSample.Category.OTHER, List.of(
                new BuildingSample.Cell(min, Blocks.BRICKS.defaultBlockState(), ""),
                new BuildingSample.Cell(max, Blocks.BRICKS.defaultBlockState(), "")));
        var feet = new BlockPos(10, 64, -20);
        for (var direction : List.of(Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST)) {
            var placement = SampleEditPlacement.beside(sample, feet, direction);
            assertEquals(placement.origin().offset(min), placement.from());
            assertEquals(placement.origin().offset(max), placement.to());
            assertEquals(feet.getY(), placement.from().getY());
            for (var cell : sample.cells()) {
                var pos = placement.origin().offset(cell.offset()).subtract(feet);
                assertTrue(pos.getX() * direction.getStepX() + pos.getZ() * direction.getStepZ() >= 2);
            }
        }
    }
}

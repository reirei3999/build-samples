package dev.buildsamples.placement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import dev.buildsamples.swap.Replacement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class SwapPlanTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void selectsBothHalvesOfDoorsAndTallPlants() {
        assertVerticalSwap(Blocks.OAK_DOOR, Blocks.SPRUCE_DOOR, true);
        assertVerticalSwap(Blocks.LILAC, Blocks.ROSE_BUSH, false);
    }

    private static void assertVerticalSwap(Block source, Block target, boolean selectUpper) {
        var lower = BlockPos.ZERO;
        var upper = lower.above();
        var original = source.defaultBlockState();
        var states = Map.of(
                lower, original.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER),
                upper, original.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
        var planned = plan(selectUpper ? upper : lower, states, source, target);

        assertEquals(2, planned.size());
        assertSame(target, planned.get(lower).getBlock());
        assertSame(target, planned.get(upper).getBlock());
        assertEquals(DoubleBlockHalf.LOWER, planned.get(lower).getValue(BlockStateProperties.DOUBLE_BLOCK_HALF));
        assertEquals(DoubleBlockHalf.UPPER, planned.get(upper).getValue(BlockStateProperties.DOUBLE_BLOCK_HALF));
    }

    @Test
    void selectsTheMatchingBedPartAcrossAChunkBoundary() {
        var foot = new BlockPos(15, 0, 0);
        var head = foot.east();
        var red = Blocks.BED.red();
        var blue = Blocks.BED.blue();
        var original = red.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
        var states = Map.of(
                foot, original.setValue(BlockStateProperties.BED_PART, BedPart.FOOT),
                head, original.setValue(BlockStateProperties.BED_PART, BedPart.HEAD));
        var checked = new ArrayList<BlockPos>();
        var planned = BuildEdits.planSwap(List.of(head), states::get, checked::add,
                List.of(Replacement.block(red, blue)));

        assertEquals(List.of(foot), checked);
        assertSame(blue, planned.get(foot).getBlock());
        assertSame(blue, planned.get(head).getBlock());
        assertEquals(BedPart.FOOT, planned.get(foot).getValue(BlockStateProperties.BED_PART));
        assertEquals(Direction.EAST, planned.get(foot).getValue(BlockStateProperties.HORIZONTAL_FACING));
    }

    @Test
    void doesNotSwapAnUnrelatedHalfAtTheExpectedPosition() {
        var lower = BlockPos.ZERO;
        var original = Blocks.OAK_DOOR.defaultBlockState()
                .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER);
        var states = Map.of(lower, original, lower.above(), original);
        var planned = plan(lower, states, Blocks.OAK_DOOR, Blocks.SPRUCE_DOOR);

        assertEquals(1, planned.size());
        assertSame(Blocks.SPRUCE_DOOR, planned.get(lower).getBlock());
    }

    private static Map<BlockPos, BlockState> plan(BlockPos selected, Map<BlockPos, BlockState> states,
                                                 Block source, Block target) {
        return BuildEdits.planSwap(List.of(selected), states::get, ignored -> {},
                List.of(Replacement.block(source, target)));
    }
}

package dev.buildsamples.client.ui;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.buildsamples.client.GhostPreviewState.Bounds;
import dev.buildsamples.client.GhostPreviewState.PreviewBlock;
import dev.buildsamples.client.GhostPreviewState.PreviewSnapshot;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class SamplePreviewBlockViewTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void looksUpFluidAndOccludingNeighborsFromTheResolvedSample() {
        var water = new BlockPos(-1, 0, 15);
        var waterlogged = water.east();
        var lava = water.south();
        var wall = water.west();
        var stairs = Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true);
        var snapshot = new PreviewSnapshot(List.of(new PreviewBlock(water, Blocks.WATER.defaultBlockState()),
                new PreviewBlock(waterlogged, stairs), new PreviewBlock(lava, Blocks.LAVA.defaultBlockState()),
                new PreviewBlock(wall, Blocks.STONE.defaultBlockState())),
                new Bounds(wall, waterlogged.south()));
        var view = new SamplePreviewBlockView(snapshot);

        assertSame(Fluids.WATER, view.getFluidState(water).getType());
        assertSame(Fluids.WATER, view.getFluidState(waterlogged).getType());
        assertSame(Fluids.LAVA, view.getFluidState(lava).getType());
        assertSame(Blocks.STONE, view.getBlockState(wall).getBlock());
        assertTrue(view.getBlockState(water.above()).isAir());
        assertTrue(view.getFluidState(water.above()).isEmpty());
    }
}

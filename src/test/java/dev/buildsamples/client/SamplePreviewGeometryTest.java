package dev.buildsamples.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.placement.SampleTransform;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class SamplePreviewGeometryTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void browserAndGhostPreviewsUseTheSamePartMixRegardlessOfOrigin() {
        var sample = new BuildingSample(Identifier.parse("build_samples:mixed_preview"), BuildingSample.Category.OTHER,
                List.of(new BuildingSample.Cell(BlockPos.ZERO, Blocks.COBBLESTONE.defaultBlockState(), "wall", "wall_north"),
                        new BuildingSample.Cell(BlockPos.ZERO.east(), Blocks.COBBLESTONE.defaultBlockState(), "wall", "wall_south")));
        var state = new GhostPreviewState();
        state.selectSample(sample, false);
        state.materials().setMix("part/wall_north", "stone_bricks*1,mossy_stone_bricks*1~42");

        var browser = SamplePreviewGeometry.resolve(sample, BlockPos.ZERO, state.transform(),
                state.materials().buildRuleTokens(sample), null);
        var ghost = state.resolve(new BlockPos(35, 2, -19), null);

        var mixedState = browser.blocks().getFirst().state();
        assertTrue(mixedState.is(Blocks.STONE_BRICKS) || mixedState.is(Blocks.MOSSY_STONE_BRICKS));
        assertSame(mixedState, ghost.blocks().getFirst().state());
        assertSame(Blocks.COBBLESTONE, browser.blocks().getLast().state().getBlock());
        assertSame(browser.blocks().getLast().state(), ghost.blocks().getLast().state());
    }

    @Test
    void worldSeededWeatheringVariesWithThePreviewOrigin() {
        var sample = new BuildingSample(Identifier.parse("build_samples:weathered_preview"), BuildingSample.Category.WALL,
                IntStream.range(0, 64).mapToObj(i -> new BuildingSample.Cell(new BlockPos(i % 8, i / 8, 0),
                        Blocks.STONE_BRICKS.defaultBlockState(), "wall")).toList());
        var transform = new SampleTransform(Rotation.NONE, Mirror.NONE);
        var tokens = List.of("weather_weathered", "seed=world");
        var near = SamplePreviewGeometry.resolve(sample, BlockPos.ZERO, transform, tokens, null);
        var far = SamplePreviewGeometry.resolve(sample, new BlockPos(110, 64, -40), transform, tokens, null);

        assertNotEquals(near.blocks().stream().map(block -> block.state()).toList(),
                far.blocks().stream().map(block -> block.state()).toList());
    }

    @Test
    void previewUsesThemeAndRoleOverridesWithTransformedPositionsAndStates() {
        var sample = new BuildingSample(Identifier.parse("build_samples:preview_test"), BuildingSample.Category.OTHER,
                List.of(new BuildingSample.Cell(new BlockPos(0, -1, 0), Blocks.COBBLESTONE.defaultBlockState(), "wall"),
                        new BuildingSample.Cell(new BlockPos(2, 0, 1), Blocks.OAK_STAIRS.defaultBlockState(), "roof")));
        var transform = new SampleTransform(Rotation.CLOCKWISE_90, Mirror.NONE);
        var materials = new MaterialOverrideConfig();
        materials.setThemePreset("theme_aincrad_stone_town");

        var themed = SamplePreviewGeometry.resolve(sample, BlockPos.ZERO, transform,
                materials.buildRuleTokens(sample), null);
        assertSame(Blocks.STONE_BRICKS, themed.blocks().getFirst().state().getBlock());
        assertSame(Blocks.DARK_OAK_STAIRS, themed.blocks().getLast().state().getBlock());

        materials.setRoleTarget("roof", "birch");
        var swapped = SamplePreviewGeometry.resolve(sample, BlockPos.ZERO, transform,
                materials.buildRuleTokens(sample), null);
        assertSame(Blocks.STONE_BRICKS, swapped.blocks().getFirst().state().getBlock());
        assertSame(transform.state(Blocks.BIRCH_STAIRS.defaultBlockState()), swapped.blocks().getLast().state());
        assertEquals(new BlockPos(-1, 0, 2), swapped.blocks().getLast().pos());
        assertEquals(new BlockPos(-1, -1, 0), swapped.bounds().min());
        assertEquals(new BlockPos(0, 0, 2), swapped.bounds().max());
    }
}

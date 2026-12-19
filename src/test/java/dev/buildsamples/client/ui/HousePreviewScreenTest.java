package dev.buildsamples.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.api.BuildingSample.Cell;
import dev.buildsamples.client.MaterialOverrideConfig;
import dev.buildsamples.client.SamplePreviewGeometry;
import dev.buildsamples.placement.HouseComposer;
import dev.buildsamples.placement.HouseComposer.Draft;
import dev.buildsamples.placement.HouseComposer.Selection;
import dev.buildsamples.placement.SampleTransform;
import dev.buildsamples.swap.ReplacementParser;
import dev.buildsamples.swap.VariationSeedMode;
import dev.buildsamples.swap.WeatheringMode;
import java.util.List;
import java.util.Map;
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

class HousePreviewScreenTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void previewReflectsDonorGeometryAndMaterialEdits() {
        var base = new BuildingSample(Identifier.parse("build_samples:house"), Category.OTHER, List.of(
                new Cell(BlockPos.ZERO, Blocks.BRICKS.defaultBlockState(), "floor", "floor_0"),
                new Cell(BlockPos.ZERO.above(), Blocks.OAK_PLANKS.defaultBlockState(), "roof", "roof")));
        var donor = new BuildingSample(Identifier.parse("build_samples:roof"), Category.ROOF, List.of(
                new Cell(BlockPos.ZERO, Blocks.SPRUCE_PLANKS.defaultBlockState(), "roof"),
                new Cell(BlockPos.ZERO.above(), Blocks.SPRUCE_PLANKS.defaultBlockState(), "roof")));
        var samples = Map.of(base.id(), base, donor.id(), donor);
        var transform = new SampleTransform(Rotation.NONE, Mirror.NONE);
        var materials = new MaterialOverrideConfig();

        var original = HouseComposer.compose(new Draft(base.id(), List.of()), samples::get);
        var before = HousePreviewScreen.resolvePreview(original, transform, materials, null);
        assertEquals(2, before.blocks().size());
        assertSame(Blocks.OAK_PLANKS, before.blocks().getLast().state().getBlock());

        var combined = HouseComposer.compose(new Draft(base.id(), List.of(new Selection("roof", donor.id()))), samples::get);
        var swapped = HousePreviewScreen.resolvePreview(combined, transform, materials, null);
        assertEquals(3, swapped.blocks().size());
        assertEquals(BlockPos.ZERO.above(2), swapped.bounds().max());
        assertSame(Blocks.SPRUCE_PLANKS, swapped.blocks().getLast().state().getBlock());

        materials.setMix("part/roof", "birch_planks*1,jungle_planks*1");
        var mixed = HousePreviewScreen.resolvePreview(combined, transform, materials, null);
        assertSame(Blocks.BRICKS, mixed.blocks().getFirst().state().getBlock());
        for (var block : mixed.blocks().subList(1, mixed.blocks().size())) {
            assertTrue(block.state().is(Blocks.BIRCH_PLANKS) || block.state().is(Blocks.JUNGLE_PLANKS));
        }
        materials.setMix("part/roof", "");
        assertEquals(swapped, HousePreviewScreen.resolvePreview(combined, transform, materials, null));
    }

    @Test
    void previewUsesSavedWeatheringInsteadOfPlacementWeathering() {
        var sample = new BuildingSample(Identifier.parse("build_samples:weathered_house"), Category.OTHER,
                IntStream.range(0, 64).mapToObj(index -> new Cell(new BlockPos(index % 8, index / 8, 0),
                        Blocks.STONE_BRICKS.defaultBlockState(), "wall", "wall_north")).toList());
        var transform = new SampleTransform(Rotation.CLOCKWISE_90, Mirror.NONE);
        var materials = new MaterialOverrideConfig();
        materials.setWeatheringMode(WeatheringMode.WEATHERED);
        materials.setVariationSeedMode(VariationSeedMode.WORLD_COORDS);
        var tokens = materials.buildRuleTokens(sample);
        var saved = HouseComposer.bake(sample, sample.id(), ReplacementParser.parse(tokens, sample, null));
        var savedPreview = SamplePreviewGeometry.resolve(saved, BlockPos.ZERO, transform, List.of(), null);

        assertNotEquals(savedPreview, SamplePreviewGeometry.resolve(sample, BlockPos.ZERO, transform, tokens, null));
        assertEquals(savedPreview, HousePreviewScreen.resolvePreview(sample, transform, materials, null));
    }
}

package dev.buildsamples.swap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.client.GhostPreviewState;
import dev.buildsamples.client.MaterialOverrideConfig;
import dev.buildsamples.registry.SampleRegistry;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class VariationAndPaletteTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void weatheringPresetsVaryBlocksDeterministicallyAndPreserveProperties() {
        var rule = WeatheringPresets.forMode(WeatheringMode.MOSSY, 42L);
        var stair = Blocks.STONE_BRICK_STAIRS.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH)
                .setValue(BlockStateProperties.HALF, Half.TOP);

        var seenBlocks = new HashSet<Block>();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                var pos = new BlockPos(x, 64, z);
                var first = Replacement.apply(List.of(rule), stair, "roof", pos, 0L);
                var second = Replacement.apply(List.of(rule), stair, "roof", pos, 0L);
                assertEquals(first, second, "Weathering must be deterministic for same pos + seed");
                assertEquals(Direction.SOUTH, first.getValue(BlockStateProperties.HORIZONTAL_FACING));
                assertEquals(Half.TOP, first.getValue(BlockStateProperties.HALF));
                seenBlocks.add(first.getBlock());
            }
        }
        assertTrue(seenBlocks.contains(Blocks.STONE_BRICK_STAIRS));
        assertTrue(seenBlocks.contains(Blocks.MOSSY_STONE_BRICK_STAIRS));
    }

    @Test
    void perPlacementSeedsProduceDifferentMixesWhileWorldCoordsVaryByOrigin() {
        var sample = brickWallSample();
        var rulesSeed1 = ReplacementParser.parse(List.of("weather_weathered", "seed=1"), sample, null);
        var rulesSeed2 = ReplacementParser.parse(List.of("weather_weathered", "seed=2"), sample, null);

        var originA = new BlockPos(10, 64, 10);
        var originB = new BlockPos(110, 64, -40);

        var pass1 = applyAll(sample, rulesSeed1, originA);
        var pass2 = applyAll(sample, rulesSeed2, originA);
        assertNotEquals(pass1, pass2, "Advancing placement seed should vary the block mix at the same origin");

        var worldRules = ReplacementParser.parse(List.of("weather_weathered", "seed=world"), sample, null);
        assertEquals(applyAll(sample, worldRules, originA), applyAll(sample, worldRules, originA));
        assertNotEquals(applyAll(sample, worldRules, originA), applyAll(sample, worldRules, originB),
                "World-coordinate mode should vary naturally across different origins");
    }

    @Test
    void weatheringRunsAsPostPassAfterMaterialSwap() {
        var sample = new BuildingSample(Identifier.parse("build_samples:test_swap_weather"),
                BuildingSample.Category.WALL,
                buildGridCells(Blocks.OAK_PLANKS.defaultBlockState(), "wall", 8, 8));

        var rules = ReplacementParser.parse(
                List.of("@wall=minecraft:stone_bricks", "weather_cracked", "seed=7"), sample, null);
        var blocks = new HashSet<Block>();
        for (var cell : sample.cells()) {
            var pos = cell.offset().offset(0, 64, 0);
            blocks.add(Replacement.apply(rules, cell.state(), cell.role(), pos, 0L).getBlock());
        }
        assertFalse(blocks.contains(Blocks.OAK_PLANKS));
        assertTrue(blocks.contains(Blocks.STONE_BRICKS));
        assertTrue(blocks.contains(Blocks.CRACKED_STONE_BRICKS));
    }

    @Test
    void materialPaletteStoreSupportsJsonRoundTripAndCrud(@TempDir Path tempDir) throws IOException {
        var store = new MaterialPaletteStore(tempDir);
        assertTrue(store.list().isEmpty());

        var palette = new MaterialPalette(
                "floor1_starting_town",
                "Floor 1 - Town of Beginnings",
                "theme_starting_city",
                "oak",
                "stone_brick",
                "sandstone",
                "brick",
                "spruce",
                "deepslate",
                "oak",
                "light_blue_glass",
                "oak_leaves",
                Map.of("pillar", "polished_andesite"),
                "cobblestone=mossy_cobblestone",
                WeatheringMode.SUBTLE,
                VariationSeedMode.PER_PLACEMENT);

        store.save(palette);
        var loaded = store.find("floor1_starting_town").orElseThrow();
        assertEquals(palette, loaded);
        assertEquals(1, store.list().size());

        var renamed = store.rename("floor1_starting_town", "floor1_plaza", "Floor 1 Plaza");
        assertEquals("floor1_plaza", renamed.id());
        assertEquals("Floor 1 Plaza", renamed.displayName());
        assertTrue(store.find("floor1_starting_town").isEmpty());
        assertTrue(store.find("floor1_plaza").isPresent());

        store.delete("floor1_plaza");
        assertTrue(store.list().isEmpty());

        assertThrows(IllegalArgumentException.class, () -> MaterialPalette.validateId("../escape"));
        assertThrows(IllegalArgumentException.class, () -> MaterialPalette.validateId("bad name"));
    }

    @Test
    void paletteSpecParsingAndReplacementParserExpansion(@TempDir Path tempDir) throws IOException {
        var store = new MaterialPaletteStore(tempDir);
        var palette = MaterialPalette.parseSpec(
                "aincrad_floor22",
                "wall=spruce roof=dark_oak glass=cyan_stained_glass foliage=spruce_leaves weathering=off seed=world");
        store.save(palette);

        var sample = new BuildingSample(Identifier.parse("build_samples:test_house"),
                BuildingSample.Category.WALL,
                List.of(
                        new BuildingSample.Cell(new BlockPos(0, 0, 0), Blocks.OAK_PLANKS.defaultBlockState(), "wall"),
                        new BuildingSample.Cell(new BlockPos(1, 0, 0), Blocks.OAK_STAIRS.defaultBlockState(), "roof"),
                        new BuildingSample.Cell(new BlockPos(2, 0, 0), Blocks.GLASS_PANE.defaultBlockState(), "window"),
                        new BuildingSample.Cell(new BlockPos(3, 0, 0), Blocks.OAK_LEAVES.defaultBlockState(), "foliage")));

        var rules = ReplacementParser.parse(List.of("palette:aincrad_floor22"), sample, null, store);
        assertSame(Blocks.SPRUCE_PLANKS,
                Replacement.apply(rules, sample.cells().get(0).state(), "wall", BlockPos.ZERO, 0L).getBlock());
        assertSame(Blocks.DARK_OAK_STAIRS,
                Replacement.apply(rules, sample.cells().get(1).state(), "roof", new BlockPos(1, 0, 0), 0L).getBlock());
        assertEquals(Identifier.withDefaultNamespace("cyan_stained_glass_pane"),
                net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(
                        Replacement.apply(rules, sample.cells().get(2).state(), "window", new BlockPos(2, 0, 0), 0L).getBlock()));
        assertSame(Blocks.SPRUCE_LEAVES,
                Replacement.apply(rules, sample.cells().get(3).state(), "foliage", new BlockPos(3, 0, 0), 0L).getBlock());

        // Cyclic palette reference should fail cleanly
        var cyclic = new MaterialPalette(
                "loop_a", "Loop A", null, null, null, null, null, null, null, null, null, null,
                Map.of(), "palette:loop_a", WeatheringMode.OFF, VariationSeedMode.PER_PLACEMENT);
        store.save(cyclic);
        assertThrows(IllegalArgumentException.class,
                () -> ReplacementParser.parse(List.of("palette:loop_a"), sample, null, store));
    }

    @Test
    void materialOverrideConfigAppliesPaletteAndAdvancesPerPlacementSeed() {
        var palette = MaterialPalette.parseSpec(
                "floor55_steel",
                "wall=deepslate roof=blackstone frame=dark_oak glass=gray_glass weathering=weathered seed=per_placement");
        var config = new MaterialOverrideConfig();
        config.applyPalette(palette);

        assertEquals("floor55_steel", config.activePaletteId());
        assertEquals(WeatheringMode.WEATHERED, config.weatheringMode());
        assertEquals(VariationSeedMode.PER_PLACEMENT, config.variationSeedMode());
        assertEquals("deepslate", config.roleTarget("wall"));
        assertEquals("blackstone", config.roleTarget("roof"));
        assertEquals("gray_glass", config.roleTarget("glass"));

        var roofSample = SampleRegistry.loadBuiltIns().builtIns().stream()
                .filter(s -> s.id().equals(Identifier.parse("build_samples:roof_edge")))
                .findFirst().orElseThrow();
        var tokens = config.buildRuleTokens(roofSample);
        assertTrue(tokens.contains("weather_weathered"));
        assertTrue(tokens.stream().anyMatch(t -> t.startsWith("seed=")));

        // GhostPreviewState advances seed only in PER_PLACEMENT mode
        var state = GhostPreviewState.get();
        state.materials().applyPalette(palette);
        long before = state.materials().variationSeed();
        state.advanceVariationAfterPlacement();
        assertEquals(before + 1, state.materials().variationSeed());

        state.materials().setVariationSeedMode(VariationSeedMode.WORLD_COORDS);
        long worldBefore = state.materials().variationSeed();
        state.advanceVariationAfterPlacement();
        assertEquals(worldBefore, state.materials().variationSeed());

        state.materials().reset();
    }

    private static BuildingSample brickWallSample() {
        return new BuildingSample(Identifier.parse("build_samples:test_brick_wall"),
                BuildingSample.Category.WALL,
                buildGridCells(Blocks.STONE_BRICKS.defaultBlockState(), "wall", 8, 8));
    }

    private static List<BuildingSample.Cell> buildGridCells(BlockState state, String role, int width, int height) {
        var cells = new ArrayList<BuildingSample.Cell>(width * height);
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                cells.add(new BuildingSample.Cell(new BlockPos(x, y, 0), state, role));
            }
        }
        return cells;
    }

    private static List<Block> applyAll(BuildingSample sample, List<Replacement> rules, BlockPos origin) {
        var result = new ArrayList<Block>(sample.cells().size());
        for (var cell : sample.cells()) {
            var pos = origin.offset(cell.offset());
            result.add(Replacement.apply(rules, cell.state(), cell.role(), pos, 0L).getBlock());
        }
        return result;
    }
}

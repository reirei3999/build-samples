package dev.buildsamples.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.network.BuildSamplesPayloads.RepeatPlacePayload;
import dev.buildsamples.network.BuildSamplesPayloads.ScatterPlacePayload;
import dev.buildsamples.placement.HouseComposer;
import dev.buildsamples.placement.RepeatPlacement;
import dev.buildsamples.placement.ScatterPlacement;
import dev.buildsamples.registry.SampleRegistry;
import dev.buildsamples.swap.MaterialPaletteStore;
import dev.buildsamples.swap.MaterialPresets;
import dev.buildsamples.swap.Replacement;
import dev.buildsamples.swap.ReplacementParser;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.OptionalInt;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GhostPreviewAndMaterialTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void restoringBrowserSelectionPreservesAnActiveCompositionButNotACanceledOne() {
        var ghost = new GhostPreviewState();
        var base = sample();
        var draft = new HouseComposer.Draft(base.id(),
                List.of(new HouseComposer.Selection("roof", Identifier.parse("test:donor"))));
        var composed = new BuildingSample(base.id(), base.category(),
                List.of(new BuildingSample.Cell(BlockPos.ZERO, Blocks.STONE.defaultBlockState(), "roof", "roof")));
        ghost.selectComposition(composed, draft, true);

        assertFalse(ghost.restoreBrowserSelection(base));
        assertSame(composed, ghost.selectedSample());
        assertSame(draft, ghost.composition());
        assertTrue(ghost.isPreviewActive());

        ghost.cancelPreview();
        assertTrue(ghost.restoreBrowserSelection(base));
        assertSame(base, ghost.selectedSample());
        assertNull(ghost.composition());
        assertFalse(ghost.isPreviewActive());
    }

    @Test
    void repeatPreviewShowsEachPlanePlacementAndSendsSameSettings() {
        var ghost = new GhostPreviewState();
        ghost.selectSample(sample(), false);
        var settings = new RepeatPlacement.Settings(Direction.NORTH, 2, 2, 4, 5);
        ghost.startRepeat(GhostPreviewState.PlacementMode.PLANE, settings);
        var origin = new BlockPos(2, 64, 4);
        var preview = ghost.resolveBatch(origin, null, pos -> OptionalInt.empty());
        assertEquals(List.of(origin, origin.north(4), origin.east(5), origin.east(5).north(4)),
                preview.snapshot().blocks().stream().map(GhostPreviewState.PreviewBlock::pos).toList());
        assertEquals(settings, ((RepeatPlacePayload) preview.payload()).settings());
        assertEquals(origin, ((RepeatPlacePayload) preview.payload()).origin());
    }

    @Test
    void scatterPreviewUsesWorldHeightsAndMatchesPayloadAndSlice() {
        var ghost = new GhostPreviewState();
        var sample = sample();
        ghost.selectSample(sample, false);
        var origin = new BlockPos(22, 64, 40);
        var settings = new ScatterPlacement.Settings(7, 5, 2, true, true, true, 135);
        ghost.startScatter(GhostPreviewState.ScatterGroup.SELECTED, "", List.of(sample), settings);
        var preview = ghost.resolveBatch(origin, null, p -> OptionalInt.of(p.getX() + 44));
        var request = (ScatterPlacePayload) preview.payload();
        assertEquals(settings, request.settings());
        assertEquals(List.of(sample.id()), request.sampleIds());
        assertEquals(preview.snapshot().blocks().stream().map(block -> block.pos().getY()).toList(),
                request.previewHeights());
        assertTrue(preview.snapshot().blocks().stream().allMatch(block -> block.pos().getY() == block.pos().getX() + 44));
        ghost.adjustLayer(1_000);
        assertEquals(preview.snapshot().bounds().max().getY() - origin.getY(), ghost.layerY());
        assertThrows(IllegalArgumentException.class, () -> ghost.resolveBatch(origin, null, p -> OptionalInt.empty()));
        ghost.startScatter(GhostPreviewState.ScatterGroup.FAVORITES, "", List.of(), settings);
        assertThrows(IllegalArgumentException.class, () -> ghost.resolveBatch(origin, null, p -> OptionalInt.of(64)));
    }

    private static BuildingSample sample() {
        return new BuildingSample(Identifier.parse("test:ghost"), BuildingSample.Category.PROP,
                List.of(new BuildingSample.Cell(BlockPos.ZERO, Blocks.OAK_LOG.defaultBlockState(), "trunk")));
    }

    @Test
    void materialOverrideConfigGeneratesIndependentRoleAndGlobalPresets() {
        var roofSample = SampleRegistry.loadBuiltIns().builtIns().stream()
                .filter(s -> s.id().equals(Identifier.parse("build_samples:roof_edge")))
                .findFirst().orElseThrow();

        var config = new MaterialOverrideConfig();
        config.setWoodTarget("spruce");
        config.setRoleTarget("roof", "dark_oak");
        config.setRoleTarget("wall", "minecraft:stone_bricks");

        var tokens = config.buildRuleTokens(roofSample);
        var rules = ReplacementParser.parse(tokens, roofSample, null);
        for (var cell : roofSample.cells()) {
            var replaced = Replacement.apply(rules, cell.state(), cell.role());
            if ("roof".equals(cell.role())) {
                assertSame(cell.state().is(Blocks.OAK_STAIRS) ? Blocks.DARK_OAK_STAIRS : Blocks.DARK_OAK_PLANKS,
                        replaced.getBlock());
            } else if ("wall".equals(cell.role())) {
                assertSame(Blocks.STONE_BRICKS, replaced.getBlock());
            }
        }
    }

    @Test
    void overridesMatchingOriginalFamiliesStillWinAfterAddingATheme() {
        var frame = new BuildingSample.Cell(BlockPos.ZERO, Blocks.OAK_PLANKS.defaultBlockState(), "frame");
        var glass = new BuildingSample.Cell(BlockPos.ZERO.east(), Blocks.GLASS_PANE.defaultBlockState(), "wall");
        var leaf = new BuildingSample.Cell(BlockPos.ZERO.west(), Blocks.OAK_LEAVES.defaultBlockState(), "leaf");
        var sample = new BuildingSample(Identifier.parse("test:original_families"), BuildingSample.Category.WALL,
                List.of(frame, glass, leaf));
        var config = new MaterialOverrideConfig();
        config.setRoleTarget("frame", "oak");
        config.setRoleTarget("glass", "clear_glass");
        config.setRoleTarget("foliage", "oak_leaves");

        String theme = "theme_forest_village";
        var themeRules = ReplacementParser.parse(List.of(theme), sample, null);
        assertSame(Blocks.DARK_OAK_PLANKS, Replacement.apply(themeRules, frame).getBlock());
        assertEquals(Identifier.withDefaultNamespace("green_stained_glass_pane"),
                BuiltInRegistries.BLOCK.getKey(Replacement.apply(themeRules, glass).getBlock()));
        assertSame(Blocks.FLOWERING_AZALEA_LEAVES, Replacement.apply(themeRules, leaf).getBlock());

        config.setThemePreset(theme);
        var palette = config.toPalette("overrides", "Overrides");
        for (var tokens : List.of(config.buildRuleTokens(sample), palette.toRuleTokens(sample, null))) {
            var rules = ReplacementParser.parse(tokens, sample, null);
            for (var cell : sample.cells()) {
                assertSame(cell.state(), Replacement.apply(rules, cell));
            }
        }
    }

    @Test
    void roofFamilyStepsKeepExactOverridesThroughPaletteRoundTrip() {
        var cell = new BuildingSample.Cell(BlockPos.ZERO, Blocks.SPRUCE_STAIRS.defaultBlockState(), "roof");
        var sample = new BuildingSample(Identifier.parse("build_samples:roof_override"), BuildingSample.Category.ROOF,
                List.of(cell));
        var config = new MaterialOverrideConfig();
        config.setRoofFamily("spruce");
        config.setRoleTarget("roof", "minecraft:iron_block");
        config.setRoofFamily("dark_oak");

        var palette = config.toPalette("roof_override", "Roof Override");
        var saved = MaterialPaletteStore.fromJson(MaterialPaletteStore.toJson(palette), palette.id());
        var loaded = new MaterialOverrideConfig();
        loaded.applyPalette(saved);
        for (var tokens : List.of(config.buildRuleTokens(sample), saved.toRuleTokens(sample, null),
                loaded.buildRuleTokens(sample))) {
            assertSame(Blocks.IRON_BLOCK, Replacement.apply(ReplacementParser.parse(tokens, sample, null), cell).getBlock());
        }
        loaded.setRoleTarget("roof", null);
        assertEquals("dark_oak", loaded.roofFamily());
        var rules = ReplacementParser.parse(loaded.buildRuleTokens(sample), sample, null);
        assertSame(Blocks.DARK_OAK_STAIRS, Replacement.apply(rules, cell).getBlock());
    }

    @Test
    void savedRoofFamilyKeepsPriorityOverAnOverlappingCustomRule(@TempDir Path directory) throws IOException {
        var cell = new BuildingSample.Cell(BlockPos.ZERO, Blocks.SPRUCE_STAIRS.defaultBlockState(), "roof");
        var sample = new BuildingSample(Identifier.parse("build_samples:roof_precedence"), BuildingSample.Category.ROOF,
                List.of(cell));
        var config = new MaterialOverrideConfig();
        config.setRoofFamily("dark_oak");
        config.setCustomRules("minecraft:spruce_stairs=minecraft:iron_block");
        var palette = config.toPalette("roof_precedence", "Roof Precedence");
        var store = new MaterialPaletteStore(directory);
        store.save(palette);
        var loaded = new MaterialOverrideConfig();
        loaded.applyPalette(store.find(palette.id()).orElseThrow());

        for (var rules : List.of(ReplacementParser.parse(config.buildRuleTokens(sample), sample, null),
                ReplacementParser.parse(loaded.buildRuleTokens(sample), sample, null),
                ReplacementParser.parse(List.of("palette:" + palette.id()), sample, null, store))) {
            assertSame(Blocks.DARK_OAK_STAIRS, Replacement.apply(rules, cell).getBlock());
        }
    }

    @Test
    void materialFamiliesChangeRoofShapesAndKeepExactRoleOverrides() {
        var sample = new BuildingSample(Identifier.parse("build_samples:test_steppers"), BuildingSample.Category.ROOF,
                List.of(
                        new BuildingSample.Cell(BlockPos.ZERO, Blocks.SPRUCE_STAIRS.defaultBlockState()
                                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST), "roof"),
                        new BuildingSample.Cell(BlockPos.ZERO.east(), Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState(), "roof"),
                        new BuildingSample.Cell(BlockPos.ZERO.north(), Blocks.STONE_BRICK_WALL.defaultBlockState(), "wall"),
                        new BuildingSample.Cell(BlockPos.ZERO.south(), Blocks.OAK_WOOD.defaultBlockState(), "frame"),
                        new BuildingSample.Cell(BlockPos.ZERO.west(), Blocks.DEEPSLATE_TILES.defaultBlockState(), "roof")));
        var config = new MaterialOverrideConfig();
        config.setWoodTarget("bamboo");
        config.setStoneTarget("mud_brick");

        for (String family : MaterialPresets.roofFamilies()) {
            assertTrue(MaterialPresets.roofFamilyIcon(family).isPresent(), family);
        }
        config.setRoleTarget("roof", "copper");
        var palette = config.toPalette("test", "Test");
        for (var tokens : List.of(config.buildRuleTokens(sample), palette.toRuleTokens(sample, null))) {
            var rules = ReplacementParser.parse(tokens, sample, null);
            var replaced = sample.cells().stream().map(cell -> Replacement.apply(rules, cell)).toList();
            assertEquals(Identifier.withDefaultNamespace("cut_copper_stairs"),
                    BuiltInRegistries.BLOCK.getKey(replaced.get(0).getBlock()));
            assertEquals(Direction.WEST, replaced.get(0).getValue(BlockStateProperties.HORIZONTAL_FACING));
            assertEquals(Identifier.withDefaultNamespace("cut_copper_slab"),
                    BuiltInRegistries.BLOCK.getKey(replaced.get(1).getBlock()));
            assertSame(Blocks.MUD_BRICK_WALL, replaced.get(2).getBlock());
            assertSame(Blocks.BAMBOO_BLOCK, replaced.get(3).getBlock());
        }

        config.setRoleTarget("roof", "terracotta");
        var rules = ReplacementParser.parse(config.buildRuleTokens(sample), sample, null);
        assertSame(sample.cells().getFirst().state(), Replacement.apply(rules, sample.cells().getFirst()));
        assertSame(Blocks.TERRACOTTA, Replacement.apply(rules, sample.cells().getLast()).getBlock());
        config.setRoleTarget("roof", "minecraft:iron_block");
        rules = ReplacementParser.parse(config.buildRuleTokens(sample), sample, null);
        assertSame(Blocks.IRON_BLOCK, Replacement.apply(rules, sample.cells().getFirst()).getBlock());

        config.setThemePreset("theme_forest_village");
        config.setWoodTarget("oak");
        config.setStoneTarget("stone_brick");
        rules = ReplacementParser.parse(config.buildRuleTokens(sample), sample, null);
        assertSame(Blocks.STONE_BRICK_WALL, Replacement.apply(rules, sample.cells().get(2)).getBlock());
        assertSame(Blocks.OAK_WOOD, Replacement.apply(rules, sample.cells().get(3)).getBlock());
    }

    @Test
    void spruceRoofPreservesTheDarkElfSpireWallTip() {
        var sample = SampleRegistry.loadBuiltIns().builtIns().stream()
                .filter(s -> s.id().equals(Identifier.parse("build_samples:dark_elf_spire")))
                .findFirst().orElseThrow();
        var config = new MaterialOverrideConfig();
        config.setRoofFamily("spruce");
        var rules = ReplacementParser.parse(config.buildRuleTokens(sample), sample, null);
        var tips = sample.cells().stream().filter(cell -> "roof".equals(cell.role())
                && cell.state().is(Blocks.POLISHED_BLACKSTONE_BRICK_WALL)).toList();
        assertEquals(1, tips.size());
        for (var tip : tips) {
            assertSame(tip.state(), Replacement.apply(rules, tip));
        }
        var tile = sample.cells().stream().filter(cell -> "roof".equals(cell.role())
                && cell.state().is(Blocks.DEEPSLATE_TILES)).findFirst().orElseThrow();
        assertSame(Blocks.SPRUCE_PLANKS, Replacement.apply(rules, tile).getBlock());
    }

    @Test
    void materialMixConfigPrioritizesPartAndSkipsUnavailableScopes() {
        var sample = SampleRegistry.loadBuiltIns().builtIns().stream()
                .filter(s -> s.id().equals(Identifier.parse("build_samples:dormer_hearth_cottage")))
                .findFirst().orElseThrow();
        var config = new MaterialOverrideConfig();
        config.setMix("wall", "stone_bricks*1,cracked_stone_bricks*1");
        config.setMix("part/wall_north", "mossy_stone_bricks*1,mossy_cobblestone*1");
        config.setMix("part/unknown", "stone_bricks*1,cracked_stone_bricks*1");
        config.setRoleTarget("wall", "stone");
        var tokens = config.buildRuleTokens(sample);
        assertEquals("@part/wall_north=mossy_stone_bricks*1,mossy_cobblestone*1", tokens.getFirst());
        assertEquals("@wall=stone_bricks*1,cracked_stone_bricks*1", tokens.get(1));
        assertFalse(tokens.stream().anyMatch(token -> token.contains("unknown")));
        var rules = ReplacementParser.parse(tokens, sample, null);
        var north = sample.cells().stream().filter(cell -> cell.part().equals("wall_north")).findFirst().orElseThrow();
        var replaced = Replacement.apply(rules, north);
        assertTrue(replaced.is(Blocks.MOSSY_STONE_BRICKS) || replaced.is(Blocks.MOSSY_COBBLESTONE));
        config.reset();
        assertTrue(config.buildRuleTokens(sample).isEmpty());
    }

    @Test
    void clearingCaptureBoundsKeepsTheEditTargetWhileNewCornersAreSelected() {
        var state = new GhostPreviewState();
        var id = Identifier.parse("test:sample");
        var from = new BlockPos(3, 64, 2);
        var to = from.offset(2, 3, 1);
        state.beginSampleEdit(id, from, to, Level.OVERWORLD);

        state.clearCaptureBounds();
        assertNull(state.capturePos1());
        assertNull(state.capturePos2());
        assertEquals(id, state.editingSampleId());

        state.setCapturePos1(from, Level.OVERWORLD);
        state.setCapturePos2(to, Level.OVERWORLD);
        assertEquals(new CaptureSelection(from, to), state.captureSelection());
        assertEquals(id, state.editingSampleId());

        state.clearCaptureBounds();
        state.ensureCaptureDimension(Level.NETHER);
        assertNull(state.editingSampleId());
        assertNull(state.captureDimension());
    }

    @Test
    void ghostPreviewOriginSnapsLocksAndResolvesTransformedBlocks() {
        var state = GhostPreviewState.get();
        state.cancelPreview();
        state.resetTransform();
        state.materials().reset();
        state.clearCaptureSelection();

        var roofSample = SampleRegistry.loadBuiltIns().builtIns().stream()
                .filter(s -> s.id().equals(Identifier.parse("build_samples:roof_edge")))
                .findFirst().orElseThrow();
        state.selectSample(roofSample, true);
        assertTrue(state.isPreviewActive());

        // Surface placement on top of (5, 64, -3)
        BlockPos origin = state.computeOrigin(Vec3.ZERO, new Vec3(0, 0, 1), new BlockPos(5, 64, -3), Direction.UP);
        assertEquals(new BlockPos(5, 65, -3), origin);

        // Cycle grid snap from 1 -> 2 -> 4
        state.cycleGridSnap();
        assertEquals(2, state.gridSnap());
        BlockPos snapped = state.computeOrigin(Vec3.ZERO, new Vec3(0, 0, 1), new BlockPos(5, 64, -3), Direction.UP);
        assertEquals(new BlockPos(4, 65, -4), snapped);

        // Lock holds origin steady even when looking elsewhere
        state.toggleLock();
        assertTrue(state.isLocked());
        BlockPos locked = state.computeOrigin(new Vec3(100, 80, 100), new Vec3(1, 0, 0), null, null);
        assertEquals(snapped, locked);

        // Transform + material swap reflected in preview snapshot
        state.rotateClockwise();
        assertEquals(Rotation.CLOCKWISE_90, state.rotation());
        state.cycleMirror();
        assertEquals(Mirror.FRONT_BACK, state.mirror());
        state.materials().setWoodTarget("birch");

        var snapshot = state.resolve(locked, null);
        assertEquals(roofSample.cells().size(), snapshot.blocks().size());
        assertNotNull(snapshot.bounds());
        assertTrue(snapshot.blocks().stream().anyMatch(b -> b.state().getBlock() == Blocks.BIRCH_STAIRS));
        assertTrue(snapshot.blocks().stream().anyMatch(b -> b.state().getBlock() == Blocks.BIRCH_PLANKS));

        // Capture Pos1 / Pos2 cycling
        assertEquals(1, state.cycleCaptureCorner(new BlockPos(1, 2, 3)));
        assertEquals(new BlockPos(1, 2, 3), state.capturePos1());
        assertEquals(2, state.cycleCaptureCorner(new BlockPos(4, 5, 6)));
        assertEquals(new BlockPos(4, 5, 6), state.capturePos2());

        state.cancelPreview();
        assertFalse(state.isPreviewActive());
    }

    @Test
    void layerModesFilterByYAndTheSelectedLayerStaysWithinSampleBounds() {
        var state = GhostPreviewState.get();
        var sample = new BuildingSample(Identifier.parse("build_samples:layer_test"), BuildingSample.Category.OTHER,
                List.of(new BuildingSample.Cell(new BlockPos(0, -2, 0), Blocks.STONE.defaultBlockState(), ""),
                        new BuildingSample.Cell(new BlockPos(0, 3, 0), Blocks.STONE.defaultBlockState(), "")));
        state.selectSample(sample, true);
        try {
            assertEquals(-2, state.layerY());
            assertEquals(PreviewLayerMode.ALL, state.layerMode());
            assertTrue(state.layerMode().includes(67, 62));
            state.cycleLayerMode();
            assertEquals(PreviewLayerMode.SINGLE, state.layerMode());
            assertTrue(state.layerMode().includes(62, 62));
            assertFalse(state.layerMode().includes(61, 62));
            assertFalse(state.layerMode().includes(63, 62));
            state.cycleLayerMode();
            assertEquals(PreviewLayerMode.UP_TO, state.layerMode());
            assertTrue(state.layerMode().includes(61, 62));
            assertTrue(state.layerMode().includes(62, 62));
            assertFalse(state.layerMode().includes(63, 62));
            state.cycleLayerMode();
            assertEquals(PreviewLayerMode.ALL, state.layerMode());

            state.adjustLayer(-1);
            assertEquals(-2, state.layerY());
            state.adjustLayer(1);
            assertEquals(-1, state.layerY());
            state.adjustLayer(10);
            assertEquals(3, state.layerY());
            state.refreshSample(new BuildingSample(sample.id(), sample.category(), sample.cells().subList(0, 1)));
            assertEquals(-2, state.layerY());
        } finally {
            state.cancelPreview();
            state.selectSample(null, false);
        }
    }

    @Test
    void nudgesMoveTheLockedOriginInWorldAxesAndIgnoreHorizontalInputWhenUnlocked() {
        var state = GhostPreviewState.get();
        state.resetTransform();
        var hit = new BlockPos(16, 64, 16);
        try {
            state.nudgeHorizontal(Direction.EAST);
            var origin = state.computeOrigin(Vec3.ZERO, Vec3.ZERO, hit, Direction.UP);
            assertEquals(hit.above(), origin);
            state.toggleLock();
            state.nudgeHorizontal(Direction.EAST);
            state.nudgeHorizontal(Direction.NORTH);
            state.nudgeY(1);
            assertEquals(origin.offset(1, 1, -1), state.computeOrigin(Vec3.ZERO, Vec3.ZERO, hit, Direction.UP));
            state.nudgeHorizontal(Direction.WEST);
            state.nudgeHorizontal(Direction.SOUTH);
            state.nudgeY(-1);
            assertEquals(origin, state.computeOrigin(Vec3.ZERO, Vec3.ZERO, hit, Direction.UP));
            state.toggleLock();
            state.nudgeY(1);
            assertEquals(origin.above(), state.computeOrigin(Vec3.ZERO, Vec3.ZERO, hit, Direction.UP));
        } finally {
            state.resetTransform();
        }
    }

    @Test
    void conflictRequiresChangingAnExistingNonAirState() {
        var stone = Blocks.STONE.defaultBlockState();
        var air = Blocks.AIR.defaultBlockState();
        var block = new GhostPreviewState.PreviewBlock(BlockPos.ZERO, stone);
        assertFalse(block.overwrites(air));
        assertFalse(block.overwrites(Blocks.CAVE_AIR.defaultBlockState()));
        assertFalse(block.overwrites(stone));
        assertTrue(block.overwrites(Blocks.DIRT.defaultBlockState()));
        assertTrue(new GhostPreviewState.PreviewBlock(BlockPos.ZERO, air).overwrites(stone));
    }

    @Test
    void materialOverrideConfigAppliesThemePresetWithRoleOverridePrecedence() {
        var gableRoof = SampleRegistry.loadBuiltIns().builtIns().stream()
                .filter(s -> s.id().equals(Identifier.parse("build_samples:aincrad_gable_roof")))
                .findFirst().orElseThrow();

        var config = new MaterialOverrideConfig();
        config.setThemePreset("theme_forest_village");
        config.setRoleTarget("roof", "brick");

        var tokens = config.buildRuleTokens(gableRoof);
        assertTrue(tokens.contains("theme_forest_village"));
        assertTrue(tokens.indexOf("theme_forest_village") == tokens.size() - 1);

        var rules = ReplacementParser.parse(tokens, gableRoof, null);
        boolean sawRoof = false;
        for (var cell : gableRoof.cells()) {
            var replaced = Replacement.apply(rules, cell.state(), cell.role());
            if ("roof".equals(cell.role())) {
                sawRoof = true;
                assertTrue(replaced.getBlock() == Blocks.BRICK_STAIRS
                        || replaced.getBlock() == Blocks.BRICK_SLAB
                        || replaced.getBlock() == Blocks.BRICKS);
            }
        }
        assertTrue(sawRoof);
    }
}

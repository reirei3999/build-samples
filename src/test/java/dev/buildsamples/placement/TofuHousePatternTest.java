package dev.buildsamples.placement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.mojang.serialization.JsonOps;
import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.api.BuildingSample.Cell;
import dev.buildsamples.placement.HouseComposer.Draft;
import dev.buildsamples.placement.HouseComposer.Selection;
import dev.buildsamples.placement.TofuHousePattern.Spec;
import dev.buildsamples.registry.SampleRegistry;
import dev.buildsamples.swap.ReplacementParser;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class TofuHousePatternTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void generatesEnclosedLayersWithSwappableFacesAndAnEntrance() {
        var spec = new Spec(8, 5, 4, 2);
        var sample = TofuHousePattern.generate(spec);
        assertEquals(TofuHousePattern.ID, sample.id());
        assertEquals(Category.OTHER, sample.category());
        assertEquals(Set.of("floor_0", "floor_4", "roof", "wall_north", "wall_south", "wall_east", "wall_west",
                "window_north", "window_south", "window_east", "window_west"), Set.copyOf(HouseComposer.parts(sample)));
        for (String layer : List.of("floor_0", "floor_4")) {
            assertEquals(18, cells(sample, layer).size());
        }
        var byPos = sample.cells().stream().collect(Collectors.toMap(Cell::offset, Cell::state));
        assertTrue(byPos.get(BlockPos.ZERO).is(Blocks.STONE_BRICKS));
        assertEquals(Direction.Axis.Y, byPos.get(new BlockPos(0, 1, 0)).getValue(BlockStateProperties.AXIS));
        assertEquals(Direction.Axis.Y, byPos.get(new BlockPos(0, 4, 0)).getValue(BlockStateProperties.AXIS));
        assertEquals(Direction.SOUTH, byPos.get(new BlockPos(3, 9, -1)).getValue(BlockStateProperties.HORIZONTAL_FACING));
        assertEquals(Direction.NORTH, byPos.get(new BlockPos(3, 9, 5)).getValue(BlockStateProperties.HORIZONTAL_FACING));
        assertTrue(byPos.get(new BlockPos(3, 12, 2)).is(Blocks.DEEPSLATE_TILE_SLAB));
        assertTrue(byPos.get(new BlockPos(3, 0, 5)).is(Blocks.STONE_BRICK_STAIRS));
        assertTrue(byPos.get(new BlockPos(3, 3, 6)).is(Blocks.SPRUCE_SLAB));
        assertEquals(Set.of(new BlockPos(3, 2, 0), new BlockPos(4, 2, 0), new BlockPos(3, 6, 0), new BlockPos(4, 6, 0)),
                cells(sample, "window_north").stream().map(Cell::offset).collect(Collectors.toSet()));
        assertEquals(Set.of(new BlockPos(3, 1, 4), new BlockPos(3, 2, 4)),
                sample.cells().stream().filter(cell -> cell.role().equals("door") && cell.state().is(Blocks.SPRUCE_DOOR))
                        .map(Cell::offset).collect(Collectors.toSet()));
        assertEquals(DoubleBlockHalf.LOWER, byPos.get(new BlockPos(3, 1, 4)).getValue(BlockStateProperties.DOUBLE_BLOCK_HALF));
        assertEquals(DoubleBlockHalf.UPPER, byPos.get(new BlockPos(3, 2, 4)).getValue(BlockStateProperties.DOUBLE_BLOCK_HALF));
        assertEquals(sample, sample.validate().getOrThrow());
    }

    @Test
    void validatesAndClampsSizeBounds() {
        assertThrows(IllegalArgumentException.class, () -> new Spec(4, 7, 4, 1));
        assertThrows(IllegalArgumentException.class, () -> new Spec(7, 18, 4, 1));
        assertThrows(IllegalArgumentException.class, () -> new Spec(7, 7, 2, 1));
        assertThrows(IllegalArgumentException.class, () -> new Spec(7, 7, 4, 4));
        var largest = Spec.DEFAULT.withWidth(99).withDepth(99).withFloorHeight(99).withFloors(99);
        var smallest = Spec.DEFAULT.withWidth(0).withDepth(0).withFloorHeight(0).withFloors(0);
        assertEquals(new Spec(17, 17, 6, 3), largest);
        assertEquals(new Spec(5, 5, 3, 1), smallest);
        assertTrue(TofuHousePattern.generate(largest).cells().size() <= BuildingSample.MAX_CELLS);
        assertTrue(HouseComposer.parts(TofuHousePattern.generate(smallest)).contains("window_south"));
        var wideEave = cells(TofuHousePattern.generate(largest), "roof").stream()
                .filter(cell -> cell.offset().equals(new BlockPos(-1, largest.eaveY() + 1, 8))).findFirst().orElseThrow();
        assertTrue(wideEave.state().is(Blocks.DEEPSLATE_TILE_STAIRS));
        assertEquals(Direction.EAST, wideEave.state().getValue(BlockStateProperties.HORIZONTAL_FACING));
    }

    @Test
    void composesAndBakesAllFourDonorCategories() {
        var spec = new Spec(8, 5, 4, 2);
        var base = TofuHousePattern.generate(spec);
        var roof = donor(Category.ROOF, Blocks.DEEPSLATE_TILES);
        var floor = donor(Category.FLOOR, Blocks.BIRCH_PLANKS);
        var wall = donor(Category.WALL, Blocks.BRICKS);
        var window = donor(Category.WINDOW, Blocks.GLASS_PANE);
        var donors = Map.of(roof.id(), roof, floor.id(), floor, wall.id(), wall, window.id(), window);
        var swaps = List.of(new Selection("roof", roof.id()), new Selection("floor_4", floor.id()),
                new Selection("wall_east", wall.id()), new Selection("window_north", window.id()));
        var composed = HouseComposer.compose(new Draft(base.id(), swaps, Optional.of(spec)), donors::get);

        assertTrue(cells(composed, "roof").stream().allMatch(cell -> cell.state().is(Blocks.DEEPSLATE_TILES)));
        assertFittedPart(base, composed, "floor_4", Blocks.BIRCH_PLANKS);
        assertFittedPart(new BuildingSample(base.id(), base.category(), base.cells().stream()
                .filter(cell -> !HouseComposer.isRoofCell(cell)).toList()), composed, "wall_east", Blocks.BRICKS);
        assertFittedPart(base, composed, "window_north", Blocks.GLASS_PANE);
        assertEquals(cells(base, "wall_west").stream().filter(cell -> !HouseComposer.isRoofCell(cell)).toList(),
                cells(composed, "wall_west"));
        assertEquals(cells(base, ""), cells(composed, ""));
        assertEquals(cells(base, "floor_0"), cells(composed, "floor_0"));

        var savedId = Identifier.parse("custom:tofu");
        var rules = ReplacementParser.parse("@part/floor_4=stone_bricks*60,mossy_stone_bricks*40", composed, null);
        var saved = HouseComposer.bake(composed, savedId, rules);
        assertEquals(savedId, saved.id());
        assertEquals(18, cells(saved, "floor_4").size());
        assertTrue(cells(saved, "floor_4").stream().allMatch(cell -> cell.state().is(Blocks.STONE_BRICKS)
                || cell.state().is(Blocks.MOSSY_STONE_BRICKS)));
        assertEquals(saved, BuildingSample.CODEC.parse(JsonOps.INSTANCE,
                BuildingSample.CODEC.encodeStart(JsonOps.INSTANCE, saved).getOrThrow()).getOrThrow());
    }

    @Test
    void needsNoRegistryBaseAndRejectsSelectionsForMissingFloors() {
        var spec = Optional.of(Spec.DEFAULT);
        assertEquals(TofuHousePattern.generate(Spec.DEFAULT),
                HouseComposer.compose(new Draft(TofuHousePattern.ID, List.of(), spec), id -> fail("Unexpected lookup: " + id)));
        var swaps = List.of(new Selection("floor_4", Identifier.parse("custom:floor")));
        assertThrows(IllegalArgumentException.class, () -> HouseComposer.compose(
                new Draft(TofuHousePattern.ID, swaps, spec), id -> fail("Unexpected lookup: " + id)));
    }

    @Test
    void allBundledRoofWallAndWindowDonorsKeepTheEnvelopeClosed() {
        var byId = SampleRegistry.loadBuiltIns().builtIns().stream().collect(Collectors.toMap(BuildingSample::id, s -> s));
        for (var spec : List.of(Spec.DEFAULT, new Spec(5, 9, 3, 1), new Spec(13, 12, 5, 2))) {
            var base = TofuHousePattern.generate(spec);
            assertEnvelope(base, spec, spec + " default");
            var parts = HouseComposer.parts(base).stream().filter(part -> !part.startsWith("floor_")).toList();
            for (var donor : byId.values()) {
                for (var part : parts) {
                    if (HouseComposer.donorCategory(part) == donor.category()) {
                        var draft = new Draft(base.id(), List.of(new Selection(part, donor.id())), Optional.of(spec));
                        assertEnvelope(HouseComposer.compose(draft, byId::get), spec, spec + " " + part + " " + donor.id());
                    }
                }
            }
        }
    }

    @Test
    void everyBundledRoofCoversTheOutsideOfTheWallTopCorners() {
        var roofs = SampleRegistry.loadBuiltIns().builtIns().stream()
                .filter(sample -> sample.category() == Category.ROOF).toList();
        for (var spec : List.of(Spec.DEFAULT, new Spec(5, 9, 3, 1), new Spec(13, 12, 5, 2),
                new Spec(17, 17, 6, 3), new Spec(17, 5, 4, 1))) {
            assertEaveCoverage(TofuHousePattern.generate(spec), spec, "default", true);
            for (var donor : roofs) {
                boolean levelCorners = switch (donor.id().getPath()) {
                    case "shallow_shed_roof", "market_lean_to_roof" -> false;
                    default -> true;
                };
                assertEaveCoverage(withRoof(spec, donor), spec, donor.id().toString(), levelCorners);
            }
        }
    }

    private static void assertEaveCoverage(BuildingSample sample, Spec spec, String roofName, boolean levelCorners) {
        int eave = spec.eaveY() + 1;
        var roof = sample.cells().stream().filter(cell -> !cell.state().isAir()
                        && HouseComposer.isRoofCell(cell))
                .map(Cell::offset).collect(Collectors.toSet());
        var projected = roof.stream().filter(pos -> pos.getY() >= eave)
                .map(pos -> pos.atY(eave)).collect(Collectors.toSet());
        for (int x = -1; x <= spec.width(); x++) {
            for (int z = -1; z <= spec.depth(); z++) {
                int fromX = Math.min(x + 1, spec.width() - x);
                int fromZ = Math.min(z + 1, spec.depth() - z);
                var pos = new BlockPos(x, eave, z);
                if (fromX == 0 || fromZ == 0) {
                    assertTrue(projected.contains(pos), roofName + " " + spec + " missing overhang at " + pos);
                    if (levelCorners && fromX + fromZ <= 1) {
                        assertTrue(roof.contains(pos), roofName + " " + spec + " exposed corner at " + pos);
                    }
                } else if (fromX == 1 || fromZ == 1) {
                    assertTrue(roof.contains(pos), roofName + " " + spec + " open wall-top at " + pos);
                }
            }
        }
    }

    @Test
    void mixedRoofAndFenceEaveTrimKeepSolidBackingAtTheWallTop() {
        var spec = Spec.DEFAULT;
        var donor = bundledRoof("octagonal_conical_cap");
        var normal = withRoof(spec, donor);
        var materials = "@roof=deepslate_tile_stairs @trim=oak_fence";
        var donorRules = ReplacementParser.parse(materials, donor, null);
        var compositionRules = ReplacementParser.parse(materials, normal, null);
        for (var sample : List.of(
                withRoof(spec, HouseComposer.bake(donor, donor.id(), donorRules)),
                HouseComposer.bake(normal, normal.id(), compositionRules))) {
            var roofStates = sample.cells().stream().filter(HouseComposer::isRoofCell)
                    .collect(Collectors.toMap(Cell::offset, Cell::state));
            assertTrue(cells(sample, "roof").stream().anyMatch(cell -> cell.role().equals("roof")
                    && cell.state().is(Blocks.DEEPSLATE_TILE_STAIRS)));
            int eave = spec.eaveY() + 1;
            for (int x = 0; x < spec.width(); x++) {
                for (int z = 0; z < spec.depth(); z++) {
                    if (x == 0 || x == spec.width() - 1 || z == 0 || z == spec.depth() - 1) {
                        var pos = new BlockPos(x, eave, z);
                        assertTrue(roofStates.get(pos).isSolidRender(), "non-solid wall backing at " + pos);
                    }
                }
            }
            for (int x : List.of(0, spec.width() - 1)) {
                for (int z : List.of(0, spec.depth() - 1)) {
                    var corner = new BlockPos(x, eave, z);
                    assertTrue(roofStates.get(corner.offset(x == 0 ? -1 : 1, 0, z == 0 ? -1 : 1))
                            .is(Blocks.OAK_FENCE), "missing fence eave at " + corner);
                }
            }
        }
    }

    @Test
    void bundledShedRoofsHaveAnUnbrokenPitchAndFramedWalls() {
        var shallow = bundledRoof("shallow_shed_roof");
        var leanTo = bundledRoof("market_lean_to_roof");
        for (var spec : List.of(Spec.DEFAULT, new Spec(5, 9, 3, 1), new Spec(13, 12, 5, 2),
                new Spec(17, 17, 6, 3), new Spec(17, 5, 4, 1))) {
            assertSinglePitch(withRoof(spec, shallow), spec, true, Blocks.DARK_OAK_STAIRS, Blocks.DEEPSLATE_TILE_SLAB);
            assertSinglePitch(withRoof(spec, leanTo), spec, false, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_SLAB);
        }
    }

    private static void assertSinglePitch(BuildingSample sample, Spec spec, boolean highAtMin, Block stairs, Block slab) {
        boolean acrossX = spec.width() <= spec.depth();
        int across = Math.min(spec.width(), spec.depth());
        int along = Math.max(spec.width(), spec.depth());
        int eave = spec.eaveY() + 1;
        var upslope = acrossX ? Direction.EAST : Direction.SOUTH;
        if (highAtMin) {
            upslope = upslope.getOpposite();
        }
        var roof = sample.cells().stream().filter(HouseComposer::isRoofCell).toList();
        var byPos = roof.stream().collect(Collectors.toMap(Cell::offset, Cell::state));
        int previousY = eave;
        int previousSurface = 2 * eave + 1;
        int plaster = 0;
        int timber = 0;
        for (int step = 0; step <= across + 1; step++) {
            int cross = highAtMin ? across - step : step - 1;
            var first = acrossX ? topAt(roof, cross, -1) : topAt(roof, -1, cross);
            var skin = first.state();
            int y = first.offset().getY();
            assertTrue(y >= previousY && y <= previousY + 1, "non-monotonic roof at course " + cross);
            boolean pitched = skin.is(stairs);
            assertTrue(pitched || skin.is(slab), "unexpected roof surface at " + first.offset());
            if (pitched) {
                assertEquals(upslope, skin.getValue(BlockStateProperties.HORIZONTAL_FACING));
                assertEquals(Half.BOTTOM, skin.getValue(BlockStateProperties.HALF));
            } else {
                assertNotEquals(SlabType.TOP, skin.getValue(BlockStateProperties.SLAB_TYPE));
            }
            boolean fullSlab = !pitched && skin.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE;
            int lowSurface = 2 * y + (fullSlab ? 2 : 1);
            assertTrue(lowSurface >= previousSurface && lowSurface <= previousSurface + 1,
                    "stepped roof surface at " + first.offset());
            previousSurface = 2 * y + (pitched || fullSlab ? 2 : 1);
            previousY = y;

            for (int line = -1; line <= along; line++) {
                var top = acrossX ? topAt(roof, cross, line) : topAt(roof, line, cross);
                assertEquals(y, top.offset().getY(), "notch at " + top.offset());
                assertEquals(skin, top.state(), "different skin in the same course at " + top.offset());
                boolean overhang = line < 0 || line == along || cross < 0 || cross == across;
                if (overhang) {
                    if (!fullSlab && y > eave) {
                        var soffit = byPos.get(top.offset().below());
                        assertTrue(soffit.is(slab) && soffit.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.TOP);
                    }
                    assertFalse(byPos.containsKey(top.offset().below(2)), "bulky overhang at " + top.offset());
                } else if (line == 0 || line == along - 1 || cross == 0 || cross == across - 1) {
                    for (int fill = eave; fill < y; fill++) {
                        var pos = top.offset().atY(fill);
                        var wall = byPos.get(pos);
                        assertTrue(wall != null && wall.isSolidRender(), "open shed wall at " + pos);
                        assertTrue(wall.is(Blocks.CALCITE) || wall.is(Blocks.STRIPPED_SPRUCE_LOG), "unexpected wall at " + pos);
                        if (cross == (highAtMin ? 0 : across - 1)) {
                            plaster += wall.is(Blocks.CALCITE) ? 1 : 0;
                            timber += wall.is(Blocks.STRIPPED_SPRUCE_LOG) ? 1 : 0;
                        }
                    }
                }
            }
        }
        assertTrue(previousY > eave);
        assertTrue(plaster > 0 && timber > 0, "high shed wall should have plaster and timber");
    }

    @Test
    void defaultAndBrickGablesHaveMirroredStairsAndAnUnbrokenRidge() {
        var spec = Spec.DEFAULT;
        var base = TofuHousePattern.generate(spec);
        var brick = withRoof(spec, "brick_step_gable_roof");
        assertStraightGable(base, spec, Blocks.DEEPSLATE_TILE_STAIRS, Blocks.DEEPSLATE_TILE_SLAB, Blocks.CALCITE);
        assertStraightGable(brick, spec, Blocks.BRICK_STAIRS, Blocks.BRICK_SLAB, Blocks.BRICKS);
    }

    @Test
    void recapturingUnchangedBundledGablesKeepsTheirProceduralRoofs() {
        for (var name : List.of("brick_step_gable_roof", "gabled_dormer_roof")) {
            var donor = bundledRoof(name);
            var edit = SampleEditPlacement.beside(donor, new BlockPos(10, 60, 20), Direction.SOUTH);
            var states = donor.cells().stream().collect(Collectors.toMap(
                    cell -> cell.offset().offset(edit.origin()), Cell::state));
            var captured = SampleCapture.captureEdit(
                    pos -> states.getOrDefault(pos, Blocks.AIR.defaultBlockState()), donor, edit.origin(),
                    new Region(edit.from(), edit.to()));

            assertNotEquals(donor.cells(), captured.cells(), name);
            assertEquals(Set.copyOf(donor.cells()), Set.copyOf(captured.cells()), name);
            assertEquals(withRoof(Spec.DEFAULT, donor), withRoof(Spec.DEFAULT, captured), name);
        }
    }

    @Test
    void editedBundledRoofsKeepTheDonorBlocksAndCloseTheEnvelope() {
        var spec = Spec.DEFAULT;
        for (var name : List.of("brick_step_gable_roof", "gabled_dormer_roof", "shallow_shed_roof", "market_lean_to_roof")) {
            var donor = bundledRoof(name);
            var edited = new BuildingSample(donor.id(), donor.category(), donor.cells().stream()
                    .map(cell -> cell.role().equals("roof")
                            ? new Cell(cell.offset(), Blocks.GOLD_BLOCK.defaultBlockState(), cell.role(), cell.part())
                            : cell).toList());
            var sample = withRoof(spec, edited);
            assertTrue(cells(sample, "roof").stream().anyMatch(cell -> cell.state().is(Blocks.GOLD_BLOCK)));
            assertEnvelope(sample, spec, name);
        }
    }

    @Test
    void shedBeamsAndPostTopsMixWithTheFrameButNotWithRoofOrTrim() {
        for (var name : List.of("shallow_shed_roof", "market_lean_to_roof")) {
            var spec = Spec.DEFAULT;
            var composed = withRoof(spec, name);
            var wallTimber = composed.cells().stream().filter(cell -> cell.offset().getY() > spec.eaveY()
                    && cell.state().is(Blocks.STRIPPED_SPRUCE_LOG)).toList();
            assertTrue(wallTimber.stream().anyMatch(cell ->
                    cell.state().getValue(BlockStateProperties.AXIS) == Direction.Axis.Z), name);
            for (int z : List.of(0, spec.depth() - 1)) {
                int x = name.equals("shallow_shed_roof") ? 0 : spec.width() - 1;
                var cap = wallTimber.stream().filter(cell -> cell.offset().getX() == x && cell.offset().getZ() == z)
                        .max(java.util.Comparator.comparingInt(cell -> cell.offset().getY())).orElseThrow();
                assertEquals(Direction.Axis.Y, cap.state().getValue(BlockStateProperties.AXIS));
            }
            var rules = ReplacementParser.parse("@part/frame=stone_bricks*60,mossy_stone_bricks*40", composed, null);
            var mixed = HouseComposer.bake(composed, composed.id(), rules);
            var mixedStates = mixed.cells().stream().collect(Collectors.toMap(Cell::offset, Cell::state));
            for (var cell : wallTimber) {
                var state = mixedStates.get(cell.offset());
                assertTrue(state.is(Blocks.STONE_BRICKS) || state.is(Blocks.MOSSY_STONE_BRICKS),
                        name + " " + cell.offset());
            }
            var plaster = gableWalls(composed);
            assertFalse(plaster.isEmpty(), name);
            assertEquals(plaster, gableWalls(mixed));
            assertTrue(plaster.stream().allMatch(cell -> cell.state().is(Blocks.CALCITE)), name);

            var roofRules = ReplacementParser.parse("@roof=brick_stairs @trim=oak_fence", composed, null);
            var roofMixed = HouseComposer.bake(composed, composed.id(), roofRules);
            assertTrue(cells(roofMixed, "roof").stream().anyMatch(cell -> cell.state().is(Blocks.BRICK_STAIRS)));
            assertTrue(roofMixed.cells().stream().anyMatch(cell -> cell.state().is(Blocks.OAK_FENCE)));
            assertEquals(wallTimber, cells(roofMixed, "frame"));
            assertEquals(plaster, gableWalls(roofMixed));
        }
    }

    @Test
    void leanToRoofFrameCanBeMixedOnItsOwn() {
        var spec = Spec.DEFAULT;
        var composed = withRoof(spec, "market_lean_to_roof");
        var frames = cells(composed, "frame");
        assertFalse(frames.isEmpty());
        assertTrue(frames.stream().allMatch(cell -> cell.role().equals("frame")
                && cell.state().is(Blocks.STRIPPED_SPRUCE_LOG)));
        assertFalse(HouseComposer.parts(composed).contains("frame"));

        var rules = ReplacementParser.parse("@part/frame=stone_bricks*60,mossy_stone_bricks*40", composed, null);
        var baked = HouseComposer.bake(composed, Identifier.parse("custom:lean_to"), rules);
        assertEquals(frames.size(), cells(baked, "frame").size());
        assertTrue(cells(baked, "frame").stream().allMatch(cell -> cell.state().is(Blocks.STONE_BRICKS)
                || cell.state().is(Blocks.MOSSY_STONE_BRICKS)));
        assertEquals(cells(composed, "roof"), cells(baked, "roof"));

        var replacement = donor(Category.ROOF, Blocks.DEEPSLATE_TILES);
        var swapped = HouseComposer.compose(new Draft(baked.id(), List.of(new Selection("roof", replacement.id()))),
                id -> id.equals(baked.id()) ? baked : replacement);
        assertTrue(cells(swapped, "frame").isEmpty());
    }

    @Test
    void dormerGableUsesTheHousePaletteAndAContinuousTileSkin() {
        var spec = Spec.DEFAULT;
        var sample = withRoof(spec, "gabled_dormer_roof");
        var roof = cells(sample, "roof");
        assertTrue(roof.stream().filter(cell -> cell.role().equals("roof"))
                .allMatch(cell -> cell.state().is(Blocks.DEEPSLATE_TILE_STAIRS)
                        || cell.state().is(Blocks.DEEPSLATE_TILE_SLAB)));
        assertTrue(roof.stream().anyMatch(cell -> cell.role().equals("window") && cell.state().is(Blocks.GLASS)));
        assertGableWalls(sample.cells().stream().filter(HouseComposer::isRoofCell).toList(),
                spec, Blocks.DEEPSLATE_TILE_STAIRS, Blocks.DEEPSLATE_TILE_SLAB, Blocks.DYED_TERRACOTTA.white());
    }

    @Test
    void wideDormerGableUsesExposedRoofMaterialsForShallowCourses() {
        var sample = withRoof(new Spec(17, 10, 4, 1), "gabled_dormer_roof");
        var roofMaterials = Set.of(Blocks.DEEPSLATE_TILE_STAIRS, Blocks.DEEPSLATE_TILE_SLAB,
                Blocks.DARK_OAK_STAIRS, Blocks.DARK_OAK_SLAB, Blocks.DARK_OAK_PLANKS);
        var roof = cells(sample, "roof");
        assertTrue(roof.stream().anyMatch(cell -> cell.role().equals("roof")
                && cell.state().hasProperty(BlockStateProperties.SLAB_TYPE)
                && cell.state().getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE));
        assertTrue(roof.stream().filter(cell -> cell.role().equals("roof") || cell.role().equals("backing"))
                .allMatch(cell -> roofMaterials.contains(cell.state().getBlock())));
        assertTrue(gableWalls(sample).stream().anyMatch(cell -> cell.state().is(Blocks.DYED_TERRACOTTA.white())));
    }

    private static BuildingSample withRoof(Spec spec, String name) {
        return withRoof(spec, bundledRoof(name));
    }

    @Test
    void wideHouseRoofsRiseAcrossTheSlopeAndSealTheWallTop() {
        var spec = new Spec(17, 10, 4, 1);
        for (var donor : List.of("aincrad_gable_roof", "gabled_dormer_roof", "roof_edge")) {
            var mixed = withRoof(spec, donor);
            assertEaveCoverage(mixed, spec, donor, true);
            assertEnvelope(mixed, spec, donor);
            var states = mixed.cells().stream().filter(HouseComposer::isRoofCell)
                    .collect(Collectors.toMap(Cell::offset, Cell::state));
            assertTrue(states.values().stream().anyMatch(state -> state.getBlock() instanceof StairBlock));
            for (var entry : states.entrySet()) {
                var state = entry.getValue();
                if (state.getBlock() instanceof StairBlock) {
                    var acrossSlope = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
                    var next = states.get(entry.getKey().relative(acrossSlope));
                    assertTrue(next == null || !(next.getBlock() instanceof StairBlock)
                            || next.getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis() != acrossSlope.getAxis(),
                            donor + " repeated stair at " + entry.getKey());
                }
            }
        }
    }

    @Test
    void wideSouthFacadeHasTwoRoomyWindowsAndContinuousCornerPosts() {
        var spec = new Spec(17, 10, 4, 2);
        var sample = TofuHousePattern.generate(spec);
        var states = sample.cells().stream().collect(Collectors.toMap(Cell::offset, Cell::state));
        for (int x : List.of(0, 16)) {
            for (int z : List.of(0, 9)) {
                for (int y = 1; y <= spec.eaveY(); y++) {
                    assertEquals(Direction.Axis.Y, states.get(new BlockPos(x, y, z)).getValue(BlockStateProperties.AXIS));
                }
            }
        }
        var groundFloor = cells(sample, "window_south").stream().filter(cell -> cell.offset().getY() < 4).toList();
        assertEquals(8, groundFloor.size());
        assertEquals(Set.of(4, 5, 11, 12), groundFloor.stream().map(cell -> cell.offset().getX()).collect(Collectors.toSet()));
        assertTrue(groundFloor.stream().allMatch(cell -> cell.state().is(Blocks.GLASS)));
    }

    private static List<Cell> gableWalls(BuildingSample sample) {
        return sample.cells().stream().filter(cell -> cell.role().equals(HouseComposer.GABLE_WALL_ROLE)).toList();
    }

    private static BuildingSample bundledRoof(String name) {
        return SampleRegistry.loadBuiltIns().findBuiltIn(Identifier.fromNamespaceAndPath("build_samples", name))
                .orElseThrow();
    }

    private static BuildingSample withRoof(Spec spec, BuildingSample donor) {
        return HouseComposer.compose(new Draft(TofuHousePattern.ID, List.of(new Selection("roof", donor.id())),
                Optional.of(spec)), ignored -> donor);
    }

    private static void assertStraightGable(BuildingSample sample, Spec spec, Block stairs, Block slab, Block wall) {
        var roof = cells(sample, "roof");
        int ridgeX = spec.width() / 2;
        for (int z = -1; z <= spec.depth(); z++) {
            int ridgeY = spec.eaveY() + 1 + ridgeX + 1;
            var ridge = topAt(roof, ridgeX, z);
            assertEquals(ridgeY, ridge.offset().getY());
            assertTrue(ridge.state().is(slab));
            for (int x = -1; x < ridgeX; x++) {
                var left = topAt(roof, x, z);
                var right = topAt(roof, spec.width() - 1 - x, z);
                assertEquals(spec.eaveY() + 2 + x, left.offset().getY());
                assertEquals(left.offset().getY(), right.offset().getY());
                assertTrue(left.state().is(stairs) && right.state().is(stairs));
                assertEquals(Direction.EAST, left.state().getValue(BlockStateProperties.HORIZONTAL_FACING));
                assertEquals(Direction.WEST, right.state().getValue(BlockStateProperties.HORIZONTAL_FACING));
            }
        }
        assertGableWalls(sample.cells().stream().filter(HouseComposer::isRoofCell).toList(), spec, stairs, slab, wall);
    }

    private static void assertGableWalls(List<Cell> roof, Spec spec, Block stairs, Block slab, Block wall) {
        var byPos = roof.stream().collect(Collectors.toMap(Cell::offset, Cell::state));
        for (int end : List.of(0, spec.depth() - 1)) {
            for (int x = 0; x < spec.width(); x++) {
                var top = topAt(roof, x, end);
                assertTrue(top.state().is(stairs) || top.state().is(slab));
                for (int y = spec.eaveY() + 1; y < top.offset().getY(); y++) {
                    var state = byPos.get(new BlockPos(x, y, end));
                    assertTrue(state.is(x == spec.width() / 2 ? Blocks.STRIPPED_SPRUCE_LOG : wall));
                }
            }
        }
    }

    private static Cell topAt(List<Cell> roof, int x, int z) {
        return roof.stream().filter(cell -> cell.offset().getX() == x && cell.offset().getZ() == z)
                .max(java.util.Comparator.comparingInt(cell -> cell.offset().getY())).orElseThrow();
    }

    private static void assertEnvelope(BuildingSample sample, Spec spec, String description) {
        var solid = sample.cells().stream().filter(cell -> !cell.state().isAir())
                .map(Cell::offset).collect(Collectors.toSet());
        int maxY = solid.stream().mapToInt(BlockPos::getY).max().orElseThrow() + 1;
        var exterior = flood(new BlockPos(-1, maxY, -1), pos -> pos.getX() >= -2 && pos.getX() <= spec.width() + 2
                && pos.getZ() >= -2 && pos.getZ() <= spec.depth() + 3 && pos.getY() >= -1 && pos.getY() <= maxY
                && !solid.contains(pos));
        for (int x = 1; x < spec.width() - 1; x++) {
            for (int z = 1; z < spec.depth() - 1; z++) {
                assertFalse(exterior.contains(new BlockPos(x, spec.eaveY() - 1, z)), description);
                assertFalse(exterior.contains(new BlockPos(x, 1, z)), description);
            }
        }
        var anchored = flood(BlockPos.ZERO, solid::contains);
        for (var cell : sample.cells()) {
            if (HouseComposer.isRoofCell(cell)) {
                assertTrue(anchored.contains(cell.offset()), () -> description + " floating cell at " + cell.offset());
            }
        }
    }

    private static Set<BlockPos> flood(BlockPos start, java.util.function.Predicate<BlockPos> valid) {
        var visited = new HashSet<BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        visited.add(start);
        queue.add(start);
        while (!queue.isEmpty()) {
            var pos = queue.remove();
            for (var direction : Direction.values()) {
                var next = pos.relative(direction);
                if (valid.test(next) && visited.add(next)) {
                    queue.add(next);
                }
            }
        }
        return visited;
    }

    private static List<Cell> cells(BuildingSample sample, String part) {
        return sample.cells().stream().filter(cell -> cell.part().equals(part)).toList();
    }

    private static BuildingSample donor(Category category, Block block) {
        return new BuildingSample(Identifier.parse("custom:" + category.getSerializedName()), category,
                List.of(new Cell(BlockPos.ZERO, block.defaultBlockState(), category.defaultRole())));
    }

    private static void assertFittedPart(BuildingSample base, BuildingSample composed, String part, Block block) {
        var fitted = cells(composed, part);
        assertEquals(cells(base, part).stream().map(Cell::offset).collect(Collectors.toSet()),
                fitted.stream().map(Cell::offset).collect(Collectors.toSet()));
        assertTrue(fitted.stream().allMatch(cell -> cell.state().is(block)));
    }
}

package dev.buildsamples.placement;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.JsonOps;
import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.api.BuildingSample.Cell;
import dev.buildsamples.placement.HouseComposer.Draft;
import dev.buildsamples.placement.HouseComposer.Selection;
import dev.buildsamples.placement.RoofDetails.Alignment;
import dev.buildsamples.placement.RoofDetails.ChimneyStyle;
import dev.buildsamples.placement.RoofDetails.DormerPosition;
import dev.buildsamples.placement.RoofDetails.DormerStyle;
import dev.buildsamples.placement.RoofDetails.Face;
import dev.buildsamples.placement.TofuHousePattern.Spec;
import dev.buildsamples.registry.SampleRegistry;
import dev.buildsamples.swap.ReplacementParser;
import java.util.ArrayList;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class HouseComposerTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void fitsRoofAndRotatesOnlySelectedFace() {
        var base = new BuildingSample(id("house"), Category.OTHER, List.of(
                new Cell(new BlockPos(0, 2, 0), Blocks.OAK_PLANKS.defaultBlockState(), "roof", "roof"),
                new Cell(new BlockPos(2, 2, 2), Blocks.OAK_PLANKS.defaultBlockState(), "roof", "roof"),
                new Cell(new BlockPos(2, 1, 1), Blocks.BRICKS.defaultBlockState(), "wall", "wall_east"),
                new Cell(new BlockPos(0, 1, 1), Blocks.BRICKS.defaultBlockState(), "wall", "wall_west"),
                new Cell(BlockPos.ZERO, Blocks.OAK_PLANKS.defaultBlockState(), "floor", "floor_0")));
        var roof = new BuildingSample(id("roof"), Category.ROOF,
                List.of(new Cell(new BlockPos(4, 6, 8), Blocks.STONE_BRICKS.defaultBlockState(), "roof")));
        var wall = new BuildingSample(id("wall"), Category.WALL,
                List.of(new Cell(BlockPos.ZERO, Blocks.STONE_BRICK_STAIRS.defaultBlockState()
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH), "wall")));
        var samples = Map.of(base.id(), base, roof.id(), roof, wall.id(), wall);
        var swaps = List.of(new Selection("wall_east", wall.id()), new Selection("roof", roof.id()));
        var combined = HouseComposer.compose(new Draft(base.id(), swaps), samples::get);
        assertDoesNotThrow(() -> BuildEdits.checkSampleVolume(combined, 27));
        assertThrows(IllegalArgumentException.class, () -> BuildEdits.checkSampleVolume(combined, 26));
        assertEquals(combined, HouseComposer.compose(new Draft(base.id(), swaps.reversed()), samples::get));
        assertEquals(9, combined.cells().stream().filter(cell -> cell.part().equals("roof")).count());
        assertTrue(combined.cells().stream().filter(cell -> cell.part().equals("roof"))
                .allMatch(cell -> cell.offset().getY() == 2 && cell.state().is(Blocks.STONE_BRICKS)));
        assertTrue(combined.cells().contains(base.cells().get(3)));
        assertTrue(combined.cells().contains(base.cells().get(4)));
        var east = combined.cells().stream().filter(cell -> cell.part().equals("wall_east")).findFirst().orElseThrow();
        assertEquals(base.cells().get(2).offset(), east.offset());
        assertSame(Direction.EAST, east.state().getValue(BlockStateProperties.HORIZONTAL_FACING));
        assertThrows(IllegalArgumentException.class,
                () -> HouseComposer.compose(new Draft(base.id(), List.of(new Selection("roof", wall.id()))), samples::get));
    }

    @Test
    void bargeboardRoofMeetsTheClockTowerWalls() {
        var registry = SampleRegistry.loadBuiltIns();
        var base = Identifier.parse("build_samples:brick_clock_tower");
        var donor = Identifier.parse("build_samples:bargeboard_gable_roof");
        var mixed = HouseComposer.compose(new Draft(base, List.of(new Selection("roof", donor))),
                id -> registry.findBuiltIn(id).orElseThrow());
        var roof = mixed.cells().stream().filter(HouseComposer::isRoofCell)
                .collect(Collectors.toMap(Cell::offset, Cell::state));
        for (int x = 0; x <= 6; x++) {
            for (int z = 0; z <= 6; z++) {
                if (x == 0 || x == 6 || z == 0 || z == 6) {
                    int y = 12;
                    while (roof.containsKey(new BlockPos(x, y, z))) {
                        y++;
                    }
                    assertTrue(y > 12, "floating roof at " + x + "," + z);
                    var gap = new BlockPos(x, y, z);
                    assertFalse(roof.keySet().stream().anyMatch(p ->
                            p.getX() == gap.getX() && p.getZ() == gap.getZ() && p.getY() > gap.getY()));
                }
            }
        }
        assertTrue(roof.values().stream().anyMatch(state -> state.is(Blocks.DEEPSLATE_TILE_STAIRS)));
        assertTrue(mixed.cells().stream().anyMatch(cell -> cell.role().equals("trim")
                && cell.offset().getY() >= 12 && cell.state().is(Blocks.DARK_OAK_SLAB) && cell.state().isSolidRender()));
    }

    @Test
    void aWallDonorReachesTheEastGableOfEitherRoof() {
        var registry = SampleRegistry.loadBuiltIns();
        var spec = Optional.of(new Spec(17, 10, 4, 1));
        var wall = new Selection("wall_east", Identifier.parse("build_samples:dark_elf_fortress_wall"));
        var roof = new Selection("roof", Identifier.parse("build_samples:aincrad_gable_roof"));
        for (var selections : List.of(List.<Selection>of(), List.of(roof))) {
            var original = HouseComposer.compose(new Draft(TofuHousePattern.ID, selections, spec),
                    id -> registry.findBuiltIn(id).orElseThrow());
            var swapped = new ArrayList<>(selections);
            swapped.add(wall);
            var mixed = HouseComposer.compose(new Draft(TofuHousePattern.ID, swapped, spec),
                    id -> registry.findBuiltIn(id).orElseThrow());
            var originalGable = partCells(original, "wall_east").stream().filter(HouseComposer::isRoofCell).toList();
            var fitted = partCells(mixed, "wall_east").stream().filter(HouseComposer::isRoofCell).toList();
            assertFalse(originalGable.isEmpty());
            assertEquals(originalGable.stream().map(Cell::offset).collect(Collectors.toSet()),
                    fitted.stream().map(Cell::offset).collect(Collectors.toSet()));
            assertTrue(fitted.stream().anyMatch(cell -> cell.state().is(Blocks.DEEPSLATE_TILES)
                    || cell.state().is(Blocks.POLISHED_BLACKSTONE_BRICKS)));
            assertFalse(fitted.stream().anyMatch(originalGable::contains));
            assertEquals(partCells(original, "wall_west"), partCells(mixed, "wall_west"));
        }
    }

    @Test
    void guildhallMullionsDoNotFillSouthOpeningsAndSolidBackingIsCleared() {
        var registry = SampleRegistry.loadBuiltIns();
        var donor = Identifier.parse("build_samples:guildhall_mullion_window");
        var selection = new Selection("window_south", donor);
        var draft = new Draft(TofuHousePattern.ID, List.of(selection), Optional.of(new Spec(17, 10, 4, 1)));
        var mixed = HouseComposer.compose(draft, id -> registry.findBuiltIn(id).orElseThrow());
        var windows = partCells(mixed, "window_south");
        assertEquals(8, windows.size());
        assertTrue(windows.stream().allMatch(cell -> cell.state().is(Blocks.GLASS_PANE)));

        var opening = new BlockPos(0, 1, 4);
        var backing = opening.north();
        var oppositeWall = opening.north(2);
        var template = new BuildingSample(id("backed_window"), Category.OTHER, List.of(
                new Cell(opening, Blocks.GLASS.defaultBlockState(), "window", "window_south"),
                new Cell(backing, Blocks.STONE_BRICKS.defaultBlockState(), "wall", "wall_south"),
                new Cell(oppositeWall, Blocks.BRICKS.defaultBlockState(), "wall", "wall_north")));
        var result = HouseComposer.compose(new Draft(template.id(), List.of(selection)),
                id -> id.equals(template.id()) ? template : registry.findBuiltIn(id).orElseThrow());
        assertTrue(partCells(result, "window_south").getFirst().state().is(Blocks.GLASS_PANE));
        assertTrue(result.cells().stream().anyMatch(cell -> cell.offset().equals(backing) && cell.state().isAir()));
        assertTrue(result.cells().contains(template.cells().getLast()));
    }

    @Test
    void emptyRoofDonorCannotEraseTheHouseRoof() {
        var donor = new BuildingSample(id("air_roof"), Category.ROOF,
                List.of(new Cell(BlockPos.ZERO, Blocks.AIR.defaultBlockState(), "roof")));
        assertThrows(IllegalArgumentException.class, () -> HouseComposer.compose(
                new Draft(TofuHousePattern.ID, List.of(new Selection("roof", donor.id())), Optional.of(Spec.DEFAULT)),
                id -> donor));
    }

    @Test
    void aFittedFacadePostIsVerticalAfterRotation() {
        var base = new BuildingSample(id("house"), Category.OTHER, List.of(
                new Cell(BlockPos.ZERO, Blocks.CALCITE.defaultBlockState(), "wall", "wall_east")));
        var donor = new BuildingSample(id("post_wall"), Category.WALL, List.of(
                new Cell(BlockPos.ZERO, Blocks.SPRUCE_LOG.defaultBlockState()
                        .setValue(BlockStateProperties.AXIS, Direction.Axis.X), "post")));
        var result = HouseComposer.compose(new Draft(base.id(), List.of(new Selection("wall_east", donor.id()))),
                id -> id.equals(base.id()) ? base : donor);
        assertEquals(Direction.Axis.Y, result.cells().getFirst().state().getValue(BlockStateProperties.AXIS));
    }

    @Test
    void steepAFrameHasMirroredSoffitAndNoStoneBrickProtrusions() {
        var sample = SampleRegistry.loadBuiltIns().findBuiltIn(Identifier.parse("build_samples:steep_a_frame_roof"))
                .orElseThrow();
        var states = sample.cells().stream().collect(Collectors.toMap(Cell::offset, Cell::state));
        assertEquals(Direction.WEST, states.get(new BlockPos(2, 3, 0)).getValue(BlockStateProperties.HORIZONTAL_FACING));
        assertEquals(Direction.EAST, states.get(new BlockPos(6, 3, 0)).getValue(BlockStateProperties.HORIZONTAL_FACING));
        assertFalse(states.values().stream().anyMatch(state -> state.is(Blocks.STONE_BRICKS)));
    }

    @Test
    void bundledHouseCanReplaceFloorAndWindowAndSaveMixedStates() {
        var registry = SampleRegistry.loadBuiltIns();
        var byId = registry.builtIns().stream().collect(java.util.stream.Collectors.toMap(BuildingSample::id, s -> s));
        var base = byId.get(Identifier.parse("build_samples:dormer_hearth_cottage"));
        assertTrue(HouseComposer.parts(base).containsAll(List.of("roof", "wall_north", "floor_0", "window_east")));
        var draft = new Draft(base.id(), List.of(
                new Selection("floor_0", Identifier.parse("build_samples:tavern_checker_floor")),
                new Selection("window_east", Identifier.parse("build_samples:projecting_bay_window"))));
        var combined = HouseComposer.compose(draft, byId::get);
        assertFalse(combined.cells().stream().filter(cell -> cell.part().equals("floor_0")).toList()
                .equals(base.cells().stream().filter(cell -> cell.part().equals("floor_0")).toList()));
        assertTrue(combined.cells().stream().anyMatch(cell -> cell.part().equals("window_east")));
        var mix = ReplacementParser.parse("@part/floor_0=stone_bricks*60,mossy_stone_bricks*40", combined, null);
        var saved = HouseComposer.bake(combined, id("saved"), mix);
        assertEquals(id("saved"), saved.id());
        assertTrue(saved.cells().stream().filter(cell -> cell.part().equals("floor_0"))
                .allMatch(cell -> cell.state().is(Blocks.STONE_BRICKS) || cell.state().is(Blocks.MOSSY_STONE_BRICKS)));
        var serialized = BuildingSample.CODEC.encodeStart(JsonOps.INSTANCE, saved).getOrThrow();
        assertEquals(saved, BuildingSample.CODEC.parse(JsonOps.INSTANCE, serialized).getOrThrow());
    }

    @Test
    void replacingTheCottageEastWindowsKeepsGlassInBothOpenings() {
        var byId = SampleRegistry.loadBuiltIns().builtIns().stream()
                .collect(java.util.stream.Collectors.toMap(BuildingSample::id, s -> s));
        var base = byId.get(Identifier.parse("build_samples:dormer_hearth_cottage"));
        var donor = Identifier.parse("build_samples:framed_window");
        var mixed = HouseComposer.compose(new Draft(base.id(), List.of(new Selection("window_east", donor))), byId::get);
        var glass = mixed.cells().stream().filter(cell -> cell.part().equals("window_east")
                && cell.state().is(Blocks.GLASS)).map(Cell::offset).collect(Collectors.toSet());
        assertEquals(Set.of(new BlockPos(11, 2, 3), new BlockPos(11, 3, 3),
                new BlockPos(11, 2, 7), new BlockPos(11, 3, 7)), glass);
    }

    @Test
    void replacingTheCottageEastWindowsFlattensTheBayOntoTheWallPlane() {
        var byId = SampleRegistry.loadBuiltIns().builtIns().stream()
                .collect(Collectors.toMap(BuildingSample::id, s -> s));
        var base = byId.get(Identifier.parse("build_samples:dormer_hearth_cottage"));
        var donor = Identifier.parse("build_samples:projecting_bay_window");
        var mixed = HouseComposer.compose(new Draft(base.id(), List.of(new Selection("window_east", donor))), byId::get);
        assertFlatBayGlazing(mixed, "window_east", Set.of(new BlockPos(11, 2, 3), new BlockPos(11, 3, 3),
                new BlockPos(11, 2, 7), new BlockPos(11, 3, 7)));
    }

    @Test
    void replacingTheBayWindowRoofPreservesItsLowerTrim() {
        var byId = SampleRegistry.loadBuiltIns().builtIns().stream()
                .collect(Collectors.toMap(BuildingSample::id, s -> s));
        var base = byId.get(Identifier.parse("build_samples:projecting_bay_window"));
        var donor = Identifier.parse("build_samples:aincrad_gable_roof");
        var mixed = HouseComposer.compose(new Draft(base.id(), List.of(new Selection("roof", donor))), byId::get);
        var trim = base.cells().stream().filter(cell -> cell.role().equals("trim") && cell.offset().getY() == 0).toList();
        assertEquals(15, trim.size());
        assertTrue(mixed.cells().containsAll(trim));
        assertEquals(5, mixed.cells().stream().filter(cell -> cell.part().equals("roof"))
                .mapToInt(cell -> cell.offset().getY()).min().orElseThrow());
    }

    @Test
    void replacingTheWorkshopNorthWindowsLeavesTheDoorFrontUntouched() {
        var byId = SampleRegistry.loadBuiltIns().builtIns().stream()
                .collect(Collectors.toMap(BuildingSample::id, s -> s));
        var base = byId.get(Identifier.parse("build_samples:hip_roof_bay_workshop"));
        var donor = Identifier.parse("build_samples:projecting_bay_window");
        var mixed = HouseComposer.compose(new Draft(base.id(), List.of(new Selection("window_north", donor))), byId::get);
        var doorFront = Set.of(new BlockPos(7, 1, 2), new BlockPos(7, 2, 2));
        assertEquals(2, base.cells().stream().filter(cell -> doorFront.contains(cell.offset())
                && cell.state().is(Blocks.SPRUCE_DOOR)).count());
        assertEquals(base.cells().stream().filter(cell -> doorFront.contains(cell.offset())).toList(),
                mixed.cells().stream().filter(cell -> doorFront.contains(cell.offset())).toList());
        var openings = base.cells().stream().filter(cell -> cell.part().equals("window_north"))
                .map(Cell::offset).collect(Collectors.toSet());
        assertFalse(openings.isEmpty());
        assertFlatBayGlazing(mixed, "window_north", openings);
    }

    private static void assertFlatBayGlazing(BuildingSample mixed, String part, Set<BlockPos> openings) {
        var windows = mixed.cells().stream().filter(cell -> cell.part().equals(part)).toList();
        assertEquals(openings, windows.stream().map(Cell::offset).collect(Collectors.toSet()));
        assertTrue(windows.stream().allMatch(cell -> cell.state().is(Blocks.GLASS_PANE)));
    }

    @Test
    void deepWindowDonorPrefersGlassToMoreNumerousWindowRoleFrameBlocks() {
        var opening = new BlockPos(4, 2, 0);
        var base = new BuildingSample(id("house"), Category.OTHER, List.of(
                new Cell(opening, Blocks.GLASS.defaultBlockState(), "window", "window_north")));
        var frame = List.of(
                new Cell(new BlockPos(0, 0, 1), Blocks.OAK_PLANKS.defaultBlockState(), "window"),
                new Cell(new BlockPos(1, 0, 1), Blocks.OAK_PLANKS.defaultBlockState(), "window"),
                new Cell(new BlockPos(2, 0, 1), Blocks.OAK_PLANKS.defaultBlockState(), "window"));
        for (var glass : List.of(Blocks.GLASS, Blocks.GLASS_PANE, Blocks.STAINED_GLASS.blue(),
                Blocks.STAINED_GLASS_PANE.blue(), Blocks.TINTED_GLASS)) {
            var donor = new BuildingSample(id("deep_window"), Category.WINDOW, List.of(
                    new Cell(new BlockPos(1, 0, 0), glass.defaultBlockState(), "window"),
                    frame.get(0), frame.get(1), frame.get(2)));
            var samples = Map.of(base.id(), base, donor.id(), donor);
            var composed = HouseComposer.compose(
                    new Draft(base.id(), List.of(new Selection("window_north", donor.id()))), samples::get);
            assertEquals(List.of(new Cell(opening, glass.defaultBlockState(), "window", "window_north")),
                    composed.cells());
        }
    }

    @Test
    void glasslessWindowDonorUsesTheLayerWithTheMostBlocks() {
        var opening = new BlockPos(4, 2, 0);
        var base = new BuildingSample(id("house"), Category.OTHER, List.of(
                new Cell(opening, Blocks.GLASS.defaultBlockState(), "window", "window_north")));
        var donor = new BuildingSample(id("deep_window"), Category.WINDOW, List.of(
                new Cell(new BlockPos(0, 0, 0), Blocks.OAK_PLANKS.defaultBlockState(), "frame"),
                new Cell(new BlockPos(1, 0, 0), Blocks.OAK_PLANKS.defaultBlockState(), "window"),
                new Cell(new BlockPos(2, 0, 0), Blocks.OAK_PLANKS.defaultBlockState(), "frame"),
                new Cell(new BlockPos(1, 0, 1), Blocks.STONE_BRICKS.defaultBlockState(), "window")));
        var samples = Map.of(base.id(), base, donor.id(), donor);
        var composed = HouseComposer.compose(
                new Draft(base.id(), List.of(new Selection("window_north", donor.id()))), samples::get);
        assertEquals(List.of(new Cell(opening, Blocks.OAK_PLANKS.defaultBlockState(), "window", "window_north")),
                composed.cells());
    }

    @Test
    void barredWindowDonorPrefersBarsToADenserFrameLayer() {
        var opening = new BlockPos(4, 2, 0);
        var base = new BuildingSample(id("house"), Category.OTHER, List.of(
                new Cell(opening, Blocks.GLASS.defaultBlockState(), "window", "window_north")));
        var donor = new BuildingSample(id("barred_window"), Category.WINDOW, List.of(
                new Cell(new BlockPos(0, 0, 0), Blocks.OAK_PLANKS.defaultBlockState(), "frame"),
                new Cell(new BlockPos(1, 0, 0), Blocks.OAK_PLANKS.defaultBlockState(), "frame"),
                new Cell(new BlockPos(2, 0, 0), Blocks.OAK_PLANKS.defaultBlockState(), "frame"),
                new Cell(new BlockPos(1, 0, 1), Blocks.IRON_BARS.defaultBlockState(), "window")));
        var samples = Map.of(base.id(), base, donor.id(), donor);
        var composed = HouseComposer.compose(
                new Draft(base.id(), List.of(new Selection("window_north", donor.id()))), samples::get);
        assertEquals(List.of(new Cell(opening, Blocks.IRON_BARS.defaultBlockState(), "window", "window_north")),
                composed.cells());
    }

    @Test
    void mixedWindowDonorFitsBothGlassAndBarsIntoTheOpening() {
        var glass = new Cell(new BlockPos(4, 2, 0), Blocks.GLASS.defaultBlockState(), "window", "window_north");
        var bars = new Cell(new BlockPos(5, 2, 0), Blocks.IRON_BARS.defaultBlockState(), "window", "window_north");
        var base = new BuildingSample(id("house"), Category.OTHER, List.of(glass,
                new Cell(bars.offset(), glass.state(), glass.role(), glass.part())));
        var donor = new BuildingSample(id("mixed_window"), Category.WINDOW, List.of(
                new Cell(BlockPos.ZERO, glass.state(), glass.role()),
                new Cell(new BlockPos(1, 0, 0), bars.state(), bars.role())));
        var samples = Map.of(base.id(), base, donor.id(), donor);
        var composed = HouseComposer.compose(
                new Draft(base.id(), List.of(new Selection("window_north", donor.id()))), samples::get);
        assertEquals(List.of(glass, bars), composed.cells());
    }

    @Test
    void swappingTheWorkshopEastWallKeepsTheNorthWallIntact() {
        var byId = SampleRegistry.loadBuiltIns().builtIns().stream()
                .collect(Collectors.toMap(BuildingSample::id, s -> s));
        var base = byId.get(Identifier.parse("build_samples:hip_roof_bay_workshop"));
        var donor = Identifier.parse("build_samples:stone_wall");
        var mixed = HouseComposer.compose(new Draft(base.id(), List.of(new Selection("wall_east", donor))), byId::get);
        var north = base.cells().stream().filter(cell -> cell.role().equals("wall")
                && cell.offset().getZ() == 2 && cell.offset().getX() == 8).toList();
        assertEquals(2, north.size());
        assertEquals(north, mixed.cells().stream().filter(cell -> cell.offset().getZ() == 2
                && cell.offset().getX() == 8 && cell.role().equals("wall")).toList());
        assertTrue(north.stream().allMatch(cell -> cell.part().equals("wall_north")));
        assertTrue(mixed.cells().stream().anyMatch(cell -> cell.part().equals("wall_east")
                && cell.offset().getX() == 9 && cell.state().is(Blocks.STONE_BRICKS)));
    }

    @Test
    void replacingTheCottageRoofPreservesTheChimneyAndItsCap() {
        var byId = SampleRegistry.loadBuiltIns().builtIns().stream()
                .collect(Collectors.toMap(BuildingSample::id, s -> s));
        var base = byId.get(Identifier.parse("build_samples:dormer_hearth_cottage"));
        var donor = Identifier.parse("build_samples:aincrad_gable_roof");
        var mixed = HouseComposer.compose(new Draft(base.id(), List.of(new Selection("roof", donor))), byId::get);
        var chimney = base.cells().stream().filter(cell -> {
            var pos = cell.offset();
            return pos.getY() >= 8 && cell.state().is(Blocks.BRICKS)
                    || pos.getY() == 12 && pos.getX() >= 7 && pos.getX() <= 11 && pos.getZ() >= 5 && pos.getZ() <= 7
                    && (cell.state().is(Blocks.POLISHED_ANDESITE) || cell.state().is(Blocks.POLISHED_ANDESITE_STAIRS));
        }).toList();
        assertEquals(72, chimney.size());
        assertEquals(72, chimney.stream().filter(mixed.cells()::contains).count());
        assertFalse(HouseComposer.parts(base).contains(HouseComposer.CHIMNEY_PART));
        assertFalse(mixed.cells().stream().filter(cell -> cell.part().equals("roof")).toList()
                .equals(base.cells().stream().filter(cell -> cell.part().equals("roof")).toList()));
    }

    @Test
    void swappingTheWorkshopRoofLeavesTheLowerBayAndWallFraming() {
        var byId = SampleRegistry.loadBuiltIns().builtIns().stream()
                .collect(java.util.stream.Collectors.toMap(BuildingSample::id, s -> s));
        var base = byId.get(Identifier.parse("build_samples:hip_roof_bay_workshop"));
        var donor = Identifier.parse("build_samples:aincrad_gable_roof");
        var mixed = HouseComposer.compose(new Draft(base.id(), List.of(new Selection("roof", donor))), byId::get);
        var baseLower = base.cells().stream().filter(cell -> cell.offset().getY() < 5).toList();
        assertTrue(mixed.cells().containsAll(baseLower));
        assertTrue(mixed.cells().stream().filter(cell -> cell.part().equals("roof")).count() > 0);
    }

    @Test
    void addsChimneyStylesAtSelectedRoofPositionsOnBothBases() {
        var workshop = SampleRegistry.loadBuiltIns().builtIns().stream()
                .filter(sample -> sample.id().getPath().equals("hip_roof_bay_workshop")).findFirst().orElseThrow();
        var tofu = TofuHousePattern.generate(TofuHousePattern.Spec.DEFAULT);
        for (var base : List.of(workshop, tofu)) {
            var spec = base == tofu ? Optional.of(TofuHousePattern.Spec.DEFAULT)
                    : Optional.<TofuHousePattern.Spec>empty();
            var original = HouseComposer.compose(new Draft(base.id(), List.of(), spec), id -> base);
            assertTrue(partCells(original, HouseComposer.CHIMNEY_PART).isEmpty());
            assertTrue(partCells(original, HouseComposer.ATTIC_WINDOW_PART).isEmpty());
            var westNorth = HouseComposer.compose(new Draft(base.id(), List.of(), spec, RoofDetails.NONE
                    .withChimney(ChimneyStyle.BRICK, Alignment.NEGATIVE, Alignment.NEGATIVE)), id -> base);
            var center = HouseComposer.compose(new Draft(base.id(), List.of(), spec, RoofDetails.NONE
                    .withChimney(ChimneyStyle.STONE_BRICK, Alignment.CENTER, Alignment.CENTER)), id -> base);
            var eastSouth = HouseComposer.compose(new Draft(base.id(), List.of(), spec, RoofDetails.NONE
                    .withChimney(ChimneyStyle.TWIN_FLUE, Alignment.POSITIVE, Alignment.POSITIVE)), id -> base);
            var westCells = partCells(westNorth, HouseComposer.CHIMNEY_PART);
            var centerCells = partCells(center, HouseComposer.CHIMNEY_PART);
            var eastCells = partCells(eastSouth, HouseComposer.CHIMNEY_PART);
            assertTrue(westCells.stream().anyMatch(cell -> cell.state().is(Blocks.BRICKS)));
            assertTrue(centerCells.stream().anyMatch(cell -> cell.state().is(Blocks.STONE_BRICKS)));
            assertEquals(2, eastCells.stream().filter(cell -> cell.role().equals("trim")).count());
            var west = westCells.getFirst().offset();
            var east = eastCells.getFirst().offset();
            assertTrue(west.getX() < east.getX());
            assertTrue(west.getZ() < east.getZ());
            assertOnRoof(original, westNorth, westCells);
            assertOnRoof(original, center, centerCells);
            assertOnRoof(original, eastSouth, eastCells);
        }
    }

    @Test
    void atticWindowsFollowFaceStyleAndPositionAndDoubleWhenThereIsRoom() {
        var spec = new TofuHousePattern.Spec(9, 11, 5, 2);
        var base = TofuHousePattern.generate(spec);
        var left = dormer(spec, DormerStyle.GABLED, Face.NORTH, DormerPosition.LEFT);
        var right = dormer(spec, DormerStyle.GABLED, Face.NORTH, DormerPosition.RIGHT);
        var leftWindow = glazing(left).getFirst().offset();
        var rightWindow = glazing(right).getFirst().offset();
        assertTrue(leftWindow.getX() > rightWindow.getX());
        assertEquals(1, leftWindow.getZ());
        assertEquals(leftWindow.getZ(), rightWindow.getZ());
        assertTrue(partCells(left, HouseComposer.ATTIC_WINDOW_PART).stream().anyMatch(cell ->
                cell.state().is(Blocks.SPRUCE_SLAB) && cell.offset().getY() == leftWindow.getY() + 2));

        var expectedFacing = Map.of(Face.NORTH, Direction.SOUTH, Face.EAST, Direction.WEST,
                Face.SOUTH, Direction.NORTH, Face.WEST, Direction.EAST);
        var expectedFront = Map.of(Face.NORTH, 1, Face.EAST, spec.width() - 2,
                Face.SOUTH, spec.depth() - 2, Face.WEST, 1);
        for (var face : Face.values()) {
            var doubled = dormer(spec, DormerStyle.SHED, face, DormerPosition.DOUBLE);
            var windows = glazing(doubled);
            assertEquals(2, windows.size());
            assertTrue(windows.stream().allMatch(cell -> {
                var pos = cell.offset();
                int front = face == Face.NORTH || face == Face.SOUTH ? pos.getZ() : pos.getX();
                return front == expectedFront.get(face);
            }));
            var details = partCells(doubled, HouseComposer.ATTIC_WINDOW_PART);
            assertTrue(details.stream().filter(cell -> cell.state().is(Blocks.SPRUCE_STAIRS)).allMatch(cell ->
                    cell.state().getValue(BlockStateProperties.HORIZONTAL_FACING) == expectedFacing.get(face)));
            assertOnRoof(base, doubled, details);
            assertFalse(HouseComposer.parts(doubled).contains(HouseComposer.ATTIC_WINDOW_PART));
            assertTrue(HouseComposer.bake(doubled, id("saved_dormer"), List.of()).cells().containsAll(details));
        }
    }

    @Test
    void seatsDormerOnBuiltInRoofAfterDonorSwap() {
        var byId = SampleRegistry.loadBuiltIns().builtIns().stream()
                .collect(Collectors.toMap(BuildingSample::id, sample -> sample));
        var base = Identifier.parse("build_samples:hip_roof_bay_workshop");
        var selections = List.of(new Selection("roof", Identifier.parse("build_samples:aincrad_gable_roof")));
        var swapped = HouseComposer.compose(new Draft(base, selections), byId::get);
        var details = RoofDetails.NONE.withDormer(DormerStyle.GABLED, Face.SOUTH, DormerPosition.CENTER);
        var composed = HouseComposer.compose(new Draft(base, selections, Optional.empty(), details), byId::get);
        assertEquals(1, glazing(composed).size());
        assertOnRoof(swapped, composed, partCells(composed, HouseComposer.ATTIC_WINDOW_PART));
        assertTrue(composed.cells().containsAll(swapped.cells()));
    }

    @Test
    void narrowRoofsClampDoubleAndKeepBothDetailsWhenSpaceAllows() {
        var spec = new TofuHousePattern.Spec(5, 5, 3, 1);
        var details = RoofDetails.NONE.withDormer(DormerStyle.GABLED, Face.WEST, DormerPosition.DOUBLE)
                .withChimney(ChimneyStyle.TWIN_FLUE, Alignment.CENTER, Alignment.CENTER);
        var base = TofuHousePattern.generate(spec);
        var mixed = HouseComposer.compose(new Draft(base.id(), List.of(), Optional.of(spec), details),
                id -> base);
        assertEquals(1, glazing(mixed).size());
        assertEquals(2, partCells(mixed, HouseComposer.CHIMNEY_PART).stream()
                .filter(cell -> cell.role().equals("trim")).count());
        assertOnRoof(base, mixed, partCells(mixed, HouseComposer.ATTIC_WINDOW_PART));
        assertOnRoof(base, mixed, partCells(mixed, HouseComposer.CHIMNEY_PART));
    }

    @Test
    void rejectsRoofDetailsThatExceedTheSampleOffsetLimit() {
        var base = new BuildingSample(id("high_roof"), Category.OTHER, List.of(new Cell(
                new BlockPos(0, BuildingSample.MAX_CELLS - 1, 0), Blocks.STONE.defaultBlockState(), "roof", "roof")));
        var off = HouseComposer.compose(new Draft(base.id(), List.of()), id -> base);
        assertEquals(base.cells(), off.cells());
        var details = RoofDetails.NONE.withChimney(ChimneyStyle.BRICK, Alignment.CENTER, Alignment.CENTER);
        assertThrows(IllegalArgumentException.class, () ->
                HouseComposer.compose(new Draft(base.id(), List.of(), Optional.empty(), details), id -> base));
    }

    private static BuildingSample dormer(TofuHousePattern.Spec spec, DormerStyle style, Face face,
                                         DormerPosition position) {
        var draft = new Draft(TofuHousePattern.ID, List.of(), Optional.of(spec),
                RoofDetails.NONE.withDormer(style, face, position));
        return HouseComposer.compose(draft, id -> { throw new AssertionError(id); });
    }

    private static List<Cell> glazing(BuildingSample sample) {
        return partCells(sample, HouseComposer.ATTIC_WINDOW_PART).stream()
                .filter(cell -> cell.role().equals("window") && cell.state().is(Blocks.GLASS)).toList();
    }

    private static List<Cell> partCells(BuildingSample sample, String part) {
        return sample.cells().stream().filter(cell -> cell.part().equals(part)).toList();
    }

    private static void assertOnRoof(BuildingSample base, BuildingSample composed, List<Cell> details) {
        var roofColumns = base.cells().stream().filter(cell -> cell.part().equals("roof") || cell.role().equals("roof"))
                .map(cell -> cell.offset().atY(0)).collect(Collectors.toSet());
        assertFalse(details.isEmpty());
        assertTrue(details.stream().allMatch(cell -> roofColumns.contains(cell.offset().atY(0))));
        assertTrue(composed.validate().isSuccess());
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("test", path);
    }
}

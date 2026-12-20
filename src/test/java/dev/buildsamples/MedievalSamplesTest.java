package dev.buildsamples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.CommandDispatcher;
import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.command.SampleCommands;
import dev.buildsamples.registry.SampleRegistry;
import dev.buildsamples.swap.MaterialPresets;
import dev.buildsamples.swap.Replacement;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class MedievalSamplesTest {
    private static SampleRegistry catalog;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        catalog = SampleRegistry.loadBuiltIns();
    }

    @Test
    void shippedSamplesHaveUniqueIdsAndValidCellsAcrossCategories() {
        var samples = catalog.builtIns();
        assertTrue(samples.size() >= 50);
        assertEquals(samples.size(), samples.stream().map(BuildingSample::id).distinct().count());
        for (Category category : Category.values()) {
            long count = samples.stream().filter(sample -> sample.category() == category).count();
            assertTrue(count >= (category == Category.OTHER ? 1 : 4), category.toString());
        }
        for (var sample : samples) {
            assertEquals(sample, sample.validate().getOrThrow());
            assertTrue(sample.cells().stream().noneMatch(cell -> cell.state().isAir()), sample.id().toString());
        }

        var gable = samples.stream().filter(sample -> sample.id().equals(Identifier.parse("build_samples:aincrad_gable_roof")))
                .findFirst().orElseThrow();
        var eastSlope = gable.cells().stream().filter(cell -> cell.offset().equals(BlockPos.ZERO)).findFirst().orElseThrow();
        var westSlope = gable.cells().stream().filter(cell -> cell.offset().equals(new BlockPos(6, 0, 0)))
                .findFirst().orElseThrow();
        assertSame(Blocks.DEEPSLATE_TILE_STAIRS, eastSlope.state().getBlock());
        assertEquals(Direction.EAST, eastSlope.state().getValue(BlockStateProperties.HORIZONTAL_FACING));
        assertEquals(Direction.WEST, westSlope.state().getValue(BlockStateProperties.HORIZONTAL_FACING));
    }

    @Test
    void guideSamplesRegisterWithThemedCellsThatPreserveTheirStateProperties() {
        var samples = catalog.builtIns().stream().collect(Collectors.toMap(BuildingSample::id, sample -> sample));
        var expected = Map.of(
                Category.ROOF, List.of("bargeboard_gable_roof", "long_ridge_hip_roof", "barn_gambrel_roof",
                        "terraced_mansard_roof", "steep_a_frame_roof", "octagonal_conical_cap",
                        "shallow_shed_roof", "gabled_dormer_roof"),
                Category.WALL, List.of("recessed_timber_facade"),
                Category.WINDOW, List.of("projecting_bay_window"),
                Category.PROP, List.of("corbelled_twin_flue_chimney"),
                Category.OTHER, List.of("dormer_hearth_cottage", "hip_roof_bay_workshop"));
        expected.forEach((category, names) -> names.forEach(name -> {
            var sample = samples.get(Identifier.parse("build_samples:" + name));
            assertNotNull(sample, name);
            assertEquals(category, sample.category(), name);
            for (String themeName : MaterialPresets.themeNames()) {
                var theme = MaterialPresets.find(themeName).orElseThrow();
                for (var cell : sample.cells()) {
                    String detail = name + " " + cell.offset() + " " + themeName;
                    assertFalse(cell.role().isEmpty(), detail);
                    var themed = theme.replace(cell.state(), cell.role())
                            .orElseThrow(() -> new AssertionError(detail + " has no themed replacement"));
                    assertFalse(themed.isAir(), detail);
                    assertEquals(cell.state().getValues().collect(Collectors.toSet()),
                            themed.getValues().collect(Collectors.toSet()), detail);
                }
            }
        }));
    }

    @Test
    void guideBuildingsHaveUnobstructedFrontStepsAndDoors() {
        Map.of("dormer_hearth_cottage", new BlockPos(6, 0, 0),
                "hip_roof_bay_workshop", new BlockPos(7, 0, 1)).forEach((name, stepPos) -> {
            var id = Identifier.parse("build_samples:" + name);
            var sample = catalog.builtIns().stream().filter(candidate -> candidate.id().equals(id))
                    .findFirst().orElseThrow();
            var cells = sample.cells().stream().collect(Collectors.toMap(BuildingSample.Cell::offset,
                    BuildingSample.Cell::state));
            var step = cells.get(stepPos);
            assertNotNull(step, name);
            assertSame(Blocks.STONE_BRICK_STAIRS, step.getBlock(), name);
            assertEquals(Direction.SOUTH, step.getValue(BlockStateProperties.HORIZONTAL_FACING), name);
            var threshold = stepPos.south();
            assertSame(Blocks.STONE_BRICKS, cells.get(threshold).getBlock(), name);
            assertSame(Blocks.SPRUCE_PLANKS, cells.get(threshold.south()).getBlock(), name);
            for (var half : DoubleBlockHalf.values()) {
                int height = half == DoubleBlockHalf.LOWER ? 1 : 2;
                var door = cells.get(threshold.above(height));
                assertNotNull(door, name + " " + half);
                assertSame(Blocks.SPRUCE_DOOR, door.getBlock(), name);
                assertEquals(name.equals("hip_roof_bay_workshop") ? Direction.SOUTH : Direction.NORTH,
                        door.getValue(BlockStateProperties.HORIZONTAL_FACING), name);
                assertEquals(half, door.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF), name);
                assertFalse(cells.containsKey(stepPos.above(height)), name + " blocked exterior");
                assertFalse(cells.containsKey(threshold.south().above(height)), name + " blocked interior");
            }
        });
    }

    @Test
    void everyThemeAppliesToEveryShippedMaterialRole() {
        var cells = catalog.builtIns().stream().flatMap(sample -> sample.cells().stream()).toList();
        Set<String> roles = cells.stream().map(BuildingSample.Cell::role).filter(role -> !role.isEmpty())
                .collect(Collectors.toSet());
        assertTrue(MaterialPresets.themeNames().size() >= 7);
        for (String name : MaterialPresets.themeNames()) {
            assertTrue(MaterialPresets.names().contains(name), name);
            assertFalse(MaterialPresets.swapNames().contains(name), name);
            var theme = MaterialPresets.find(name).orElseThrow();
            var supported = cells.stream().filter(cell -> theme.replace(cell.state(), cell.role()).isPresent())
                    .map(BuildingSample.Cell::role).collect(Collectors.toSet());
            assertEquals(roles, supported, name);
            assertTrue(theme.replace(Blocks.STONE_BRICKS.defaultBlockState(), "").isEmpty(), name);
        }
    }

    @Test
    void themesRecolorTheMasonryThatReplacedLanterns() {
        var samples = catalog.builtIns().stream()
                .collect(Collectors.toMap(sample -> sample.id().getPath(), sample -> sample));
        var theme = List.of(MaterialPresets.find("theme_nether_citadel").orElseThrow());
        var gate = samples.get("starting_city_gate");
        var balcony = samples.get("dark_elf_lantern_balcony");
        for (var pos : List.of(new BlockPos(1, 3, 0), new BlockPos(7, 3, 0))) {
            var cell = gate.cells().stream().filter(candidate -> candidate.offset().equals(pos)).findFirst().orElseThrow();
            assertSame(Blocks.POLISHED_BLACKSTONE_BRICKS, Replacement.apply(theme, cell).getBlock());
        }
        for (var pos : List.of(new BlockPos(0, 2, 2), new BlockPos(4, 2, 2))) {
            var cell = balcony.cells().stream().filter(candidate -> candidate.offset().equals(pos)).findFirst().orElseThrow();
            assertSame(Blocks.BLACKSTONE_WALL.withPropertiesOf(cell.state()), Replacement.apply(theme, cell));
        }
    }

    @Test
    void scopedFamilySwapAndThemePreserveStairAndPaneShapes() {
        var stairs = Blocks.DEEPSLATE_TILE_STAIRS.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST)
                .setValue(BlockStateProperties.WATERLOGGED, true);
        var family = MaterialPresets.find("deepslate_tile_to_red_nether_brick").orElseThrow();
        var roofOnly = Replacement.forRole("roof", family);
        var theme = MaterialPresets.find("theme_starting_city").orElseThrow();
        assertSame(stairs, Replacement.apply(List.of(roofOnly), stairs, "wall"));
        var redRoof = Replacement.apply(List.of(roofOnly, theme), stairs, "roof");
        var townRoof = Replacement.apply(List.of(theme, roofOnly), stairs, "roof");
        assertSame(Blocks.RED_NETHER_BRICK_STAIRS, redRoof.getBlock());
        assertSame(Blocks.BRICK_STAIRS, townRoof.getBlock());
        assertEquals(Direction.WEST, redRoof.getValue(BlockStateProperties.HORIZONTAL_FACING));
        assertTrue(redRoof.getValue(BlockStateProperties.WATERLOGGED));
        assertSame(Blocks.STONE_BRICK_STAIRS, Replacement.apply(List.of(roofOnly, theme), stairs, "wall").getBlock());

        var clearPane = Blocks.GLASS_PANE.defaultBlockState().setValue(BlockStateProperties.NORTH, true);
        var stain = MaterialPresets.find("clear_glass_to_blue_stained_glass").orElseThrow();
        var bluePane = stain.replace(clearPane, "").orElseThrow();
        assertSame(Blocks.STAINED_GLASS_PANE.blue(), bluePane.getBlock());
        assertTrue(bluePane.getValue(BlockStateProperties.NORTH));
        assertSame(Blocks.STAINED_GLASS_PANE.yellow(), theme.replace(clearPane, "window").orElseThrow().getBlock());
        assertTrue(MaterialPresets.find("clear_glass_to_dark_oak").isEmpty());
    }

    @Test
    void crackedMasonrySurvivesFamilySwapsAndThemesWhenTheTargetHasAVariant() {
        var crackedStone = Blocks.CRACKED_STONE_BRICKS.defaultBlockState();
        var variants = Map.of(
                "deepslate_brick", Blocks.CRACKED_DEEPSLATE_BRICKS,
                "deepslate_tile", Blocks.CRACKED_DEEPSLATE_TILES,
                "polished_blackstone_brick", Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS,
                "nether_brick", Blocks.CRACKED_NETHER_BRICKS);
        variants.forEach((name, block) -> {
            var forward = MaterialPresets.find("stone_brick_to_" + name).orElseThrow();
            var reverse = MaterialPresets.find(name + "_to_stone_brick").orElseThrow();
            assertSame(block, forward.replace(crackedStone, "").orElseThrow().getBlock());
            assertSame(crackedStone, reverse.replace(block.defaultBlockState(), "").orElseThrow());
        });
        var darkElf = MaterialPresets.find("theme_dark_elf_castle").orElseThrow();
        assertSame(Blocks.CRACKED_DEEPSLATE_BRICKS, darkElf.replace(crackedStone, "floor").orElseThrow().getBlock());
        assertSame(Blocks.CRACKED_DEEPSLATE_TILES, darkElf.replace(crackedStone, "roof").orElseThrow().getBlock());
    }

    @Test
    void listAndPresetCommandsRegisterFilteredAndUnfilteredPages() {
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        SampleCommands.register(dispatcher, catalog);
        var root = dispatcher.getRoot().getChild("buildsamples");
        for (String path : List.of("list", "presets")) {
            for (var entry : List.of(root.getChild(path), root.getChild(path).getChild(
                    path.equals("list") ? "category" : "prefix"))) {
                assertTrue(entry.getChild("page").getChild("page").getCommand() != null);
            }
        }
    }
}

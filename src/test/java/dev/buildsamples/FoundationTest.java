package dev.buildsamples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.CommandDispatcher;
import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.command.SampleCommands;
import dev.buildsamples.placement.SampleTransform;
import dev.buildsamples.registry.SampleRegistry;
import dev.buildsamples.swap.MaterialPresets;
import dev.buildsamples.swap.Replacement;
import java.util.EnumSet;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class FoundationTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void catalogCoversEveryCategoryAndRegistersCommands() {
        var catalog = SampleRegistry.loadBuiltIns();
        assertEquals(EnumSet.allOf(Category.class), catalog.builtIns().stream()
                .map(sample -> sample.category()).collect(Collectors.toSet()));
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        SampleCommands.register(dispatcher, catalog);
        var root = dispatcher.getRoot().getChild("buildsamples");
        assertEquals(List.of("capture", "confirm", "house", "import", "line", "list", "palette", "place", "plane",
                        "presets", "redo", "scatter", "swap", "undo"),
                root.getChildren().stream().map(node -> node.getName()).sorted().toList());
        var palette = root.getChild("palette");
        assertEquals(List.of("apply", "clear", "delete", "list", "rename", "save", "show"),
                palette.getChildren().stream().map(node -> node.getName()).sorted().toList());
        var importer = root.getChild("import");
        var file = importer.getChild("file");
        var category = file.getChild("category");
        assertTrue(List.of(importer, file, category, category.getChild("sample")).stream()
                .allMatch(node -> node.getCommand() != null));
    }

    @Test
    void batchCommandsParseDefaultAndExplicitOptions() {
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        SampleCommands.register(dispatcher, SampleRegistry.loadBuiltIns());
        for (String command : List.of(
                "line build_samples:roof_edge ~ ~ ~ east 6",
                "line build_samples:roof_edge ~ ~ ~ west 6 4 with theme_forest_village",
                "plane build_samples:roof_edge ~ ~ ~ north 4 3 3 4 with theme_forest_village",
                "scatter category:prop ~ ~ ~ 12 8 4 true false true seed -42 with theme_forest_village",
                "scatter tag:tree ~ ~ ~ 12 8 4 true false true",
                "scatter all ~ ~ ~ 12 8 4 true false false",
                "scatter samples \"build_samples:roof_edge,build_samples:aincrad_gable_roof\" ~ ~ ~ 12 8 4 true false true")) {
            var parsed = dispatcher.parse("buildsamples " + command, null);
            assertTrue(!parsed.getReader().canRead() && parsed.getContext().getCommand() != null, command);
        }
    }

    @Test
    void mirrorThenRotateCoordinatesAndDirectionalState() {
        var transform = new SampleTransform(Rotation.CLOCKWISE_90, Mirror.FRONT_BACK);
        assertEquals(new BlockPos(-3, 4, -2), transform.offset(new BlockPos(2, 4, 3)));
        var stairs = Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
        assertEquals(Direction.NORTH, transform.state(stairs).getValue(BlockStateProperties.HORIZONTAL_FACING));
    }

    @Test
    void swapsWallAndRoofIndependentlyWithoutChaining() {
        var roof = SampleRegistry.loadBuiltIns().builtIns().stream()
                .filter(sample -> sample.id().equals(Identifier.parse("build_samples:roof_edge")))
                .findFirst().orElseThrow();
        var rules = List.of(
                Replacement.role("roof", Blocks.STONE_BRICK_STAIRS),
                Replacement.role("wall", Blocks.SPRUCE_PLANKS),
                Replacement.block(Blocks.SPRUCE_PLANKS, Blocks.AIR)
        );
        for (var cell : roof.cells()) {
            assertSame(cell.role().equals("roof") ? Blocks.STONE_BRICK_STAIRS : Blocks.SPRUCE_PLANKS,
                    Replacement.apply(rules, cell.state(), cell.role()).getBlock());
        }
    }

    @Test
    void woodAndStonePresetsPreserveShapeAndProperties() {
        var stairs = Blocks.OAK_STAIRS.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST)
                .setValue(BlockStateProperties.WATERLOGGED, true);
        var wood = MaterialPresets.find("oak_to_spruce").orElseThrow().replace(stairs, "").orElseThrow();
        assertSame(Blocks.SPRUCE_STAIRS, wood.getBlock());
        assertEquals(Direction.WEST, wood.getValue(BlockStateProperties.HORIZONTAL_FACING));
        assertTrue(wood.getValue(BlockStateProperties.WATERLOGGED));
        var stone = MaterialPresets.find("stone_brick_to_deepslate_tile").orElseThrow();
        assertSame(Blocks.DEEPSLATE_TILE_WALL, stone.replace(Blocks.STONE_BRICK_WALL.defaultBlockState(), "")
                .orElseThrow().getBlock());
        assertFalse(stone.replace(stairs, "").isPresent());
        assertTrue(MaterialPresets.find("oak_to_quartz").isEmpty());
    }
}

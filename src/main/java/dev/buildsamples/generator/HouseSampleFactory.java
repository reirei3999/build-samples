package dev.buildsamples.generator;

import dev.buildsamples.api.BuildingSample;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * Turns generator cells (roles) into a BuildingSample with concrete blocks,
 * so a generated house flows through the normal placement, palette swap,
 * undo, and preview paths. Roles are kept on the cells, so material
 * palettes can repaint the house afterwards.
 */
public final class HouseSampleFactory {
    private HouseSampleFactory() {}

    public static BuildingSample create(long seed) {
        return create(HouseGenerator.Spec.random(seed));
    }

    public static BuildingSample create(HouseGenerator.Spec spec) {
        long seed = spec.seed();
        List<HouseGenerator.Cell> cells = HouseGenerator.generate(spec);
        int minX = cells.stream().mapToInt(HouseGenerator.Cell::x).min().orElse(0);
        int minY = cells.stream().mapToInt(HouseGenerator.Cell::y).min().orElse(0);
        int minZ = cells.stream().mapToInt(HouseGenerator.Cell::z).min().orElse(0);
        List<BuildingSample.Cell> out = new ArrayList<>(cells.size());
        for (HouseGenerator.Cell cell : cells) {
            out.add(new BuildingSample.Cell(
                    new BlockPos(cell.x() - minX, cell.y() - minY, cell.z() - minZ),
                    stateFor(cell),
                    cell.role()));
        }
        return new BuildingSample(
                Identifier.fromNamespaceAndPath("build_samples", "generated_house_" + seed),
                BuildingSample.Category.OTHER,
                out);
    }

    private static BlockState stateFor(HouseGenerator.Cell cell) {
        return switch (cell.role()) {
            case "wall", "gable" -> Blocks.SPRUCE_PLANKS.defaultBlockState();
            case "window" -> Blocks.GLASS.defaultBlockState();
            case "door" -> Blocks.SPRUCE_DOOR.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH)
                    .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF,
                            cell.y() <= 1 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER);
            case "roof" -> Blocks.DARK_OAK_PLANKS.defaultBlockState();
            case "pillar", "beam" -> Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
            case "skirt", "foundation", "chimney" -> Blocks.STONE_BRICKS.defaultBlockState();
            case "floor", "interior_wall" -> Blocks.OAK_PLANKS.defaultBlockState();
            case "stair" -> Blocks.OAK_STAIRS.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
            default -> Blocks.SPRUCE_PLANKS.defaultBlockState();
        };
    }
}

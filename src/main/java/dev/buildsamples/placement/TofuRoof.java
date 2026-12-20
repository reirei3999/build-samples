package dev.buildsamples.placement;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Cell;
import dev.buildsamples.placement.TofuHousePattern.Spec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

final class TofuRoof {
    private static final String PART = "roof";
    private static final int OVERHANG = 1;
    private final Spec spec;
    private final Column[][] columns;
    private final int width;
    private final int depth;

    private TofuRoof(Spec spec) {
        this.spec = spec;
        width = spec.width() + 2 * OVERHANG;
        depth = spec.depth() + 2 * OVERHANG;
        columns = new Column[width][depth];
    }

    static List<Cell> gable(Spec spec) {
        var roof = new TofuRoof(spec);
        boolean acrossX = roof.width <= roof.depth;
        int span = acrossX ? roof.width : roof.depth;
        boolean shallow = span > 11;
        var tile = Blocks.DEEPSLATE_TILES.defaultBlockState();
        var stair = Blocks.DEEPSLATE_TILE_STAIRS.defaultBlockState();
        var slab = Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState();
        for (int x = 0; x < roof.width; x++) {
            for (int z = 0; z < roof.depth; z++) {
                int cross = acrossX ? x : z;
                int rise = Math.min(cross, span - 1 - cross);
                boolean ridge = rise == (span - 1) / 2;
                var inward = acrossX
                        ? (cross < span / 2 ? Direction.EAST : Direction.WEST)
                        : (cross < span / 2 ? Direction.SOUTH : Direction.NORTH);
                var state = ridge ? tile : !shallow || rise == 0
                        ? stair.setValue(BlockStateProperties.HORIZONTAL_FACING, inward)
                        : rise % 2 == 0 ? slab : tile;
                int height = spec.eaveY() + 1 + (shallow ? rise / 2 : rise);
                var column = roof.columns[x][z] = new Column();
                column.states.put(height, state);
            }
        }
        return roof.seal(tile);
    }

    static List<Cell> fit(Spec spec, BuildingSample donor) {
        var roof = new TofuRoof(spec);
        var source = new HashMap<BlockPos, Column>();
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (var cell : donor.cells()) {
            if (cell.state().isAir()) {
                continue;
            }
            var pos = cell.offset();
            minX = Math.min(minX, pos.getX());
            minY = Math.min(minY, pos.getY());
            minZ = Math.min(minZ, pos.getZ());
            maxX = Math.max(maxX, pos.getX());
            maxZ = Math.max(maxZ, pos.getZ());
            source.computeIfAbsent(new BlockPos(pos.getX(), 0, pos.getZ()), ignored -> new Column())
                    .states.put(pos.getY(), cell.state());
        }
        for (int x = 0; x < roof.width && !source.isEmpty(); x++) {
            int sourceX = scale(x, roof.width, minX, maxX);
            for (int z = 0; z < roof.depth; z++) {
                int sourceZ = scale(z, roof.depth, minZ, maxZ);
                var sample = source.get(new BlockPos(sourceX, 0, sourceZ));
                if (sample != null) {
                    var column = roof.columns[x][z] = new Column();
                    int dy = spec.eaveY() + 1 - minY;
                    sample.states.forEach((height, state) -> column.states.put(height + dy, state));
                }
            }
        }
        var counts = new LinkedHashMap<BlockState, Integer>();
        for (var cell : donor.cells()) {
            if (cell.state().isSolidRender()) {
                counts.merge(cell.state(), 1, Integer::sum);
            }
        }
        var tile = counts.entrySet().stream().max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey).orElseGet(() -> Blocks.DEEPSLATE_TILES.defaultBlockState());
        return roof.seal(tile);
    }

    private List<Cell> seal(BlockState tile) {
        int firstY = spec.eaveY() + 1;
        for (int x = OVERHANG; x < width - OVERHANG; x++) {
            for (int z = OVERHANG; z < depth - OVERHANG; z++) {
                if (columns[x][z] == null) {
                    var column = columns[x][z] = new Column();
                    column.states.put(firstY, tile);
                }
            }
        }
        for (int x : new int[]{0, width - 1}) {
            for (int z : new int[]{0, depth - 1}) {
                int innerX = Math.clamp(x, OVERHANG, width - OVERHANG - 1);
                int innerZ = Math.clamp(z, OVERHANG, depth - OVERHANG - 1);
                if (columns[innerX][z] == null && columns[x][innerZ] == null) {
                    columns[x][z] = null;
                }
            }
        }
        var cells = new ArrayList<Cell>();
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                var column = columns[x][z];
                if (column == null) {
                    continue;
                }
                boolean overhang = x == 0 || x == width - 1 || z == 0 || z == depth - 1;
                boolean wall = !overhang && (x == 1 || x == width - 2 || z == 1 || z == depth - 2);
                int start = column.states.firstKey();
                int low = Math.min(Math.min(height(x - 1, z), height(x + 1, z)),
                        Math.min(height(x, z - 1), height(x, z + 1)));
                int bottom = wall ? firstY : Math.max(overhang ? firstY : firstY - 1, Math.min(start, low) - 1);
                for (int y = bottom; y <= column.states.lastKey(); y++) {
                    if (cells.size() >= BuildingSample.MAX_CELLS) {
                        throw new IllegalArgumentException("Roof exceeds " + BuildingSample.MAX_CELLS + " blocks");
                    }
                    var state = column.states.get(y);
                    boolean gable = wall && y < start;
                    if (state == null) {
                        state = gable ? TofuHousePattern.INFILL : tile;
                    }
                    cells.add(new Cell(new BlockPos(x - OVERHANG, y, z - OVERHANG), state,
                            gable ? "wall" : PART, PART));
                }
            }
        }
        return cells;
    }

    private int height(int x, int z) {
        if (x < 0 || x >= width || z < 0 || z >= depth || columns[x][z] == null) {
            return Integer.MAX_VALUE;
        }
        return columns[x][z].states.firstKey();
    }

    private static int scale(int coordinate, int destSize, int min, int max) {
        return min + (int) ((2L * coordinate + 1) * (max - min + 1) / (2L * destSize));
    }

    private static final class Column {
        private final TreeMap<Integer, BlockState> states = new TreeMap<>();
    }
}

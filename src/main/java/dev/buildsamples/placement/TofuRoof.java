package dev.buildsamples.placement;

import dev.buildsamples.BuildSamples;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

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
        return new Gable(spec, Blocks.DEEPSLATE_TILE_STAIRS, Blocks.DEEPSLATE_TILE_SLAB).build(false);
    }

    static List<Cell> fit(Spec spec, BuildingSample donor) {
        return switch (donor.id().toString()) {
            case "build_samples:brick_step_gable_roof" -> isUnmodifiedBuiltIn(donor)
                    ? new Gable(spec, Blocks.BRICK_STAIRS, Blocks.BRICK_SLAB).build(false) : fitColumns(spec, donor);
            case "build_samples:gabled_dormer_roof" -> isUnmodifiedBuiltIn(donor)
                    ? new Gable(spec, Blocks.DEEPSLATE_TILE_STAIRS, Blocks.DEEPSLATE_TILE_SLAB).build(true)
                    : fitColumns(spec, donor);
            case "build_samples:shallow_shed_roof" -> isUnmodifiedBuiltIn(donor)
                    ? shed(spec, Blocks.DEEPSLATE_TILE_STAIRS, Blocks.DEEPSLATE_TILE_SLAB, true)
                    : fitColumns(spec, donor);
            case "build_samples:market_lean_to_roof" -> isUnmodifiedBuiltIn(donor)
                    ? shed(spec, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_SLAB, false) : fitColumns(spec, donor);
            default -> fitColumns(spec, donor);
        };
    }

    private static boolean isUnmodifiedBuiltIn(BuildingSample donor) {
        var original = BuildSamples.registry().findBuiltIn(donor.id()).orElse(null);
        if (original == null || original.cells().size() != donor.cells().size()) {
            return false;
        }
        var states = new HashMap<BlockPos, BlockState>();
        original.cells().forEach(cell -> states.put(cell.offset(), cell.state()));
        return donor.cells().stream().allMatch(cell -> cell.state().equals(states.get(cell.offset())));
    }

    private static List<Cell> fitColumns(Spec spec, BuildingSample donor) {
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
                    .cells.put(pos.getY(), cell);
        }
        for (int x = 0; x < roof.width && !source.isEmpty(); x++) {
            int sourceX = scale(x, roof.width, minX, maxX);
            for (int z = 0; z < roof.depth; z++) {
                int sourceZ = scale(z, roof.depth, minZ, maxZ);
                var sample = source.get(new BlockPos(sourceX, 0, sourceZ));
                if (sample != null) {
                    var column = roof.columns[x][z] = new Column();
                    int dy = spec.eaveY() + 1 - minY;
                    sample.cells.forEach((height, cell) -> column.cells.put(height + dy, cell));
                }
            }
        }
        var counts = new LinkedHashMap<BlockState, Integer>();
        var eaves = new LinkedHashMap<BlockState, Integer>();
        for (var cell : donor.cells()) {
            if (cell.state().isSolidRender()) {
                counts.merge(cell.state(), 1, Integer::sum);
            }
            if (cell.offset().getY() == minY && cell.role().equals("trim") && !cell.state().isAir()) {
                eaves.merge(cell.state(), 1, Integer::sum);
            }
        }
        var tile = counts.entrySet().stream().max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey).orElseGet(() -> Blocks.DEEPSLATE_TILES.defaultBlockState());
        var fascia = eaves.entrySet().stream().max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey).orElse(tile);
        return roof.seal(tile, fascia);
    }

    private List<Cell> seal(BlockState tile, BlockState fascia) {
        int firstY = spec.eaveY() + 1;
        boolean skirt = needsEaveSkirt(firstY);
        var fasciaBacking = solidBacking(fascia, tile);
        var cells = new ArrayList<Cell>();
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                boolean overhang = isOverhang(x, z);
                boolean wall = !overhang && (x == 1 || x == width - 2 || z == 1 || z == depth - 2);
                var column = columns[x][z];
                int bottom = wall || (overhang && skirt) ? firstY
                        : Math.max(overhang ? firstY : firstY - 1, supportY(x, z, firstY));
                int start = height(x, z, firstY);
                int top = column == null ? firstY : column.cells.lastKey();
                for (int y = bottom; y <= top; y++) {
                    if (cells.size() >= BuildingSample.MAX_CELLS) {
                        throw new IllegalArgumentException("Roof exceeds " + BuildingSample.MAX_CELLS + " blocks");
                    }
                    var pos = new BlockPos(x - OVERHANG, y, z - OVERHANG);
                    var donorCell = column == null ? null : column.cells.get(y);
                    if (skirt && y == firstY && (overhang || wall)
                            && (donorCell == null || donorCell.role().equals("trim"))) {
                        if (overhang) {
                            cells.add(new Cell(pos, donorCell == null ? fascia : donorCell.state(), "trim", PART));
                        } else {
                            var backing = donorCell == null ? fasciaBacking : solidBacking(donorCell.state(), tile);
                            cells.add(new Cell(pos, backing, HouseComposer.ROOF_SEAL_PART, HouseComposer.ROOF_SEAL_PART));
                        }
                    } else if (donorCell != null) {
                        var part = HouseComposer.isRoofFramePart(donorCell.part()) ? donorCell.part()
                                : HouseComposer.isRoofFramePart(donorCell.role()) ? donorCell.role() : PART;
                        cells.add(new Cell(pos, donorCell.state(), part.equals(PART) ? PART : donorCell.role(), part));
                    } else {
                        boolean gable = wall && y < start;
                        cells.add(new Cell(pos, gable ? TofuHousePattern.INFILL : tile, gable ? "wall" : PART, PART));
                    }
                }
            }
        }
        return cells;
    }

    private static BlockState solidBacking(BlockState trim, BlockState tile) {
        var backing = trim.trySetValue(BlockStateProperties.SLAB_TYPE, SlabType.DOUBLE);
        return backing.isSolidRender() ? backing : tile;
    }

    private boolean needsEaveSkirt(int firstY) {
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                if (isOverhang(x, z) && columns[x][z] == null) {
                    return true;
                }
            }
        }
        for (int x : new int[]{0, width - 1}) {
            for (int z : new int[]{0, depth - 1}) {
                if (supportY(x, z, firstY) > firstY) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isOverhang(int x, int z) {
        return x == 0 || x == width - 1 || z == 0 || z == depth - 1;
    }

    private int supportY(int x, int z, int firstY) {
        return Math.min(height(x, z, firstY), Math.min(
                Math.min(height(x - 1, z, firstY), height(x + 1, z, firstY)),
                Math.min(height(x, z - 1, firstY), height(x, z + 1, firstY)))) - 1;
    }

    private int height(int x, int z, int firstY) {
        if (x < 0 || x >= width || z < 0 || z >= depth) {
            return Integer.MAX_VALUE;
        }
        if (columns[x][z] == null) {
            return isOverhang(x, z) ? Integer.MAX_VALUE : firstY;
        }
        return columns[x][z].cells.firstKey();
    }

    private static int scale(int coordinate, int destSize, int min, int max) {
        return min + (int) ((2L * coordinate + 1) * (max - min + 1) / (2L * destSize));
    }

    private static final class Column {
        private final TreeMap<Integer, Cell> cells = new TreeMap<>();
    }

    private static List<Cell> shed(Spec spec, Block stairs, Block slabs, boolean highAtMin) {
        boolean acrossX = spec.width() <= spec.depth();
        int across = Math.min(spec.width(), spec.depth());
        int along = Math.max(spec.width(), spec.depth());
        int run = across + 2 * OVERHANG - 1;
        int rise = Math.min(8, run);
        int eave = spec.eaveY() + 1;
        var upslope = acrossX ? Direction.EAST : Direction.SOUTH;
        if (highAtMin) {
            upslope = upslope.getOpposite();
        }
        var stair = stairs.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, upslope);
        var slab = slabs.defaultBlockState();
        var soffit = slab.setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP);
        var fullCourse = slab.setValue(BlockStateProperties.SLAB_TYPE, SlabType.DOUBLE);
        var highBeam = TofuHousePattern.TIMBER.setValue(BlockStateProperties.AXIS,
                acrossX ? Direction.Axis.Z : Direction.Axis.X);
        var cells = new ArrayList<Cell>();
        for (int step = 0; step <= run; step++) {
            int cross = (highAtMin ? run - step : step) - OVERHANG;
            int halfRise = step * rise / run;
            int y = eave + halfRise / 2;
            boolean full = halfRise % 2 != 0;
            boolean nextRises = step < run && (step + 1) * rise / run > halfRise;
            var skin = full ? fullCourse : nextRises ? stair : slab;
            boolean overhang = cross == -OVERHANG || cross == across - 1 + OVERHANG;
            boolean highWall = cross == (highAtMin ? 0 : across - 1);
            for (int line = -OVERHANG; line < along + OVERHANG; line++) {
                var pos = acrossX ? new BlockPos(cross, y, line) : new BlockPos(line, y, cross);
                boolean wall = !overhang && line >= 0 && line < along
                        && (line == 0 || line == along - 1 || cross == 0 || cross == across - 1);
                if (wall) {
                    boolean post = highWall ? shedPost(line, along - 1) : shedPost(cross, across - 1);
                    for (int fill = eave; fill < y; fill++) {
                        boolean cap = fill == y - 1;
                        var state = highWall && cap ? highBeam : post ? TofuHousePattern.TIMBER : TofuHousePattern.INFILL;
                        boolean timber = post || (highWall && cap);
                        String part = timber ? "frame" : HouseComposer.ROOF_SEAL_PART;
                        String role = timber || cap ? part : "wall";
                        cells.add(new Cell(pos.atY(fill), state, role, part));
                    }
                } else if (!full && y > eave) {
                    cells.add(new Cell(pos.below(), soffit, PART, PART));
                }
                cells.add(new Cell(pos, skin, PART, PART));
            }
        }
        return cells;
    }

    private static boolean shedPost(int index, int end) {
        return index == end || index % Math.ceilDiv(end, Math.ceilDiv(end, 4)) == 0;
    }

    private static final class Gable {
        private final boolean acrossX;
        private final int span;
        private final int length;
        private final int eave;
        private final boolean shallow;
        private final BlockState stair;
        private final BlockState slab;
        private final BlockState backing;

        Gable(Spec spec, Block stairs, Block ridge) {
            acrossX = spec.width() <= spec.depth();
            span = Math.min(spec.width(), spec.depth()) + 2 * OVERHANG;
            length = Math.max(spec.width(), spec.depth()) + 2 * OVERHANG;
            eave = spec.eaveY() + 1;
            shallow = span > 11;
            stair = stairs.defaultBlockState();
            slab = ridge.defaultBlockState();
            backing = slab.setValue(BlockStateProperties.SLAB_TYPE, SlabType.DOUBLE);
        }

        List<Cell> build(boolean dormer) {
            var cells = new ArrayList<Cell>();
            for (int cross = 0; cross < span; cross++) {
                int rise = Math.min(cross, span - 1 - cross);
                boolean ridge = rise == (span - 1) / 2;
                var inward = upSlope(cross);
                var skin = ridge ? slab : !shallow || rise == 0 ? stair(inward)
                        : rise % 2 == 0 ? slab : backing;
                int top = height(rise);
                int downslopeTop = height(Math.max(0, rise - 1));
                for (int along = 0; along < length; along++) {
                    boolean rake = along == 0 || along == length - 1;
                    boolean gable = along == 1 || along == length - 2;
                    if (rake && top > downslopeTop) {
                        var soffit = ridge ? backing
                                : stair(inward.getOpposite()).setValue(BlockStateProperties.HALF, Half.TOP);
                        cells.add(cell(cross, top - 1, along, soffit, PART));
                    } else if (!rake && rise != 0) {
                        boolean wall = gable || rise == 1;
                        int bottom = wall ? eave : downslopeTop - 1;
                        for (int y = bottom; y < top; y++) {
                            var state = wall ? ridge ? TofuHousePattern.TIMBER : TofuHousePattern.INFILL : backing;
                            cells.add(cell(cross, y, along, state, wall ? "wall" : PART));
                        }
                    }
                    cells.add(cell(cross, top, along, skin, PART));
                }
            }
            if (dormer) {
                addDormer(cells);
            }
            return cells;
        }

        private void addDormer(List<Cell> cells) {
            int center = (length - 1) / 2;
            int front = 1;
            int windowY = height(front) + 1;
            int ridgeY = Math.min(windowY + 2, height((span - 1) / 2));
            var right = acrossX ? Direction.SOUTH : Direction.EAST;
            for (int cross = front; cross < span / 2; cross++) {
                int mainY = height(cross);
                for (int side = -1; side <= 1; side++) {
                    int top = side == 0 ? ridgeY : windowY + 1;
                    if (top <= mainY) {
                        continue;
                    }
                    for (int y = mainY + 1; y < top; y++) {
                        boolean glazing = cross == front && side == 0 && y == windowY;
                        var state = glazing ? Blocks.GLASS.defaultBlockState() : TofuHousePattern.TIMBER;
                        cells.add(cell(cross, y, center + side, state, glazing ? "window" : "wall"));
                    }
                    var cover = side == 0 ? slab : stair(side < 0 ? right : right.getOpposite());
                    cells.add(cell(cross, top, center + side, cover, PART));
                }
            }
        }

        private int height(int rise) {
            return eave + (shallow ? rise / 2 : rise);
        }

        private Direction upSlope(int cross) {
            var positive = acrossX ? Direction.EAST : Direction.SOUTH;
            return cross < span / 2 ? positive : positive.getOpposite();
        }

        private BlockState stair(Direction facing) {
            return stair.setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
        }

        private Cell cell(int cross, int y, int along, BlockState state, String role) {
            int x = (acrossX ? cross : along) - OVERHANG;
            int z = (acrossX ? along : cross) - OVERHANG;
            return new Cell(new BlockPos(x, y, z), state, role, PART);
        }
    }
}

package dev.buildsamples.placement;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Cell;
import dev.buildsamples.placement.TofuHousePattern.Spec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;

final class TofuRoof {
    private static final String PART = "roof";
    private static final int OVERHANG = 1;
    private TofuRoof() {}

    static List<Cell> gable(Spec spec) {
        return new Gable(Footprint.of(spec), Palette.house(Blocks.DEEPSLATE_TILE_STAIRS,
                Blocks.DEEPSLATE_TILE_SLAB)).build(false);
    }

    static List<Cell> fit(Footprint footprint, BuildingSample donor) {
        var cells = donor.cells().stream().filter(cell -> !cell.state().isAir()).toList();
        if (cells.isEmpty()) {
            throw new IllegalArgumentException("Roof donor has no blocks");
        }
        var roof = cells.stream().filter(cell -> cell.role().equals(PART)).toList();
        if (roof.isEmpty()) {
            roof = cells;
        }
        var palette = Palette.from(cells, roof);
        var gable = new Gable(footprint, palette);
        var id = donor.id().toString();
        boolean highAtMin = id.equals("build_samples:shallow_shed_roof");
        if ((highAtMin || id.equals("build_samples:market_lean_to_roof")) && palette.slab() != null && gable.span > 1) {
            return shed(footprint, palette, highAtMin);
        }
        if (palette.stair() == null) {
            var tops = new HashMap<BlockPos, Integer>();
            for (Cell cell : roof) {
                var pos = cell.offset();
                tops.merge(pos.atY(0), pos.getY(), Math::max);
            }
            if (tops.values().stream().distinct().count() == 1) {
                int baseY = roof.stream().mapToInt(cell -> cell.offset().getY()).min().orElseThrow();
                return gable.buildFlat(tops.values().iterator().next() - baseY + 1);
            }
        }
        boolean dormer = id.equals("build_samples:gabled_dormer_roof") && palette.stair() != null;
        return gable.build(dormer);
    }

    record Footprint(int minX, int maxX, int minZ, int maxZ, int eave,
                     int wallMinX, int wallMaxX, int wallMinZ, int wallMaxZ) {
        static Footprint of(Spec spec) {
            return new Footprint(-OVERHANG, spec.width(), -OVERHANG, spec.depth(), spec.eaveY() + 1,
                    0, spec.width() - 1, 0, spec.depth() - 1);
        }

        String wallPart(BlockPos pos, boolean acrossX) {
            int x = pos.getX();
            int z = pos.getZ();
            if (x < wallMinX || x > wallMaxX || z < wallMinZ || z > wallMaxZ) {
                return null;
            }
            if (acrossX && z == wallMinZ) {
                return "wall_north";
            }
            if (acrossX && z == wallMaxZ) {
                return "wall_south";
            }
            if (x == wallMinX) {
                return "wall_west";
            }
            if (x == wallMaxX) {
                return "wall_east";
            }
            return z == wallMinZ ? "wall_north" : z == wallMaxZ ? "wall_south" : null;
        }
    }

    private record Palette(BlockState stair, BlockState slab, BlockState full, BlockState trim,
                           BlockState ridge, BlockState wall, BlockState post) {
        static Palette house(Block stair, Block slab) {
            var state = slab.defaultBlockState();
            return new Palette(stair.defaultBlockState(), state,
                    state.setValue(BlockStateProperties.SLAB_TYPE, SlabType.DOUBLE), null, state,
                    TofuHousePattern.INFILL, TofuHousePattern.TIMBER);
        }

        static Palette from(List<Cell> cells, List<Cell> roof) {
            var stair = common(roof, state -> state.getBlock() instanceof StairBlock);
            var slab = common(roof, state -> state.getBlock() instanceof SlabBlock);
            if (slab == null && stair != null) {
                slab = matchingSlab(stair);
            }
            if (slab != null) {
                slab = slab.setValue(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM);
            }
            var columnTops = new HashMap<BlockPos, Cell>();
            for (Cell cell : cells) {
                var pos = cell.offset();
                columnTops.merge(pos.atY(0), cell,
                        (a, b) -> a.offset().getY() >= b.offset().getY() ? a : b);
            }
            var exposed = roof.stream().filter(cell -> cell.equals(columnTops.get(cell.offset().atY(0)))).toList();
            var solid = common(roof, BlockState::isSolidRender);
            var full = common(exposed, BlockState::isSolidRender);
            if (full == null) {
                full = slab == null ? solid
                        : slab.setValue(BlockStateProperties.SLAB_TYPE, SlabType.DOUBLE);
            }
            if (full == null) {
                full = Blocks.DEEPSLATE_TILES.defaultBlockState();
            }
            int ridgeY = exposed.stream().mapToInt(cell -> cell.offset().getY()).max().orElse(Integer.MIN_VALUE);
            var ridge = common(exposed.stream().filter(cell -> cell.offset().getY() == ridgeY).toList(),
                    state -> state.getBlock() instanceof SlabBlock || state.isSolidRender());
            var trim = common(cells.stream().filter(cell -> cell.role().equals("trim")).toList(), state -> true);
            if (trim != null && trim.getBlock() instanceof StairBlock) {
                trim = matchingSlab(trim);
                if (trim == null) {
                    trim = slab == null ? full : slab;
                }
            }
            var wall = common(cells.stream().filter(cell -> cell.role().equals("wall")).toList(), BlockState::isSolidRender);
            var post = common(cells.stream().filter(cell -> cell.role().equals("frame")).toList(),
                    state -> state.isSolidRender() && state.hasProperty(BlockStateProperties.AXIS));
            if (trim == full || trim == solid) {
                trim = null;
            }
            return new Palette(stair, slab, full, trim, ridge == null ? slab == null ? full : slab : ridge,
                    wall == null ? TofuHousePattern.INFILL : wall.trySetValue(BlockStateProperties.AXIS, Direction.Axis.Y),
                    post == null ? TofuHousePattern.TIMBER : post.setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
        }

        private static BlockState matchingSlab(BlockState stair) {
            var id = BuiltInRegistries.BLOCK.getKey(stair.getBlock());
            var path = id.getPath();
            if (!path.endsWith("_stairs")) {
                return null;
            }
            var matching = BuiltInRegistries.BLOCK.getValue(id.withPath(
                    path.substring(0, path.length() - "_stairs".length()) + "_slab"));
            return matching instanceof SlabBlock ? matching.defaultBlockState() : null;
        }

        private static BlockState common(List<Cell> cells, Predicate<BlockState> matches) {
            var counts = new LinkedHashMap<BlockState, Integer>();
            for (Cell cell : cells) {
                var state = cell.state();
                if (matches.test(state)) {
                    if (state.getBlock() instanceof StairBlock) {
                        state = state.getBlock().defaultBlockState();
                    }
                    counts.merge(state, 1, Integer::sum);
                }
            }
            return counts.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
        }
    }

    private static List<Cell> shed(Footprint footprint, Palette palette, boolean highAtMin) {
        int width = footprint.maxX() - footprint.minX() + 1;
        int depth = footprint.maxZ() - footprint.minZ() + 1;
        boolean acrossX = width <= depth;
        int acrossMin = acrossX ? footprint.minX() : footprint.minZ();
        int alongMin = acrossX ? footprint.minZ() : footprint.minX();
        int acrossWallMin = acrossX ? footprint.wallMinX() : footprint.wallMinZ();
        int acrossWallMax = acrossX ? footprint.wallMaxX() : footprint.wallMaxZ();
        int alongWallMin = acrossX ? footprint.wallMinZ() : footprint.wallMinX();
        int alongWallMax = acrossX ? footprint.wallMaxZ() : footprint.wallMaxX();
        int along = Math.max(width, depth);
        int run = Math.min(width, depth) - 1;
        int rise = Math.min(8, run);
        int eave = footprint.eave();
        var upslope = acrossX ? Direction.EAST : Direction.SOUTH;
        if (highAtMin) {
            upslope = upslope.getOpposite();
        }
        var stair = palette.stair() == null ? palette.slab()
                : palette.stair().setValue(BlockStateProperties.HORIZONTAL_FACING, upslope);
        var slab = palette.slab();
        var soffit = slab.setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP);
        var fullCourse = slab.setValue(BlockStateProperties.SLAB_TYPE, SlabType.DOUBLE);
        var highBeam = palette.post().setValue(BlockStateProperties.AXIS,
                acrossX ? Direction.Axis.Z : Direction.Axis.X);
        var cells = new ArrayList<Cell>();
        for (int step = 0; step <= run; step++) {
            int cross = (highAtMin ? run - step : step) + acrossMin;
            int halfRise = step * rise / run;
            int y = eave + halfRise / 2;
            boolean full = halfRise % 2 != 0;
            boolean nextRises = step < run && (step + 1) * rise / run > halfRise;
            var skin = full ? fullCourse : nextRises ? stair : slab;
            boolean highWall = cross == (highAtMin ? acrossWallMin : acrossWallMax);
            for (int line = alongMin; line < alongMin + along; line++) {
                var pos = acrossX ? new BlockPos(cross, y, line) : new BlockPos(line, y, cross);
                var face = footprint.wallPart(pos, acrossX);
                if (face != null) {
                    boolean post = highWall ? shedPost(line - alongWallMin, alongWallMax - alongWallMin)
                            : shedPost(cross - acrossWallMin, acrossWallMax - acrossWallMin);
                    for (int fill = eave; fill < y; fill++) {
                        boolean cap = fill == y - 1;
                        var state = post ? palette.post() : highWall && cap ? highBeam : palette.wall();
                        boolean timber = post || (highWall && cap);
                        String part = timber ? "frame" : face;
                        String role = timber ? part : HouseComposer.GABLE_WALL_ROLE;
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
        private final Footprint footprint;
        private final Palette palette;
        private final boolean acrossX;
        private final int span;
        private final int length;
        private final int eave;
        private final boolean shallow;
        private final BlockState solidTrim;

        Gable(Footprint footprint, Palette palette) {
            this.footprint = footprint;
            this.palette = palette;
            int width = footprint.maxX() - footprint.minX() + 1;
            int depth = footprint.maxZ() - footprint.minZ() + 1;
            if ((long) width * depth > BuildingSample.MAX_CELLS) {
                throw new IllegalArgumentException("Roof footprint is too large");
            }
            acrossX = width <= depth;
            span = Math.min(width, depth);
            length = Math.max(width, depth);
            eave = footprint.eave() + (palette.trim() == null ? 0 : 1);
            shallow = span > 11 && palette.slab() != null;
            solidTrim = palette.trim() == null ? null
                    : palette.trim().trySetValue(BlockStateProperties.SLAB_TYPE, SlabType.DOUBLE);
        }

        List<Cell> buildFlat(int thickness) {
            if ((long) span * length * thickness > BuildingSample.MAX_CELLS) {
                throw new IllegalArgumentException("Roof exceeds " + BuildingSample.MAX_CELLS + " blocks");
            }
            var cells = new ArrayList<Cell>();
            for (int cross = 0; cross < span; cross++) {
                for (int along = 0; along < length; along++) {
                    var base = pos(cross, eave, along);
                    if (palette.trim() != null) {
                        if (footprint.wallPart(base, acrossX) != null) {
                            cells.add(cell(cross, eave - 1, along, palette.full(), "backing"));
                        } else if (cross == 0 || cross == span - 1 || along == 0 || along == length - 1) {
                            cells.add(cell(cross, eave - 1, along, palette.trim(), "trim"));
                        }
                    }
                    for (int layer = 0; layer < thickness; layer++) {
                        cells.add(cell(cross, eave + layer, along,
                                layer == thickness - 1 ? palette.ridge() : palette.full(), PART));
                    }
                }
            }
            return cells;
        }

        List<Cell> build(boolean dormer) {
            var cells = new ArrayList<Cell>();
            for (int cross = 0; cross < span; cross++) {
                int rise = Math.min(cross, span - 1 - cross);
                boolean ridge = rise == (span - 1) / 2;
                var inward = upSlope(cross);
                var skin = ridge ? palette.ridge() : !shallow || rise == 0 ? stair(inward)
                        : rise % 2 == 0 ? palette.slab() : palette.full();
                int top = height(rise);
                int downslopeTop = height(Math.max(0, rise - 1));
                for (int along = 0; along < length; along++) {
                    boolean rake = along == 0 || along == length - 1;
                    var pos = pos(cross, top, along);
                    String wallPart = footprint.wallPart(pos, acrossX);
                    if (wallPart != null) {
                        for (int y = footprint.eave(); y < top; y++) {
                            if (rake && y == top - 1 && solidTrim != null && solidTrim.isSolidRender()) {
                                cells.add(cell(cross, y, along, solidTrim, "trim"));
                            } else {
                                var state = ridge ? palette.post() : palette.wall();
                                cells.add(new Cell(pos.atY(y), state, HouseComposer.GABLE_WALL_ROLE, wallPart));
                            }
                        }
                    } else if (rake) {
                        if (palette.trim() != null || top > downslopeTop) {
                            var soffit = palette.trim() != null ? palette.trim() : palette.full();
                            for (int y = Math.max(footprint.eave(), downslopeTop - 1); y < top - 1; y++) {
                                cells.add(cell(cross, y, along, palette.full(), "backing"));
                            }
                            cells.add(cell(cross, top - 1, along, soffit, palette.trim() == null ? "backing" : "trim"));
                        }
                    } else if (rise > 0) {
                        int bottom = rise == 1 ? eave : downslopeTop - 1;
                        for (int y = bottom; y < top; y++) {
                            cells.add(cell(cross, y, along, palette.full(), "backing"));
                        }
                    } else if (palette.trim() != null) {
                        cells.add(cell(cross, top - 1, along, palette.trim(), "trim"));
                    }
                    cells.add(new Cell(pos, skin, PART, PART));
                    if (cells.size() > BuildingSample.MAX_CELLS) {
                        throw new IllegalArgumentException("Roof exceeds " + BuildingSample.MAX_CELLS + " blocks");
                    }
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
                    var cover = side == 0 ? palette.ridge() : stair(side < 0 ? right : right.getOpposite());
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
            return palette.stair() == null ? palette.full()
                    : palette.stair().setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
        }

        private Cell cell(int cross, int y, int along, BlockState state, String role) {
            return new Cell(pos(cross, y, along), state, role, PART);
        }

        private BlockPos pos(int cross, int y, int along) {
            int x = (acrossX ? cross : along) + footprint.minX();
            int z = (acrossX ? along : cross) + footprint.minZ();
            return new BlockPos(x, y, z);
        }
    }
}

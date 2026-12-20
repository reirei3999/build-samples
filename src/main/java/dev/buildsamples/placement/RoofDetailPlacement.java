package dev.buildsamples.placement;

import dev.buildsamples.api.BuildingSample.Cell;
import dev.buildsamples.placement.RoofDetails.Alignment;
import dev.buildsamples.placement.RoofDetails.ChimneyStyle;
import dev.buildsamples.placement.RoofDetails.DormerPosition;
import dev.buildsamples.placement.RoofDetails.DormerStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

final class RoofDetailPlacement {
    private final Map<BlockPos, Cell> cells;
    private final Map<BlockPos, Integer> heights = new HashMap<>();
    private final Set<BlockPos> occupied = new HashSet<>();
    private final int minX;
    private final int maxX;
    private final int minZ;
    private final int maxZ;

    private RoofDetailPlacement(Map<BlockPos, Cell> cells, Optional<TofuHousePattern.Spec> tofuSpec) {
        this.cells = cells;
        var roof = new ArrayList<Cell>();
        int top = cells.keySet().stream().mapToInt(BlockPos::getY).max().orElseThrow();
        for (var cell : cells.values()) {
            var pos = column(cell.offset());
            if (tofuSpec.isPresent()) {
                var spec = tofuSpec.orElseThrow();
                if (pos.getX() < 0 || pos.getX() >= spec.width() || pos.getZ() < 0 || pos.getZ() >= spec.depth()) {
                    continue;
                }
            }
            if (cell.part().equals(HouseComposer.CHIMNEY_PART)
                    || cell.part().equals(HouseComposer.ATTIC_WINDOW_PART)) {
                occupied.add(pos);
            } else if (cell.part().equals("roof") || HouseComposer.isRoofFramePart(cell.part())
                    || cell.role().equals("roof")) {
                roof.add(cell);
            }
        }
        var surface = roof.isEmpty()
                ? cells.values().stream().filter(cell -> cell.offset().getY() == top).toList() : roof;
        for (var cell : surface) {
            heights.merge(column(cell.offset()), cell.offset().getY(), Math::max);
        }
        // A non-roof block above a roof cell is still part of that column's surface.
        for (var pos : cells.keySet()) {
            heights.computeIfPresent(column(pos), (key, height) -> Math.max(height, pos.getY()));
        }
        minX = heights.keySet().stream().mapToInt(BlockPos::getX).min().orElseThrow();
        maxX = heights.keySet().stream().mapToInt(BlockPos::getX).max().orElseThrow();
        minZ = heights.keySet().stream().mapToInt(BlockPos::getZ).min().orElseThrow();
        maxZ = heights.keySet().stream().mapToInt(BlockPos::getZ).max().orElseThrow();
    }

    static void add(Map<BlockPos, Cell> cells, RoofDetails details, Optional<TofuHousePattern.Spec> tofuSpec) {
        if (cells.isEmpty()) {
            return;
        }
        var roof = new RoofDetailPlacement(cells, tofuSpec);
        if (details.chimney() != ChimneyStyle.NONE) {
            roof.chimney(details);
        }
        if (details.dormer() != DormerStyle.NONE) {
            roof.dormers(details);
        }
    }

    private void chimney(RoofDetails details) {
        var style = details.chimney();
        boolean twin = style == ChimneyStyle.TWIN_FLUE;
        int width = twin && maxX > minX ? 2 : 1;
        int depth = twin && width == 1 && maxZ > minZ ? 2 : 1;
        var ideal = new BlockPos(align(minX, maxX - width + 1, details.chimneyX()), 0,
                align(minZ, maxZ - depth + 1, details.chimneyZ()));
        var candidates = heights.keySet().stream().filter(pos -> available(chimneyFootprint(pos, width, depth))).toList();
        boolean fullSize = !candidates.isEmpty();
        var anchor = nearest(fullSize ? candidates : heights.keySet(), ideal);
        if (anchor == null) {
            return;
        }
        var footprint = fullSize ? chimneyFootprint(anchor, width, depth) : List.of(anchor);
        int top = top(footprint);
        var body = style == ChimneyStyle.STONE_BRICK ? Blocks.STONE_BRICKS : Blocks.BRICKS;
        var cap = style == ChimneyStyle.STONE_BRICK ? Blocks.POLISHED_ANDESITE_SLAB : Blocks.STONE_BRICK_SLAB;
        for (int i = 0; i < footprint.size(); i++) {
            var pos = footprint.get(i);
            int capY = top + 2 + i;
            for (int y = heights.get(pos) + 1; y < capY; y++) {
                put(pos, y, body.defaultBlockState(), "wall", HouseComposer.CHIMNEY_PART);
            }
            put(pos, capY, cap.defaultBlockState(), "trim", HouseComposer.CHIMNEY_PART);
        }
        occupied.addAll(footprint);
    }

    private static List<BlockPos> chimneyFootprint(BlockPos pos, int width, int depth) {
        return width == 2 ? List.of(pos, pos.east()) : depth == 2 ? List.of(pos, pos.south()) : List.of(pos);
    }

    private void dormers(RoofDetails details) {
        var outward = switch (details.dormerFace()) {
            case NORTH -> Direction.NORTH;
            case EAST -> Direction.EAST;
            case SOUTH -> Direction.SOUTH;
            case WEST -> Direction.WEST;
        };
        var right = outward.getCounterClockWise();
        var origin = switch (details.dormerFace()) {
            case NORTH -> new BlockPos(maxX, 0, minZ);
            case EAST -> new BlockPos(maxX, 0, maxZ);
            case SOUTH -> new BlockPos(minX, 0, maxZ);
            case WEST -> new BlockPos(minX, 0, minZ);
        };
        boolean alongX = outward.getAxis() == Direction.Axis.Z;
        int width = (alongX ? maxX - minX : maxZ - minZ) + 1;
        int depth = (alongX ? maxZ - minZ : maxX - minX) + 1;
        int span = Math.min(width, 3);
        int length = depth > 1 ? 2 : 1;
        var inward = outward.getOpposite();
        if (details.dormerPosition() == DormerPosition.DOUBLE && width >= 2 * span + 1) {
            for (int row = Math.min(1, depth - length); row <= depth - length; row++) {
                var front = origin.relative(inward, row);
                int inset = width >= 2 * span + 3 ? 1 : 0;
                var left = dormerFootprint(front.relative(right, inset), right, inward, span, length);
                var other = dormerFootprint(front.relative(right, width - span - inset), right, inward, span, length);
                if (available(left) && available(other)) {
                    dormer(left, span, outward, right, details.dormer());
                    dormer(other, span, outward, right, details.dormer());
                    return;
                }
            }
        }
        int offset = switch (details.dormerPosition()) {
            case LEFT -> 0;
            case CENTER, DOUBLE -> (width - span) / 2;
            case RIGHT -> width - span;
        };
        var ideal = origin.relative(right, offset).relative(inward, Math.min(1, depth - length));
        var anchor = nearest(heights.keySet().stream()
                .filter(pos -> available(dormerFootprint(pos, right, inward, span, length))).toList(), ideal);
        if (anchor != null) {
            dormer(dormerFootprint(anchor, right, inward, span, length), span, outward, right, details.dormer());
            return;
        }
        anchor = nearest(heights.keySet(), ideal);
        if (anchor != null) {
            dormer(List.of(anchor), 1, outward, right, details.dormer());
        }
    }

    private static List<BlockPos> dormerFootprint(BlockPos front, Direction right, Direction inward, int span, int length) {
        var footprint = new ArrayList<BlockPos>(span * length);
        for (int j = 0; j < length; j++) {
            for (int i = 0; i < span; i++) {
                footprint.add(front.relative(inward, j).relative(right, i));
            }
        }
        return footprint;
    }

    private void dormer(List<BlockPos> footprint, int span, Direction outward, Direction right, DormerStyle style) {
        int top = top(footprint);
        int windowX = (span - 1) / 2;
        for (int i = 0; i < footprint.size(); i++) {
            var pos = footprint.get(i);
            boolean window = i == windowX;
            for (int y = heights.get(pos) + 1; y <= top + 1; y++) {
                put(pos, y, window && y == top + 1 ? Blocks.SPRUCE_PLANKS.defaultBlockState()
                        : Blocks.STRIPPED_SPRUCE_WOOD.defaultBlockState(), window && y == top + 1 ? "trim" : "wall",
                        HouseComposer.ATTIC_WINDOW_PART);
            }
            put(pos, top + 2, window ? Blocks.GLASS.defaultBlockState() : Blocks.STRIPPED_SPRUCE_WOOD.defaultBlockState(),
                    window ? "window" : "wall", HouseComposer.ATTIC_WINDOW_PART);
            int x = i % span;
            boolean gabled = style == DormerStyle.GABLED;
            boolean ridge = gabled && span == 3 && x == 1;
            if (ridge) {
                put(pos, top + 3, Blocks.SPRUCE_PLANKS.defaultBlockState(), "trim", HouseComposer.ATTIC_WINDOW_PART);
            }
            var facing = !gabled || span < 3 ? outward.getOpposite() : x == 0 ? right : right.getOpposite();
            var cover = ridge || !gabled && i >= span
                    ? Blocks.SPRUCE_SLAB.defaultBlockState()
                    : Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
            put(pos, top + 3 + (ridge ? 1 : 0), cover, "roof", HouseComposer.ATTIC_WINDOW_PART);
        }
        occupied.addAll(footprint);
    }

    private int top(List<BlockPos> footprint) {
        return footprint.stream().mapToInt(heights::get).max().orElseThrow();
    }

    private boolean available(List<BlockPos> footprint) {
        return footprint.stream().allMatch(pos -> heights.containsKey(pos) && !occupied.contains(pos));
    }

    private BlockPos nearest(Iterable<BlockPos> candidates, BlockPos ideal) {
        BlockPos best = null;
        int distance = Integer.MAX_VALUE;
        for (var pos : candidates) {
            int delta = Math.abs(pos.getX() - ideal.getX()) + Math.abs(pos.getZ() - ideal.getZ());
            if (!occupied.contains(pos) && (delta < distance || delta == distance && pos.compareTo(best) < 0)) {
                best = pos;
                distance = delta;
            }
        }
        return best;
    }

    private void put(BlockPos column, int y, BlockState state, String role, String part) {
        var pos = column.atY(y);
        cells.put(pos, new Cell(pos, state, role, part));
    }

    private static BlockPos column(BlockPos pos) {
        return pos.atY(0);
    }

    private static int align(int min, int max, Alignment alignment) {
        int inset = max - min >= 4 ? 1 : 0;
        return switch (alignment) {
            case NEGATIVE -> min + inset;
            case CENTER -> min + (max - min) / 2;
            case POSITIVE -> max - inset;
        };
    }
}

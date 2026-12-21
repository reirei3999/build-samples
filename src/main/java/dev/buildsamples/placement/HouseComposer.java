package dev.buildsamples.placement;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.api.BuildingSample.Cell;
import dev.buildsamples.swap.Replacement;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class HouseComposer {
    public static final int MAX_SELECTIONS = 24;
    public static final String CHIMNEY_PART = "chimney";
    public static final String ATTIC_WINDOW_PART = "attic_window";
    static final String GABLE_WALL_ROLE = "gable_wall";

    private HouseComposer() {}

    public record Selection(String part, Identifier donor) {}

    public record Draft(Identifier base, List<Selection> selections, Optional<TofuHousePattern.Spec> tofuSpec,
                        RoofDetails roofDetails) {
        public Draft {
            selections = List.copyOf(selections);
        }

        public Draft(Identifier base, List<Selection> selections) {
            this(base, selections, Optional.empty());
        }

        public Draft(Identifier base, List<Selection> selections, Optional<TofuHousePattern.Spec> tofuSpec) {
            this(base, selections, tofuSpec, RoofDetails.NONE);
        }
    }

    public static BuildingSample withParts(BuildingSample sample) {
        if (sample.cells().stream().anyMatch(cell -> isSwappablePart(cell.part()))) {
            return sample;
        }
        var roofHeights = sample.cells().stream().filter(cell -> cell.role().equals("roof"))
                .mapToInt(cell -> cell.offset().getY()).summaryStatistics();
        if (roofHeights.getCount() == 0 || sample.cells().stream().noneMatch(cell -> cell.role().equals("floor"))) {
            return sample;
        }
        int lowestRoof = roofHeights.getMin();
        int highestWindow = sample.cells().stream().filter(cell -> cell.role().equals("window"))
                .mapToInt(cell -> cell.offset().getY()).filter(y -> y <= lowestRoof).max().orElse(lowestRoof - 2);
        int eave = Math.clamp(highestWindow + 2, lowestRoof, roofHeights.getMax());
        var facade = sample.cells().stream()
                .filter(cell -> cell.offset().getY() <= eave && isFacade(cell.role())).toList();
        if (facade.isEmpty()) {
            return sample;
        }
        var bounds = Bounds.of(facade);
        if (bounds.width() < 2 || bounds.depth() < 2) {
            return sample;
        }
        var walls = facade.stream().filter(cell -> cell.role().equals("wall")).toList();
        var wallBounds = walls.isEmpty() ? bounds : Bounds.of(walls);
        var cells = sample.cells().stream().map(cell -> {
            if (!cell.part().isEmpty()) {
                return cell;
            }
            var pos = cell.offset();
            String part = "";
            if (cell.role().equals("floor")) {
                part = "floor_" + pos.getY();
            } else if (pos.getY() > eave
                    || (pos.getY() == eave && !isFacade(cell.role()))) {
                part = "roof";
            } else if (isFacade(cell.role())) {
                part = cell.role() + "_" + face(pos, cell.role().equals("wall") ? wallBounds : bounds);
            }
            return part.isEmpty() ? cell : new Cell(pos, cell.state(), cell.role(), part);
        }).toList();
        return new BuildingSample(sample.id(), sample.category(), cells);
    }

    public static List<String> parts(BuildingSample sample) {
        return withParts(sample).cells().stream().map(HouseComposer::slotPart).filter(HouseComposer::isSwappablePart)
                .distinct().sorted().toList();
    }

    static boolean isRoofFramePart(String part) {
        return part.equals("frame") || part.equals("timber");
    }

    static boolean isRoofPart(String part) {
        return part.equals("roof") || part.equals("roof_seal") || isRoofFramePart(part);
    }

    static boolean isRoofCell(Cell cell) {
        return isRoofPart(cell.part()) || cell.role().equals(GABLE_WALL_ROLE);
    }

    private static String slotPart(Cell cell) {
        return isRoofPart(cell.part()) ? "roof" : cell.part();
    }

    private static boolean isSwappablePart(String part) {
        return !part.isEmpty() && !part.equals(CHIMNEY_PART) && !part.equals(ATTIC_WINDOW_PART);
    }

    public static Category donorCategory(String part) {
        if (part.equals("roof")) {
            return Category.ROOF;
        }
        if (part.startsWith("floor_")) {
            try {
                Integer.parseInt(part.substring("floor_".length()));
                return Category.FLOOR;
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Unknown house part: " + part, e);
            }
        }
        int split = part.indexOf('_');
        if (split > 0) {
            String kind = part.substring(0, split);
            if (List.of("north", "east", "south", "west").contains(part.substring(split + 1))) {
                if (kind.equals("wall")) {
                    return Category.WALL;
                }
                if (kind.equals("window")) {
                    return Category.WINDOW;
                }
            }
        }
        throw new IllegalArgumentException("Unknown house part: " + part);
    }

    public static BuildingSample compose(Draft draft, Function<Identifier, BuildingSample> find) {
        var tofuSpec = draft.tofuSpec();
        var base = withParts(tofuSpec.map(TofuHousePattern::generate)
                .orElseGet(() -> find.apply(draft.base())));
        if (draft.selections().size() > MAX_SELECTIONS) {
            throw new IllegalArgumentException("Too many house part selections");
        }
        var slots = new LinkedHashMap<String, List<Cell>>();
        for (Cell cell : base.cells()) {
            String part = slotPart(cell);
            if (isSwappablePart(part)) {
                slots.computeIfAbsent(part, ignored -> new ArrayList<>()).add(cell);
            }
        }
        if (slots.isEmpty()) {
            throw new IllegalArgumentException("The base sample has no house parts");
        }
        var donors = new LinkedHashMap<String, BuildingSample>();
        for (Selection selection : draft.selections()) {
            String part = selection.part();
            Category expected = donorCategory(part);
            if (!slots.containsKey(part) || donors.containsKey(part)) {
                throw new IllegalArgumentException("Missing or duplicate house part: " + part);
            }
            var donor = find.apply(selection.donor());
            if (donor.category() != expected) {
                throw new IllegalArgumentException("Expected a " + expected.getSerializedName() + " donor for " + part);
            }
            donors.put(part, donor);
        }
        var result = new LinkedHashMap<BlockPos, Cell>();
        var roofDonor = donors.remove("roof");
        for (Cell cell : base.cells()) {
            if (roofDonor == null || !isRoofCell(cell)) {
                result.put(cell.offset(), verticalPost(cell));
            }
        }
        if (roofDonor != null) {
            var footprint = tofuSpec.map(TofuRoof.Footprint::of)
                    .orElseGet(() -> roofFootprint(slots.get("roof"), result.values().stream().toList()));
            for (var cell : TofuRoof.fit(footprint, roofDonor)) {
                add(result, cell.part(), cell.offset(), cell);
            }
        }
        donors.keySet().stream().sorted().forEach(part -> {
            var target = result.values().stream().filter(cell -> cell.part().equals(part)).toList();
            if (target.isEmpty()) {
                return;
            }
            target.forEach(cell -> result.remove(cell.offset()));
            var donor = donors.get(part);
            switch (donor.category()) {
                case FLOOR -> fitFloor(result, part, target, donor);
                case WALL, WINDOW -> fitFace(result, part, target, donor);
                default -> throw new IllegalArgumentException("Invalid house donor: " + donor.id());
            }
            for (Cell cell : target) {
                if (tofuSpec.isPresent() || cell.role().equals(GABLE_WALL_ROLE) || donor.category() == Category.WINDOW) {
                    result.compute(cell.offset(), (pos, fitted) ->
                            fitted == null || donor.category() != Category.WINDOW && fitted.state().isAir() ? cell : fitted);
                }
            }
        });
        if (draft.roofDetails().enabled()) {
            RoofDetailPlacement.add(result, draft.roofDetails(), tofuSpec);
        }
        return new BuildingSample(base.id(), base.category(), List.copyOf(result.values()))
                .validate().getOrThrow(IllegalArgumentException::new);
    }

    public static BuildingSample bake(BuildingSample composition, Identifier id, List<Replacement> rules) {
        return new BuildingSample(id, composition.category(), composition.cells().stream()
                .map(cell -> verticalPost(new Cell(cell.offset(), Replacement.apply(rules, cell),
                        cell.role(), cell.part()))).toList());
    }

    private static TofuRoof.Footprint roofFootprint(List<Cell> roof, List<Cell> remaining) {
        var bounds = Bounds.of(roof);
        var facade = remaining.stream().filter(cell -> cell.offset().getY() < bounds.minY()
                && isFacade(cell.role())).toList();
        var walls = facade.isEmpty() ? bounds : Bounds.of(facade);
        return new TofuRoof.Footprint(bounds.minX(), bounds.maxX(), bounds.minZ(), bounds.maxZ(), bounds.minY(),
                Math.clamp(walls.minX(), bounds.minX(), bounds.maxX()),
                Math.clamp(walls.maxX(), bounds.minX(), bounds.maxX()),
                Math.clamp(walls.minZ(), bounds.minZ(), bounds.maxZ()),
                Math.clamp(walls.maxZ(), bounds.minZ(), bounds.maxZ()));
    }

    private static boolean isFacade(String role) {
        return role.equals("wall") || role.equals("window");
    }

    private static String face(BlockPos pos, Bounds bounds) {
        int north = pos.getZ() - bounds.minZ();
        int south = bounds.maxZ() - pos.getZ();
        int east = bounds.maxX() - pos.getX();
        int west = pos.getX() - bounds.minX();
        int min = Math.min(Math.min(north, south), Math.min(east, west));
        if (min == north) {
            return "north";
        }
        if (min == south) {
            return "south";
        }
        return min == east ? "east" : "west";
    }

    private static void fitFloor(LinkedHashMap<BlockPos, Cell> result, String part, List<Cell> target,
                                 BuildingSample donor) {
        var source = Bounds.of(donor.cells());
        var dest = Bounds.of(target);
        var columns = new HashMap<PlanePoint, List<Cell>>();
        for (Cell cell : donor.cells()) {
            var point = new PlanePoint(cell.offset().getX(), cell.offset().getZ());
            columns.computeIfAbsent(point, ignored -> new ArrayList<>()).add(cell);
        }
        for (Cell cell : target) {
            addColumn(result, part, source, dest, columns, cell.offset().getX(), cell.offset().getZ());
        }
    }

    private static void addColumn(LinkedHashMap<BlockPos, Cell> result, String part, Bounds source, Bounds dest,
                                  HashMap<PlanePoint, List<Cell>> columns, int x, int z) {
        var point = new PlanePoint(scale(x, dest.minX(), dest.width(), source.minX(), source.width()),
                scale(z, dest.minZ(), dest.depth(), source.minZ(), source.depth()));
        var column = columns.get(point);
        if (column != null) {
            for (Cell cell : column) {
                var pos = new BlockPos(x, dest.minY() + cell.offset().getY() - source.minY(), z);
                add(result, part, pos, cell);
            }
        }
    }

    private static void fitFace(LinkedHashMap<BlockPos, Cell> result, String part, List<Cell> target,
                                BuildingSample donor) {
        var facing = switch (part.substring(part.indexOf('_') + 1)) {
            case "east" -> Rotation.CLOCKWISE_90;
            case "south" -> Rotation.CLOCKWISE_180;
            case "west" -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
        var outward = new SampleTransform(facing, Mirror.NONE);
        var inverse = switch (facing) {
            case CLOCKWISE_90 -> Rotation.COUNTERCLOCKWISE_90;
            case COUNTERCLOCKWISE_90 -> Rotation.CLOCKWISE_90;
            default -> facing;
        };
        var inward = new SampleTransform(inverse, Mirror.NONE);
        var normalized = target.stream().map(cell -> transform(cell, inward)).toList();
        var donorBounds = Bounds.of(donor.cells());
        var facingDonor = donorBounds.depth() > donorBounds.width()
                ? donor.cells().stream().map(cell -> transform(cell,
                        new SampleTransform(Rotation.COUNTERCLOCKWISE_90, Mirror.NONE))).toList()
                : donor.cells();
        boolean window = donor.category() == Category.WINDOW;
        var donorCells = window ? windowSlice(facingDonor) : facingDonor;
        var donorSurface = Bounds.of(donorCells);
        var glazing = window ? donorCells.stream().filter(HouseComposer::isGlazing).toList() : List.<Cell>of();
        if (window && glazing.isEmpty()) {
            glazing = donorCells.stream().filter(cell -> cell.role().equals("window")).toList();
            if (glazing.isEmpty()) {
                return;
            }
            donorCells = glazing;
        }
        var source = glazing.isEmpty() ? donorSurface : Bounds.of(glazing);
        var pixels = new HashMap<PlanePoint, List<Cell>>();
        for (Cell cell : donorCells) {
            var pos = cell.offset();
            pixels.computeIfAbsent(new PlanePoint(pos.getX(), pos.getY()), ignored -> new ArrayList<>()).add(cell);
        }
        var glazingRows = new TreeMap<Integer, TreeMap<Integer, Cell>>();
        if (window) {
            for (Cell cell : glazing) {
                if (isGlazing(cell)) {
                    var pos = cell.offset();
                    glazingRows.computeIfAbsent(pos.getY(), ignored -> new TreeMap<>()).put(pos.getX(), cell);
                }
            }
        }
        for (var section : window ? windowOpenings(normalized) : List.of(normalized)) {
            fitFaceSection(result, part, section, outward, source, donorSurface.maxZ(), pixels, glazingRows);
        }
    }

    private static List<Cell> windowSlice(List<Cell> donor) {
        var cellsByDepth = new HashMap<Integer, Integer>();
        var glazingByDepth = new HashMap<Integer, Integer>();
        for (Cell cell : donor) {
            int depth = cell.offset().getZ();
            cellsByDepth.merge(depth, 1, Integer::sum);
            if (isGlazing(cell)) {
                glazingByDepth.merge(depth, 1, Integer::sum);
            }
        }
        var counts = glazingByDepth.isEmpty() ? cellsByDepth : glazingByDepth;
        int depth = 0;
        int mostBlocks = 0;
        for (var layer : counts.entrySet()) {
            if (layer.getValue() > mostBlocks || layer.getValue() == mostBlocks && layer.getKey() > depth) {
                depth = layer.getKey();
                mostBlocks = layer.getValue();
            }
        }
        int sliceDepth = depth;
        return donor.stream().filter(cell -> cell.offset().getZ() == sliceDepth).toList();
    }

    private static boolean isGlazing(Cell cell) {
        var block = cell.state().getBlock();
        return block == Blocks.GLASS || block == Blocks.GLASS_PANE || block == Blocks.TINTED_GLASS
                || block instanceof StainedGlassBlock || block instanceof IronBarsBlock;
    }

    private static List<List<Cell>> windowOpenings(List<Cell> target) {
        var remaining = new LinkedHashMap<PlanePoint, List<Cell>>();
        for (Cell cell : target) {
            var pos = cell.offset();
            remaining.computeIfAbsent(new PlanePoint(pos.getX(), pos.getY()), ignored -> new ArrayList<>()).add(cell);
        }
        var openings = new ArrayList<List<Cell>>();
        while (!remaining.isEmpty()) {
            var first = remaining.firstEntry().getKey();
            var opening = new ArrayList<>(remaining.remove(first));
            var frontier = new ArrayDeque<PlanePoint>();
            frontier.add(first);
            while (!frontier.isEmpty()) {
                var point = frontier.removeFirst();
                int x = point.first();
                int y = point.second();
                for (var neighbor : List.of(new PlanePoint(x - 1, y), new PlanePoint(x + 1, y),
                        new PlanePoint(x, y - 1), new PlanePoint(x, y + 1))) {
                    var cells = remaining.remove(neighbor);
                    if (cells != null) {
                        opening.addAll(cells);
                        frontier.add(neighbor);
                    }
                }
            }
            openings.add(opening);
        }
        return openings;
    }

    private static void fitFaceSection(LinkedHashMap<BlockPos, Cell> result, String part, List<Cell> target,
                                       SampleTransform outward, Bounds source, int donorBack,
                                       HashMap<PlanePoint, List<Cell>> pixels,
                                       TreeMap<Integer, TreeMap<Integer, Cell>> glazingRows) {
        var dest = Bounds.of(target);
        var surface = new LinkedHashMap<PlanePoint, Cell>();
        var windowDepth = glazingRows.isEmpty() ? Set.<BlockPos>of()
                : target.stream().map(Cell::offset).collect(Collectors.toSet());
        for (Cell cell : target) {
            var pos = cell.offset();
            surface.merge(new PlanePoint(pos.getX(), pos.getY()), cell,
                    (left, right) -> left.offset().getZ() <= right.offset().getZ() ? left : right);
        }
        for (var entry : surface.entrySet()) {
            int x = entry.getKey().first();
            int y = entry.getKey().second();
            int sourceX = scale(x, dest.minX(), dest.width(), source.minX(), source.width());
            int sourceY = scale(y, dest.minY(), dest.height(), source.minY(), source.height());
            var receiver = entry.getValue();
            int depth = receiver.offset().getZ();
            if (!glazingRows.isEmpty()) {
                var glass = closest(closest(glazingRows, sourceY), sourceX);
                var fitted = outward.offset(receiver.offset());
                add(result, part, fitted, transform(glass, outward));
                clearWindowBacking(result, part, receiver.offset(), outward, windowDepth);
                continue;
            }
            var pixel = pixels.get(new PlanePoint(sourceX, sourceY));
            if (pixel != null) {
                for (Cell cell : pixel) {
                    var fitted = new BlockPos(x, y, depth + cell.offset().getZ() - donorBack);
                    var turned = transform(cell, outward);
                    if (receiver.role().equals(GABLE_WALL_ROLE)) {
                        turned = new Cell(turned.offset(), turned.state(), GABLE_WALL_ROLE, part);
                    }
                    add(result, part, outward.offset(fitted), turned);
                }
            }
        }
    }

    private static <T> T closest(TreeMap<Integer, T> values, int key) {
        var below = values.floorEntry(key);
        var above = values.ceilingEntry(key);
        return (below == null || above != null && above.getKey() - key < key - below.getKey()
                ? above : below).getValue();
    }

    private static void clearWindowBacking(LinkedHashMap<BlockPos, Cell> result, String part, BlockPos surface,
                                           SampleTransform outward, Set<BlockPos> windowDepth) {
        var wallPart = "wall" + part.substring("window".length());
        for (int z = surface.getZ() + 1; ; z++) {
            var depth = new BlockPos(surface.getX(), surface.getY(), z);
            var pos = outward.offset(depth);
            var backing = result.get(pos);
            if (backing == null && windowDepth.contains(depth)) {
                add(result, "", pos, new Cell(pos, Blocks.AIR.defaultBlockState(), ""));
                continue;
            }
            if (backing == null || !backing.state().isSolidRender()
                    || !(backing.part().equals(wallPart) || (backing.part().isEmpty()
                    && (backing.role().equals("wall") || backing.role().equals("frame") || backing.role().isEmpty())))) {
                return;
            }
            result.put(pos, new Cell(pos, Blocks.AIR.defaultBlockState(), ""));
        }
    }

    private static Cell transform(Cell cell, SampleTransform transform) {
        return new Cell(transform.offset(cell.offset()), transform.state(cell.state()), cell.role(), cell.part());
    }

    private static void add(LinkedHashMap<BlockPos, Cell> result, String part, BlockPos pos, Cell source) {
        result.putIfAbsent(pos, verticalPost(new Cell(pos, source.state(), source.role(), part)));
        if (result.size() > BuildingSample.MAX_CELLS) {
            throw new IllegalArgumentException("Composition exceeds " + BuildingSample.MAX_CELLS + " blocks");
        }
    }

    private static Cell verticalPost(Cell cell) {
        if (!cell.role().equals("pillar") && !cell.role().equals("post")) {
            return cell;
        }
        BlockState state = cell.state().trySetValue(BlockStateProperties.AXIS, Direction.Axis.Y);
        return state == cell.state() ? cell : new Cell(cell.offset(), state, cell.role(), cell.part());
    }

    private static int scale(int coordinate, int destMin, int destSize, int sourceMin, int sourceSize) {
        return sourceMin + (int) (((2L * (coordinate - destMin) + 1) * sourceSize) / (2L * destSize));
    }

    private record PlanePoint(int first, int second) {}

    private record Bounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        static Bounds of(List<Cell> cells) {
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            for (Cell cell : cells) {
                var pos = cell.offset();
                minX = Math.min(minX, pos.getX());
                minY = Math.min(minY, pos.getY());
                minZ = Math.min(minZ, pos.getZ());
                maxX = Math.max(maxX, pos.getX());
                maxY = Math.max(maxY, pos.getY());
                maxZ = Math.max(maxZ, pos.getZ());
            }
            return new Bounds(minX, minY, minZ, maxX, maxY, maxZ);
        }

        int width() { return maxX - minX + 1; }

        int height() { return maxY - minY + 1; }

        int depth() { return maxZ - minZ + 1; }
    }
}

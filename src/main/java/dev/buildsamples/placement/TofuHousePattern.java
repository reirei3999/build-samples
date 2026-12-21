package dev.buildsamples.placement;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.api.BuildingSample.Cell;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

public final class TofuHousePattern {
    public static final Identifier ID = Identifier.fromNamespaceAndPath("build_samples", "tofu_house");
    static final BlockState INFILL = Blocks.CALCITE.defaultBlockState();
    static final BlockState TIMBER = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();

    private TofuHousePattern() {}

    public record Spec(int width, int depth, int floorHeight, int floors) {
        private static final int MIN_SIZE = 5;
        private static final int MAX_SIZE = 17;
        private static final int MIN_FLOOR_HEIGHT = 3;
        private static final int MAX_FLOOR_HEIGHT = 6;
        private static final int MAX_FLOORS = 3;
        public static final Spec DEFAULT = new Spec(7, 7, 4, 1);

        public Spec {
            check("width", width, MIN_SIZE, MAX_SIZE);
            check("depth", depth, MIN_SIZE, MAX_SIZE);
            check("floor height", floorHeight, MIN_FLOOR_HEIGHT, MAX_FLOOR_HEIGHT);
            check("floors", floors, 1, MAX_FLOORS);
        }

        private static void check(String name, int value, int min, int max) {
            if (value < min || value > max) {
                throw new IllegalArgumentException("Tofu house " + name + " must be between " + min + " and " + max);
            }
        }

        public Spec withWidth(int value) {
            return new Spec(Math.clamp(value, MIN_SIZE, MAX_SIZE), depth, floorHeight, floors);
        }

        public Spec withDepth(int value) {
            return new Spec(width, Math.clamp(value, MIN_SIZE, MAX_SIZE), floorHeight, floors);
        }

        public Spec withFloorHeight(int value) {
            return new Spec(width, depth, Math.clamp(value, MIN_FLOOR_HEIGHT, MAX_FLOOR_HEIGHT), floors);
        }

        public Spec withFloors(int value) {
            return new Spec(width, depth, floorHeight, Math.clamp(value, 1, MAX_FLOORS));
        }

        public String floorPart(int story) {
            return "floor_" + story * floorHeight;
        }

        int eaveY() {
            return floors * floorHeight;
        }
    }

    public static BuildingSample generate(Spec spec) {
        var cells = new ArrayList<Cell>();
        int lastX = spec.width() - 1;
        int lastZ = spec.depth() - 1;
        int entrance = lastX / 2;
        for (int story = 0; story < spec.floors(); story++) {
            int baseY = story * spec.floorHeight();
            addFloor(cells, spec, story);
            for (int y = 1; y < spec.floorHeight(); y++) {
                for (int x = 0; x <= lastX; x++) {
                    if (x == 0 || x == lastX) {
                        cells.add(new Cell(new BlockPos(x, baseY + y, 0), TIMBER, "pillar"));
                        cells.add(new Cell(new BlockPos(x, baseY + y, lastZ), TIMBER, "pillar"));
                    } else {
                        boolean window = windowHeight(y, spec, lastX) && windowBay(x, lastX);
                        addFacade(cells, x, baseY + y, 0, "north", window);
                        if (story == 0 && y <= 2 && x == entrance) {
                            var door = Blocks.SPRUCE_DOOR.defaultBlockState()
                                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH)
                                    .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF,
                                            y == 1 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER);
                            cells.add(new Cell(new BlockPos(x, y, lastZ), door, "door"));
                        } else {
                            boolean southWindow = story == 0 && lastX < 8
                                    ? windowHeight(y, spec, lastX) && Math.min(x, lastX - x) == Math.max(1, lastX / 4)
                                    : window;
                            addFacade(cells, x, baseY + y, lastZ, "south", southWindow);
                        }
                    }
                }
                for (int z = 1; z < lastZ; z++) {
                    boolean window = windowHeight(y, spec, lastZ) && windowBay(z, lastZ);
                    addFacade(cells, 0, baseY + y, z, "west", window);
                    addFacade(cells, lastX, baseY + y, z, "east", window);
                }
            }
        }
        for (int z = 0; z <= lastZ; z++) {
            for (int x = 0; x <= lastX; x++) {
                if (x == 0 || x == lastX || z == 0 || z == lastZ) {
                    boolean corner = (x == 0 || x == lastX) && (z == 0 || z == lastZ);
                    cells.add(new Cell(new BlockPos(x, spec.eaveY(), z),
                            corner ? TIMBER : beam(z, lastZ), corner ? "pillar" : "trim"));
                }
            }
        }
        cells.add(new Cell(new BlockPos(entrance, 0, spec.depth()), Blocks.STONE_BRICK_STAIRS.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH), "stair"));
        for (int x = entrance - 1; x <= entrance + 1; x++) {
            for (int z = spec.depth(); z <= spec.depth() + 1; z++) {
                cells.add(new Cell(new BlockPos(x, 3, z), Blocks.SPRUCE_SLAB.defaultBlockState(), "trim"));
            }
        }
        cells.addAll(TofuRoof.gable(spec));
        return new BuildingSample(ID, Category.OTHER, cells).validate().getOrThrow(IllegalArgumentException::new);
    }

    private static boolean windowHeight(int y, Spec spec, int span) {
        return y == spec.floorHeight() / 2
                || (spec.floorHeight() >= 5 || span >= 8 && spec.floorHeight() >= 4) && y == spec.floorHeight() / 2 + 1;
    }

    private static boolean windowBay(int coordinate, int last) {
        int inset = Math.min(coordinate, last - coordinate);
        return last < 8 ? inset == last / 2 : inset == last / 4 || inset == last / 4 + 1;
    }

    private static BlockState beam(int z, int lastZ) {
        return TIMBER.setValue(BlockStateProperties.AXIS, z == 0 || z == lastZ ? Direction.Axis.X : Direction.Axis.Z);
    }

    private static void addFloor(ArrayList<Cell> cells, Spec spec, int story) {
        int y = story * spec.floorHeight();
        for (int z = 0; z < spec.depth(); z++) {
            for (int x = 0; x < spec.width(); x++) {
                var pos = new BlockPos(x, y, z);
                if (x == 0 || z == 0 || x == spec.width() - 1 || z == spec.depth() - 1) {
                    boolean corner = story != 0 && (x == 0 || x == spec.width() - 1)
                            && (z == 0 || z == spec.depth() - 1);
                    var state = story == 0 ? Blocks.STONE_BRICKS.defaultBlockState()
                            : corner ? TIMBER : beam(z, spec.depth() - 1);
                    cells.add(new Cell(pos, state, corner ? "pillar" : "trim"));
                } else {
                    cells.add(new Cell(pos, Blocks.SPRUCE_PLANKS.defaultBlockState(), "floor", spec.floorPart(story)));
                }
            }
        }
    }

    private static void addFacade(ArrayList<Cell> cells, int x, int y, int z, String face, boolean window) {
        String role = window ? "window" : "wall";
        var state = window ? Blocks.GLASS.defaultBlockState() : INFILL;
        cells.add(new Cell(new BlockPos(x, y, z), state, role, role + "_" + face));
    }
}

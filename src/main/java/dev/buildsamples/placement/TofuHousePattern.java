package dev.buildsamples.placement;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.api.BuildingSample.Cell;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class TofuHousePattern {
    public static final Identifier ID = Identifier.fromNamespaceAndPath("build_samples", "tofu_house");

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
    }

    public static BuildingSample generate(Spec spec) {
        var cells = new ArrayList<Cell>();
        var planks = Blocks.OAK_PLANKS.defaultBlockState();
        var walls = Blocks.SMOOTH_STONE.defaultBlockState();
        var glass = Blocks.GLASS.defaultBlockState();
        var air = Blocks.AIR.defaultBlockState();
        int lastX = spec.width() - 1;
        int lastZ = spec.depth() - 1;
        for (int story = 0; story < spec.floors(); story++) {
            int baseY = story * spec.floorHeight();
            addLayer(cells, spec, baseY, planks, "floor", spec.floorPart(story));
            for (int y = 1; y < spec.floorHeight(); y++) {
                for (int x = 0; x <= lastX; x++) {
                    boolean window = y == spec.floorHeight() / 2 && centered(x, lastX);
                    addFacade(cells, x, baseY + y, 0, "north", window, walls, glass);
                    if (story == 0 && y <= 2 && x == lastX / 2) {
                        cells.add(new Cell(new BlockPos(x, y, lastZ), air, "door", ""));
                    } else {
                        boolean southWindow = story == 0 ? y == spec.floorHeight() / 2 && x == lastX / 2 + 1 : window;
                        addFacade(cells, x, baseY + y, lastZ, "south", southWindow, walls, glass);
                    }
                }
                for (int z = 1; z < lastZ; z++) {
                    boolean window = y == spec.floorHeight() / 2 && centered(z, lastZ);
                    addFacade(cells, 0, baseY + y, z, "west", window, walls, glass);
                    addFacade(cells, lastX, baseY + y, z, "east", window, walls, glass);
                }
            }
        }
        addLayer(cells, spec, spec.floors() * spec.floorHeight(), planks, "roof", "roof");
        return new BuildingSample(ID, Category.OTHER, cells).validate().getOrThrow(IllegalArgumentException::new);
    }

    private static boolean centered(int coordinate, int last) {
        return coordinate == last / 2 || coordinate == (last + 1) / 2;
    }

    private static void addLayer(ArrayList<Cell> cells, Spec spec, int y, BlockState state, String role, String part) {
        for (int z = 0; z < spec.depth(); z++) {
            for (int x = 0; x < spec.width(); x++) {
                cells.add(new Cell(new BlockPos(x, y, z), state, role, part));
            }
        }
    }

    private static void addFacade(ArrayList<Cell> cells, int x, int y, int z, String face, boolean window,
                                  BlockState walls, BlockState glass) {
        String role = window ? "window" : "wall";
        cells.add(new Cell(new BlockPos(x, y, z), window ? glass : walls, role, role + "_" + face));
    }
}

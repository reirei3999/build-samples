package dev.buildsamples.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.state.BlockState;

public record BuildingSample(Identifier id, Category category, List<Cell> cells) {
    public static final int MAX_CELLS = 32_768;
    public static final Codec<BuildingSample> CODEC = RecordCodecBuilder.<BuildingSample>create(instance ->
            instance.group(
                    Identifier.CODEC.fieldOf("id").forGetter(BuildingSample::id),
                    StringRepresentable.fromEnum(Category::values).fieldOf("category").forGetter(BuildingSample::category),
                    Cell.CODEC.listOf(1, MAX_CELLS).fieldOf("cells").forGetter(BuildingSample::cells)
            ).apply(instance, BuildingSample::new)).validate(BuildingSample::validate);

    public BuildingSample {
        cells = List.copyOf(cells);
    }

    public DataResult<BuildingSample> validate() {
        if (cells.isEmpty() || cells.size() > MAX_CELLS) {
            return DataResult.error(() -> "A sample must contain 1 to " + MAX_CELLS + " cells");
        }
        var positions = new HashSet<BlockPos>();
        for (Cell cell : cells) {
            BlockPos offset = cell.offset();
            if (Math.abs((long) offset.getX()) >= MAX_CELLS || Math.abs((long) offset.getY()) >= MAX_CELLS
                    || Math.abs((long) offset.getZ()) >= MAX_CELLS || !positions.add(offset)) {
                return DataResult.error(() -> "Duplicate or out-of-range sample offset: " + offset);
            }
        }
        return DataResult.success(this);
    }

    public enum Category implements StringRepresentable {
        WALL("wall"), WINDOW("window"), ROOF("roof"), FLOOR("floor"),
        PILLAR("pillar"), ARCH("arch"), GATE("gate"), BALCONY("balcony"), STAIR("stair"),
        TOWER("tower"), PROP("prop"), OTHER("other"), PLANT("plant");

        private final String name;

        Category(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        public String defaultRole() {
            return this == OTHER ? "" : name;
        }
    }

    public record Cell(BlockPos offset, BlockState state, String role, String part) {
        private static final Codec<Cell> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.fieldOf("offset").forGetter(Cell::offset),
                BlockState.CODEC.fieldOf("state").forGetter(Cell::state),
                Codec.STRING.optionalFieldOf("role", "").forGetter(Cell::role),
                Codec.STRING.optionalFieldOf("part", "").forGetter(Cell::part)
        ).apply(instance, Cell::new));

        public Cell(BlockPos offset, BlockState state, String role) {
            this(offset, state, role, "");
        }

        public Cell {
            offset = offset.immutable();
        }
    }
}

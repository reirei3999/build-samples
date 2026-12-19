package dev.buildsamples.swap;

import dev.buildsamples.api.BuildingSample.Cell;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

public final class WeightedReplacement implements Replacement {
    private final String scope;
    private final boolean part;
    private final List<Entry> entries;
    private final long total;
    private final long seed;

    public WeightedReplacement(String scope, boolean part, List<Entry> entries, long seed) {
        if (entries.size() < 2 || entries.size() > 16) {
            throw new IllegalArgumentException("A material mix requires 2 to 16 blocks");
        }
        int divisor = entries.stream().mapToInt(Entry::weight).reduce(0, WeightedReplacement::gcd);
        this.entries = entries.stream().map(entry -> new Entry(entry.block(), entry.weight() / divisor)).toList();
        this.total = this.entries.stream().mapToLong(Entry::weight).sum();
        this.scope = scope;
        this.part = part;
        this.seed = seed;
    }

    @Override
    public Optional<BlockState> replace(BlockState state, String role) {
        return replace(new Cell(BlockPos.ZERO, state, role));
    }

    @Override
    public Optional<BlockState> replace(Cell cell) {
        if (!scope.equals(part ? cell.part() : cell.role())) {
            return Optional.empty();
        }
        BlockPos pos = mixPosition(cell);
        long key = seed ^ (pos.getX() * 0x9E3779B97F4A7C15L)
                ^ (pos.getY() * 0xBF58476D1CE4E5B9L) ^ (pos.getZ() * 0x94D049BB133111EBL);
        long pick = new Random(key ^ (key >>> 32)).nextLong(total);
        for (Entry entry : entries) {
            if (pick < entry.weight()) {
                return Optional.of(entry.block().withPropertiesOf(cell.state()));
            }
            pick -= entry.weight();
        }
        throw new IllegalStateException("Weighted selection exceeded total");
    }

    private static BlockPos mixPosition(Cell cell) {
        BlockState state = cell.state();
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
            return cell.offset().below();
        }
        if (state.hasProperty(BlockStateProperties.BED_PART) && state.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD) {
            return cell.offset().relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite());
        }
        return cell.offset();
    }

    private static int gcd(int a, int b) {
        return b == 0 ? a : gcd(b, a % b);
    }

    public record Entry(Block block, int weight) {
        public Entry {
            if (weight <= 0) {
                throw new IllegalArgumentException("Material weights must be positive integers");
            }
        }
    }
}

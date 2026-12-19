package dev.buildsamples.swap;

import dev.buildsamples.api.BuildingSample.Cell;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

@FunctionalInterface
public interface Replacement {
    Optional<BlockState> replace(BlockState state, String role);

    default Optional<BlockState> replace(BlockState state, String role, BlockPos worldPos, long seed) {
        return replace(state, role);
    }

    default Optional<BlockState> replace(Cell cell) {
        return replace(cell.state(), cell.role());
    }

    default Optional<BlockState> replace(Cell cell, BlockPos worldPos, long seed) {
        return replace(cell);
    }

    default boolean isPostPass() {
        return false;
    }
    static Replacement block(Block from, Block to) {
        return (state, role) -> state.getBlock() == from
                ? Optional.of(to.withPropertiesOf(state)) : Optional.empty();
    }

    static Replacement tag(TagKey<Block> from, Block to) {
        return (state, role) -> state.getBlock().builtInRegistryHolder().is(from)
                ? Optional.of(to.withPropertiesOf(state)) : Optional.empty();
    }

    static Replacement role(String name, Block to) {
        return forRole(name, (state, role) -> Optional.of(to.withPropertiesOf(state)));
    }

    static Replacement forRole(String name, Replacement replacement) {
        return new Replacement() {
            @Override
            public Optional<BlockState> replace(BlockState state, String role) {
                return name.equals(role) ? replacement.replace(state, role) : Optional.empty();
            }

            @Override
            public Optional<BlockState> replace(BlockState state, String role, BlockPos worldPos, long seed) {
                return name.equals(role) ? replacement.replace(state, role, worldPos, seed) : Optional.empty();
            }

            @Override
            public boolean isPostPass() {
                return replacement.isPostPass();
            }
        };
    }

    static Replacement palette(Map<Block, Block> blocks) {
        var palette = Map.copyOf(blocks);
        return (state, role) -> Optional.ofNullable(palette.get(state.getBlock()))
                .map(target -> target.withPropertiesOf(state));
    }

    static BlockState apply(List<Replacement> rules, BlockState state, String role) {
        return apply(rules, state, role, BlockPos.ZERO, 0L);
    }

    static BlockState apply(List<Replacement> rules, BlockState state, String role, BlockPos worldPos, long seed) {
        BlockState current = state;
        for (Replacement rule : rules) {
            if (rule.isPostPass()) {
                continue;
            }
            var replacement = rule.replace(current, role, worldPos, seed);
            if (replacement.isPresent()) {
                current = replacement.get();
                break;
            }
        }
        for (Replacement rule : rules) {
            if (!rule.isPostPass()) {
                continue;
            }
            var replacement = rule.replace(current, role, worldPos, seed);
            if (replacement.isPresent()) {
                current = replacement.get();
                break;
            }
        }
        return current;
    }

    static BlockState apply(List<Replacement> rules, Cell cell) {
        return apply(rules, cell, BlockPos.ZERO, 0L);
    }

    static BlockState apply(List<Replacement> rules, Cell cell, BlockPos worldPos, long seed) {
        BlockState current = cell.state();
        for (Replacement rule : rules) {
            if (rule.isPostPass()) {
                continue;
            }
            var replacement = rule.replace(cell, worldPos, seed);
            if (replacement.isPresent()) {
                current = replacement.get();
                break;
            }
        }
        for (Replacement rule : rules) {
            if (!rule.isPostPass()) {
                continue;
            }
            var replacement = rule.replace(current, cell.role(), worldPos, seed);
            if (replacement.isPresent()) {
                current = replacement.get();
                break;
            }
        }
        return current;
    }
}

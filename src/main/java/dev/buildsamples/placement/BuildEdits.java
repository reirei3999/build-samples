package dev.buildsamples.placement;

import dev.buildsamples.api.BuildEditEvents;
import dev.buildsamples.api.BuildEditEvents.Change;
import dev.buildsamples.api.BuildEditEvents.Edit;
import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.swap.Replacement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

public final class BuildEdits {
    private static final int BATCH_WRITE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE
            | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_SKIP_ON_PLACE;

    private BuildEdits() {}

    public static Edit place(ServerLevel level, BuildingSample sample, BlockPos origin, SampleTransform transform,
                             List<Replacement> rules, Optional<UUID> actor) {
        sample.validate().getOrThrow(IllegalArgumentException::new);
        Region.checkBounds(level, origin);
        var targets = new ArrayList<Target>();
        for (var cell : sample.cells()) {
            BlockPos pos = origin.offset(transform.offset(cell.offset()));
            Region.checkBounds(level, pos);
            if (!Region.isLoaded(level, pos)) {
                throw new IllegalArgumentException("The entire sample must be in loaded chunks");
            }
            var state = transform.state(Replacement.apply(rules, cell.state(), cell.role()));
            targets.add(new Target(pos, state));
        }
        return apply(level, Optional.of(sample.id()), actor, targets);
    }

    public static Edit swap(ServerLevel level, BlockPos from, BlockPos to, List<Replacement> rules,
                            Optional<UUID> actor) {
        var region = Region.checked(level, from, to);
        var targets = planSwap(region, level::getBlockState, pos -> {
            Region.checkBounds(level, pos);
            if (!Region.isLoaded(level, pos)) {
                throw new IllegalArgumentException("Linked block half must be in a loaded chunk: " + pos.toShortString());
            }
        }, rules);
        return apply(level, Optional.empty(), actor,
                targets.entrySet().stream().map(entry -> new Target(entry.getKey(), entry.getValue())).toList());
    }

    public static Edit applyStates(ServerLevel level, Optional<Identifier> sampleId, Optional<UUID> actor,
                                   Map<BlockPos, BlockState> states) {
        if (states.size() > BuildingSample.MAX_CELLS) {
            throw new IllegalArgumentException("Edit exceeds " + BuildingSample.MAX_CELLS + " blocks");
        }
        var targets = new ArrayList<Target>(states.size());
        for (var entry : states.entrySet()) {
            BlockPos pos = entry.getKey().immutable();
            Region.checkBounds(level, pos);
            if (!Region.isLoaded(level, pos)) {
                throw new IllegalArgumentException("All target blocks must be in loaded chunks");
            }
            targets.add(new Target(pos, entry.getValue()));
        }
        return apply(level, sampleId, actor, targets);
    }

    static Map<BlockPos, BlockState> planSwap(Iterable<BlockPos> selection, Function<BlockPos, BlockState> stateAt,
                                              Consumer<BlockPos> checkLinkedPosition, List<Replacement> rules) {
        var targets = new LinkedHashMap<BlockPos, BlockState>();
        for (BlockPos pos : selection) {
            var state = stateAt.apply(pos);
            var replacement = Replacement.apply(rules, state, "");
            if (replacement != state) {
                targets.put(pos.immutable(), replacement);
            }
        }
        for (var entry : List.copyOf(targets.entrySet())) {
            BlockPos pos = entry.getKey();
            BlockState original = stateAt.apply(pos);
            BlockState replacement = entry.getValue();
            BlockPos linked = otherHalf(pos, original);
            if (linked == null || original.getBlock() == replacement.getBlock()) {
                continue;
            }
            checkLinkedPosition.accept(linked);
            BlockState linkedState = stateAt.apply(linked);
            if (linkedState.getBlock() != original.getBlock() || !pos.equals(otherHalf(linked, linkedState))) {
                continue;
            }
            var linkedReplacement = targets.putIfAbsent(linked, replacement.getBlock().withPropertiesOf(linkedState));
            if (linkedReplacement != null && linkedReplacement.getBlock() != replacement.getBlock()) {
                throw new IllegalArgumentException("Conflicting replacements for linked block halves at " + pos.toShortString());
            }
            if (targets.size() > BuildingSample.MAX_CELLS) {
                throw new IllegalArgumentException("Swap including linked halves exceeds " + BuildingSample.MAX_CELLS + " blocks");
            }
        }
        return targets;
    }

    private static BlockPos otherHalf(BlockPos pos, BlockState state) {
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            return state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER
                    ? pos.above() : pos.below();
        }
        if (state.getBlock() instanceof AbstractBedBlock) {
            var facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            return pos.relative(state.getValue(AbstractBedBlock.PART) == BedPart.FOOT ? facing : facing.getOpposite());
        }
        return null;
    }

    private static Edit apply(ServerLevel level, Optional<Identifier> sampleId, Optional<UUID> actor,
                              List<Target> targets) {
        var before = new ArrayList<BlockState>(targets.size());
        for (Target target : targets) {
            before.add(level.getBlockState(target.pos()));
        }
        var written = new ArrayList<Change>();
        for (Target target : targets) {
            BlockPos pos = target.pos();
            BlockState state = target.state();
            BlockState oldState = level.getBlockState(pos);
            if (oldState != state) {
                var data = sampleId.isEmpty() && oldState.hasBlockEntity() && oldState.getBlock() != state.getBlock()
                        ? BlockEntityData.capture(level.getBlockEntity(pos), state, level.registryAccess())
                        : Optional.<BlockEntityData>empty();
                int flags = BATCH_WRITE_FLAGS;
                if (data.isPresent()) {
                    flags |= Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS;
                }
                if (level.setBlock(pos, state, flags)) {
                    data.ifPresent(saved -> saved.restore(level.getBlockEntity(pos), level.registryAccess()));
                    written.add(new Change(pos, oldState, state));
                }
            }
        }
        for (Change change : written) {
            BlockPos pos = change.pos();
            var current = level.getBlockState(pos);
            if (current == change.after()) {
                current.onPlace(level, pos, change.before(), false);
            }
        }
        for (Change change : written) {
            BlockPos pos = change.pos();
            var state = level.getBlockState(pos);
            var shaped = Block.updateFromNeighbourShapes(state, level, pos);
            if (state != shaped) {
                level.setBlock(pos, shaped, BATCH_WRITE_FLAGS);
            }
        }
        for (Change change : written) {
            finalizeBlock(level, change);
        }
        var changes = new ArrayList<Change>();
        for (int i = 0; i < targets.size(); i++) {
            BlockPos pos = targets.get(i).pos();
            var after = level.getBlockState(pos);
            if (before.get(i) != after) {
                changes.add(new Change(pos, before.get(i), after));
            }
        }
        var edit = new Edit(sampleId, actor, changes);
        if (!changes.isEmpty()) {
            BuildEditEvents.AFTER_EDIT.invoker().afterEdit(level, edit);
        }
        return edit;
    }

    private static void finalizeBlock(ServerLevel level, Change change) {
        BlockPos pos = change.pos();
        level.updateNeighboursOnBlockSet(pos, change.before());
        var state = level.getBlockState(pos);
        change.before().updateIndirectNeighbourShapes(level, pos, Block.UPDATE_CLIENTS);
        state.updateNeighbourShapes(level, pos, Block.UPDATE_CLIENTS);
        state.updateIndirectNeighbourShapes(level, pos, Block.UPDATE_CLIENTS);
    }

    private record Target(BlockPos pos, BlockState state) {}
}

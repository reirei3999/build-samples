package dev.buildsamples.placement;

import dev.buildsamples.api.BuildEditEvents;
import dev.buildsamples.api.BuildEditEvents.Change;
import dev.buildsamples.api.BuildEditEvents.Edit;
import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.swap.Replacement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class BuildEdits {
    private static final int BATCH_WRITE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE
            | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_SKIP_ON_PLACE;
    private static final int SHAPE_UPDATE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS;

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
        var targets = new ArrayList<Target>();
        for (BlockPos pos : Region.checked(level, from, to)) {
            var state = level.getBlockState(pos);
            var replacement = Replacement.apply(rules, state, "");
            if (replacement != state) {
                targets.add(new Target(pos.immutable(), replacement));
            }
        }
        return apply(level, Optional.empty(), actor, targets);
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
        change.before().updateIndirectNeighbourShapes(level, pos, SHAPE_UPDATE_FLAGS);
        state.updateNeighbourShapes(level, pos, SHAPE_UPDATE_FLAGS);
        state.updateIndirectNeighbourShapes(level, pos, SHAPE_UPDATE_FLAGS);
    }

    private record Target(BlockPos pos, BlockState state) {}
}

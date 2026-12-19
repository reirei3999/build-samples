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
        for (Target target : targets) {
            BlockPos pos = target.pos();
            BlockState state = target.state();
            BlockState oldState = level.getBlockState(pos);
            if (oldState != state) {
                var data = sampleId.isEmpty() && oldState.hasBlockEntity() && oldState.getBlock() != state.getBlock()
                        ? BlockEntityData.capture(level.getBlockEntity(pos), state, level.registryAccess())
                        : Optional.<BlockEntityData>empty();
                int flags = Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS;
                if (data.isPresent()) {
                    flags |= Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS;
                }
                if (level.setBlock(pos, state, flags)) {
                    data.ifPresent(saved -> saved.restore(level.getBlockEntity(pos), level.registryAccess()));
                }
            }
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

    private record Target(BlockPos pos, BlockState state) {}
}

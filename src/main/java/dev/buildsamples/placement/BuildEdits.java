package dev.buildsamples.placement;

import dev.buildsamples.BuildSamples;
import dev.buildsamples.ServerBuildConfig;
import dev.buildsamples.api.BuildEditEvents;
import dev.buildsamples.api.BuildEditEvents.Change;
import dev.buildsamples.api.BuildEditEvents.Edit;
import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.swap.Replacement;
import dev.buildsamples.swap.ReplacementParser;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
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
        return planPlacement(level, sample, origin, transform, rules).apply(level, actor);
    }

    public static Plan planPlacement(ServerLevel level, BuildingSample sample, BlockPos origin, SampleTransform transform,
                                     List<Replacement> rules) {
        var config = BuildSamples.config();
        config.checkDimension(level.dimension().identifier());
        checkSampleVolume(sample, config.maxBlockVolume());
        Region.checkBounds(level, origin);
        var targets = new ArrayList<Target>();
        for (var cell : sample.cells()) {
            BlockPos pos = origin.offset(transform.offset(cell.offset()));
            Region.checkBounds(level, pos);
            if (!Region.isLoaded(level, pos)) {
                throw new IllegalArgumentException("The entire sample must be in loaded chunks");
            }
            var state = transform.state(Replacement.apply(rules, cell, pos, 0L));
            targets.add(new Target(pos, state));
        }
        return new Plan(level, Optional.of(sample.id()), targets, false);
    }

    public static void checkSampleVolume(BuildingSample sample, int limit) {
        BatchPlacement.volume(sample, limit);
    }

    public static Plan planRepeat(ServerLevel level, BuildingSample sample, BlockPos origin, SampleTransform transform,
                                  RepeatPlacement.Settings settings, List<Replacement> rules) {
        BuildSamples.config().checkDimension(level.dimension().identifier());
        Region.checkBounds(level, origin);
        return planBatch(level, RepeatPlacement.plan(sample, origin, transform, settings), ignored -> rules);
    }

    public static Plan planScatter(ServerLevel level, List<BuildingSample> candidates, BlockPos center,
                                   ScatterPlacement.Settings settings, List<String> rules,
                                   List<Integer> previewHeights) {
        BuildSamples.config().checkDimension(level.dimension().identifier());
        Region.checkBounds(level, center);
        var instances = ScatterPlacement.plan(candidates, center, settings, pos -> GroundSurface.find(level, pos));
        if (!previewHeights.isEmpty() && !previewHeights.equals(
                instances.stream().map(instance -> instance.origin().getY()).toList())) {
            throw new IllegalArgumentException("Scatter terrain changed since the preview; retry placement");
        }
        ReplacementParser.validateScatterRoles(rules, candidates);
        return planBatch(level, instances,
                sample -> ReplacementParser.parseForScatter(rules, sample, level.registryAccess()));
    }

    private static Plan planBatch(ServerLevel level, List<PlacementInstance> instances,
                                  Function<BuildingSample, List<Replacement>> rules) {
        for (var instance : instances) {
            checkBatchPosition(level, instance.origin());
        }
        var layout = BatchPlacement.layout(instances, BuildSamples.config().maxBlockVolume(), rules);
        var targets = new ArrayList<Target>(layout.blocks().size());
        for (var entry : layout.blocks().entrySet()) {
            checkBatchPosition(level, entry.getKey());
            targets.add(new Target(entry.getKey(), entry.getValue()));
        }
        var id = instances.getFirst().sample().id();
        boolean singleSample = instances.stream().allMatch(instance -> instance.sample().id().equals(id));
        return new Plan(level, singleSample ? Optional.of(id) : Optional.empty(), targets, false);
    }

    private static void checkBatchPosition(ServerLevel level, BlockPos pos) {
        Region.checkBounds(level, pos);
        if (!Region.isLoaded(level, pos)) {
            throw new IllegalArgumentException("The entire placement must be in loaded chunks");
        }
    }

    public static Edit swap(ServerLevel level, BlockPos from, BlockPos to, List<Replacement> rules,
                            Optional<UUID> actor) {
        return planRegionSwap(level, from, to, rules).apply(level, actor);
    }

    public static Plan planRegionSwap(ServerLevel level, BlockPos from, BlockPos to, List<Replacement> rules) {
        var region = Region.checked(level, from, to);
        var targets = planSwap(region, level::getBlockState, pos -> {
            Region.checkBounds(level, pos);
            if (!Region.isLoaded(level, pos)) {
                throw new IllegalArgumentException("Linked block half must be in a loaded chunk: " + pos.toShortString());
            }
        }, rules);
        int limit = BuildSamples.config().maxBlockVolume();
        if (targets.size() > limit) {
            throw new IllegalArgumentException("Swap including linked halves exceeds " + limit + " blocks");
        }
        return new Plan(level, Optional.empty(),
                targets.entrySet().stream().map(entry -> new Target(entry.getKey(), entry.getValue())).toList(), true);
    }

    public static Edit applyStates(ServerLevel level, Optional<Identifier> sampleId, Optional<UUID> actor,
                                   Map<BlockPos, BlockState> states) {
        return applyStates(level, sampleId, actor, Map.of(), states);
    }

    public static Edit applyStates(ServerLevel level, Optional<Identifier> sampleId, Optional<UUID> actor,
                                   Map<BlockPos, BlockState> expected, Map<BlockPos, BlockState> states) {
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
        checkExpectedStates(expected, level::getBlockState);
        return apply(level, sampleId, actor, targets, sampleId.isEmpty());
    }

    public static void checkExpectedStates(Map<BlockPos, BlockState> expected, Function<BlockPos, BlockState> stateAt) {
        for (var entry : expected.entrySet()) {
            if (stateAt.apply(entry.getKey()).getBlock() != entry.getValue().getBlock()) {
                throw new IllegalArgumentException(
                        "Cannot undo or redo: block changed at " + entry.getKey().toShortString());
            }
        }
    }

    static Map<BlockPos, BlockState> planSwap(Iterable<BlockPos> selection, Function<BlockPos, BlockState> stateAt,
                                              Consumer<BlockPos> checkLinkedPosition, List<Replacement> rules) {
        var targets = new LinkedHashMap<BlockPos, BlockState>();
        for (BlockPos pos : selection) {
            var state = stateAt.apply(pos);
            var replacement = Replacement.apply(rules, state, "", pos, 0L);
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
                              List<Target> targets, boolean preserveBlockEntityData) {
        var server = level.getServer();
        var player = actor.map(server.getPlayerList()::getPlayer).orElse(null);
        if (player != null) {
            checkSpawnProtection(targets.stream().map(Target::pos)::iterator,
                    pos -> server.isUnderSpawnProtection(level, pos, player));
        }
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
                var data = preserveBlockEntityData && oldState.hasBlockEntity() && oldState.getBlock() != state.getBlock()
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

    static void checkSpawnProtection(Iterable<BlockPos> targets, Predicate<BlockPos> isProtected) {
        for (BlockPos pos : targets) {
            if (isProtected.test(pos)) {
                throw new IllegalArgumentException("Edit touches a spawn-protected position: " + pos.toShortString());
            }
        }
    }

    public static final class Plan {
        private final ServerLevel level;
        private final Optional<Identifier> sampleId;
        private final List<Target> targets;
        private final List<BlockState> before;
        private final boolean preserveBlockEntityData;

        private Plan(ServerLevel level, Optional<Identifier> sampleId, List<Target> targets,
                     boolean preserveBlockEntityData) {
            this.level = level;
            this.sampleId = sampleId;
            this.targets = List.copyOf(targets);
            this.before = targets.stream().map(target -> level.getBlockState(target.pos())).toList();
            this.preserveBlockEntityData = preserveBlockEntityData;
        }

        public int overwriteCount() {
            int count = 0;
            for (int i = 0; i < targets.size(); i++) {
                if (isOverwrite(before.get(i), targets.get(i).state())) {
                    count++;
                }
            }
            return count;
        }

        public Edit apply(ServerLevel level, Optional<UUID> actor) {
            if (this.level != level) {
                throw new IllegalArgumentException("Confirm in the original dimension or retry the edit");
            }
            BuildSamples.config().checkDimension(level.dimension().identifier());
            for (int i = 0; i < targets.size(); i++) {
                var pos = targets.get(i).pos();
                Region.checkBounds(level, pos);
                if (!Region.isLoaded(level, pos) || level.getBlockState(pos) != before.get(i)) {
                    throw new IllegalArgumentException("The edit targets changed or unloaded; retry the edit");
                }
            }
            return BuildEdits.apply(level, sampleId, actor, targets, preserveBlockEntityData);
        }
    }

    static boolean isOverwrite(BlockState before, BlockState after) {
        return !before.isAir() && before != after;
    }
}

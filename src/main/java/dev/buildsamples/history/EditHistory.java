package dev.buildsamples.history;

import dev.buildsamples.api.BuildEditEvents.Change;
import dev.buildsamples.api.BuildEditEvents.Edit;
import dev.buildsamples.placement.BuildEdits;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public final class EditHistory {
    public static final int DEFAULT_MAX_DEPTH = 50;

    private final int maxDepth;
    private final Map<UUID, PlayerHistory> histories = new ConcurrentHashMap<>();

    public EditHistory() {
        this(DEFAULT_MAX_DEPTH);
    }

    public EditHistory(int maxDepth) {
        if (maxDepth < 1) {
            throw new IllegalArgumentException("maxDepth must be >= 1");
        }
        this.maxDepth = maxDepth;
    }

    public void record(UUID actor, ResourceKey<Level> dimension, Edit edit, String label) {
        if (actor == null || edit == null || edit.changes().isEmpty()) {
            return;
        }
        var history = histories.computeIfAbsent(actor, ignored -> new PlayerHistory());
        synchronized (history) {
            history.undoStack.push(new Entry(dimension, edit.sampleId(), label, edit.changes()));
            while (history.undoStack.size() > maxDepth) {
                history.undoStack.removeLast();
            }
            history.redoStack.clear();
        }
    }

    public Result undo(MinecraftServer server, UUID actor) {
        return undo(actor, (dimension, sampleId, states) -> applyOnServer(server, dimension, sampleId, actor, states));
    }

    public Result redo(MinecraftServer server, UUID actor) {
        return redo(actor, (dimension, sampleId, states) -> applyOnServer(server, dimension, sampleId, actor, states));
    }

    Result undo(UUID actor, StateApplier applier) {
        var history = histories.get(actor);
        if (history == null) {
            throw new IllegalArgumentException("Nothing to undo");
        }
        synchronized (history) {
            if (history.undoStack.isEmpty()) {
                throw new IllegalArgumentException("Nothing to undo");
            }
            Entry entry = history.undoStack.peek();
            var states = new LinkedHashMap<BlockPos, BlockState>(entry.changes().size());
            for (Change change : entry.changes()) {
                states.put(change.pos(), change.before());
            }
            int changed = applier.apply(entry.dimension(), entry.sampleId(), states);
            history.undoStack.pop();
            history.redoStack.push(entry);
            while (history.redoStack.size() > maxDepth) {
                history.redoStack.removeLast();
            }
            return new Result(entry.label(), changed, history.undoStack.size(), history.redoStack.size());
        }
    }

    Result redo(UUID actor, StateApplier applier) {
        var history = histories.get(actor);
        if (history == null) {
            throw new IllegalArgumentException("Nothing to redo");
        }
        synchronized (history) {
            if (history.redoStack.isEmpty()) {
                throw new IllegalArgumentException("Nothing to redo");
            }
            Entry entry = history.redoStack.peek();
            var states = new LinkedHashMap<BlockPos, BlockState>(entry.changes().size());
            for (Change change : entry.changes()) {
                states.put(change.pos(), change.after());
            }
            int changed = applier.apply(entry.dimension(), entry.sampleId(), states);
            history.redoStack.pop();
            history.undoStack.push(entry);
            while (history.undoStack.size() > maxDepth) {
                history.undoStack.removeLast();
            }
            return new Result(entry.label(), changed, history.undoStack.size(), history.redoStack.size());
        }
    }

    public int undoCount(UUID actor) {
        var history = actor == null ? null : histories.get(actor);
        if (history == null) {
            return 0;
        }
        synchronized (history) {
            return history.undoStack.size();
        }
    }

    public int redoCount(UUID actor) {
        var history = actor == null ? null : histories.get(actor);
        if (history == null) {
            return 0;
        }
        synchronized (history) {
            return history.redoStack.size();
        }
    }

    public void clear(UUID actor) {
        if (actor != null) {
            histories.remove(actor);
        }
    }

    public void clearAll() {
        histories.clear();
    }

    private static int applyOnServer(MinecraftServer server, ResourceKey<Level> dimension,
                                     Optional<Identifier> sampleId, UUID actor,
                                     Map<BlockPos, BlockState> states) {
        ServerLevel level = server.getLevel(dimension);
        if (level == null) {
            throw new IllegalArgumentException("Target dimension is not loaded: " + dimension.identifier());
        }
        Edit applied = BuildEdits.applyStates(level, sampleId, Optional.of(actor), states);
        return applied.changes().size();
    }

    @FunctionalInterface
    interface StateApplier {
        int apply(ResourceKey<Level> dimension, Optional<Identifier> sampleId, Map<BlockPos, BlockState> states);
    }

    public record Result(String label, int changedBlocks, int undoRemaining, int redoRemaining) {}

    private record Entry(ResourceKey<Level> dimension, Optional<Identifier> sampleId,
                         String label, List<Change> changes) {
        private Entry {
            changes = List.copyOf(changes);
        }
    }

    private static final class PlayerHistory {
        final Deque<Entry> undoStack = new ArrayDeque<>();
        final Deque<Entry> redoStack = new ArrayDeque<>();
    }
}

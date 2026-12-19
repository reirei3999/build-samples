package dev.buildsamples.history;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.buildsamples.BuildSamples;
import dev.buildsamples.api.BuildEditEvents.Change;
import dev.buildsamples.api.BuildEditEvents.Edit;
import dev.buildsamples.api.BuildingSample;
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
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

public final class EditHistory extends SavedData {
    public static final int DEFAULT_MAX_DEPTH = 50;
    private static final Codec<EditHistory> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, PlayerHistory.CODEC)
            .fieldOf("players").codec().xmap(EditHistory::new, history -> history.histories);
    static final SavedDataType<EditHistory> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("build_samples", "edit_history"), EditHistory::new,
            CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    private final int maxDepth;
    private final Map<UUID, PlayerHistory> histories = new ConcurrentHashMap<>();

    public EditHistory() {
        this(DEFAULT_MAX_DEPTH);
    }

    public EditHistory(int maxDepth) {
        if (maxDepth < 1 || maxDepth > DEFAULT_MAX_DEPTH) {
            throw new IllegalArgumentException("maxDepth must be between 1 and " + DEFAULT_MAX_DEPTH);
        }
        this.maxDepth = maxDepth;
    }

    private EditHistory(Map<UUID, PlayerHistory> histories) {
        this();
        this.histories.putAll(histories);
    }

    public static EditHistory get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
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
            setDirty();
        }
    }

    public Result undo(MinecraftServer server, UUID actor) {
        return undo(actor, (dimension, sampleId, expected, states) ->
                applyOnServer(server, dimension, sampleId, actor, expected, states));
    }

    public Result redo(MinecraftServer server, UUID actor) {
        return redo(actor, (dimension, sampleId, expected, states) ->
                applyOnServer(server, dimension, sampleId, actor, expected, states));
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
            int changed = applyEntry(entry, applier, false);
            history.undoStack.pop();
            history.redoStack.push(entry);
            while (history.redoStack.size() > maxDepth) {
                history.redoStack.removeLast();
            }
            setDirty();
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
            int changed = applyEntry(entry, applier, true);
            history.redoStack.pop();
            history.undoStack.push(entry);
            while (history.undoStack.size() > maxDepth) {
                history.undoStack.removeLast();
            }
            setDirty();
            return new Result(entry.label(), changed, history.undoStack.size(), history.redoStack.size());
        }
    }

    private static int applyEntry(Entry entry, StateApplier applier, boolean redo) {
        var expected = new LinkedHashMap<BlockPos, BlockState>(entry.changes().size());
        var states = new LinkedHashMap<BlockPos, BlockState>(entry.changes().size());
        for (Change change : entry.changes()) {
            expected.put(change.pos(), redo ? change.before() : change.after());
            states.put(change.pos(), redo ? change.after() : change.before());
        }
        return applier.apply(entry.dimension(), entry.sampleId(), expected, states);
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
        if (actor != null && histories.remove(actor) != null) {
            setDirty();
        }
    }

    public void clearAll() {
        if (!histories.isEmpty()) {
            histories.clear();
            setDirty();
        }
    }

    private static int applyOnServer(MinecraftServer server, ResourceKey<Level> dimension,
                                     Optional<Identifier> sampleId, UUID actor,
                                     Map<BlockPos, BlockState> expected, Map<BlockPos, BlockState> states) {
        BuildSamples.config().checkDimension(dimension.identifier());
        ServerLevel level = server.getLevel(dimension);
        if (level == null) {
            throw new IllegalArgumentException("Target dimension is not loaded: " + dimension.identifier());
        }
        Edit applied = BuildEdits.applyStates(level, sampleId, Optional.of(actor), expected, states);
        return applied.changes().size();
    }

    @FunctionalInterface
    interface StateApplier {
        int apply(ResourceKey<Level> dimension, Optional<Identifier> sampleId,
                  Map<BlockPos, BlockState> expected, Map<BlockPos, BlockState> states);
    }

    public record Result(String label, int changedBlocks, int undoRemaining, int redoRemaining) {}

    private record Entry(ResourceKey<Level> dimension, Optional<Identifier> sampleId,
                         String label, List<Change> changes) {
        private static final Codec<Change> CHANGE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Change::pos),
                BlockState.CODEC.fieldOf("before").forGetter(Change::before),
                BlockState.CODEC.fieldOf("after").forGetter(Change::after)
        ).apply(instance, Change::new));
        private static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(Entry::dimension),
                Identifier.CODEC.optionalFieldOf("sample").forGetter(Entry::sampleId),
                Codec.STRING.fieldOf("label").forGetter(Entry::label),
                CHANGE_CODEC.listOf(1, BuildingSample.MAX_CELLS).fieldOf("changes").forGetter(Entry::changes)
        ).apply(instance, Entry::new));

        private Entry {
            changes = List.copyOf(changes);
        }
    }

    private static final class PlayerHistory {
        private static final Codec<List<Entry>> STACK_CODEC = Entry.CODEC.listOf(0, DEFAULT_MAX_DEPTH);
        private static final Codec<PlayerHistory> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                STACK_CODEC.fieldOf("undo").forGetter(history -> List.copyOf(history.undoStack)),
                STACK_CODEC.fieldOf("redo").forGetter(history -> List.copyOf(history.redoStack))
        ).apply(instance, PlayerHistory::new));

        final Deque<Entry> undoStack;
        final Deque<Entry> redoStack;

        PlayerHistory() {
            this(List.of(), List.of());
        }

        PlayerHistory(List<Entry> undo, List<Entry> redo) {
            undoStack = new ArrayDeque<>(undo);
            redoStack = new ArrayDeque<>(redo);
        }
    }
}

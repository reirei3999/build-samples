package dev.buildsamples.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.buildsamples.api.BuildEditEvents.Change;
import dev.buildsamples.api.BuildEditEvents.Edit;
import dev.buildsamples.placement.BuildEdits;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.SavedDataStorage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EditHistoryTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void persistsBothStacksWithPlayerOrderAndDimension(@TempDir Path directory) {
        UUID player = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        var id = Optional.of(Identifier.parse("build_samples:stone_wall"));
        var pos = new BlockPos(12, 50, -7);
        var air = Blocks.AIR.defaultBlockState();
        var stone = Blocks.STONE.defaultBlockState();
        var dirt = Blocks.DIRT.defaultBlockState();
        var registries = HolderLookup.Provider.create(Stream.of(BuiltInRegistries.BLOCK));
        try (var storage = new SavedDataStorage(directory, DataFixers.getDataFixer(), registries)) {
            var history = storage.computeIfAbsent(EditHistory.TYPE);
            history.record(player, Level.OVERWORLD, new Edit(id, Optional.of(player), List.of(new Change(pos, air, stone))),
                    "Place first");
            history.record(player, Level.NETHER, new Edit(id, Optional.of(player), List.of(new Change(pos, stone, dirt))),
                    "Place second");
            history.record(other, Level.END,
                    new Edit(Optional.empty(), Optional.of(other), List.of(new Change(pos, air, dirt))), "Other player");
            storage.saveAndJoin();
            history.undo(player, (dimension, sample, expected, states) -> states.size());
            storage.saveAndJoin();
        }

        try (var storage = new SavedDataStorage(directory, DataFixers.getDataFixer(), registries)) {
            assertRestoredHistory(storage.computeIfAbsent(EditHistory.TYPE), player, other, id, pos, air, stone, dirt);
        }
    }

    private static void assertRestoredHistory(EditHistory restored, UUID player, UUID other, Optional<Identifier> id,
                                              BlockPos pos, BlockState air, BlockState stone, BlockState dirt) {
        assertEquals(1, restored.undoCount(player));
        assertEquals(1, restored.redoCount(player));
        assertEquals(0, restored.redoCount(other));
        assertEquals("Place second", restored.redo(player, (dimension, sample, expected, states) -> {
            assertEquals(Level.NETHER, dimension);
            assertEquals(id, sample);
            assertEquals(Map.of(pos, dirt), states);
            return states.size();
        }).label());
        assertEquals("Place second", restored.undo(player, (dimension, sample, expected, states) -> {
            assertEquals(Map.of(pos, stone), states);
            return states.size();
        }).label());
        assertEquals("Place first", restored.undo(player, (dimension, sample, expected, states) -> {
            assertEquals(Level.OVERWORLD, dimension);
            assertEquals(Map.of(pos, air), states);
            return states.size();
        }).label());
        assertEquals("Other player", restored.undo(other, (dimension, sample, expected, states) -> {
            assertEquals(Level.END, dimension);
            assertEquals(Optional.empty(), sample);
            return states.size();
        }).label());
    }

    @Test
    void undoAndRedoRestoreBeforeAndAfterStatesInOrder() {
        var history = new EditHistory(10);
        UUID player = UUID.randomUUID();
        var world = new HashMap<BlockPos, BlockState>();
        BlockPos pos = new BlockPos(10, 64, 10);
        world.put(pos, Blocks.AIR.defaultBlockState());

        var edit1 = new Edit(Optional.of(Identifier.parse("build_samples:stone_wall")), Optional.of(player),
                List.of(new Change(pos, Blocks.AIR.defaultBlockState(), Blocks.STONE_BRICKS.defaultBlockState())));
        world.put(pos, Blocks.STONE_BRICKS.defaultBlockState());
        history.record(player, Level.OVERWORLD, edit1, "Place stone_wall");

        var edit2 = new Edit(Optional.empty(), Optional.of(player),
                List.of(new Change(pos, Blocks.STONE_BRICKS.defaultBlockState(), Blocks.DEEPSLATE_TILES.defaultBlockState())));
        world.put(pos, Blocks.DEEPSLATE_TILES.defaultBlockState());
        history.record(player, Level.OVERWORLD, edit2, "Swap region");

        assertEquals(2, history.undoCount(player));
        assertEquals(0, history.redoCount(player));

        EditHistory.StateApplier applier = (dim, sampleId, expected, states) -> {
            BuildEdits.checkExpectedStates(expected, world::get);
            world.putAll(states);
            return states.size();
        };

        var u1 = history.undo(player, applier);
        assertEquals("Swap region", u1.label());
        assertEquals(Blocks.STONE_BRICKS, world.get(pos).getBlock());
        assertEquals(1, history.undoCount(player));
        assertEquals(1, history.redoCount(player));

        var u2 = history.undo(player, applier);
        assertEquals("Place stone_wall", u2.label());
        assertEquals(Blocks.AIR, world.get(pos).getBlock());
        assertEquals(0, history.undoCount(player));
        assertEquals(2, history.redoCount(player));

        var r1 = history.redo(player, applier);
        assertEquals("Place stone_wall", r1.label());
        assertEquals(Blocks.STONE_BRICKS, world.get(pos).getBlock());
        assertEquals(1, history.undoCount(player));
        assertEquals(1, history.redoCount(player));

        // Recording a new edit clears the redo stack
        var edit3 = new Edit(Optional.empty(), Optional.of(player),
                List.of(new Change(pos, Blocks.STONE_BRICKS.defaultBlockState(), Blocks.OAK_PLANKS.defaultBlockState())));
        history.record(player, Level.OVERWORLD, edit3, "Place oak");
        assertEquals(2, history.undoCount(player));
        assertEquals(0, history.redoCount(player));
    }

    @Test
    void enforcesMaxDepthIsolatesPlayersAndKeepsStackOnApplierFailure() {
        var history = new EditHistory(2);
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        BlockPos pos = new BlockPos(0, 64, 0);

        for (int i = 0; i < 3; i++) {
            var edit = new Edit(Optional.empty(), Optional.of(p1),
                    List.of(new Change(pos, Blocks.AIR.defaultBlockState(), Blocks.STONE.defaultBlockState())));
            history.record(p1, Level.OVERWORLD, edit, "Edit " + i);
        }
        assertEquals(2, history.undoCount(p1));
        assertEquals(0, history.undoCount(p2));

        // Failed apply must not pop the undo stack
        assertThrows(IllegalArgumentException.class, () -> history.undo(p1, (dim, id, expected, states) -> {
            throw new IllegalArgumentException("Unloaded chunk");
        }));
        assertEquals(2, history.undoCount(p1));
        assertEquals(0, history.redoCount(p1));

        // Empty edits are ignored
        history.record(p2, Level.OVERWORLD, new Edit(Optional.empty(), Optional.of(p2), List.of()), "Noop");
        assertEquals(0, history.undoCount(p2));
        assertThrows(IllegalArgumentException.class, () -> history.undo(p2, (dim, id, expected, states) -> 0));
    }

    @Test
    void undoAndRedoRejectConflictsWithoutChangingBlocksOrHistory() {
        var history = new EditHistory();
        UUID player = UUID.randomUUID();
        var air = Blocks.AIR.defaultBlockState();
        var stone = Blocks.STONE.defaultBlockState();
        var dirt = Blocks.DIRT.defaultBlockState();
        var first = new BlockPos(0, 64, 0);
        var second = first.east();
        var world = new HashMap<>(Map.of(first, stone, second, dirt));
        history.record(player, Level.OVERWORLD, new Edit(Optional.empty(), Optional.of(player),
                List.of(new Change(first, air, stone), new Change(second, air, stone))), "Place");
        EditHistory.StateApplier applier = (dimension, sampleId, expected, states) -> {
            BuildEdits.checkExpectedStates(expected, world::get);
            world.putAll(states);
            return states.size();
        };

        assertEquals("Cannot undo or redo: block changed at 1, 64, 0", assertThrows(IllegalArgumentException.class,
                () -> history.undo(player, applier)).getMessage());
        assertEquals(Map.of(first, stone, second, dirt), world);
        assertEquals(1, history.undoCount(player));
        assertEquals(0, history.redoCount(player));

        world.put(second, stone);
        history.undo(player, applier);
        world.put(second, dirt);
        assertEquals("Cannot undo or redo: block changed at 1, 64, 0", assertThrows(IllegalArgumentException.class,
                () -> history.redo(player, applier)).getMessage());
        assertEquals(Map.of(first, air, second, dirt), world);
        assertEquals(0, history.undoCount(player));
        assertEquals(1, history.redoCount(player));
    }

    @Test
    void undoAndRedoAllowNeighborDerivedStateChanges() {
        var history = new EditHistory();
        UUID player = UUID.randomUUID();
        var pos = new BlockPos(0, 64, 0);
        var before = Blocks.OAK_FENCE.defaultBlockState();
        var after = Blocks.SPRUCE_FENCE.defaultBlockState();
        var world = new HashMap<>(Map.of(pos, after.setValue(BlockStateProperties.EAST, true)));
        history.record(player, Level.OVERWORLD, new Edit(Optional.empty(), Optional.of(player),
                List.of(new Change(pos, before, after))), "Swap");
        EditHistory.StateApplier applier = (dimension, sampleId, expected, states) -> {
            BuildEdits.checkExpectedStates(expected, world::get);
            world.putAll(states);
            return states.size();
        };

        assertEquals(1, history.undo(player, applier).changedBlocks());
        assertEquals(before, world.get(pos));
        world.put(pos, before.setValue(BlockStateProperties.EAST, true));
        assertEquals(1, history.redo(player, applier).changedBlocks());
        assertEquals(after, world.get(pos));
    }
}

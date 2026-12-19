package dev.buildsamples.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.buildsamples.api.BuildEditEvents.Change;
import dev.buildsamples.api.BuildEditEvents.Edit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class EditHistoryTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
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

        EditHistory.StateApplier applier = (dim, sampleId, states) -> {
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
        assertThrows(IllegalArgumentException.class, () -> history.undo(p1, (dim, id, states) -> {
            throw new IllegalArgumentException("Unloaded chunk");
        }));
        assertEquals(2, history.undoCount(p1));
        assertEquals(0, history.redoCount(p1));

        // Empty edits are ignored
        history.record(p2, Level.OVERWORLD, new Edit(Optional.empty(), Optional.of(p2), List.of()), "Noop");
        assertEquals(0, history.undoCount(p2));
        assertThrows(IllegalArgumentException.class, () -> history.undo(p2, (dim, id, states) -> 0));
    }
}

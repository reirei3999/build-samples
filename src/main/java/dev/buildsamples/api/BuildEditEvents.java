package dev.buildsamples.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

public final class BuildEditEvents {
    public static final Event<AfterEdit> AFTER_EDIT = EventFactory.createArrayBacked(AfterEdit.class,
            listeners -> (level, edit) -> {
                for (AfterEdit listener : listeners) {
                    listener.afterEdit(level, edit);
                }
            });

    private BuildEditEvents() {}

    @FunctionalInterface
    public interface AfterEdit {
        void afterEdit(ServerLevel level, Edit edit);
    }

    public record Edit(Optional<Identifier> sampleId, Optional<UUID> actor, List<Change> changes) {
        public Edit {
            changes = List.copyOf(changes);
        }
    }

    public record Change(BlockPos pos, BlockState before, BlockState after) {
        public Change {
            pos = pos.immutable();
        }
    }
}

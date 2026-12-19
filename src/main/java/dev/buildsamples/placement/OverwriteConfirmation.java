package dev.buildsamples.placement;

import dev.buildsamples.BuildSamples;
import dev.buildsamples.api.BuildEditEvents.Edit;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;

public final class OverwriteConfirmation {
    private static final long TIMEOUT_NANOS = Duration.ofSeconds(30).toNanos();
    private final Map<UUID, Pending> pending = new HashMap<>();

    public Edit apply(ServerLevel level, Optional<UUID> actor, BuildEdits.Plan plan, String label) {
        actor.ifPresent(pending::remove);
        int overwrites = plan.overwriteCount();
        if (requiresConfirmation(overwrites, BuildSamples.config().overwriteWarningThreshold())) {
            UUID player = actor.orElseThrow(() ->
                    new IllegalArgumentException("Overwrites " + overwrites + " blocks; retry as a player to confirm"));
            pending.put(player, new Pending(plan, label, System.nanoTime()));
            throw new IllegalArgumentException("Overwrites " + overwrites + " blocks. /buildsamples confirm (30s)");
        }
        return plan.apply(level, actor);
    }

    public Confirmed confirm(ServerLevel level, UUID actor) {
        var request = pending.remove(actor);
        if (request == null || System.nanoTime() - request.createdAt() >= TIMEOUT_NANOS) {
            throw new IllegalArgumentException("No pending edit to confirm; retry the placement or swap");
        }
        return new Confirmed(request.plan().apply(level, Optional.of(actor)), request.label());
    }

    public void clear(UUID actor) {
        pending.remove(actor);
    }

    public void clearAll() {
        pending.clear();
    }

    static boolean requiresConfirmation(int overwrites, int threshold) {
        return overwrites > threshold;
    }

    public record Confirmed(Edit edit, String label) {}

    private record Pending(BuildEdits.Plan plan, String label, long createdAt) {}
}

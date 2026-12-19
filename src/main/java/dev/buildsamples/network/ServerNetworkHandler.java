package dev.buildsamples.network;

import dev.buildsamples.BuildSamples;
import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.history.EditHistory;
import dev.buildsamples.network.BuildSamplesPayloads.ActionFeedbackPayload;
import dev.buildsamples.network.BuildSamplesPayloads.CaptureSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.CompositionPayload;
import dev.buildsamples.network.BuildSamplesPayloads.HistoryActionPayload;
import dev.buildsamples.network.BuildSamplesPayloads.PlaceSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.RequestSyncPayload;
import dev.buildsamples.network.BuildSamplesPayloads.SyncSamplesPayload;
import dev.buildsamples.placement.BuildEdits;
import dev.buildsamples.placement.HouseComposer;
import dev.buildsamples.placement.SampleCapture;
import dev.buildsamples.placement.SampleTransform;
import dev.buildsamples.swap.ReplacementParser;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class ServerNetworkHandler {
    private static final long SYNC_REQUEST_COOLDOWN_MS = 2_000L;
    private static final Map<UUID, Long> LAST_SYNC_REQUEST_MS = new HashMap<>();

    private ServerNetworkHandler() {}

    public static void register() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                server.execute(() -> syncPlayer(handler.player)));

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                server.execute(() -> LAST_SYNC_REQUEST_MS.remove(handler.player.getUUID())));

        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            BuildSamples.history().clearAll();
            LAST_SYNC_REQUEST_MS.clear();
        });

        ServerPlayNetworking.registerGlobalReceiver(RequestSyncPayload.TYPE, (payload, context) ->
                context.server().execute(() -> handleSyncRequest(context.player())));

        ServerPlayNetworking.registerGlobalReceiver(PlaceSamplePayload.TYPE, (payload, context) ->
                context.server().execute(() -> handlePlace(context.player(), payload)));

        ServerPlayNetworking.registerGlobalReceiver(CompositionPayload.TYPE, (payload, context) ->
                context.server().execute(() -> handleComposition(context.player(), payload)));

        ServerPlayNetworking.registerGlobalReceiver(CaptureSamplePayload.TYPE, (payload, context) ->
                context.server().execute(() -> handleCapture(context.player(), payload)));

        ServerPlayNetworking.registerGlobalReceiver(HistoryActionPayload.TYPE, (payload, context) ->
                context.server().execute(() -> handleHistory(context.player(), payload.redo())));
    }

    private static void handleSyncRequest(ServerPlayer player) {
        long now = System.currentTimeMillis();
        Long last = LAST_SYNC_REQUEST_MS.get(player.getUUID());
        if (last != null && (now - last) < SYNC_REQUEST_COOLDOWN_MS) {
            return;
        }
        LAST_SYNC_REQUEST_MS.put(player.getUUID(), now);
        syncPlayer(player);
    }

    public static void syncPlayer(ServerPlayer player) {
        if (!ServerPlayNetworking.canSend(player, SyncSamplesPayload.TYPE)) {
            return;
        }
        var server = player.level().getServer();
        var samples = BuildSamples.registry().list(server);
        var history = BuildSamples.history();
        ServerPlayNetworking.send(player, new SyncSamplesPayload(
                samples, history.undoCount(player.getUUID()), history.redoCount(player.getUUID())));
    }

    public static void broadcastSamples(MinecraftServer server) {
        var samples = BuildSamples.registry().list(server);
        var history = BuildSamples.history();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (ServerPlayNetworking.canSend(player, SyncSamplesPayload.TYPE)) {
                ServerPlayNetworking.send(player, new SyncSamplesPayload(
                        samples, history.undoCount(player.getUUID()), history.redoCount(player.getUUID())));
            }
        }
    }

    public static void sendFeedback(ServerPlayer player, boolean success, String message) {
        if (!ServerPlayNetworking.canSend(player, ActionFeedbackPayload.TYPE)) {
            return;
        }
        var history = BuildSamples.history();
        ServerPlayNetworking.send(player, new ActionFeedbackPayload(
                success, message, history.undoCount(player.getUUID()), history.redoCount(player.getUUID())));
    }

    private static boolean hasBuildPermission(ServerPlayer player) {
        return Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack());
    }

    private static void handlePlace(ServerPlayer player, PlaceSamplePayload payload) {
        if (!hasBuildPermission(player)) {
            sendFeedback(player, false, "Requires game-master permission");
            return;
        }
        try {
            place(player, findSample(player, payload.sampleId()), payload);
        } catch (IllegalArgumentException e) {
            sendFeedback(player, false, e.getMessage());
        }
    }

    private static void handleComposition(ServerPlayer player, CompositionPayload payload) {
        if (!hasBuildPermission(player)) {
            sendFeedback(player, false, "Requires game-master permission");
            return;
        }
        try {
            var sample = HouseComposer.compose(payload.draft(), id -> findSample(player, id));
            if (payload.saveAs().isEmpty()) {
                place(player, sample, payload.placement());
                return;
            }
            var id = payload.saveAs().orElseThrow();
            if (id.getPath().isEmpty()) {
                throw new IllegalArgumentException("Sample ID must have a path");
            }
            var rules = ReplacementParser.parse(payload.placement().rules(), sample, player.level().registryAccess());
            var saved = HouseComposer.bake(sample, id, rules);
            var server = player.level().getServer();
            BuildSamples.registry().register(server, saved);
            broadcastSamples(server);
            sendFeedback(player, true, "Saved " + saved.id() + " (" + saved.cells().size() + " blocks)");
        } catch (IllegalArgumentException e) {
            sendFeedback(player, false, e.getMessage());
        }
    }

    private static BuildingSample findSample(ServerPlayer player, Identifier id) {
        return BuildSamples.registry().find(player.level().getServer(), id)
                .orElseThrow(() -> new IllegalArgumentException("Unknown sample: " + id));
    }

    private static void place(ServerPlayer player, BuildingSample sample, PlaceSamplePayload payload) {
        var rules = ReplacementParser.parse(payload.rules(), sample, player.level().registryAccess());
        var transform = new SampleTransform(payload.rotation(), payload.mirror());
        var edit = BuildEdits.place(player.level(), sample, payload.origin(), transform, rules, Optional.of(player.getUUID()));
        BuildSamples.history().record(player.getUUID(), player.level().dimension(), edit, "Place " + sample.id());
        sendFeedback(player, true, "Placed " + sample.id().getPath() + " (" + edit.changes().size() + " blocks)");
    }

    private static void handleCapture(ServerPlayer player, CaptureSamplePayload payload) {
        if (!hasBuildPermission(player)) {
            sendFeedback(player, false, "Requires game-master permission");
            return;
        }
        try {
            var server = player.level().getServer();
            var sample = SampleCapture.capture(player.level(), payload.sampleId(), payload.category(),
                    payload.from(), payload.to());
            BuildSamples.registry().register(server, sample);
            broadcastSamples(server);
            sendFeedback(player, true, "Captured " + sample.id() + " (" + sample.cells().size() + " blocks)");
        } catch (IllegalArgumentException e) {
            sendFeedback(player, false, e.getMessage());
        }
    }

    private static void handleHistory(ServerPlayer player, boolean redo) {
        if (!hasBuildPermission(player)) {
            sendFeedback(player, false, "Requires game-master permission");
            return;
        }
        try {
            var server = player.level().getServer();
            EditHistory.Result result = redo
                    ? BuildSamples.history().redo(server, player.getUUID())
                    : BuildSamples.history().undo(server, player.getUUID());
            String verb = redo ? "Redid" : "Undid";
            sendFeedback(player, true, verb + " " + result.label() + " (" + result.changedBlocks() + " blocks)");
        } catch (IllegalArgumentException e) {
            sendFeedback(player, false, e.getMessage());
        }
    }
}

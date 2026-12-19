package dev.buildsamples.network;

import dev.buildsamples.BuildSamples;
import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.history.EditHistory;
import dev.buildsamples.importer.SchematicImporter;
import dev.buildsamples.network.BuildSamplesPayloads.ActionFeedbackPayload;
import dev.buildsamples.network.BuildSamplesPayloads.CaptureSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.CustomSampleIdsPayload;
import dev.buildsamples.network.BuildSamplesPayloads.DeleteSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.HistoryActionPayload;
import dev.buildsamples.network.BuildSamplesPayloads.ImportSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.PlaceSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.RenameSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.RequestSchematicFilesPayload;
import dev.buildsamples.network.BuildSamplesPayloads.RequestSyncPayload;
import dev.buildsamples.network.BuildSamplesPayloads.SchematicFilesPayload;
import dev.buildsamples.network.BuildSamplesPayloads.SyncSamplesPayload;
import dev.buildsamples.placement.BuildEdits;
import dev.buildsamples.placement.SampleCapture;
import dev.buildsamples.placement.SampleTransform;
import dev.buildsamples.swap.ReplacementParser;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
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

        ServerPlayNetworking.registerGlobalReceiver(CaptureSamplePayload.TYPE, (payload, context) ->
                context.server().execute(() -> handleCapture(context.player(), payload)));

        ServerPlayNetworking.registerGlobalReceiver(HistoryActionPayload.TYPE, (payload, context) ->
                context.server().execute(() -> handleHistory(context.player(), payload.redo())));

        ServerPlayNetworking.registerGlobalReceiver(RequestSchematicFilesPayload.TYPE, (payload, context) ->
                context.server().execute(() -> handleSchematicFiles(context.player())));

        ServerPlayNetworking.registerGlobalReceiver(ImportSamplePayload.TYPE, (payload, context) ->
                context.server().execute(() -> handleImport(context.player(), payload)));

        ServerPlayNetworking.registerGlobalReceiver(RenameSamplePayload.TYPE, (payload, context) ->
                context.server().execute(() -> updateCustomSamples(context.player(), server -> {
                    BuildSamples.registry().rename(server, payload.sampleId(), payload.newId());
                    return "Renamed " + payload.sampleId() + " to " + payload.newId();
                })));

        ServerPlayNetworking.registerGlobalReceiver(DeleteSamplePayload.TYPE, (payload, context) ->
                context.server().execute(() -> updateCustomSamples(context.player(), server -> {
                    BuildSamples.registry().delete(server, payload.sampleId());
                    return "Deleted " + payload.sampleId();
                })));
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
        var registry = BuildSamples.registry();
        sendSamples(player, registry.list(server), new CustomSampleIdsPayload(registry.customIds(server)));
    }

    public static void broadcastSamples(MinecraftServer server) {
        var registry = BuildSamples.registry();
        var samples = registry.list(server);
        var customIds = new CustomSampleIdsPayload(registry.customIds(server));
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (ServerPlayNetworking.canSend(player, SyncSamplesPayload.TYPE)) {
                sendSamples(player, samples, customIds);
            }
        }
    }

    private static void sendSamples(ServerPlayer player, List<BuildingSample> samples,
                                    CustomSampleIdsPayload customIds) {
        if (ServerPlayNetworking.canSend(player, CustomSampleIdsPayload.TYPE)) {
            ServerPlayNetworking.send(player, customIds);
        }
        var history = BuildSamples.history();
        ServerPlayNetworking.send(player, new SyncSamplesPayload(
                samples, history.undoCount(player.getUUID()), history.redoCount(player.getUUID())));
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
            var server = player.level().getServer();
            BuildingSample sample = BuildSamples.registry().find(server, payload.sampleId())
                    .orElseThrow(() -> new IllegalArgumentException("Unknown sample: " + payload.sampleId()));
            var rules = ReplacementParser.parse(payload.rules(), sample, player.level().registryAccess());
            var transform = new SampleTransform(payload.rotation(), payload.mirror());
            var edit = BuildEdits.place(player.level(), sample, payload.origin(), transform,
                    rules, Optional.of(player.getUUID()));
            BuildSamples.history().record(player.getUUID(), player.level().dimension(), edit, "Place " + sample.id());
            sendFeedback(player, true, "Placed " + sample.id().getPath() + " (" + edit.changes().size() + " blocks)");
        } catch (IllegalArgumentException e) {
            sendFeedback(player, false, e.getMessage());
        }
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

    private static void handleSchematicFiles(ServerPlayer player) {
        if (!ServerPlayNetworking.canSend(player, SchematicFilesPayload.TYPE)) {
            return;
        }
        SchematicFilesPayload response;
        if (!hasBuildPermission(player)) {
            response = new SchematicFilesPayload(List.of(), "Requires game-master permission");
        } else {
            try {
                response = new SchematicFilesPayload(
                        SchematicImporter.listFiles(SchematicImporter.defaultDirectory()), "");
            } catch (IOException e) {
                response = new SchematicFilesPayload(List.of(), "Could not list the server's schematics folder");
            }
        }
        ServerPlayNetworking.send(player, response);
    }

    private static void handleImport(ServerPlayer player, ImportSamplePayload payload) {
        updateCustomSamples(player, server -> {
            if (payload.sampleId().getPath().isEmpty()) {
                throw new IllegalArgumentException("Sample name cannot be empty");
            }
            var file = SchematicImporter.resolveFile(SchematicImporter.defaultDirectory(), payload.filename());
            var sample = SchematicImporter.importFile(file, payload.sampleId(), payload.category());
            BuildSamples.registry().register(server, sample);
            return "Imported " + sample.id() + " (" + sample.cells().size() + " blocks)";
        });
    }

    private static void updateCustomSamples(ServerPlayer player, SampleUpdate update) {
        if (!hasBuildPermission(player)) {
            sendFeedback(player, false, "Requires game-master permission");
            return;
        }
        try {
            var server = player.level().getServer();
            String message = update.apply(server);
            broadcastSamples(server);
            sendFeedback(player, true, message);
        } catch (IllegalArgumentException e) {
            sendFeedback(player, false, e.getMessage());
        } catch (IOException e) {
            sendFeedback(player, false, "Could not read the schematic file");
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

    @FunctionalInterface
    private interface SampleUpdate {
        String apply(MinecraftServer server) throws IOException;
    }
}

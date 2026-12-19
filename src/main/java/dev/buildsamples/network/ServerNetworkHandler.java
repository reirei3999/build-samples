package dev.buildsamples.network;

import dev.buildsamples.BuildSamples;
import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.history.EditHistory;
import dev.buildsamples.network.BuildSamplesPayloads.ActionFeedbackPayload;
import dev.buildsamples.network.BuildSamplesPayloads.CaptureSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.HistoryActionPayload;
import dev.buildsamples.network.BuildSamplesPayloads.PlaceSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.RequestSyncPayload;
import dev.buildsamples.network.BuildSamplesPayloads.SyncSamplesPayload;
import dev.buildsamples.placement.BuildEdits;
import dev.buildsamples.placement.SampleCapture;
import dev.buildsamples.placement.SampleTransform;
import dev.buildsamples.swap.ReplacementParser;
import java.util.Optional;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class ServerNetworkHandler {
    private ServerNetworkHandler() {}

    public static void register() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                server.execute(() -> syncPlayer(handler.player)));

        ServerLifecycleEvents.SERVER_STOPPED.register(server -> BuildSamples.history().clearAll());

        ServerPlayNetworking.registerGlobalReceiver(RequestSyncPayload.TYPE, (payload, context) ->
                context.server().execute(() -> syncPlayer(context.player())));

        ServerPlayNetworking.registerGlobalReceiver(PlaceSamplePayload.TYPE, (payload, context) ->
                context.server().execute(() -> handlePlace(context.player(), payload)));

        ServerPlayNetworking.registerGlobalReceiver(CaptureSamplePayload.TYPE, (payload, context) ->
                context.server().execute(() -> handleCapture(context.player(), payload)));

        ServerPlayNetworking.registerGlobalReceiver(HistoryActionPayload.TYPE, (payload, context) ->
                context.server().execute(() -> handleHistory(context.player(), payload.redo())));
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

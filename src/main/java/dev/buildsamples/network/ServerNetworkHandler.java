package dev.buildsamples.network;

import dev.buildsamples.BuildSamples;
import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.history.EditHistory;
import dev.buildsamples.importer.SchematicImporter;
import dev.buildsamples.network.BuildSamplesPayloads.ActionFeedbackPayload;
import dev.buildsamples.network.BuildSamplesPayloads.ApplyPalettePayload;
import dev.buildsamples.network.BuildSamplesPayloads.CaptureSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.CompositionPayload;
import dev.buildsamples.network.BuildSamplesPayloads.CustomSampleIdsPayload;
import dev.buildsamples.generator.HouseSampleFactory;
import dev.buildsamples.network.BuildSamplesPayloads.DeleteSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.GeneratedHousePayload;
import dev.buildsamples.network.BuildSamplesPayloads.EditSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.HistoryActionPayload;
import dev.buildsamples.network.BuildSamplesPayloads.ImportSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.PlaceSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.RenameSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.RepeatPlacePayload;
import dev.buildsamples.network.BuildSamplesPayloads.RequestSchematicFilesPayload;
import dev.buildsamples.network.BuildSamplesPayloads.RequestSyncPayload;
import dev.buildsamples.network.BuildSamplesPayloads.SampleEditSelectionPayload;
import dev.buildsamples.network.BuildSamplesPayloads.SampleOverrideIdsPayload;
import dev.buildsamples.network.BuildSamplesPayloads.SaveSampleEditPayload;
import dev.buildsamples.network.BuildSamplesPayloads.ScatterPlacePayload;
import dev.buildsamples.network.BuildSamplesPayloads.SchematicFilesPayload;
import dev.buildsamples.network.BuildSamplesPayloads.SyncSamplesPayload;
import dev.buildsamples.placement.BuildEdits;
import dev.buildsamples.placement.HouseComposer;
import dev.buildsamples.placement.SampleCapture;
import dev.buildsamples.placement.SampleEditPlacement;
import dev.buildsamples.placement.SampleTransform;
import dev.buildsamples.swap.MaterialPalette;
import dev.buildsamples.swap.MaterialPaletteStore;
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
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class ServerNetworkHandler {
    private static final long SYNC_REQUEST_COOLDOWN_MS = 2_000L;
    private static final Map<UUID, Long> LAST_SYNC_REQUEST_MS = new HashMap<>();
    private static final Map<UUID, String> ACTIVE_PALETTES = new HashMap<>();
    private static final Map<UUID, Long> PLACEMENT_SEEDS = new HashMap<>();
    private static final Map<UUID, SampleEdit> SAMPLE_EDITS = new HashMap<>();

    private ServerNetworkHandler() {}

    public static void register() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                server.execute(() -> syncPlayer(handler.player)));

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                server.execute(() -> {
                    LAST_SYNC_REQUEST_MS.remove(handler.player.getUUID());
                    ACTIVE_PALETTES.remove(handler.player.getUUID());
                    PLACEMENT_SEEDS.remove(handler.player.getUUID());
                    SAMPLE_EDITS.remove(handler.player.getUUID());
                    BuildSamples.confirmations().clear(handler.player.getUUID());
                }));

        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            BuildSamples.confirmations().clearAll();
            LAST_SYNC_REQUEST_MS.clear();
            ACTIVE_PALETTES.clear();
            PLACEMENT_SEEDS.clear();
            SAMPLE_EDITS.clear();
        });

        ServerPlayNetworking.registerGlobalReceiver(RequestSyncPayload.TYPE, (payload, context) ->
                context.server().execute(() -> handleSyncRequest(context.player())));

        ServerPlayNetworking.registerGlobalReceiver(PlaceSamplePayload.TYPE, (payload, context) ->
                context.server().execute(() -> handlePlace(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(RepeatPlacePayload.TYPE, (payload, context) ->
                context.server().execute(() -> handleRepeat(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(ScatterPlacePayload.TYPE, (payload, context) ->
                context.server().execute(() -> handleScatter(context.player(), payload)));

        ServerPlayNetworking.registerGlobalReceiver(CompositionPayload.TYPE, (payload, context) ->
                context.server().execute(() -> handleComposition(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(GeneratedHousePayload.TYPE, (payload, context) ->
                context.server().execute(() -> handleGeneratedHouse(context.player(), payload)));

        ServerPlayNetworking.registerGlobalReceiver(CaptureSamplePayload.TYPE, (payload, context) ->
                context.server().execute(() -> handleCapture(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(EditSamplePayload.TYPE, (payload, context) ->
                context.server().execute(() -> handleEdit(context.player(), payload.sampleId())));
        ServerPlayNetworking.registerGlobalReceiver(SaveSampleEditPayload.TYPE, (payload, context) ->
                context.server().execute(() -> handleSaveEdit(context.player(), payload)));

        ServerPlayNetworking.registerGlobalReceiver(HistoryActionPayload.TYPE, (payload, context) ->
                context.server().execute(() -> handleHistory(context.player(), payload.redo())));

        ServerPlayNetworking.registerGlobalReceiver(RequestSchematicFilesPayload.TYPE, (payload, context) ->
                context.server().execute(() -> handleSchematicFiles(context.player())));

        ServerPlayNetworking.registerGlobalReceiver(ImportSamplePayload.TYPE, (payload, context) ->
                context.server().execute(() -> handleImport(context.player(), payload)));

        ServerPlayNetworking.registerGlobalReceiver(RenameSamplePayload.TYPE, (payload, context) ->
                context.server().execute(() -> updateCustomSamples(context.player(), server -> {
                    checkManagementPermission(context.player());
                    BuildSamples.registry().rename(server, payload.sampleId(), payload.newId());
                    return "Renamed " + payload.sampleId() + " to " + payload.newId();
                })));

        ServerPlayNetworking.registerGlobalReceiver(DeleteSamplePayload.TYPE, (payload, context) ->
                context.server().execute(() -> updateCustomSamples(context.player(), server -> {
                    checkManagementPermission(context.player());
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
        sendSamples(player, registry.list(server), new CustomSampleIdsPayload(registry.customIds(server)),
                new SampleOverrideIdsPayload(registry.overrideIds(server)));
    }

    public static void broadcastSamples(MinecraftServer server) {
        var registry = BuildSamples.registry();
        var samples = registry.list(server);
        var customIds = new CustomSampleIdsPayload(registry.customIds(server));
        var overrideIds = new SampleOverrideIdsPayload(registry.overrideIds(server));
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (ServerPlayNetworking.canSend(player, SyncSamplesPayload.TYPE)) {
                sendSamples(player, samples, customIds, overrideIds);
            }
        }
    }

    private static void sendSamples(ServerPlayer player, List<BuildingSample> samples,
                                    CustomSampleIdsPayload customIds, SampleOverrideIdsPayload overrideIds) {
        if (ServerPlayNetworking.canSend(player, CustomSampleIdsPayload.TYPE)) {
            ServerPlayNetworking.send(player, customIds);
        }
        if (ServerPlayNetworking.canSend(player, SampleOverrideIdsPayload.TYPE)) {
            ServerPlayNetworking.send(player, overrideIds);
        }
        var history = BuildSamples.history(player.level().getServer());
        ServerPlayNetworking.send(player, new SyncSamplesPayload(
                samples, history.undoCount(player.getUUID()), history.redoCount(player.getUUID())));
    }

    public static void sendFeedback(ServerPlayer player, boolean success, String message) {
        if (!ServerPlayNetworking.canSend(player, ActionFeedbackPayload.TYPE)) {
            return;
        }
        var history = BuildSamples.history(player.level().getServer());
        ServerPlayNetworking.send(player, new ActionFeedbackPayload(
                success, message, history.undoCount(player.getUUID()), history.redoCount(player.getUUID())));
    }

    public static Optional<String> activePalette(UUID playerId) {
        return playerId == null ? Optional.empty() : Optional.ofNullable(ACTIVE_PALETTES.get(playerId));
    }

    public static void setActivePalette(ServerPlayer player, MaterialPalette palette) {
        if (palette == null) {
            ACTIVE_PALETTES.remove(player.getUUID());
        } else {
            ACTIVE_PALETTES.put(player.getUUID(), palette.id());
        }
        if (ServerPlayNetworking.canSend(player, ApplyPalettePayload.TYPE)) {
            String json = palette == null ? "" : MaterialPaletteStore.toJson(palette);
            ServerPlayNetworking.send(player, new ApplyPalettePayload(json));
        }
    }

    public static long nextPlacementSeed(UUID playerId) {
        if (playerId == null) {
            return 0L;
        }
        return PLACEMENT_SEEDS.merge(playerId, 1L, (prev, one) -> prev == Long.MAX_VALUE ? 1L : prev + one);
    }

    private static void handlePlace(ServerPlayer player, PlaceSamplePayload payload) {
        try {
            BuildSamples.config().checkPermission(player.createCommandSourceStack());
            place(player, findSample(player, payload.sampleId()), payload);
        } catch (IllegalArgumentException e) {
            sendFeedback(player, false, e.getMessage());
        }
    }

    private static void handleComposition(ServerPlayer player, CompositionPayload payload) {
        try {
            var config = BuildSamples.config();
            config.checkPermission(player.createCommandSourceStack());
            config.checkDimension(player.level().dimension().identifier());
            var sample = HouseComposer.compose(payload.draft(), id -> findSample(player, id));
            if (payload.saveAs().isEmpty()) {
                place(player, sample, payload.placement());
                return;
            }
            var id = payload.saveAs().orElseThrow();
            if (id.getPath().isEmpty()) {
                throw new IllegalArgumentException("Sample ID must have a path");
            }
            BuildEdits.checkSampleVolume(sample, config.maxBlockVolume());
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

    private static void handleGeneratedHouse(ServerPlayer player, GeneratedHousePayload payload) {
        try {
            var config = BuildSamples.config();
            config.checkPermission(player.createCommandSourceStack());
            config.checkDimension(player.level().dimension().identifier());
            var sample = HouseSampleFactory.create(payload.spec());
            place(player, sample, new PlaceSamplePayload(sample.id(), payload.origin(), payload.rotation(),
                    payload.mirror(), payload.rules()));
        } catch (IllegalArgumentException e) {
            sendFeedback(player, false, e.getMessage());
        }
    }

    private static void place(ServerPlayer player, BuildingSample sample, PlaceSamplePayload payload) {
        var rules = ReplacementParser.parse(payload.rules(), sample, player.level().registryAccess());
        var transform = new SampleTransform(payload.rotation(), payload.mirror());
        var plan = BuildEdits.planPlacement(player.level(), sample, payload.origin(), transform, rules);
        applyPlacement(player, plan, "Place " + sample.id(), "Placed " + sample.id().getPath());
    }

    private static void handleRepeat(ServerPlayer player, RepeatPlacePayload payload) {
        try {
            BuildSamples.config().checkPermission(player.createCommandSourceStack());
            var sample = findSample(player, payload.sampleId());
            var rules = ReplacementParser.parse(payload.rules(), sample, player.level().registryAccess());
            var settings = payload.settings();
            var plan = BuildEdits.planRepeat(player.level(), sample, payload.origin(), payload.transform(), settings, rules);
            String label = (settings.countZ() == 1 ? "Line " : "Plane ") + sample.id();
            applyPlacement(player, plan, label, "Placed " + label);
        } catch (IllegalArgumentException e) {
            sendFeedback(player, false, e.getMessage());
        }
    }

    private static void handleScatter(ServerPlayer player, ScatterPlacePayload payload) {
        try {
            BuildSamples.config().checkPermission(player.createCommandSourceStack());
            var settings = payload.settings();
            if (settings.groundSnap() && payload.previewHeights().size() != settings.count()) {
                throw new IllegalArgumentException("Missing scatter terrain preview; retry placement");
            }
            var candidates = payload.sampleIds().stream().distinct().map(id -> findSample(player, id)).toList();
            var plan = BuildEdits.planScatter(player.level(), candidates, payload.center(), settings,
                    payload.rules(), payload.previewHeights());
            applyPlacement(player, plan, "Scatter", "Scattered " + settings.count() + " samples");
        } catch (IllegalArgumentException e) {
            sendFeedback(player, false, e.getMessage());
        }
    }

    private static BuildingSample findSample(ServerPlayer player, Identifier id) {
        return BuildSamples.registry().find(player.level().getServer(), id)
                .orElseThrow(() -> new IllegalArgumentException("Unknown sample: " + id));
    }

    private static void applyPlacement(ServerPlayer player, BuildEdits.Plan plan, String label, String message) {
        var level = player.level();
        var edit = BuildSamples.confirmations().apply(level, Optional.of(player.getUUID()), plan, label);
        BuildSamples.history(level.getServer()).record(player.getUUID(), level.dimension(), edit, label);
        sendFeedback(player, true, message + " (" + edit.changes().size() + " blocks)");
    }

    private static void handleCapture(ServerPlayer player, CaptureSamplePayload payload) {
        try {
            BuildSamples.config().checkPermission(player.createCommandSourceStack());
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

    private static void handleEdit(ServerPlayer player, Identifier id) {
        if (!ServerPlayNetworking.canSend(player, SampleEditSelectionPayload.TYPE)) {
            return;
        }
        try {
            checkManagementPermission(player);
            BuildSamples.config().checkPermission(player.createCommandSourceStack());
            var sample = findSample(player, id);
            var level = player.level();
            var dimension = level.dimension().identifier();
            var placement = SampleEditPlacement.beside(sample, player.blockPosition(), player.getDirection());
            applyPlacement(player, placement.plan(level, sample), "Edit " + id, "Placed " + id + " for editing");
            SAMPLE_EDITS.put(player.getUUID(), new SampleEdit(sample, placement.origin(), dimension));
            ServerPlayNetworking.send(player, new SampleEditSelectionPayload(dimension, Optional.of(
                    new CaptureSamplePayload(id, sample.category(), placement.from(), placement.to()))));
        } catch (IllegalArgumentException e) {
            sendFeedback(player, false, e.getMessage());
        }
    }

    private static void handleSaveEdit(ServerPlayer player, SaveSampleEditPayload payload) {
        updateCustomSamples(player, server -> {
            checkManagementPermission(player);
            BuildSamples.config().checkPermission(player.createCommandSourceStack());
            var level = player.level();
            var dimension = level.dimension().identifier();
            var edit = SAMPLE_EDITS.get(player.getUUID());
            if (edit == null || !edit.dimension().equals(dimension) || !edit.sample().id().equals(payload.sampleId())) {
                throw new IllegalArgumentException("Start editing this sample before saving");
            }
            var sample = SampleCapture.captureEdit(level, edit.sample(), edit.origin(), payload.from(), payload.to());
            BuildSamples.registry().saveEdit(server, sample);
            SAMPLE_EDITS.remove(player.getUUID());
            if (ServerPlayNetworking.canSend(player, SampleEditSelectionPayload.TYPE)) {
                ServerPlayNetworking.send(player, new SampleEditSelectionPayload(dimension, Optional.empty()));
            }
            return "Saved " + sample.id() + " (" + sample.cells().size() + " blocks)";
        });
    }

    private static void handleSchematicFiles(ServerPlayer player) {
        if (!ServerPlayNetworking.canSend(player, SchematicFilesPayload.TYPE)) {
            return;
        }
        SchematicFilesPayload response;
        try {
            BuildSamples.config().checkPermission(player.createCommandSourceStack());
            response = new SchematicFilesPayload(
                    SchematicImporter.listFiles(SchematicImporter.defaultDirectory()), "");
        } catch (IllegalArgumentException e) {
            response = new SchematicFilesPayload(List.of(), e.getMessage());
        } catch (IOException e) {
            response = new SchematicFilesPayload(List.of(), "Could not list the server's schematics folder");
        }
        ServerPlayNetworking.send(player, response);
    }

    private static void handleImport(ServerPlayer player, ImportSamplePayload payload) {
        updateCustomSamples(player, server -> {
            var config = BuildSamples.config();
            config.checkPermission(player.createCommandSourceStack());
            config.checkDimension(player.level().dimension().identifier());
            if (payload.sampleId().getPath().isEmpty()) {
                throw new IllegalArgumentException("Sample name cannot be empty");
            }
            var file = SchematicImporter.resolveFile(SchematicImporter.defaultDirectory(), payload.filename());
            var sample = SchematicImporter.importFile(file, payload.sampleId(), payload.category(), config.maxBlockVolume());
            BuildSamples.registry().register(server, sample);
            return "Imported " + sample.id() + " (" + sample.cells().size() + " blocks)";
        });
    }

    private static void checkManagementPermission(ServerPlayer player) {
        if (!Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack())) {
            throw new IllegalArgumentException("Requires game-master permission");
        }
    }

    private static void updateCustomSamples(ServerPlayer player, SampleUpdate update) {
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
        try {
            BuildSamples.config().checkPermission(player.createCommandSourceStack());
            var server = player.level().getServer();
            var history = BuildSamples.history(server);
            EditHistory.Result result = redo
                    ? history.redo(server, player.getUUID())
                    : history.undo(server, player.getUUID());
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

    private record SampleEdit(BuildingSample sample, BlockPos origin, Identifier dimension) {}
}

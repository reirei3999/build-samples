package dev.buildsamples.client;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.client.ui.SampleBrowserScreen;
import dev.buildsamples.network.BuildSamplesPayloads.ActionFeedbackPayload;
import dev.buildsamples.network.BuildSamplesPayloads.ApplyPalettePayload;
import dev.buildsamples.network.BuildSamplesPayloads.CaptureSamplePayload;
import dev.buildsamples.generator.HouseGenerator;
import dev.buildsamples.network.BuildSamplesPayloads.CompositionPayload;
import dev.buildsamples.network.BuildSamplesPayloads.GeneratedHousePayload;
import dev.buildsamples.network.BuildSamplesPayloads.CustomSampleIdsPayload;
import dev.buildsamples.network.BuildSamplesPayloads.DeleteSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.EditSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.HistoryActionPayload;
import dev.buildsamples.network.BuildSamplesPayloads.ImportSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.PlaceSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.RenameSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.RequestSchematicFilesPayload;
import dev.buildsamples.network.BuildSamplesPayloads.RequestSyncPayload;
import dev.buildsamples.network.BuildSamplesPayloads.SampleEditSelectionPayload;
import dev.buildsamples.network.BuildSamplesPayloads.SampleOverrideIdsPayload;
import dev.buildsamples.network.BuildSamplesPayloads.SaveSampleEditPayload;
import dev.buildsamples.network.BuildSamplesPayloads.SchematicFilesPayload;
import dev.buildsamples.network.BuildSamplesPayloads.SyncSamplesPayload;
import dev.buildsamples.placement.HouseComposer.Draft;
import dev.buildsamples.swap.MaterialPaletteStore;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

public final class ClientNetworkHandler {
    private ClientNetworkHandler() {}

    public static boolean isAwaitingSampleSync() {
        return ClientPlayNetworking.canSend(RequestSyncPayload.TYPE)
                && !ClientSampleStore.get().hasReceivedServerSamples();
    }

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(SyncSamplesPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    var store = ClientSampleStore.get();
                    store.updateFromServer(payload.samples(), payload.undoCount(), payload.redoCount());
                    var state = GhostPreviewState.get();
                    state.refreshScatterCandidates(payload.samples());
                    var draft = state.composition();
                    if (draft != null) {
                        var base = store.find(draft.base());
                        boolean missingBase = draft.tofuSpec().isEmpty() && base.isEmpty();
                        boolean missingDonor = draft.selections().stream()
                                .anyMatch(selection -> store.find(selection.donor()).isEmpty());
                        if (missingBase || missingDonor) {
                            state.cancelPreview();
                            state.selectSample(base.orElseGet(() -> store.all().stream().findFirst().orElse(null)), false);
                        }
                    } else if (state.selectedSample() != null) {
                        store.find(state.selectedSample().id()).ifPresentOrElse(
                                state::refreshSample,
                                () -> {
                                    state.cancelPreview();
                                    state.selectSample(store.all().isEmpty() ? null : store.all().getFirst(), false);
                                });
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(ActionFeedbackPayload.TYPE, (payload, context) ->
                context.client().execute(() ->
                        ClientSampleStore.get().setFeedback(
                                payload.success(), payload.message(), payload.undoCount(), payload.redoCount())));

        ClientPlayNetworking.registerGlobalReceiver(CustomSampleIdsPayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientSampleStore.get().setCustomIds(payload.ids())));

        ClientPlayNetworking.registerGlobalReceiver(SampleOverrideIdsPayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientSampleStore.get().setOverrideIds(payload.ids())));

        ClientPlayNetworking.registerGlobalReceiver(SampleEditSelectionPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    var client = context.client();
                    if (client.level == null || !client.level.dimension().identifier().equals(payload.dimension())) {
                        return;
                    }
                    var state = GhostPreviewState.get();
                    if (payload.selection().isEmpty()) {
                        if (state.editingSampleId() != null) {
                            state.clearCaptureSelection();
                        }
                        return;
                    }
                    var selection = payload.selection().orElseThrow();
                    state.beginSampleEdit(selection.sampleId(), selection.from(), selection.to(), client.level.dimension());
                    if (client.gui.screen() instanceof SampleBrowserScreen browser) {
                        browser.onClose();
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(SchematicFilesPayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientSampleStore.get().setSchematicFiles(payload)));

        ClientPlayNetworking.registerGlobalReceiver(ApplyPalettePayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    var state = GhostPreviewState.get();
                    if (payload.paletteJson().isBlank()) {
                        state.materials().reset();
                        state.invalidateCache();
                        ClientSampleStore.get().showClientNotice(true, "Material palette cleared");
                        return;
                    }
                    try {
                        var palette = MaterialPaletteStore.fromJson(payload.paletteJson(), "palette");
                        state.materials().applyPalette(palette);
                        state.invalidateCache();
                        ClientSampleStore.get().showClientNotice(true, "Applied palette: " + palette.displayName());
                    } catch (RuntimeException e) {
                        ClientSampleStore.get().showClientNotice(false, "Invalid palette received from server");
                    }
                }));

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
                client.execute(() -> {
                    if (ClientPlayNetworking.canSend(RequestSyncPayload.TYPE)) {
                        ClientPlayNetworking.send(new RequestSyncPayload());
                    }
                }));

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                client.execute(() -> {
                    if (client.gui.screen() instanceof SampleBrowserScreen browser) {
                        browser.saveViewStateOnExit();
                    }
                    ClientSampleStore.get().resetToBuiltIns();
                    GhostPreviewState.get().cancelPreview();
                    GhostPreviewState.get().selectSample(null, false);
                    GhostPreviewState.get().clearCaptureSelection();
                }));
    }

    public static void sendBatchPlacement(CustomPacketPayload payload) {
        if (ClientPlayNetworking.canSend(payload.type())) {
            ClientPlayNetworking.send(payload);
        } else {
            ClientSampleStore.get().showClientNotice(false, Component
                    .translatable("screen.build_samples.batch.unsupported").getString());
        }
    }

    public static void sendPlace(BuildingSample sample, Draft draft, HouseGenerator.Spec generatedSpec,
                                 BlockPos origin, Rotation rotation, Mirror mirror, List<String> ruleTokens) {
        if (generatedSpec != null) {
            if (ClientPlayNetworking.canSend(GeneratedHousePayload.TYPE)) {
                ClientPlayNetworking.send(new GeneratedHousePayload(generatedSpec, origin, rotation, mirror, ruleTokens));
                return;
            }
            // Older servers only know the command, which reproduces the bare-seed house.
            var mc = Minecraft.getInstance();
            if (generatedSpec.equals(HouseGenerator.Spec.random(generatedSpec.seed()))
                    && rotation == Rotation.NONE && mirror == Mirror.NONE
                    && mc.player != null && mc.player.connection != null) {
                mc.player.connection.sendCommand("buildsamples house " + origin.getX() + " " + origin.getY()
                        + " " + origin.getZ() + " " + generatedSpec.seed());
            } else {
                ClientSampleStore.get().showClientNotice(false,
                        Component.translatable("screen.build_samples.generate.requires_server").getString());
            }
            return;
        }
        if (draft != null) {
            sendComposition(new CompositionPayload(new PlaceSamplePayload(draft.base(), origin, rotation, mirror, ruleTokens),
                    draft.selections(), Optional.empty(), draft.tofuSpec(), draft.roofDetails()));
            return;
        }
        if (ClientPlayNetworking.canSend(PlaceSamplePayload.TYPE)) {
            ClientPlayNetworking.send(new PlaceSamplePayload(sample.id(), origin, rotation, mirror, ruleTokens));
            return;
        }
        // Fallback for servers that only have command support
        var mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.connection != null) {
            String rot = switch (rotation) {
                case NONE -> "0";
                case CLOCKWISE_90 -> "90";
                case CLOCKWISE_180 -> "180";
                case COUNTERCLOCKWISE_90 -> "270";
            };
            String mir = switch (mirror) {
                case NONE -> "none";
                case FRONT_BACK -> "x";
                case LEFT_RIGHT -> "z";
            };
            StringBuilder cmd = new StringBuilder("buildsamples place ")
                    .append(sample.id()).append(' ')
                    .append(origin.getX()).append(' ').append(origin.getY()).append(' ').append(origin.getZ())
                    .append(' ').append(rot).append(' ').append(mir);
            if (!ruleTokens.isEmpty()) {
                cmd.append(" with ").append(String.join(" ", ruleTokens));
            }
            mc.player.connection.sendCommand(cmd.toString());
        } else {
            ClientSampleStore.get().showClientNotice(false, "Server does not have Build Samples installed");
        }
    }

    public static boolean sendSaveComposition(Draft draft, Identifier id, List<String> ruleTokens) {
        return sendComposition(new CompositionPayload(
                new PlaceSamplePayload(draft.base(), BlockPos.ZERO, Rotation.NONE, Mirror.NONE, ruleTokens),
                draft.selections(), Optional.of(id), draft.tofuSpec(), draft.roofDetails()));
    }

    private static boolean sendComposition(CompositionPayload payload) {
        if (!ClientPlayNetworking.canSend(CompositionPayload.TYPE)) {
            ClientSampleStore.get().showClientNotice(false,
                    Component.translatable("screen.build_samples.compose.requires_server").getString());
            return false;
        }
        ClientPlayNetworking.send(payload);
        return true;
    }

    public static void sendCapture(Identifier sampleId, Category category, BlockPos from, BlockPos to) {
        if (ClientPlayNetworking.canSend(CaptureSamplePayload.TYPE)) {
            ClientPlayNetworking.send(new CaptureSamplePayload(sampleId, category, from, to));
            return;
        }
        var mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.connection != null) {
            String cmd = "buildsamples capture " + sampleId + " " + category.getSerializedName()
                    + " " + from.getX() + " " + from.getY() + " " + from.getZ()
                    + " " + to.getX() + " " + to.getY() + " " + to.getZ();
            mc.player.connection.sendCommand(cmd);
        } else {
            ClientSampleStore.get().showClientNotice(false, "Server does not have Build Samples installed");
        }
    }

    public static void sendHistory(boolean redo) {
        if (ClientPlayNetworking.canSend(HistoryActionPayload.TYPE)) {
            ClientPlayNetworking.send(new HistoryActionPayload(redo));
            return;
        }
        var mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.connection != null) {
            mc.player.connection.sendCommand(redo ? "buildsamples redo" : "buildsamples undo");
        } else {
            ClientSampleStore.get().showClientNotice(false, "Server does not have Build Samples installed");
        }
    }

    public static void requestSchematicFiles() {
        var store = ClientSampleStore.get();
        if (ClientPlayNetworking.canSend(RequestSchematicFilesPayload.TYPE)) {
            store.setSchematicFiles(null);
            ClientPlayNetworking.send(new RequestSchematicFilesPayload());
        } else {
            store.setSchematicFiles(new SchematicFilesPayload(List.of(), "Server does not support schematic import"));
        }
    }

    public static boolean canManageSamples() {
        return ClientPlayNetworking.canSend(RenameSamplePayload.TYPE)
                && ClientPlayNetworking.canSend(DeleteSamplePayload.TYPE);
    }

    public static boolean canEditSamples() {
        return ClientPlayNetworking.canSend(EditSamplePayload.TYPE)
                && ClientPlayNetworking.canSend(SaveSampleEditPayload.TYPE);
    }

    public static void editSample(Identifier id) {
        sendSampleUpdate(new EditSamplePayload(id));
    }

    public static void saveSampleEdit(Identifier id, CaptureSelection selection) {
        sendSampleUpdate(new SaveSampleEditPayload(id, selection.pos1(), selection.pos2()));
    }

    public static void importSample(String filename, Identifier id, Category category) {
        sendSampleUpdate(new ImportSamplePayload(filename, id, category));
    }

    public static void renameSample(Identifier id, Identifier newId) {
        sendSampleUpdate(new RenameSamplePayload(id, newId));
    }

    public static void deleteSample(Identifier id) {
        sendSampleUpdate(new DeleteSamplePayload(id));
    }

    private static void sendSampleUpdate(CustomPacketPayload payload) {
        if (ClientPlayNetworking.canSend(payload.type())) {
            ClientPlayNetworking.send(payload);
        } else {
            ClientSampleStore.get().showClientNotice(false, "Server does not support this sample action");
        }
    }
}

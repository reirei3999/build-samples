package dev.buildsamples.client;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class PreviewHudOverlay {
    private static final Identifier HUD_ID = Identifier.fromNamespaceAndPath("build_samples", "preview_hud");

    private PreviewHudOverlay() {}

    public static void register() {
        HudElementRegistry.addLast(HUD_ID, PreviewHudOverlay::render);
    }

    private static void render(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        Font font = mc.font;
        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();
        var state = GhostPreviewState.get();
        var store = ClientSampleStore.get();

        // Active ghost preview HUD card above hotbar
        if (state.isPreviewActive()) {
            var sample = state.selectedSample();
            var dims = ClientSampleStore.dimensionsOf(sample);
            String lockTag = state.isLocked() ? " [LOCKED]" : "";
            String line1 = sample.id().getPath()
                    + " (" + sample.category().getSerializedName()
                    + " | " + dims.label()
                    + " | " + sample.cells().size() + " blk)" + lockTag;
            String yStr = (state.yOffset() >= 0 ? "+" : "") + state.yOffset();
            String line2 = "Rot:" + GhostPreviewState.rotationLabel(state.rotation())
                    + " | Mir:" + GhostPreviewState.mirrorLabel(state.mirror())
                    + " | Snap:" + state.gridSnap() + "x"
                    + " | Y:" + yStr
                    + " | Dist:" + Math.round(state.distance())
                    + " | U/R:" + store.undoCount() + "/" + store.redoCount();
            int maxInnerW = Math.max(80, screenWidth - 36);
            if (font.width(line2) > maxInnerW) {
                line2 = GhostPreviewState.rotationLabel(state.rotation())
                        + " M:" + GhostPreviewState.mirrorLabel(state.mirror())
                        + " G:" + state.gridSnap() + "x"
                        + " Y:" + yStr
                        + " D:" + Math.round(state.distance())
                        + " U/R:" + store.undoCount() + "/" + store.redoCount();
            }
            String line3 = state.materials().hasAnyOverrides()
                    ? "Mat: " + state.materials().summaryText()
                    : Component.translatable("hud.build_samples.controls").getString();
            switch (state.placementMode()) {
                case SINGLE -> { }
                case LINE, PLANE -> {
                    var repeat = state.repeatSettings();
                    line1 = Component.translatable("hud.build_samples.repeat",
                            Component.translatable(state.placementMode() == GhostPreviewState.PlacementMode.LINE
                                    ? "screen.build_samples.batch.line" : "screen.build_samples.batch.plane"),
                            repeat.countX(), repeat.countZ(), repeat.direction().getName(), sample.id().getPath())
                            .getString() + lockTag;
                }
                case SCATTER -> {
                    var scatter = state.scatterSettings();
                    line1 = Component.translatable("hud.build_samples.scatter", scatter.count(), scatter.radius(),
                            scatter.minSpacing(), scatter.seed()).getString() + lockTag;
                    line2 = Component.translatable("hud.build_samples.scatter_controls", state.gridSnap(), yStr,
                            store.undoCount(), store.redoCount()).getString();
                }
            }
            String batchError = state.batchError();
            if (batchError != null) {
                line3 = batchError;
            }
            String layer = switch (state.layerMode()) {
                case ALL -> Component.translatable("hud.build_samples.layer.all").getString();
                case SINGLE -> Component.translatable("hud.build_samples.layer.single", state.layerY()).getString();
                case UP_TO -> Component.translatable("hud.build_samples.layer.up_to", state.layerY()).getString();
            };
            String overlap = Component.translatable("hud.build_samples.overlap", state.overlapCount()).getString();

            line1 = truncate(font, line1, maxInnerW);
            line2 = truncate(font, line2, maxInnerW);
            line3 = truncate(font, line3, maxInnerW);

            int maxTextW = Math.max(font.width(line1), Math.max(font.width(line2), font.width(line3)));
            int statusW = font.width(layer) + 12 + font.width(overlap);
            int boxW = Math.min(screenWidth - 16, Math.max(maxTextW, statusW) + 20);
            int boxH = 51;
            int x = (screenWidth - boxW) / 2;
            int y = screenHeight - 109;
            int borderColor = state.isLocked() ? 0xFFFFC83D : 0xFF38D9FF;

            graphics.fill(x, y, x + boxW, y + boxH, 0xCC101824);
            graphics.outline(x, y, boxW, boxH, borderColor);
            graphics.text(font, line1, x + 10, y + 5, state.isLocked() ? 0xFFFFDF73 : 0xFF7CE8FF, true);
            graphics.text(font, line2, x + 10, y + 16, 0xFFE2E8F0, true);
            graphics.text(font, line3, x + 10, y + 27, batchError == null ? 0xFF94A3B8 : 0xFFFF7A7A, true);
            int overlapX = x + boxW - 10 - font.width(overlap);
            graphics.text(font, truncate(font, layer, overlapX - x - 20), x + 10, y + 38, 0xFFE2E8F0, true);
            graphics.text(font, overlap, overlapX, y + 38, state.overlapCount() > 0 ? 0xFFFF7A7A : 0xFFE2E8F0, true);
        }

        // Capture selection badge in top-right when Pos 1 or Pos 2 is set
        BlockPos p1 = state.capturePos1();
        BlockPos p2 = state.capturePos2();
        if (p1 != null || p2 != null) {
            var selection = state.captureSelection();
            String title = Component.translatable("hud.build_samples.capture_selection").getString();
            String detail;
            if (selection != null) {
                title += "  |  " + selection.dimensions();
                detail = p1.toShortString() + " -> " + p2.toShortString();
            } else if (p1 != null) {
                detail = Component.translatable("hud.build_samples.capture_first", p1.toShortString(),
                        BuildSamplesClient.capturePositionKey()).getString();
            } else {
                detail = Component.translatable("hud.build_samples.capture_second", p2.toShortString()).getString();
            }
            if (state.editingSampleId() != null && selection != null) {
                detail = Component.translatable("hud.build_samples.save_edit",
                        BuildSamplesClient.openBrowserKey()).getString();
            }
            title = truncate(font, title, screenWidth - 32);
            detail = truncate(font, detail, screenWidth - 32);
            int boxW = Math.max(font.width(title), font.width(detail)) + 16;
            int x = screenWidth - boxW - 8;
            int y = 8;
            graphics.fill(x, y, x + boxW, y + 28, 0xCC0F1F18);
            graphics.outline(x, y, boxW, 28, 0xFF4ADE80);
            graphics.text(font, title, x + 8, y + 4, 0xFF86EFAC, true);
            graphics.text(font, detail, x + 8, y + 15, 0xFFE2E8F0, true);
        }

        // Action feedback toast banner
        store.activeFeedback().ifPresent(feedback -> {
            int textW = font.width(feedback.message());
            int boxW = textW + 20;
            int x = (screenWidth - boxW) / 2;
            int y = state.isPreviewActive() ? screenHeight - 133 : screenHeight - 68;
            int bg = feedback.success() ? 0xDD0F2A1E : 0xDD2E1216;
            int border = feedback.success() ? 0xFF34D399 : 0xFFF87171;
            int textColor = feedback.success() ? 0xFFA7F3D0 : 0xFFFECACA;
            graphics.fill(x, y, x + boxW, y + 18, bg);
            graphics.outline(x, y, boxW, 18, border);
            graphics.centeredText(font, feedback.message(), x + boxW / 2, y + 5, textColor);
        });
    }

    private static String truncate(Font font, String text, int maxWidth) {
        if (font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int limit = Math.max(0, maxWidth - font.width(ellipsis));
        return font.plainSubstrByWidth(text, limit) + ellipsis;
    }
}

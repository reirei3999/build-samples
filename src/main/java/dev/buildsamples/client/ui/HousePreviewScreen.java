package dev.buildsamples.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.client.GhostPreviewState;
import dev.buildsamples.client.GhostPreviewState.PreviewSnapshot;
import dev.buildsamples.client.MaterialOverrideConfig;
import dev.buildsamples.client.SamplePreviewGeometry;
import dev.buildsamples.placement.HouseComposer;
import dev.buildsamples.placement.SampleTransform;
import dev.buildsamples.swap.Replacement;
import dev.buildsamples.swap.ReplacementParser;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;

abstract class HousePreviewScreen extends Screen {
    private ScreenRectangle previewPanel;
    private ScreenRectangle viewport;
    private PreviewSnapshot snapshot;
    private SamplePreviewCamera camera = SamplePreviewCamera.DEFAULT;
    private boolean rotating;

    HousePreviewScreen(Component title) {
        super(title);
    }

    protected ScreenRectangle layoutWithPreview(int top) {
        int contentWidth = Math.min(640, width - 20);
        int controlsWidth = Math.min(355, contentWidth * 3 / 5);
        int left = (width - contentWidth) / 2;
        int previewX = left + controlsWidth + 10;
        int previewWidth = contentWidth - controlsWidth - 10;
        int previewHeight = Math.max(0, height - 33 - top);
        previewPanel = new ScreenRectangle(previewX, top, previewWidth, previewHeight);
        viewport = new ScreenRectangle(previewX + 1, top + 15, previewWidth - 2, Math.max(0, previewHeight - 16));
        rotating = false;
        return new ScreenRectangle(left, top, controlsWidth, previewHeight);
    }

    protected void updatePreview(BuildingSample sample) {
        var state = GhostPreviewState.get();
        snapshot = sample == null ? null : resolvePreview(sample, state.transform(), state.materials(),
                minecraft.level == null ? null : minecraft.level.registryAccess());
    }

    static PreviewSnapshot resolvePreview(BuildingSample sample, SampleTransform transform,
                                          MaterialOverrideConfig materials, HolderLookup.Provider registries) {
        List<Replacement> rules;
        try {
            rules = ReplacementParser.parse(materials.buildRuleTokens(sample), sample, registries);
        } catch (IllegalArgumentException e) {
            rules = List.of();
        }
        var baked = rules.isEmpty() ? sample : HouseComposer.bake(sample, sample.id(), rules);
        return SamplePreviewGeometry.resolve(baked, BlockPos.ZERO, transform, List.of(), registries);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (previewPanel != null && viewport.height() > 0) {
            var panel = previewPanel;
            graphics.fill(panel.left(), panel.top(), panel.right(), panel.bottom(), 0xFF101929);
            graphics.outline(panel.left(), panel.top(), panel.width(), panel.height(), 0xFF28374E);
            graphics.fillGradient(viewport.left(), viewport.top(), viewport.right(), viewport.bottom(),
                    0xFF24344B, 0xFF131D2D);
            String hint = Component.translatable("screen.build_samples.model_preview.hint").getString();
            graphics.text(font, font.plainSubstrByWidth(hint, panel.width() - 10),
                    panel.left() + 5, panel.top() + 3, 0xFFCBD5E1, false);
            if (snapshot != null) {
                SamplePreviewRenderer.extract(graphics, viewport, snapshot, camera);
            }
        }
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && isOverPreview(event.x(), event.y())) {
            setFocused(null);
            rotating = true;
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (rotating && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            camera = camera.drag(dx, dy);
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (rotating && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            rotating = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (isOverPreview(mouseX, mouseY)) {
            camera = camera.scroll(scrollY);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private boolean isOverPreview(double x, double y) {
        return snapshot != null && viewport != null && x >= viewport.left() && x < viewport.right()
                && y >= viewport.top() && y < viewport.bottom();
    }
}

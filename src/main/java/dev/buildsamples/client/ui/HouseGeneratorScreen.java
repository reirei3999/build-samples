package dev.buildsamples.client.ui;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.client.GhostPreviewState;
import dev.buildsamples.generator.HouseGenerator;
import dev.buildsamples.generator.HouseGenerator.Roof;
import dev.buildsamples.generator.HouseGenerator.Spec;
import dev.buildsamples.generator.HouseSampleFactory;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * House generator UI: start from a randomly generated house, then adjust
 * seed, roof, floors and extras in order while the 3D preview updates.
 * Placement goes through the ghost preview, so rotation, mirror, material
 * rules, confirm and undo all behave like normal sample placement.
 */
final class HouseGeneratorScreen extends HousePreviewScreen {
    private static final String KEY = "screen.build_samples.generate.";
    private static final int TOP = 23;
    private static final int ROW = 20;
    private static final int CONTROL_HEIGHT = 18;

    private final Screen parent;
    private Spec spec;
    private BuildingSample sample;
    private String error = "";
    private int controlsX;
    private int controlsWidth;
    private int statusY;

    HouseGeneratorScreen(Screen parent) {
        super(Component.translatable(KEY + "title"));
        this.parent = parent;
        var current = GhostPreviewState.get().generatedSpec();
        this.spec = current != null ? current
                : Spec.random(ThreadLocalRandom.current().nextLong(1_000_000L));
        regenerate();
    }

    private void regenerate() {
        try {
            sample = HouseSampleFactory.create(spec);
            error = "";
        } catch (IllegalArgumentException | IllegalStateException e) {
            sample = null;
            error = e.getMessage();
        }
    }

    @Override
    protected void init() {
        int backWidth = Math.min(355, width - 20);
        var controls = layoutWithPreview(TOP);
        int x = controlsX = controls.left();
        int panel = controlsWidth = controls.width();
        int half = (panel - 4) / 2;
        updatePreview(sample);

        int y = TOP;
        int seedWidth = panel - half / 2 - 4;
        var seedBox = new EditBox(font, x, y, seedWidth, CONTROL_HEIGHT,
                Component.translatable(KEY + "seed"));
        seedBox.setMaxLength(20);
        seedBox.setHint(Component.translatable(KEY + "seed"));
        seedBox.setValue(Long.toString(spec.seed()));
        seedBox.setResponder(value -> {
            try {
                long seed = Long.parseLong(value.strip());
                if (seed != spec.seed()) {
                    spec = spec.withSeed(seed);
                    regenerate();
                    updatePreview(sample);
                }
                if (sample != null) {
                    error = "";
                }
            } catch (NumberFormatException e) {
                error = Component.translatable(KEY + "err_seed").getString();
            }
        });
        addRenderableWidget(seedBox);
        addRenderableWidget(Button.builder(Component.translatable(KEY + "reroll"), btn -> {
            spec = Spec.random(ThreadLocalRandom.current().nextLong(1_000_000L));
            regenerate();
            rebuildWidgets();
        }).bounds(x + seedWidth + 4, y, panel - seedWidth - 4, CONTROL_HEIGHT).build());
        y += ROW;

        cycleRow(x, y, panel, Component.translatable(KEY + "roof", roofLabel(spec.roof())),
                delta -> spec = new Spec(spec.seed(), next(spec.roof(), delta), spec.floors(),
                        spec.foundation(), spec.porch(), spec.chimney(), spec.interior(), spec.stairs()));
        y += ROW;
        cycleRow(x, y, panel, Component.translatable("screen.build_samples.compose.floors", spec.floors()),
                delta -> spec = new Spec(spec.seed(), spec.roof(),
                        Math.floorMod(spec.floors() - 1 + delta, 3) + 1,
                        spec.foundation(), spec.porch(), spec.chimney(), spec.interior(), spec.stairs()));
        y += ROW;
        toggleRow(x, y, half, "foundation", spec.foundation(),
                () -> spec = new Spec(spec.seed(), spec.roof(), spec.floors(),
                        !spec.foundation(), spec.porch(), spec.chimney(), spec.interior(), spec.stairs()));
        toggleRow(x + half + 4, y, half, "porch", spec.porch(),
                () -> spec = new Spec(spec.seed(), spec.roof(), spec.floors(),
                        spec.foundation(), !spec.porch(), spec.chimney(), spec.interior(), spec.stairs()));
        y += ROW;
        toggleRow(x, y, half, "chimney", spec.chimney(),
                () -> spec = new Spec(spec.seed(), spec.roof(), spec.floors(),
                        spec.foundation(), spec.porch(), !spec.chimney(), spec.interior(), spec.stairs()));
        addRenderableWidget(Button.builder(Component.translatable(KEY + "reset"), btn -> {
            spec = Spec.random(spec.seed());
            regenerate();
            rebuildWidgets();
        }).bounds(x + half + 4, y, half, CONTROL_HEIGHT).build());
        y += ROW;
        toggleRow(x, y, half, "interior", spec.interior(),
                () -> spec = new Spec(spec.seed(), spec.roof(), spec.floors(),
                        spec.foundation(), spec.porch(), spec.chimney(), !spec.interior(), spec.stairs()));
        toggleRow(x + half + 4, y, half, "stairs", spec.stairs(),
                () -> spec = new Spec(spec.seed(), spec.roof(), spec.floors(),
                        spec.foundation(), spec.porch(), spec.chimney(), spec.interior(), !spec.stairs()));
        y += ROW;

        var preview = addRenderableWidget(Button.builder(
                Component.translatable("screen.build_samples.start_preview"), btn -> preview())
                .bounds(x, y, half, CONTROL_HEIGHT).build());
        preview.active = sample != null;
        var mix = addRenderableWidget(Button.builder(
                Component.translatable("screen.build_samples.mix"), btn -> editMaterials())
                .bounds(x + half + 4, y, half, CONTROL_HEIGHT).build());
        mix.active = sample != null;
        statusY = y + ROW;
        addRenderableWidget(Button.builder(Component.translatable("gui.back"), btn -> onClose())
                .bounds((width - backWidth) / 2, height - 27, backWidth, 20).build());
    }

    private static Component roofLabel(Roof roof) {
        return Component.translatable(KEY + "roof_" + roof.name().toLowerCase(Locale.ROOT));
    }

    private static Roof next(Roof roof, int delta) {
        var options = Roof.values();
        return options[Math.floorMod(roof.ordinal() + delta, options.length)];
    }

    private void cycleRow(int x, int y, int panel, Component label, IntConsumer cycle) {
        int arrow = 20;
        int inset = arrow + 2;
        addRenderableWidget(Button.builder(Component.literal("<"), btn -> apply(() -> cycle.accept(-1)))
                .bounds(x, y, arrow, CONTROL_HEIGHT).build());
        addRenderableWidget(Button.builder(label, btn -> apply(() -> cycle.accept(1)))
                .bounds(x + inset, y, panel - 2 * inset, CONTROL_HEIGHT).build());
        addRenderableWidget(Button.builder(Component.literal(">"), btn -> apply(() -> cycle.accept(1)))
                .bounds(x + panel - arrow, y, arrow, CONTROL_HEIGHT).build());
    }

    private void toggleRow(int x, int y, int panel, String key, boolean value, Runnable toggle) {
        var label = Component.translatable(KEY + key,
                Component.translatable(KEY + (value ? "on" : "off")));
        addRenderableWidget(Button.builder(label, btn -> apply(toggle))
                .bounds(x, y, panel, CONTROL_HEIGHT).build());
    }

    private void apply(Runnable change) {
        change.run();
        regenerate();
        rebuildWidgets();
    }

    private void preview() {
        if (sample == null) {
            return;
        }
        GhostPreviewState.get().selectGeneratedHouse(sample, spec, true);
        minecraft.gui.setScreen(null);
    }

    private void editMaterials() {
        if (sample == null) {
            return;
        }
        GhostPreviewState.get().selectGeneratedHouse(sample, spec, false);
        minecraft.gui.setScreen(new MaterialMixerScreen(this, sample));
    }

    private String info() {
        if (sample == null) {
            return error;
        }
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (var cell : sample.cells()) {
            var pos = cell.offset();
            minX = Math.min(minX, pos.getX());
            minY = Math.min(minY, pos.getY());
            minZ = Math.min(minZ, pos.getZ());
            maxX = Math.max(maxX, pos.getX());
            maxY = Math.max(maxY, pos.getY());
            maxZ = Math.max(maxZ, pos.getZ());
        }
        return Component.translatable(KEY + "info", sample.cells().size(),
                maxX - minX + 1, maxY - minY + 1, maxZ - minZ + 1).getString();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0xCC0B111C);
        graphics.centeredText(font, title, width / 2, 12, 0xFFFFFFFF);
        String status = error.isEmpty() ? info() : error;
        int color = error.isEmpty() ? 0xFFFFFFFF : 0xFFFF8888;
        graphics.centeredText(font, Component.literal(font.plainSubstrByWidth(status, controlsWidth)),
                controlsX + controlsWidth / 2, statusY, color);
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

package dev.buildsamples.client.ui;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Cell;
import dev.buildsamples.client.GhostPreviewState;
import dev.buildsamples.swap.ReplacementParser;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class MaterialMixerScreen extends HousePreviewScreen {
    private static final String EXAMPLE = "stone_bricks*60,cracked_stone_bricks*25,mossy_stone_bricks*15";
    private static final String PART_PREFIX = "part/";

    private final Screen parent;
    private final BuildingSample sample;
    private final List<String> scopes;
    private final boolean showHousePreview;
    private int scopeIndex;
    private String weights = "";
    private String seed = "";
    private Component status = Component.empty();
    private boolean error;
    private int controlsX;
    private int controlsWidth;

    MaterialMixerScreen(Screen parent, BuildingSample sample) {
        super(Component.translatable("screen.build_samples.mix.title"));
        this.parent = parent;
        this.sample = sample;
        this.showHousePreview = parent instanceof HouseComposerScreen;
        this.scopes = Stream.concat(
                sample.cells().stream().map(Cell::role).filter(role -> !role.isEmpty()).distinct().sorted(),
                sample.cells().stream().map(Cell::part).filter(part -> !part.isEmpty())
                        .distinct().sorted().map(part -> PART_PREFIX + part)).toList();
        loadScope();
    }

    @Override
    protected void init() {
        int backWidth = Math.min(355, width - 20);
        int panel = backWidth;
        int x = (width - panel) / 2;
        if (showHousePreview) {
            var controls = layoutWithPreview(35);
            panel = controls.width();
            x = controls.left();
            updatePreview(sample);
        }
        controlsX = x;
        controlsWidth = panel;
        if (!scopes.isEmpty()) {
            String scope = scopes.get(scopeIndex);
            var label = scope.startsWith(PART_PREFIX)
                    ? Component.translatable("screen.build_samples.mix.target_part",
                            HouseComposerScreen.partLabel(scope.substring(PART_PREFIX.length())))
                    : Component.translatable("screen.build_samples.mix.target_role", scope);
            addRenderableWidget(Button.builder(Component.literal("<"), btn -> cycle(-1)).bounds(x, 35, 20, 20).build());
            addRenderableWidget(Button.builder(label, btn -> cycle(1)).bounds(x + 23, 35, panel - 46, 20).build());
            addRenderableWidget(Button.builder(Component.literal(">"), btn -> cycle(1))
                    .bounds(x + panel - 20, 35, 20, 20).build());

            var mixBox = new EditBox(font, x, 77, panel, 20, Component.translatable("screen.build_samples.mix.weights"));
            mixBox.setMaxLength(2048);
            mixBox.setHint(Component.literal(showHousePreview ? font.plainSubstrByWidth(EXAMPLE, panel - 8) : EXAMPLE));
            mixBox.setValue(weights);
            mixBox.setResponder(value -> weights = value);
            addRenderableWidget(mixBox);

            int half = (panel - 4) / 2;
            var seedBox = new EditBox(font, x, 106, half, 20, Component.translatable("screen.build_samples.mix.seed"));
            seedBox.setMaxLength(20);
            seedBox.setHint(Component.translatable("screen.build_samples.mix.seed"));
            seedBox.setValue(seed);
            seedBox.setResponder(value -> seed = value);
            addRenderableWidget(seedBox);
            addRenderableWidget(Button.builder(Component.translatable("screen.build_samples.mix.example"),
                    btn -> mixBox.setValue(EXAMPLE)).bounds(x + half + 4, 106, half, 20).build());
            addRenderableWidget(Button.builder(Component.translatable("screen.build_samples.mix.apply"),
                    btn -> apply()).bounds(x, 140, half, 20).build());
            addRenderableWidget(Button.builder(Component.translatable("screen.build_samples.mix.clear"),
                    btn -> clear()).bounds(x + half + 4, 140, half, 20).build());
        }
        addRenderableWidget(Button.builder(Component.translatable("gui.back"), btn -> onClose())
                .bounds((width - backWidth) / 2, height - 27, backWidth, 20).build());
    }

    private void cycle(int delta) {
        scopeIndex = Math.floorMod(scopeIndex + delta, scopes.size());
        loadScope();
        rebuildWidgets();
    }

    private void loadScope() {
        status = Component.empty();
        error = false;
        if (!scopes.isEmpty()) {
            String value = GhostPreviewState.get().materials().mix(scopes.get(scopeIndex));
            int separator = value.indexOf('~');
            weights = separator < 0 ? value : value.substring(0, separator);
            seed = separator < 0 ? "" : value.substring(separator + 1);
        }
    }

    private void apply() {
        var state = GhostPreviewState.get();
        String scope = scopes.get(scopeIndex);
        String value = weights.replaceAll("\\s+", "") + (seed.isBlank() ? "" : "~" + seed.strip());
        if (!weights.contains("*")) {
            error = true;
            status = Component.translatable("screen.build_samples.mix.weights");
            return;
        }
        try {
            ReplacementParser.parse("@" + scope + "=" + value, sample, null);
            state.materials().setMix(scope, value);
            state.invalidateCache();
            if (showHousePreview) {
                updatePreview(sample);
            }
            error = false;
            status = Component.translatable("screen.build_samples.mix.applied");
        } catch (IllegalArgumentException e) {
            error = true;
            status = Component.literal(e.getMessage());
        }
    }

    private void clear() {
        var state = GhostPreviewState.get();
        state.materials().setMix(scopes.get(scopeIndex), "");
        state.invalidateCache();
        loadScope();
        rebuildWidgets();
        status = Component.translatable("screen.build_samples.mix.cleared");
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0xCC0B111C);
        graphics.centeredText(font, title, width / 2, 12, 0xFFFFFFFF);
        if (scopes.isEmpty()) {
            graphics.centeredText(font, Component.translatable("screen.build_samples.mix.no_scope"),
                    width / 2, 48, 0xFFFFFFFF);
        } else {
            int textCenter = showHousePreview ? controlsX + controlsWidth / 2 : width / 2;
            var prompt = Component.translatable("screen.build_samples.mix.weights");
            if (showHousePreview) {
                var lines = font.split(prompt, controlsWidth);
                for (int i = 0; i < Math.min(lines.size(), 2); i++) {
                    graphics.centeredText(font, lines.get(i), textCenter, lines.size() > 1 ? 58 + 9 * i : 64, 0xFFFFFFFF);
                }
            } else {
                graphics.centeredText(font, prompt, textCenter, 64, 0xFFFFFFFF);
            }
            graphics.centeredText(font, Component.literal(font.plainSubstrByWidth(status.getString(),
                    showHousePreview ? controlsWidth : width - 16)), textCenter, 169, error ? 0xFFFF8888 : 0xFFFFFFFF);
        }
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

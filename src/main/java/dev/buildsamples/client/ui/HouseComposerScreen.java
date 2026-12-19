package dev.buildsamples.client.ui;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.client.ClientNetworkHandler;
import dev.buildsamples.client.ClientSampleStore;
import dev.buildsamples.client.GhostPreviewState;
import dev.buildsamples.placement.HouseComposer;
import dev.buildsamples.placement.HouseComposer.Draft;
import dev.buildsamples.placement.HouseComposer.Selection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

final class HouseComposerScreen extends HousePreviewScreen {
    private final Screen parent;
    private final List<BuildingSample> bases;
    private final LinkedHashMap<String, Identifier> selections = new LinkedHashMap<>();
    private BuildingSample base;
    private int partIndex;
    private String saveId = "";
    private String error = "";
    private String previewError = "";
    private int controlsX;
    private int controlsWidth;

    HouseComposerScreen(Screen parent) {
        super(Component.translatable("screen.build_samples.compose.title"));
        this.parent = parent;
        this.bases = ClientSampleStore.get().all().stream()
                .filter(sample -> !HouseComposer.parts(sample).isEmpty()).toList();
        var state = GhostPreviewState.get();
        if (state.composition() != null) {
            var draft = state.composition();
            this.base = ClientSampleStore.get().find(draft.base()).orElse(null);
            draft.selections().forEach(selection -> selections.put(selection.part(), selection.donor()));
        } else if (state.selectedSample() != null && bases.contains(state.selectedSample())) {
            this.base = state.selectedSample();
        }
        if (base == null && !bases.isEmpty()) {
            base = bases.getFirst();
        }
    }

    @Override
    protected void init() {
        int backWidth = Math.min(355, width - 20);
        if (base != null) {
            var controls = layoutWithPreview(37);
            int x = controlsX = controls.left();
            int panel = controlsWidth = controls.width();
            int half = (panel - 4) / 2;
            refreshPreview();
            cycleRow(x, 37, panel, Component.translatable("screen.build_samples.compose.base", base.id()), delta -> {
                base = bases.get(Math.floorMod(bases.indexOf(base) + delta, bases.size()));
                selections.clear();
                partIndex = 0;
            });
            var parts = HouseComposer.parts(base);
            String part = parts.get(partIndex);
            cycleRow(x, 61, panel, partLabel(part), delta -> partIndex = Math.floorMod(partIndex + delta, parts.size()));
            var donors = ClientSampleStore.get().filter(HouseComposer.donorCategory(part), "", false);
            var donor = selections.get(part);
            var label = donor == null ? Component.translatable("screen.build_samples.compose.original") : Component.literal(donor.toString());
            cycleRow(x, 85, panel, label, delta -> {
                int current = -1;
                for (int i = 0; i < donors.size(); i++) {
                    if (donors.get(i).id().equals(donor)) {
                        current = i;
                        break;
                    }
                }
                int next = Math.floorMod(current + 1 + delta, donors.size() + 1);
                if (next == 0) {
                    selections.remove(part);
                } else {
                    selections.put(part, donors.get(next - 1).id());
                }
            });

            addRenderableWidget(Button.builder(Component.translatable("screen.build_samples.start_preview"),
                    btn -> preview()).bounds(x, 115, half, 20).build());
            addRenderableWidget(Button.builder(Component.translatable("screen.build_samples.mix"),
                    btn -> editMaterials()).bounds(x + half + 4, 115, half, 20).build());

            var id = new EditBox(font, x, 145, panel, 20, Component.translatable("screen.build_samples.capture.id"));
            id.setMaxLength(128);
            id.setHint(Component.translatable("screen.build_samples.compose.save_hint"));
            id.setValue(saveId);
            id.setResponder(value -> saveId = value);
            addRenderableWidget(id);
            addRenderableWidget(Button.builder(Component.translatable("screen.build_samples.compose.save"),
                    btn -> save()).bounds(x, 169, panel, 20).build());
        }
        addRenderableWidget(Button.builder(Component.translatable("gui.back"), btn -> onClose())
                .bounds((width - backWidth) / 2, height - 27, backWidth, 20).build());
    }

    private void refreshPreview() {
        try {
            updatePreview(compose(draft()));
            previewError = "";
        } catch (IllegalArgumentException e) {
            updatePreview(null);
            previewError = e.getMessage();
        }
    }

    private void cycleRow(int x, int y, int panel, Component label, IntConsumer cycle) {
        addRenderableWidget(Button.builder(Component.literal("<"), btn -> cycle(cycle, -1)).bounds(x, y, 20, 20).build());
        addRenderableWidget(Button.builder(label, btn -> cycle(cycle, 1)).bounds(x + 23, y, panel - 46, 20).build());
        addRenderableWidget(Button.builder(Component.literal(">"), btn -> cycle(cycle, 1))
                .bounds(x + panel - 20, y, 20, 20).build());
    }

    private void cycle(IntConsumer action, int delta) {
        action.accept(delta);
        error = "";
        rebuildWidgets();
    }

    private Draft draft() {
        return new Draft(base.id(), selections.entrySet().stream()
                .map(entry -> new Selection(entry.getKey(), entry.getValue())).toList());
    }

    private BuildingSample compose(Draft draft) {
        return HouseComposer.compose(draft, id -> ClientSampleStore.get().find(id)
                .orElseThrow(() -> new IllegalArgumentException("Unknown sample: " + id)));
    }

    private void preview() {
        try {
            var draft = draft();
            GhostPreviewState.get().selectComposition(compose(draft), draft, true);
            minecraft.gui.setScreen(null);
        } catch (IllegalArgumentException e) {
            error = e.getMessage();
        }
    }

    private void editMaterials() {
        try {
            var draft = draft();
            var combined = compose(draft);
            GhostPreviewState.get().selectComposition(combined, draft, false);
            minecraft.gui.setScreen(new MaterialMixerScreen(this, combined));
        } catch (IllegalArgumentException e) {
            error = e.getMessage();
        }
    }

    private void save() {
        String input = saveId.strip();
        var id = input.isEmpty() ? null : Identifier.tryParse(input.contains(":") ? input : "custom:" + input);
        if (id == null || id.getPath().isEmpty()) {
            error = Component.translatable("screen.build_samples.capture.err_id").getString();
            return;
        }
        try {
            var draft = draft();
            var combined = compose(draft);
            var tokens = GhostPreviewState.get().materials().buildRuleTokens(combined);
            ClientNetworkHandler.sendSaveComposition(draft, id, tokens);
            error = "";
        } catch (IllegalArgumentException e) {
            error = e.getMessage();
        }
    }

    static Component partLabel(String part) {
        if (part.equals(HouseComposer.CHIMNEY_PART)) {
            return Component.translatable("screen.build_samples.compose.chimney");
        }
        if (part.equals("roof")) {
            return Component.translatable("category.build_samples.roof");
        }
        int split = part.indexOf('_');
        if (split < 0) {
            return Component.literal(part);
        }
        String kind = part.substring(0, split);
        String face = part.substring(split + 1);
        if (kind.equals("floor")) {
            return Component.translatable("screen.build_samples.compose.floor_level", face);
        }
        return Component.translatable("screen.build_samples.compose.face",
                Component.translatable("category.build_samples." + kind),
                Component.translatable("screen.build_samples.compose." + face));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0xCC0B111C);
        graphics.centeredText(font, title, width / 2, 12, 0xFFFFFFFF);
        if (base == null) {
            graphics.centeredText(font, Component.translatable("screen.build_samples.compose.no_base"),
                    width / 2, 47, 0xFFFFFFFF);
        } else {
            var feedback = ClientSampleStore.get().activeFeedback();
            String localError = error.isEmpty() ? previewError : error;
            String status = !localError.isEmpty() ? localError : feedback.map(ClientSampleStore.Feedback::message)
                    .orElseGet(() -> Component.translatable("screen.build_samples.compose.changed", selections.size()).getString());
            int color = !localError.isEmpty() || feedback.isPresent() && !feedback.get().success() ? 0xFFFF8888 : 0xFFFFFFFF;
            graphics.centeredText(font, Component.literal(font.plainSubstrByWidth(status, controlsWidth)),
                    controlsX + controlsWidth / 2, 197, color);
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

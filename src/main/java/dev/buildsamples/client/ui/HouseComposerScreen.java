package dev.buildsamples.client.ui;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.client.ClientNetworkHandler;
import dev.buildsamples.client.ClientSampleStore;
import dev.buildsamples.client.GhostPreviewState;
import dev.buildsamples.placement.HouseComposer;
import dev.buildsamples.placement.HouseComposer.Draft;
import dev.buildsamples.placement.HouseComposer.Selection;
import dev.buildsamples.placement.RoofDetails;
import dev.buildsamples.placement.RoofDetails.Alignment;
import dev.buildsamples.placement.RoofDetails.ChimneyStyle;
import dev.buildsamples.placement.RoofDetails.DormerStyle;
import dev.buildsamples.placement.TofuHousePattern;
import dev.buildsamples.placement.TofuHousePattern.Spec;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

final class HouseComposerScreen extends HousePreviewScreen {
    private static final String COMPOSE_KEY = "screen.build_samples.compose.";
    private static final int TOP = 23;
    private static final int ROW = 20;
    private static final int CONTROL_HEIGHT = 18;
    private final Screen parent;
    private final List<BuildingSample> bases;
    private final LinkedHashMap<String, Identifier> selections = new LinkedHashMap<>();
    private BuildingSample tofuBase = TofuHousePattern.generate(Spec.DEFAULT);
    private Spec tofuSpec = Spec.DEFAULT;
    private RoofDetails roofDetails = RoofDetails.NONE;
    private boolean roofTab;
    private int baseIndex;
    private int partIndex;
    private String saveId = "";
    private String error = "";
    private String previewError = "";
    private int controlsX;
    private int controlsWidth;
    private int statusY;

    HouseComposerScreen(Screen parent) {
        super(Component.translatable("screen.build_samples.compose.title"));
        this.parent = parent;
        this.bases = new ArrayList<>(ClientSampleStore.get().all().stream()
                .filter(sample -> !HouseComposer.parts(sample).isEmpty()).toList());
        var state = GhostPreviewState.get();
        if (state.composition() != null) {
            var draft = state.composition();
            roofDetails = draft.roofDetails();
            if (draft.tofuSpec().isPresent()) {
                tofuSpec = draft.tofuSpec().orElseThrow();
                tofuBase = TofuHousePattern.generate(tofuSpec);
                draft.selections().forEach(selection -> selections.put(selection.part(), selection.donor()));
            } else {
                int index = bases.indexOf(ClientSampleStore.get().find(draft.base()).orElse(null));
                if (index >= 0) {
                    baseIndex = index + 1;
                    draft.selections().forEach(selection -> selections.put(selection.part(), selection.donor()));
                }
            }
        } else {
            baseIndex = bases.indexOf(state.selectedSample()) + 1;
        }
    }

    private BuildingSample base() {
        return baseIndex == 0 ? tofuBase : bases.get(baseIndex - 1);
    }

    @Override
    protected void init() {
        int backWidth = Math.min(355, width - 20);
        var controls = layoutWithPreview(TOP);
        int x = controlsX = controls.left();
        int panel = controlsWidth = controls.width();
        int half = (panel - 4) / 2;
        refreshPreview();
        tab(x, half, "house_parts", false);
        tab(x + half + 4, half, "roof_details", true);
        int y = roofTab ? roofRows(x, TOP + ROW, panel, half) : houseRows(x, TOP + ROW, panel, half);

        addRenderableWidget(Button.builder(Component.translatable("screen.build_samples.start_preview"),
                btn -> preview()).bounds(x, y, half, CONTROL_HEIGHT).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.build_samples.mix"),
                btn -> editMaterials()).bounds(x + half + 4, y, half, CONTROL_HEIGHT).build());
        y += ROW;

        var id = new EditBox(font, x, y, panel, CONTROL_HEIGHT, Component.translatable("screen.build_samples.capture.id"));
        id.setMaxLength(128);
        id.setHint(Component.translatable(COMPOSE_KEY + "save_hint"));
        id.setValue(saveId);
        id.setResponder(value -> saveId = value);
        addRenderableWidget(id);
        y += ROW;
        addRenderableWidget(Button.builder(Component.translatable(COMPOSE_KEY + "save"),
                btn -> save()).bounds(x, y, panel, CONTROL_HEIGHT).build());
        statusY = y + ROW;
        addRenderableWidget(Button.builder(Component.translatable("gui.back"), btn -> onClose())
                .bounds((width - backWidth) / 2, height - 27, backWidth, 20).build());
    }

    private void tab(int x, int width, String key, boolean roof) {
        var tab = addRenderableWidget(Button.builder(Component.translatable(COMPOSE_KEY + key),
                btn -> cycle(delta -> roofTab = roof, 0)).bounds(x, TOP, width, CONTROL_HEIGHT).build());
        tab.active = roofTab != roof;
    }

    private int houseRows(int x, int y, int panel, int half) {
        var baseLabel = baseIndex == 0 ? Component.translatable(COMPOSE_KEY + "tofu_house")
                : Component.literal(base().id().toString());
        cycleRow(x, y, panel, Component.translatable(COMPOSE_KEY + "base", baseLabel), delta -> {
            int next = Math.floorMod(baseIndex + delta, bases.size() + 1);
            if (next != baseIndex) {
                baseIndex = next;
                selections.clear();
                partIndex = 0;
            }
        });
        var parts = HouseComposer.parts(base());
        String part = parts.get(partIndex);
        y += ROW;
        if (baseIndex == 0) {
            sizeRow(x, y, half, "width", tofuSpec.width(),
                    delta -> resize(tofuSpec.withWidth(tofuSpec.width() + delta), part));
            sizeRow(x + half + 4, y, half, "depth", tofuSpec.depth(),
                    delta -> resize(tofuSpec.withDepth(tofuSpec.depth() + delta), part));
            y += ROW;
            sizeRow(x, y, half, "floor_height", tofuSpec.floorHeight(),
                    delta -> resize(tofuSpec.withFloorHeight(tofuSpec.floorHeight() + delta), part));
            sizeRow(x + half + 4, y, half, "floors", tofuSpec.floors(),
                    delta -> resize(tofuSpec.withFloors(tofuSpec.floors() + delta), part));
            y += ROW;
        }
        cycleRow(x, y, panel, partLabel(part), delta -> partIndex = Math.floorMod(partIndex + delta, parts.size()));
        y += ROW;
        var donors = ClientSampleStore.get().filter(HouseComposer.donorCategory(part), "", false);
        var donor = selections.get(part);
        var label = donor == null ? Component.translatable(COMPOSE_KEY + "original") : Component.literal(donor.toString());
        cycleRow(x, y, panel, label, delta -> {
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
        return y + ROW;
    }

    private int roofRows(int x, int y, int panel, int half) {
        var chimney = roofDetails.chimney();
        var chimneyX = roofDetails.chimneyX();
        var chimneyZ = roofDetails.chimneyZ();
        cycleRow(x, y, panel, roofStyle(HouseComposer.CHIMNEY_PART, chimney),
                delta -> roofDetails = roofDetails.withChimney(next(chimney, delta), chimneyX, chimneyZ));
        y += ROW;
        if (chimney != ChimneyStyle.NONE) {
            cycleRow(x, y, half, 14, alignmentLabel(chimneyX, "x", "west", "east"),
                    delta -> roofDetails = roofDetails.withChimney(chimney, next(chimneyX, delta), chimneyZ));
            cycleRow(x + half + 4, y, half, 14, alignmentLabel(chimneyZ, "z", "north", "south"),
                    delta -> roofDetails = roofDetails.withChimney(chimney, chimneyX, next(chimneyZ, delta)));
            y += ROW;
        }
        var dormer = roofDetails.dormer();
        var face = roofDetails.dormerFace();
        var position = roofDetails.dormerPosition();
        cycleRow(x, y, panel, roofStyle(HouseComposer.ATTIC_WINDOW_PART, dormer),
                delta -> roofDetails = roofDetails.withDormer(next(dormer, delta), face, position));
        y += ROW;
        if (dormer != DormerStyle.NONE) {
            cycleRow(x, y, half, 14, enumLabel(face),
                    delta -> roofDetails = roofDetails.withDormer(dormer, next(face, delta), position));
            cycleRow(x + half + 4, y, half, 14, enumLabel(position),
                    delta -> roofDetails = roofDetails.withDormer(dormer, face, next(position, delta)));
            y += ROW;
        }
        return y;
    }

    private static Component roofStyle(String part, Enum<?> style) {
        return Component.translatable(COMPOSE_KEY + "detail_style", partLabel(part), enumLabel(style));
    }

    private static Component alignmentLabel(Alignment alignment, String axis, String negative, String positive) {
        String key = switch (alignment) {
            case NEGATIVE -> negative;
            case CENTER -> "center";
            case POSITIVE -> positive;
        };
        return Component.translatable(COMPOSE_KEY + "axis_" + axis, Component.translatable(COMPOSE_KEY + key));
    }

    private static Component enumLabel(Enum<?> value) {
        return Component.translatable(COMPOSE_KEY + value.name().toLowerCase(Locale.ROOT));
    }

    private static <E extends Enum<E>> E next(E value, int delta) {
        var options = value.getDeclaringClass().getEnumConstants();
        return options[Math.floorMod(value.ordinal() + delta, options.length)];
    }

    private void resize(Spec next, String displayedPart) {
        if (next.equals(tofuSpec)) {
            return;
        }
        var floors = new LinkedHashMap<String, Identifier>();
        String nextDisplayedPart = displayedPart;
        for (int story = 0; story < tofuSpec.floors(); story++) {
            String oldPart = tofuSpec.floorPart(story);
            var donor = selections.remove(oldPart);
            if (story < next.floors()) {
                String newPart = next.floorPart(story);
                if (donor != null) {
                    floors.put(newPart, donor);
                }
                if (displayedPart.equals(oldPart)) {
                    nextDisplayedPart = newPart;
                }
            }
        }
        selections.putAll(floors);
        tofuSpec = next;
        tofuBase = TofuHousePattern.generate(next);
        partIndex = Math.max(0, HouseComposer.parts(tofuBase).indexOf(nextDisplayedPart));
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
        cycleRow(x, y, panel, 20, label, cycle);
    }

    private void sizeRow(int x, int y, int panel, String key, int value, IntConsumer cycle) {
        cycleRow(x, y, panel, 14, Component.translatable(COMPOSE_KEY + key, value), cycle);
    }

    private void cycleRow(int x, int y, int panel, int arrow, Component label, IntConsumer cycle) {
        int inset = arrow + 2;
        addRenderableWidget(Button.builder(Component.literal("<"), btn -> cycle(cycle, -1))
                .bounds(x, y, arrow, CONTROL_HEIGHT).build());
        addRenderableWidget(Button.builder(label, btn -> cycle(cycle, 1))
                .bounds(x + inset, y, panel - 2 * inset, CONTROL_HEIGHT).build());
        addRenderableWidget(Button.builder(Component.literal(">"), btn -> cycle(cycle, 1))
                .bounds(x + panel - arrow, y, arrow, CONTROL_HEIGHT).build());
    }

    private void cycle(IntConsumer action, int delta) {
        action.accept(delta);
        error = "";
        rebuildWidgets();
    }

    private Draft draft() {
        return new Draft(base().id(), selections.entrySet().stream()
                .map(entry -> new Selection(entry.getKey(), entry.getValue())).toList(),
                baseIndex == 0 ? Optional.of(tofuSpec) : Optional.empty(), roofDetails);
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
        if (part.equals(HouseComposer.CHIMNEY_PART) || part.equals(HouseComposer.ATTIC_WINDOW_PART)) {
            return Component.translatable(COMPOSE_KEY + part);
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
        var feedback = ClientSampleStore.get().activeFeedback();
        String localError = error.isEmpty() ? previewError : error;
        String status = !localError.isEmpty() ? localError : feedback.map(ClientSampleStore.Feedback::message)
                .orElseGet(() -> Component.translatable(COMPOSE_KEY + "changed", selections.size()).getString());
        int color = !localError.isEmpty() || feedback.isPresent() && !feedback.get().success() ? 0xFFFF8888 : 0xFFFFFFFF;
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

package dev.buildsamples.client.ui;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.client.ClientSampleStore;
import dev.buildsamples.client.GhostPreviewState;
import dev.buildsamples.client.GhostPreviewState.PlacementMode;
import dev.buildsamples.client.GhostPreviewState.ScatterGroup;
import dev.buildsamples.placement.RepeatPlacement;
import dev.buildsamples.placement.ScatterPlacement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;

final class BatchPlacementScreen extends Screen {
    private static final String PREFIX = "screen.build_samples.batch.";
    private static final List<PlacementMode> MODES = List.of(PlacementMode.LINE, PlacementMode.PLANE,
            PlacementMode.SCATTER);
    private final Screen parent;
    private final Category browserCategory;
    private final List<Label> labels = new ArrayList<>();
    private PlacementMode mode;
    private Direction direction;
    private ScatterGroup group;
    private String columns;
    private String rows;
    private String strideX;
    private String strideZ;
    private String radius;
    private String count;
    private String spacing;
    private String keyword;
    private String seed;
    private boolean randomRotation;
    private boolean mirror;
    private boolean groundSnap;
    private Component error;

    BatchPlacementScreen(Screen parent, Category browserCategory, String searchQuery) {
        super(Component.translatable(PREFIX + "title"));
        this.parent = parent;
        this.browserCategory = browserCategory;
        var state = GhostPreviewState.get();
        mode = state.placementMode() == PlacementMode.SINGLE ? PlacementMode.LINE : state.placementMode();
        var repeat = state.repeatSettings();
        direction = repeat.direction();
        columns = Integer.toString(repeat.countX());
        rows = Integer.toString(mode != PlacementMode.PLANE && repeat.countZ() == 1 ? 3 : repeat.countZ());
        strideX = Integer.toString(repeat.strideX());
        strideZ = Integer.toString(repeat.strideZ());
        var scatter = state.scatterSettings();
        group = state.scatterGroup();
        keyword = state.scatterKeyword().isBlank() ? searchQuery : state.scatterKeyword();
        radius = Integer.toString(scatter.radius());
        count = Integer.toString(scatter.count());
        spacing = Integer.toString(scatter.minSpacing());
        randomRotation = scatter.randomRotation();
        mirror = scatter.allowMirror();
        groundSnap = scatter.groundSnap();
        seed = Long.toString(scatter.seed());
    }

    @Override
    protected void init() {
        labels.clear();
        int panelW = Math.min(410, width - 20);
        int x = (width - panelW) / 2;
        int third = (panelW - 8) / 3;
        int half = (panelW - 4) / 2;
        for (int i = 0; i < MODES.size(); i++) {
            PlacementMode option = MODES.get(i);
            button(option.name().toLowerCase(Locale.ROOT), x + i * (third + 4), 28, third, () -> {
                mode = option;
                rebuildForm();
            }).active = mode != option;
        }
        if (mode == PlacementMode.SCATTER) {
            var groupLabel = Component.translatable(PREFIX + "group." + group.name().toLowerCase(Locale.ROOT));
            if (group == ScatterGroup.CATEGORY && category() != null) {
                groupLabel.append(": ").append(Component.translatable(
                        "category.build_samples." + category().getSerializedName()));
            }
            addRenderableWidget(Button.builder(groupLabel, btn -> {
                group = ScatterGroup.values()[(group.ordinal() + 1) % ScatterGroup.values().length];
                rebuildForm();
            }).bounds(x, 52, panelW, 18).build());
            if (group == ScatterGroup.KEYWORD) {
                field("keyword", x, 83, panelW, keyword, 64, value -> keyword = value);
            }
            field("radius", x, 114, third, radius, 4, value -> radius = value);
            field("count", x + third + 4, 114, third, count, 4, value -> count = value);
            field("spacing", x + 2 * (third + 4), 114, third, spacing, 4, value -> spacing = value);
            toggle("rotation", x, 138, third, randomRotation, value -> randomRotation = value);
            toggle("mirror", x + third + 4, 138, third, mirror, value -> mirror = value);
            toggle("ground", x + 2 * (third + 4), 138, third, groundSnap, value -> groundSnap = value);
            var seedBox = field("seed", x, 170, half, seed, 20, value -> seed = value);
            button("reroll", x + half + 4, 170, half,
                    () -> seedBox.setValue(Long.toString(ThreadLocalRandom.current().nextLong())));
        } else {
            addRenderableWidget(Button.builder(Component.translatable(PREFIX + "direction",
                    Component.translatable(PREFIX + direction.getName())), btn -> {
                direction = direction.getClockWise();
                rebuildForm();
            }).bounds(x, 52, panelW, 18).build());
            field(mode == PlacementMode.LINE ? "count" : "columns", x, 87, half, columns, 4, value -> columns = value);
            field("stride", x + half + 4, 87, half, strideX, 4, value -> strideX = value);
            if (mode == PlacementMode.PLANE) {
                field("rows", x, 123, half, rows, 4, value -> rows = value);
                field("row_stride", x + half + 4, 123, half, strideZ, 4, value -> strideZ = value);
            }
        }
        button("back", x, 198, half, this::onClose);
        button("preview", x + half + 4, 198, half, this::startPreview);
    }

    private Button button(String key, int x, int y, int w, Runnable action) {
        return addRenderableWidget(Button.builder(Component.translatable(PREFIX + key), btn -> action.run())
                .bounds(x, y, w, 18).build());
    }

    private EditBox field(String key, int x, int y, int w, String value, int maxLength, Consumer<String> change) {
        var label = Component.translatable(PREFIX + key);
        labels.add(new Label(label, x, y - 11));
        var box = new EditBox(font, x, y, w, 18, label);
        box.setMaxLength(maxLength);
        box.setValue(value);
        box.setResponder(text -> {
            error = null;
            change.accept(text);
        });
        return addRenderableWidget(box);
    }

    private void toggle(String key, int x, int y, int w, boolean enabled, Consumer<Boolean> change) {
        addRenderableWidget(Button.builder(Component.translatable(PREFIX + key,
                Component.translatable(PREFIX + (enabled ? "on" : "off"))), btn -> {
            change.accept(!enabled);
            rebuildForm();
        }).bounds(x, y, w, 18).build());
    }

    private void rebuildForm() {
        error = null;
        rebuildWidgets();
    }

    private Category category() {
        var selected = GhostPreviewState.get().selectedSample();
        return browserCategory != null ? browserCategory : selected == null ? null : selected.category();
    }

    private List<BuildingSample> candidates() {
        var store = ClientSampleStore.get();
        var selected = GhostPreviewState.get().selectedSample();
        return switch (group) {
            case SELECTED -> selected == null ? List.of() : List.of(selected);
            case CATEGORY -> store.filter(category(), "", false);
            case KEYWORD -> store.all().stream().filter(sample -> ScatterPlacement.matchesKeyword(sample, keyword)).toList();
            case FAVORITES -> store.filter(null, "", true);
        };
    }

    private void startPreview() {
        var state = GhostPreviewState.get();
        try {
            if (state.composition() != null && (mode != PlacementMode.SCATTER || group == ScatterGroup.SELECTED)) {
                error = Component.translatable(PREFIX + "save_composition");
                return;
            }
            if (state.selectedSample() == null) {
                error = Component.translatable(PREFIX + "empty");
                return;
            }
            if (mode == PlacementMode.SCATTER) {
                var samples = candidates();
                if (samples.isEmpty()) {
                    error = Component.translatable(PREFIX + "empty");
                    return;
                }
                if (samples.size() > ScatterPlacement.MAX_CANDIDATES) {
                    error = Component.translatable(PREFIX + "too_many", ScatterPlacement.MAX_CANDIDATES);
                    return;
                }
                var settings = new ScatterPlacement.Settings(Integer.parseInt(radius), Integer.parseInt(count),
                        Integer.parseInt(spacing), randomRotation, mirror, groundSnap, Long.parseLong(seed));
                state.startScatter(group, keyword, samples, settings);
            } else {
                var settings = new RepeatPlacement.Settings(direction, Integer.parseInt(columns),
                        mode == PlacementMode.PLANE ? Integer.parseInt(rows) : 1, Integer.parseInt(strideX),
                        mode == PlacementMode.PLANE ? Integer.parseInt(strideZ) : 0);
                state.startRepeat(mode, settings);
            }
            minecraft.gui.setScreen(null);
        } catch (NumberFormatException e) {
            error = Component.translatable(PREFIX + "number");
        } catch (IllegalArgumentException e) {
            error = Component.literal(e.getMessage());
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0xEE0B111C);
        graphics.centeredText(font, title, width / 2, 12, 0xFFE2E8F0);
        for (var label : labels) {
            graphics.text(font, label.text(), label.x(), label.y(), 0xFFB7C9DA, true);
        }
        if (error != null) {
            graphics.centeredText(font, error, width / 2, 224, 0xFFFF7A7A);
        }
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    private record Label(Component text, int x, int y) {}
}

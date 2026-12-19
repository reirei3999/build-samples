package dev.buildsamples.client.ui;

import dev.buildsamples.client.ClientSampleStore;
import dev.buildsamples.client.GhostPreviewState;
import dev.buildsamples.swap.MaterialPalette;
import dev.buildsamples.swap.MaterialPaletteStore;
import dev.buildsamples.swap.MaterialPresets;
import dev.buildsamples.swap.VariationSeedMode;
import dev.buildsamples.swap.WeatheringMode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class MaterialPaletteScreen extends Screen {
    private static final String KEY = "screen.build_samples.palettes.";
    private static final List<String> STRUCTURE_OPTIONS = buildStructureOptions();

    private final SampleBrowserScreen parent;
    private final MaterialPaletteStore store = MaterialPaletteStore.defaultStore();
    private List<MaterialPalette> palettes = List.of();
    private String selectedId;
    private String pendingDeleteId;
    private String nameInput = "";
    private int page;
    private boolean editorMode;
    private String statusMessage = "";
    private boolean statusOk = true;
    private int statusY;

    // Editor draft fields
    private String draftTheme;
    private String draftWood;
    private String draftStone;
    private String draftWall;
    private RoofDraft draftRoof;
    private String draftFrame;
    private String draftTrim;
    private String draftFloor;
    private String draftGlass;
    private String draftFoliage;
    private Map<String, String> draftExtraRoles = new LinkedHashMap<>();
    private String draftCustomRules = "";
    private WeatheringMode draftWeathering = WeatheringMode.OFF;
    private VariationSeedMode draftSeedMode = VariationSeedMode.PER_PLACEMENT;

    MaterialPaletteScreen(SampleBrowserScreen parent) {
        super(Component.translatable(KEY + "title"));
        this.parent = parent;
        reloadPalettes();
        String active = GhostPreviewState.get().materials().activePaletteId();
        if (active != null && findById(active) != null) {
            selectedId = active;
            nameInput = active;
        }
    }

    private void reloadPalettes() {
        try {
            palettes = store.list();
        } catch (IOException e) {
            palettes = List.of();
            setStatus(false, "Could not read palettes folder: " + e.getMessage());
        }
        if (selectedId != null && findById(selectedId) == null) {
            selectedId = null;
        }
        if (pendingDeleteId != null && findById(pendingDeleteId) == null) {
            pendingDeleteId = null;
        }
    }

    @Override
    protected void init() {
        int panelWidth = Math.min(360, width - 20);
        int x = (width - panelWidth) / 2;
        int y = editorMode ? initEditor(x, panelWidth) : initList(x, panelWidth);
        statusY = y;
        addRenderableWidget(Button.builder(
                Component.translatable(editorMode ? KEY + "back_to_list" : "screen.build_samples.library.back"),
                btn -> {
                    if (editorMode) {
                        editorMode = false;
                        pendingDeleteId = null;
                        rebuildWidgets();
                    } else {
                        onClose();
                    }
                }).bounds(x, y + 14, panelWidth, 18).build());
    }

    private int initList(int x, int panelWidth) {
        int rowH = 18;
        int rowStep = 20;
        int rows = Math.clamp((height - 178) / rowStep, 1, 5);
        int pageCount = Math.max(1, (palettes.size() + rows - 1) / rows);
        page = Math.clamp(page, 0, pageCount - 1);

        int applyW = 54;
        int selectW = panelWidth - applyW - 4;
        String activeId = GhostPreviewState.get().materials().activePaletteId();

        for (int i = 0; i < rows && page * rows + i < palettes.size(); i++) {
            MaterialPalette palette = palettes.get(page * rows + i);
            int ry = 34 + i * rowStep;
            String prefix = palette.id().equals(activeId) ? "★ " : "";
            String label = prefix + palette.displayName();
            var selectBtn = Button.builder(Component.literal(ellipsize(label, selectW - 10)), btn -> {
                selectedId = palette.id();
                nameInput = palette.id();
                pendingDeleteId = null;
                rebuildWidgets();
            }).bounds(x, ry, selectW, rowH).build();
            selectBtn.setTooltip(Tooltip.create(Component.literal(palette.id() + ": " + palette.summary())));
            addRenderableWidget(selectBtn).active = !palette.id().equals(selectedId);

            addRenderableWidget(Button.builder(Component.translatable(KEY + "apply"), btn -> {
                applyAndReturn(palette);
            }).bounds(x + selectW + 4, ry, applyW, rowH).build());
        }

        int y = 34 + rows * rowStep + 2;
        addRenderableWidget(Button.builder(Component.literal("<"), btn -> {
            page--;
            rebuildWidgets();
        }).bounds(x, y, 22, 18).build()).active = page > 0;
        addRenderableWidget(Button.builder(Component.literal(">"), btn -> {
            page++;
            rebuildWidgets();
        }).bounds(x + panelWidth - 22, y, 22, 18).build()).active = page + 1 < pageCount;
        addRenderableWidget(Button.builder(
                Component.translatable("screen.build_samples.library.refresh", page + 1, pageCount), btn -> {
                    reloadPalettes();
                    rebuildWidgets();
                }).bounds(x + 26, y, panelWidth - 52, 18).build());

        y += 22;
        var nameBox = new EditBox(font, x, y, panelWidth, 18, Component.translatable(KEY + "name"));
        nameBox.setMaxLength(64);
        nameBox.setHint(Component.translatable(KEY + "name_hint"));
        nameBox.setValue(nameInput);
        nameBox.setResponder(val -> {
            nameInput = val;
            pendingDeleteId = null;
        });
        addRenderableWidget(nameBox);

        y += 22;
        int halfW = (panelWidth - 4) / 2;
        addRenderableWidget(Button.builder(Component.translatable(KEY + "save_current"), btn -> saveCurrentAsPalette())
                .bounds(x, y, halfW, 18).build());
        addRenderableWidget(Button.builder(Component.translatable(KEY + "new_edit"), btn -> openEditorFromCurrentOrSelected())
                .bounds(x + halfW + 4, y, panelWidth - halfW - 4, 18).build());

        y += 22;
        int thirdW = (panelWidth - 8) / 3;
        boolean hasSelected = selectedId != null && findById(selectedId) != null;
        addRenderableWidget(Button.builder(Component.translatable(KEY + "edit"), btn -> {
            MaterialPalette sel = findById(selectedId);
            if (sel != null) {
                loadDraft(sel);
                editorMode = true;
                rebuildWidgets();
            }
        }).bounds(x, y, thirdW, 18).build()).active = hasSelected;

        addRenderableWidget(Button.builder(Component.translatable("screen.build_samples.library.rename"), btn -> renameSelected())
                .bounds(x + thirdW + 4, y, thirdW, 18).build()).active = hasSelected;

        boolean confirming = hasSelected && selectedId.equals(pendingDeleteId);
        addRenderableWidget(Button.builder(
                Component.translatable(confirming
                        ? "screen.build_samples.library.confirm_delete"
                        : "screen.build_samples.library.delete"),
                btn -> deleteSelected())
                .bounds(x + thirdW * 2 + 8, y, panelWidth - thirdW * 2 - 8, 18).build()).active = hasSelected;

        return y + 22;
    }

    private int initEditor(int x, int panelWidth) {
        int y = 34;
        var nameBox = new EditBox(font, x, y, panelWidth, 18, Component.translatable(KEY + "name"));
        nameBox.setMaxLength(64);
        nameBox.setHint(Component.translatable(KEY + "name_hint"));
        nameBox.setValue(nameInput);
        nameBox.setResponder(val -> nameInput = val);
        addRenderableWidget(nameBox);

        y += 22;
        int halfW = (panelWidth - 4) / 2;
        int rowH = 18;
        int rowStep = 20;

        // Row 1: Wall | Roof
        addCycleButton(x, y, halfW, rowH, "Wall", draftWall, STRUCTURE_OPTIONS, val -> draftWall = val);
        addCycleButton(x + halfW + 4, y, panelWidth - halfW - 4, rowH, "Roof",
                draftRoof.target(), STRUCTURE_OPTIONS, val -> draftRoof = draftRoof.withCycledTarget(val));
        y += rowStep;

        // Row 2: Frame | Trim
        addCycleButton(x, y, halfW, rowH, "Frame", draftFrame, STRUCTURE_OPTIONS, val -> draftFrame = val);
        addCycleButton(x + halfW + 4, y, panelWidth - halfW - 4, rowH, "Trim", draftTrim, STRUCTURE_OPTIONS, val -> draftTrim = val);
        y += rowStep;

        // Row 3: Floor | Glass
        addCycleButton(x, y, halfW, rowH, "Floor", draftFloor, STRUCTURE_OPTIONS, val -> draftFloor = val);
        addCycleButton(x + halfW + 4, y, panelWidth - halfW - 4, rowH, "Glass", draftGlass,
                MaterialPresets.glassFamilies(), val -> draftGlass = val);
        y += rowStep;

        // Row 4: Foliage | Theme
        addCycleButton(x, y, halfW, rowH, "Foliage", draftFoliage,
                MaterialPresets.foliageFamilies(), val -> draftFoliage = val);
        String themeVal = draftTheme == null ? "Def" : SampleBrowserScreen.themeLabel(draftTheme);
        addRenderableWidget(Button.builder(
                Component.literal(Component.translatable("screen.build_samples.theme").getString() + ": " + themeVal),
                btn -> {
                    draftTheme = SampleBrowserScreen.cycleOption(MaterialPresets.themeNames(), draftTheme);
                    rebuildWidgets();
                }).bounds(x + halfW + 4, y, panelWidth - halfW - 4, rowH).build());
        y += rowStep;

        // Row 5: Weathering | Seed Mode
        addRenderableWidget(Button.builder(
                Component.literal(Component.translatable("screen.build_samples.weathering").getString()
                        + ": " + SampleBrowserScreen.weatheringLabel(draftWeathering)),
                btn -> {
                    draftWeathering = draftWeathering.next();
                    rebuildWidgets();
                }).bounds(x, y, halfW, rowH).build());

        addRenderableWidget(Button.builder(
                Component.literal(Component.translatable(KEY + "seed_mode").getString() + ": "
                        + Component.translatable("seed_mode.build_samples." + draftSeedMode.serializedName()).getString()),
                btn -> {
                    draftSeedMode = draftSeedMode.toggle();
                    rebuildWidgets();
                }).bounds(x + halfW + 4, y, panelWidth - halfW - 4, rowH).build());
        y += rowStep + 2;

        // Row 6: Save & Apply | Save
        addRenderableWidget(Button.builder(Component.translatable(KEY + "save_apply"), btn -> saveDraft(true))
                .bounds(x, y, halfW, rowH).build());
        addRenderableWidget(Button.builder(Component.translatable(KEY + "save"), btn -> saveDraft(false))
                .bounds(x + halfW + 4, y, panelWidth - halfW - 4, rowH).build());
        return y + 22;
    }

    private void addCycleButton(int x, int y, int w, int h, String label, String current,
                                List<String> options, java.util.function.Consumer<String> setter) {
        String val = current == null ? "Def" : SampleBrowserScreen.prettyName(current);
        addRenderableWidget(Button.builder(
                Component.literal(label + ": " + val),
                btn -> {
                    setter.accept(SampleBrowserScreen.cycleOption(options, current));
                    rebuildWidgets();
                }).bounds(x, y, w, h).build());
    }

    private void openEditorFromCurrentOrSelected() {
        var current = GhostPreviewState.get().materials();
        String id = resolveIdFromInput();
        String draftId = id.isEmpty() ? "draft" : id;
        loadDraft(current.toPalette(draftId, nameInput.isBlank() ? draftId : nameInput.strip()));
        if (id.isEmpty()) {
            nameInput = "";
        }
        editorMode = true;
        rebuildWidgets();
    }

    private void loadDraft(MaterialPalette palette) {
        nameInput = palette.id();
        draftTheme = palette.themePreset();
        draftWood = palette.wood();
        draftStone = palette.stone();
        draftWall = palette.wall();
        draftRoof = new RoofDraft(palette.roof(), palette.roofFamily());
        draftFrame = palette.frame();
        draftTrim = palette.trim();
        draftFloor = palette.floor();
        draftGlass = palette.glass();
        draftFoliage = palette.foliage();
        draftExtraRoles = new LinkedHashMap<>(palette.extraRoles());
        draftCustomRules = palette.customRules();
        draftWeathering = palette.weathering();
        draftSeedMode = palette.seedMode();
    }

    private void saveCurrentAsPalette() {
        String id = resolveIdFromInput();
        if (id.isEmpty()) {
            setStatus(false, Component.translatable(KEY + "invalid_name").getString());
            return;
        }
        String display = nameInput.strip();
        try {
            var palette = GhostPreviewState.get().materials().toPalette(id, display);
            store.save(palette);
            GhostPreviewState.get().materials().setActivePaletteId(palette.id());
            selectedId = palette.id();
            reloadPalettes();
            setStatus(true, "Saved palette: " + palette.id());
            rebuildWidgets();
        } catch (IllegalArgumentException | IOException e) {
            setStatus(false, e.getMessage());
        }
    }

    private void saveDraft(boolean apply) {
        String id = resolveIdFromInput();
        if (id.isEmpty()) {
            setStatus(false, Component.translatable(KEY + "invalid_name").getString());
            return;
        }
        String display = nameInput.strip();
        try {
            var palette = new MaterialPalette(
                    id, display, draftTheme, draftWood, draftStone,
                    draftWall, draftRoof.override(), draftFrame, draftTrim, draftFloor, draftGlass, draftFoliage,
                    draftExtraRoles, draftCustomRules, draftWeathering, draftSeedMode, draftRoof.family());
            store.save(palette);
            selectedId = palette.id();
            reloadPalettes();
            if (apply) {
                applyAndReturn(palette);
            } else {
                editorMode = false;
                setStatus(true, "Saved palette: " + palette.id());
                rebuildWidgets();
            }
        } catch (IllegalArgumentException | IOException e) {
            setStatus(false, e.getMessage());
        }
    }

    private void renameSelected() {
        if (selectedId == null) {
            return;
        }
        String newId = resolveIdFromInput();
        if (newId.isEmpty()) {
            setStatus(false, Component.translatable(KEY + "invalid_name").getString());
            return;
        }
        try {
            var renamed = store.rename(selectedId, newId, nameInput.strip());
            var materials = GhostPreviewState.get().materials();
            if (selectedId.equals(materials.activePaletteId())) {
                materials.setActivePaletteId(renamed.id());
            }
            selectedId = renamed.id();
            nameInput = renamed.id();
            pendingDeleteId = null;
            reloadPalettes();
            setStatus(true, "Renamed palette to: " + renamed.id());
            rebuildWidgets();
        } catch (IllegalArgumentException | IOException e) {
            setStatus(false, e.getMessage());
        }
    }

    private void deleteSelected() {
        if (selectedId == null) {
            return;
        }
        if (!selectedId.equals(pendingDeleteId)) {
            pendingDeleteId = selectedId;
            rebuildWidgets();
            return;
        }
        try {
            String deleted = selectedId;
            store.delete(deleted);
            var materials = GhostPreviewState.get().materials();
            if (deleted.equals(materials.activePaletteId())) {
                materials.setActivePaletteId(null);
            }
            selectedId = null;
            pendingDeleteId = null;
            reloadPalettes();
            setStatus(true, "Deleted palette: " + deleted);
            rebuildWidgets();
        } catch (IllegalArgumentException | IOException e) {
            setStatus(false, e.getMessage());
        }
    }

    private void applyAndReturn(MaterialPalette palette) {
        var state = GhostPreviewState.get();
        state.materials().applyPalette(palette);
        state.invalidateCache();
        ClientSampleStore.get().showClientNotice(true, "Applied palette: " + palette.displayName());
        onClose();
    }

    private String resolveIdFromInput() {
        return MaterialPalette.sanitizeId(nameInput);
    }

    private MaterialPalette findById(String id) {
        if (id == null) {
            return null;
        }
        for (var p : palettes) {
            if (p.id().equals(id)) {
                return p;
            }
        }
        return null;
    }

    private void setStatus(boolean ok, String msg) {
        statusOk = ok;
        statusMessage = msg == null ? "" : msg;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0xEE101929);
        graphics.centeredText(font, title, width / 2, 8, 0xFFF1F5F9);
        String subtitle = editorMode
                ? Component.translatable(KEY + "editor_hint").getString()
                : (palettes.isEmpty()
                        ? Component.translatable(KEY + "empty").getString()
                        : Component.translatable(KEY + "subtitle", palettes.size()).getString());
        graphics.centeredText(font, ellipsize(subtitle, width - 20), width / 2, 20, 0xFFCBD5E1);
        if (!statusMessage.isEmpty()) {
            graphics.centeredText(font, ellipsize(statusMessage, width - 20), width / 2, statusY,
                    statusOk ? 0xFFA7F3D0 : 0xFFFECACA);
        }
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    private String ellipsize(String text, int maxWidth) {
        return font.width(text) <= maxWidth ? text
                : font.plainSubstrByWidth(text, Math.max(0, maxWidth - font.width("..."))) + "...";
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    record RoofDraft(String override, String family) {
        String target() {
            return override == null ? family : override;
        }

        RoofDraft withCycledTarget(String target) {
            return new RoofDraft(target, override == null ? null : family);
        }
    }

    private static List<String> buildStructureOptions() {
        var list = new ArrayList<String>();
        list.addAll(MaterialPresets.stoneFamilies());
        list.addAll(MaterialPresets.woodFamilies());
        return List.copyOf(list);
    }
}

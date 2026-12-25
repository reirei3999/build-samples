package dev.buildsamples.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.client.BuildSamplesClient;
import dev.buildsamples.client.ClientNetworkHandler;
import dev.buildsamples.client.ClientSampleStore;
import dev.buildsamples.client.GhostPreviewState;
import dev.buildsamples.client.GhostPreviewState.PreviewSnapshot;
import dev.buildsamples.client.MaterialOverrideConfig;
import dev.buildsamples.client.SamplePreviewGeometry;
import dev.buildsamples.client.ui.BlockPickerOptions.Scope;
import dev.buildsamples.swap.MaterialPalette;
import dev.buildsamples.swap.MaterialPaletteStore;
import dev.buildsamples.swap.MaterialPresets;
import dev.buildsamples.swap.VariationSeedMode;
import dev.buildsamples.swap.WeatheringMode;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SampleBrowserScreen extends Screen {
    private static final Logger LOGGER = LoggerFactory.getLogger(SampleBrowserScreen.class);
    private static final int CARD_HEIGHT = 40;
    private static final int CARD_GAP = 5;
    private static final String PREVIEW_LABEL = "screen.build_samples.model_preview.";
    private static final List<Category> ALL_CATEGORIES = buildCategoryOptions();
    private static SampleBrowserState rememberedState;

    private boolean restoredViewState;
    private boolean savedForTeardown;
    private boolean awaitingSampleSync;
    private Identifier pendingSampleId;
    private boolean captureTab;
    private boolean favoritesOnly;
    private BuildingSample inspectedSample;
    private Button manageButton;
    private Category selectedCategory;
    private String searchQuery = "";
    private int scrollOffset;
    private int rolePage;
    private boolean showInspectorTools;
    private int inspectorToggleWidth;
    private long lastCardClickMs;
    private Identifier lastClickedId;
    private PreviewPanelLayout previewLayout;
    private PreviewSnapshot previewSnapshot;
    private List<MaterialPalette> savedPalettes;
    private SamplePreviewCamera previewCamera = SamplePreviewCamera.DEFAULT;
    private boolean previewDragging;
    private boolean previewAutoRotate;
    private long lastPreviewFrameNanos;

    private String captureIdText = "sao:custom_sample";
    private Category captureCategory = Category.WALL;
    private String captureError = "";
    private Identifier editingSampleId;

    private EditBox searchBox;
    private EditBox customRulesBox;
    private EditBox captureIdBox;

    // Layout bounds shared between init, render, and mouse handlers
    private int topBarBottom = 30;
    private int margin = 8;
    private int gridX;
    private int gridY;
    private int gridW;
    private int gridH;
    private int gridCols = 2;
    private int insX;
    private int insY;
    private int insW;
    private int insH;

    public SampleBrowserScreen() {
        super(Component.translatable("screen.build_samples.title"));
    }

    @Override
    protected void init() {
        super.init();
        var store = ClientSampleStore.get();
        restoreViewState();

        boolean compact = width < 460 || height < 290;
        margin = compact ? 8 : 12;
        int topY = 6;
        int topH = 18;
        topBarBottom = topY + topH + 6;
        int gap = 4;

        // Right-aligned controls: Undo, Redo, Close (sized to never collide with left tabs)
        int closeW = compact ? 38 : 50;
        int histW = compact ? 58 : 74;
        int rightX = width - margin;
        int closeX = rightX - closeW;
        int redoX = closeX - gap - histW;
        int undoX = redoX - gap - histW;

        addRenderableWidget(Button.builder(
                Component.translatable("screen.build_samples.close"),
                btn -> onClose())
                .bounds(closeX, topY, closeW, topH)
                .build());

        addRenderableWidget(Button.builder(
                Component.literal(Component.translatable("screen.build_samples.redo").getString()
                        + " (" + store.redoCount() + ")"),
                btn -> {
                    ClientNetworkHandler.sendHistory(true);
                    rebuildWidgets();
                })
                .bounds(redoX, topY, histW, topH)
                .build());

        addRenderableWidget(Button.builder(
                Component.literal(Component.translatable("screen.build_samples.undo").getString()
                        + " (" + store.undoCount() + ")"),
                btn -> {
                    ClientNetworkHandler.sendHistory(false);
                    rebuildWidgets();
                })
                .bounds(undoX, topY, histW, topH)
                .build());

        // Left-aligned mode tabs constrained to remaining space before Undo
        int availLeft = Math.max(80, undoX - margin - gap * 2);
        int tabW = Math.min(compact ? 84 : 112, Math.max(40, (availLeft - gap) / 2));
        Component browseLabel = Component.translatable(compact
                ? "screen.build_samples.tab.browse_short"
                : "screen.build_samples.tab.browse");
        Component captureLabel = Component.translatable(compact
                ? "screen.build_samples.tab.capture_short"
                : "screen.build_samples.tab.capture");

        addRenderableWidget(Button.builder(browseLabel, btn -> switchTab(false))
                .bounds(margin, topY, tabW, topH)
                .build()).active = captureTab;

        addRenderableWidget(Button.builder(captureLabel, btn -> switchTab(true))
                .bounds(margin + tabW + gap, topY, tabW, topH)
                .build()).active = !captureTab;

        if (captureTab) {
            initCaptureTab(margin, topBarBottom + 4);
        } else {
            initBrowseTab(margin, topBarBottom + 4, compact);
        }
    }

    private void restoreViewState() {
        if (restoredViewState) {
            finishSampleSync();
            return;
        }
        if (rememberedState == null) {
            try {
                rememberedState = SampleBrowserState.load(configFile());
            } catch (IOException e) {
                LOGGER.warn("Could not load sample browser state", e);
                rememberedState = SampleBrowserState.DEFAULT;
            }
        }
        selectedCategory = rememberedState.category();
        favoritesOnly = rememberedState.favoritesOnly();
        searchQuery = rememberedState.searchQuery();
        scrollOffset = rememberedState.scrollOffset();
        captureTab = GhostPreviewState.get().editingSampleId() != null || rememberedState.captureTab();
        awaitingSampleSync = ClientNetworkHandler.isAwaitingSampleSync();
        restoreSampleSelection(rememberedState.selectedSampleId());
        restoredViewState = true;
    }

    private void finishSampleSync() {
        if (awaitingSampleSync && ClientSampleStore.get().hasReceivedServerSamples()) {
            awaitingSampleSync = false;
            if (pendingSampleId != null || GhostPreviewState.get().selectedSample() == null) {
                restoreSampleSelection(pendingSampleId);
            }
        }
    }

    private void restoreSampleSelection(Identifier requestedId) {
        var state = GhostPreviewState.get();
        var selection = SampleBrowserState.resolveSelection(requestedId, ClientSampleStore.get().all(),
                awaitingSampleSync);
        pendingSampleId = state.restoreBrowserSelection(selection.sample()) ? selection.pendingId() : null;
    }

    @Override
    public void removed() {
        saveViewState();
        savedPalettes = null;
        previewDragging = false;
        lastPreviewFrameNanos = 0;
        super.removed();
    }

    public void saveViewStateOnExit() {
        saveViewState();
        savedForTeardown = true;
    }

    private void saveViewState() {
        if (!restoredViewState || savedForTeardown) {
            return;
        }
        finishSampleSync();
        if (!captureTab && !awaitingSampleSync) {
            var filtered = ClientSampleStore.get().filter(selectedCategory, searchQuery, favoritesOnly);
            scrollOffset = clampScrollOffset(scrollOffset, filtered.size(), gridCols, gridH);
        }
        var selected = GhostPreviewState.get().selectedSample();
        Identifier selectedId = pendingSampleId != null ? pendingSampleId : selected == null ? null : selected.id();
        var snapshot = new SampleBrowserState(selectedCategory, favoritesOnly, searchQuery, scrollOffset,
                selectedId, captureTab);
        if (!snapshot.equals(rememberedState)) {
            rememberedState = snapshot;
            try {
                snapshot.save(configFile());
            } catch (IOException e) {
                LOGGER.warn("Could not save sample browser state", e);
            }
        }
    }

    private static Path configFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("build_samples").resolve("client.json");
    }

    private void initBrowseTab(int margin, int startY, boolean compact) {
        var state = GhostPreviewState.get();
        var store = ClientSampleStore.get();
        if (inspectedSample != state.selectedSample()) {
            previewCamera = SamplePreviewCamera.DEFAULT;
            previewDragging = false;
        }
        inspectedSample = state.selectedSample();
        previewSnapshot = null;
        previewLayout = null;
        var columns = BrowseColumnLayout.fit(width, margin, compact);
        insW = columns.inspectorWidth();
        int leftW = columns.browseWidth();

        int toolbarHeight = 18;
        int tbGap = 3;
        int favW = (leftW - tbGap * 2) / 3;
        int palW = (leftW - tbGap * 2) / 3;
        int impW = leftW - favW - palW - tbGap * 2;
        addRenderableWidget(Button.builder(Component.translatable(favoritesOnly
                ? "screen.build_samples.favorites.on" : "screen.build_samples.favorites.off"), btn -> {
            favoritesOnly = !favoritesOnly;
            scrollOffset = 0;
            rebuildWidgets();
        }).bounds(margin, startY, favW, toolbarHeight).build());
        String activePal = state.materials().activePaletteId();
        Component palLabel = activePal == null
                ? Component.translatable("screen.build_samples.palettes.button")
                : Component.literal("★ " + activePal);
        addRenderableWidget(Button.builder(palLabel, btn ->
                minecraft.gui.setScreen(new MaterialPaletteScreen(this)))
                .bounds(margin + favW + tbGap, startY, palW, toolbarHeight).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.build_samples.library.import"), btn -> {
            ClientNetworkHandler.requestSchematicFiles();
            minecraft.gui.setScreen(new SampleLibraryScreen(this, null));
        }).bounds(margin + favW + palW + tbGap * 2, startY, impW, toolbarHeight).build());

        // Category selector: 2-row pills on wide screens, cycle bar on compact screens
        int curLeftY = startY + toolbarHeight + 4;
        if (!compact && leftW >= 260) {
            int cols = 7;
            int tabGap = 2;
            int tabW = (leftW - (cols - 1) * tabGap) / cols;
            int tabH = 16;
            for (int i = 0; i < ALL_CATEGORIES.size(); i++) {
                Category cat = ALL_CATEGORIES.get(i);
                int row = i / cols;
                int col = i % cols;
                int tx = margin + col * (tabW + tabGap);
                int ty = curLeftY + row * (tabH + 2);
                Button tabBtn = addRenderableWidget(Button.builder(categoryLabel(cat), btn -> {
                    selectedCategory = cat;
                    scrollOffset = 0;
                    rebuildWidgets();
                }).bounds(tx, ty, tabW, tabH).build());
                tabBtn.active = (selectedCategory != cat);
            }
            int rows = (ALL_CATEGORIES.size() + cols - 1) / cols;
            curLeftY += rows * (tabH + 2) + 2;
        } else {
            int arrowW = 18;
            int labelW = Math.max(60, leftW - arrowW * 2 - 4);
            int catCount = store.filter(selectedCategory, "", favoritesOnly).size();
            addRenderableWidget(Button.builder(Component.literal("<"), btn -> {
                cycleCategory(-1);
                rebuildWidgets();
            }).bounds(margin, curLeftY, arrowW, 18).build());

            addRenderableWidget(Button.builder(
                    Component.literal(categoryLabel(selectedCategory).getString() + " (" + catCount + ")"),
                    btn -> {
                        cycleCategory(1);
                        rebuildWidgets();
                    }).bounds(margin + arrowW + 2, curLeftY, labelW, 18).build());

            addRenderableWidget(Button.builder(Component.literal(">"), btn -> {
                cycleCategory(1);
                rebuildWidgets();
            }).bounds(margin + arrowW + 4 + labelW, curLeftY, arrowW, 18).build());
            curLeftY += 21;
        }

        // Search input
        searchBox = new EditBox(font, margin, curLeftY, leftW, 16,
                Component.translatable("screen.build_samples.search"));
        searchBox.setHint(Component.translatable("screen.build_samples.search_hint"));
        searchBox.setValue(searchQuery);
        searchQuery = searchBox.getValue();
        searchBox.setResponder(value -> {
            searchQuery = value;
            scrollOffset = 0;
        });
        addRenderableWidget(searchBox);
        curLeftY += 20;

        int editorW = (leftW - 8) / 3;
        addRenderableWidget(Button.builder(Component.translatable("screen.build_samples.compose"),
                btn -> minecraft.gui.setScreen(new HouseComposerScreen(this)))
                .bounds(margin, curLeftY, editorW, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.build_samples.generate"),
                btn -> minecraft.gui.setScreen(new HouseGeneratorScreen(this)))
                .bounds(margin + editorW + 4, curLeftY, editorW, 18).build());
        var mixerButton = addRenderableWidget(Button.builder(Component.translatable("screen.build_samples.mix"), btn -> {
            if (state.selectedSample() != null) {
                minecraft.gui.setScreen(new MaterialMixerScreen(this, state.selectedSample()));
            }
        }).bounds(margin + editorW * 2 + 8, curLeftY, leftW - editorW * 2 - 8, 18).build());
        mixerButton.active = state.selectedSample() != null;
        curLeftY += 22;

        gridX = margin;
        gridY = curLeftY;
        gridW = leftW;
        var panels = BrowsePanelLayout.fit(height, margin, startY, gridY, toolbarHeight, compact);
        gridH = panels.gridHeight();
        if (inspectedSample != null) {
            previewLayout = PreviewPanelLayout.fit(gridX, gridY, gridW, gridH);
            var cards = previewLayout.cards();
            gridX = cards.left();
            gridY = cards.top();
            gridW = cards.width();
            gridH = cards.height();
            addModelPreviewControls(previewLayout.panel());
        }
        gridCols = gridW >= 350 ? 3 : (gridW >= 210 ? 2 : 1);

        // Right inspector panel (strictly budgeted vertically so zero overlap at 341x256 and above)
        insX = columns.inspectorX();
        insY = panels.inspectorY();
        insH = Math.max(120, height - insY - margin);

        if (compact) {
            addSelectionToolbar(margin, panels.selectionToolbarY(), leftW, toolbarHeight);
        } else {
            addSelectionToolbar(insX, panels.selectionToolbarY(), insW, toolbarHeight);
        }

        int pad = 5;
        int btnW = insW - pad * 2;
        int halfW = (btnW - 3) / 2;
        int btnH = compact ? 16 : 18;
        int rowStep = btnH + 2;

        // Bottom-pinned inspector controls
        int actionH = compact ? 18 : 20;
        int actionY = insY + insH - pad - actionH;
        int resetMatY = actionY - 2 - btnH;
        int rulesY = resetMatY - 3 - btnH;
        int maxMidY = rulesY - 4;
        List<String> roles = inspectedSample == null ? List.of() : ClientSampleStore.rolesOf(inspectedSample);
        int maxGlobalY = roles.isEmpty() ? maxMidY : maxMidY - rowStep;

        // Middle controls start cleanly below the 2-line sample header
        int curY = insY + (compact ? 25 : 34);
        var materials = state.materials();
        boolean showTools = true;
        inspectorToggleWidth = 0;
        if (previewLayout != null) {
            var palettes = savedPalettes();
            int stepperHeight = compact ? 14 : btnH;
            if (needsInspectorPages(maxGlobalY - curY, rowStep, stepperHeight, !palettes.isEmpty())) {
                showTools = showInspectorTools;
                inspectorToggleWidth = 58;
                var label = materialLabel(showTools ? "inspector_materials" : "inspector_tools");
                addRenderableWidget(Button.builder(label, button -> {
                    showInspectorTools = !showInspectorTools;
                    rebuildWidgets();
                }).bounds(insX + insW - pad - inspectorToggleWidth, insY + pad, inspectorToggleWidth, btnH).build());
            }
            if (inspectorToggleWidth == 0 || !showTools) {
                curY = addPreviewMaterialSteppers(materials, palettes, insX + pad, curY, btnW, stepperHeight);
            }
        }

        // Transform row 1: Rotate + Mirror
        if (showTools && curY + btnH <= maxGlobalY) {
            addRenderableWidget(Button.builder(
                    Component.literal(Component.translatable("screen.build_samples.rotate").getString()
                            + ":" + GhostPreviewState.rotationLabel(state.rotation())),
                    btn -> {
                        state.rotateClockwise();
                        rebuildWidgets();
                    }).bounds(insX + pad, curY, halfW, btnH).build());

            addRenderableWidget(Button.builder(
                    Component.literal(Component.translatable("screen.build_samples.mirror").getString()
                            + ":" + GhostPreviewState.mirrorLabel(state.mirror())),
                    btn -> {
                        state.cycleMirror();
                        rebuildWidgets();
                    }).bounds(insX + pad + halfW + 3, curY, halfW, btnH).build());
            curY += rowStep;
        }

        // Transform row 2: Grid Snap + Reset Transform
        if (showTools && curY + btnH + 2 <= maxGlobalY) {
            addRenderableWidget(Button.builder(
                    Component.literal(Component.translatable("screen.build_samples.snap").getString()
                            + ":" + state.gridSnap() + "x"),
                    btn -> {
                        state.cycleGridSnap();
                        rebuildWidgets();
                    }).bounds(insX + pad, curY, halfW, btnH).build());

            addRenderableWidget(Button.builder(
                    Component.translatable("screen.build_samples.reset_transform"),
                    btn -> {
                        state.resetTransform();
                        rebuildWidgets();
                    }).bounds(insX + pad + halfW + 3, curY, halfW, btnH).build());
            curY += rowStep + 2;
        }

        if (previewLayout == null) {
            if (curY + btnH <= maxGlobalY) {
                addMaterialSlot(materialLabel("theme"), Scope.THEME, materials.themePreset(), materials::setThemePreset,
                        insX + pad, curY, btnW, btnH);
                curY += rowStep;
            }

            int bulkRows = bulkMaterialRows(compact, maxGlobalY - curY, btnH, rowStep);
            if (bulkRows > 0) {
                boolean stacked = bulkRows == 2;
                int bulkW = stacked ? btnW : halfW;
                addMaterialSlot(materialLabel("wood"), Scope.WOOD, materials.woodTarget(), materials::setWoodTarget,
                        insX + pad, curY, bulkW, btnH);
                addMaterialSlot(materialLabel("stone"), Scope.STONE, materials.stoneTarget(), materials::setStoneTarget,
                        insX + pad + (stacked ? 0 : halfW + 3), curY + (stacked ? rowStep : 0), bulkW, btnH);
                curY += bulkRows * rowStep;
            }
        }

        // Weathering / Per-placement variation row
        if (showTools && curY + btnH <= maxGlobalY) {
            String weatherVal = weatheringLabel(materials.weatheringMode());
            addRenderableWidget(Button.builder(
                    Component.literal(Component.translatable("screen.build_samples.weathering").getString()
                            + ":" + weatherVal),
                    btn -> {
                        materials.cycleWeatheringMode();
                        state.invalidateCache();
                        rebuildWidgets();
                    }).bounds(insX + pad, curY, halfW, btnH).build());

            String seedLabel = materials.variationSeedMode() == VariationSeedMode.WORLD_COORDS
                    ? Component.translatable("seed_mode.build_samples.world_short").getString()
                    : "#" + materials.variationSeed();
            addRenderableWidget(Button.builder(
                    Component.literal(Component.translatable("screen.build_samples.variation_seed").getString()
                            + ":" + seedLabel),
                    btn -> {
                        if (materials.variationSeedMode() == VariationSeedMode.WORLD_COORDS) {
                            materials.setVariationSeedMode(VariationSeedMode.PER_PLACEMENT);
                        } else {
                            materials.advanceVariationSeed();
                        }
                        state.invalidateCache();
                        rebuildWidgets();
                    }).bounds(insX + pad + halfW + 3, curY, halfW, btnH).build());
            curY += rowStep;
        }

        int slotsAvailable = curY + btnH <= maxMidY ? 1 + (maxMidY - (curY + btnH)) / rowStep : 0;
        if (!roles.isEmpty() && slotsAvailable > 0) {
            var page = RolePickerPage.fit(roles.size(), slotsAvailable, rolePage);
            rolePage = page.index();
            int slotWidth = page.sharedRow() ? btnW - 21 : btnW;
            for (int i = page.from(); i < page.to(); i++) {
                String role = roles.get(i);
                boolean roof = "roof".equals(role);
                addMaterialSlot(Component.literal("@" + role), Scope.forRole(role), materials.roleTarget(role),
                        value -> {
                            if (roof) {
                                setRoofPickerValue(materials, value);
                            } else {
                                materials.setRoleTarget(role, value);
                            }
                        }, insX + pad, curY, slotWidth, btnH);
                curY += rowStep;
            }
            if (page.total() > 1) {
                var pageLabel = Component.translatable(BlockPickerOptions.LABEL + "roles", rolePage + 1, page.total());
                addRenderableWidget(Button.builder(page.sharedRow() ? Component.literal(">") : pageLabel, btn -> {
                    rolePage = (rolePage + 1) % page.total();
                    rebuildWidgets();
                }).tooltip(Tooltip.create(pageLabel)).bounds(
                        page.sharedRow() ? insX + pad + slotWidth + 3 : insX + pad,
                        page.sharedRow() ? curY - rowStep : curY, page.sharedRow() ? 18 : btnW, btnH).build());
            }
        }

        // Custom rule input box (pinned above Reset Materials)
        customRulesBox = new EditBox(font, insX + pad, rulesY, btnW, btnH,
                Component.translatable("screen.build_samples.custom_rules"));
        customRulesBox.setMaxLength(256);
        String hintText = Component.translatable("screen.build_samples.custom_rules_hint").getString();
        customRulesBox.setHint(Component.literal(truncate(hintText, Math.max(20, btnW - 10))));
        customRulesBox.setValue(materials.customRules());
        customRulesBox.setResponder(value -> {
            materials.setCustomRules(value);
            state.invalidateCache();
            previewSnapshot = null;
        });
        addRenderableWidget(customRulesBox);

        // Reset Materials button
        addRenderableWidget(Button.builder(
                Component.translatable("screen.build_samples.reset_materials"),
                btn -> {
                    materials.reset();
                    state.invalidateCache();
                    rebuildWidgets();
                }).tooltip(Tooltip.create(materialLabel("reset_materials_tooltip")))
                .bounds(insX + pad, resetMatY, btnW, btnH).build());

        // Start / Stop Ghost Preview action button
        if (state.isPreviewActive()) {
            addRenderableWidget(Button.builder(
                    Component.translatable("screen.build_samples.start_preview"),
                    btn -> startPreviewAndClose())
                    .bounds(insX + pad, actionY, halfW, actionH).build()).active = inspectedSample != null;
            addRenderableWidget(Button.builder(
                    Component.translatable("screen.build_samples.stop_preview"),
                    btn -> {
                        state.cancelPreview();
                        rebuildWidgets();
                    }).bounds(insX + pad + halfW + 3, actionY, halfW, actionH).build());
        } else {
            addRenderableWidget(Button.builder(
                    Component.translatable("screen.build_samples.start_preview"),
                    btn -> startPreviewAndClose())
                    .bounds(insX + pad, actionY, btnW, actionH).build()).active = inspectedSample != null;
        }
    }

    static boolean needsInspectorPages(int availableHeight, int toolRowStep, int stepperHeight, boolean hasPalettes) {
        int stepperRows = hasPalettes ? 5 : 4;
        return availableHeight < stepperRows * (stepperHeight + 2) + 3 * toolRowStep;
    }

    private List<MaterialPalette> savedPalettes() {
        if (savedPalettes == null) {
            try {
                savedPalettes = MaterialPaletteStore.defaultStore().list();
            } catch (IOException e) {
                LOGGER.warn("Could not read saved town palettes", e);
                savedPalettes = List.of();
            }
        }
        return savedPalettes;
    }

    private int addPreviewMaterialSteppers(MaterialOverrideConfig materials, List<MaterialPalette> palettes,
                                           int x, int y, int width, int height) {
        int step = height + 2;
        addMaterialStepper(materialLabel("theme"), Scope.THEME, MaterialPresets.themeNames(),
                materials.themePreset(), materials::setThemePreset, x, y, width, height);
        addMaterialStepper(materialLabel("wood"), Scope.WOOD, MaterialPresets.woodFamilies(),
                materials.woodTarget(), materials::setWoodTarget, x, y + step, width, height);
        addMaterialStepper(materialLabel("stone"), Scope.STONE, MaterialPresets.stoneFamilies(),
                materials.stoneTarget(), materials::setStoneTarget, x, y + step * 2, width, height);
        addRoofStepper(materials,
                x, y + step * 3, width, height);
        y += step * 4;

        if (!palettes.isEmpty()) {
            var slot = materialLabel("town_palette");
            var ids = palettes.stream().map(MaterialPalette::id).toList();
            String current = materials.activePaletteId();
            MaterialPalette palette = findSavedPalette(palettes, current);
            Component label = palette == null ? defaultMaterialLabel() : Component.literal(palette.displayName());
            addStepper(slot, label, () -> minecraft.gui.setScreen(new MaterialPaletteScreen(this)),
                    delta -> materials.applyPalette(findSavedPalette(palettes, stepOption(ids, current, delta))),
                    x, y, width, height);
            y += step;
        }
        return y;
    }

    private static MaterialPalette findSavedPalette(List<MaterialPalette> palettes, String id) {
        return palettes.stream().filter(palette -> palette.id().equals(id)).findFirst().orElse(null);
    }

    private void addMaterialStepper(Component slot, Scope scope, List<String> options, String current,
                                    Consumer<String> change, int x, int y, int width, int height) {
        addStepper(slot, materialValue(scope, current), () -> openMaterialPicker(slot, scope, current, change),
                delta -> change.accept(stepOption(options, current, delta)), x, y, width, height);
    }

    private void addRoofStepper(MaterialOverrideConfig materials, int x, int y, int width, int height) {
        var slot = materialLabel("roof");
        String family = materials.roofFamily();
        String override = materials.roofOverride();
        Component value = MaterialPresets.roofFamilyIcon(family).<Component>map(block -> block.getName())
                .orElseGet(() -> materialValue(Scope.ROOF, family));
        if (override != null) {
            value = value.copy().append(" / ").append(materialValue(Scope.ROOF, override));
        }
        addStepper(slot, value, () -> openMaterialPicker(slot, Scope.ROOF, override == null ? family : override,
                        chosen -> setRoofPickerValue(materials, chosen)),
                delta -> materials.setRoofFamily(stepOption(MaterialPresets.roofFamilies(), family, delta)),
                x, y, width, height);
    }

    private static void setRoofPickerValue(MaterialOverrideConfig materials, String value) {
        if (MaterialPresets.roofRoleToken("roof", value).isPresent()
                || (value == null && materials.roofOverride() == null)) {
            materials.setRoofFamily(value);
        } else {
            materials.setRoleTarget("roof", value);
        }
    }

    private static Component materialValue(Scope scope, String current) {
        var entry = BlockPickerOptions.selected(scope, current);
        return entry != null ? entry.label() : current == null ? defaultMaterialLabel()
                : Component.literal(prettyName(current));
    }

    private void addStepper(Component slot, Component value, Runnable openPicker, IntConsumer step,
                            int x, int y, int width, int height) {
        int arrowWidth = 16;
        int inset = arrowWidth + 2;
        int centerWidth = width - inset * 2;
        var label = slot.copy().append(": ").append(value);
        addRenderableWidget(Button.builder(Component.literal(truncate(label.getString(), centerWidth - 6)),
                button -> openPicker.run()).tooltip(Tooltip.create(label))
                .bounds(x + inset, y, centerWidth, height).build());
        addStepperArrow(slot, "<", "previous", () -> step.accept(-1), x, y, arrowWidth, height);
        addStepperArrow(slot, ">", "next", () -> step.accept(1), x + width - arrowWidth, y, arrowWidth, height);
    }

    private void addStepperArrow(Component slot, String arrow, String direction, Runnable step,
                                 int x, int y, int width, int height) {
        var action = Component.translatable("screen.build_samples.material_step_" + direction, slot);
        addRenderableWidget(Button.builder(Component.literal(arrow), button -> {
            step.run();
            GhostPreviewState.get().invalidateCache();
            rebuildWidgets();
        }).tooltip(Tooltip.create(action)).createNarration(narration -> action)
                .bounds(x, y, width, height).build());
    }

    static int bulkMaterialRows(boolean compact, int availableHeight, int buttonHeight, int rowStep) {
        if (availableHeight < buttonHeight) {
            return 0;
        }
        return !compact && availableHeight >= buttonHeight + rowStep ? 2 : 1;
    }

    record RolePickerPage(int index, int total, int from, int to, boolean sharedRow) {
        static RolePickerPage fit(int roleCount, int slots, int index) {
            boolean overflow = roleCount > slots;
            int perPage = overflow ? Math.max(1, slots - 1) : roleCount;
            int total = (roleCount + perPage - 1) / perPage;
            int page = Math.floorMod(index, total);
            int from = page * perPage;
            return new RolePickerPage(page, total, from, Math.min(roleCount, from + perPage),
                    overflow && slots == 1);
        }
    }

    record BrowseColumnLayout(int browseWidth, int inspectorX, int inspectorWidth) {
        static BrowseColumnLayout fit(int width, int margin, boolean compact) {
            int available = width - 2 * margin;
            int gap = compact ? 6 : 10;
            int inspectorWidth = Math.clamp(available * 7 / 25, 148, 200);
            int inspectorX = width - margin - inspectorWidth;
            return new BrowseColumnLayout(inspectorX - gap - margin, inspectorX, inspectorWidth);
        }
    }

    record BrowsePanelLayout(int gridHeight, int inspectorY, int selectionToolbarY) {
        static BrowsePanelLayout fit(int height, int margin, int startY, int gridY, int toolbarHeight,
                                     boolean compact) {
            int toolbarSpace = toolbarHeight + 4;
            int gridHeight = Math.max(64, height - gridY - margin - (compact ? toolbarSpace : 0));
            return compact ? new BrowsePanelLayout(gridHeight, startY, gridY + gridHeight + 4)
                    : new BrowsePanelLayout(gridHeight, startY + toolbarSpace, startY);
        }
    }

    record PreviewPanelLayout(ScreenRectangle panel, ScreenRectangle cards) {
        private static final int GAP = 5;
        private static final int HEADER = 13;
        private static final int CONTROLS = 18;

        static PreviewPanelLayout fit(int x, int y, int width, int height) {
            if (width >= 365) {
                int previewWidth = Math.clamp(width / 3, 140, 220);
                return new PreviewPanelLayout(new ScreenRectangle(x + width - previewWidth, y, previewWidth, height),
                        new ScreenRectangle(x, y, width - previewWidth - GAP, height));
            }
            int previewHeight = Math.min((height - GAP) * 3 / 5, Math.max(HEADER + CONTROLS + 8, height - GAP - 44));
            return new PreviewPanelLayout(new ScreenRectangle(x, y, width, previewHeight),
                    new ScreenRectangle(x, y + previewHeight + GAP, width, height - previewHeight - GAP));
        }

        ScreenRectangle viewport() {
            return new ScreenRectangle(panel.left() + 1, panel.top() + HEADER,
                    panel.width() - 2, panel.height() - HEADER - CONTROLS);
        }
    }

    private void addModelPreviewControls(ScreenRectangle panel) {
        int x = panel.left() + 2;
        int y = panel.bottom() - 17;
        int autoWidth = (panel.width() - 6) * 3 / 5;
        addRenderableWidget(Button.builder(autoRotateLabel(), button -> {
            previewAutoRotate = !previewAutoRotate;
            lastPreviewFrameNanos = 0;
            button.setMessage(autoRotateLabel());
        }).bounds(x, y, autoWidth, 15).build());
        addRenderableWidget(Button.builder(Component.translatable(PREVIEW_LABEL + "reset"),
                button -> previewCamera = SamplePreviewCamera.DEFAULT)
                .tooltip(Tooltip.create(Component.translatable(PREVIEW_LABEL + "reset_tooltip")))
                .bounds(x + autoWidth + 2, y, panel.width() - autoWidth - 6, 15).build());
    }

    private Component autoRotateLabel() {
        return Component.translatable(PREVIEW_LABEL + (previewAutoRotate ? "auto_on" : "auto_off"));
    }

    private void addSelectionToolbar(int x, int y, int toolbarW, int toolbarH) {
        var store = ClientSampleStore.get();
        int gap = 3;
        int buttonW = (toolbarW - 3 * gap) / 4;
        int step = buttonW + gap;
        boolean pinned = inspectedSample != null && store.isFavorite(inspectedSample.id());
        addRenderableWidget(Button.builder(Component.translatable(pinned
                ? "screen.build_samples.favorites.unpin" : "screen.build_samples.favorites.pin"), btn -> {
            store.toggleFavorite(inspectedSample.id());
            rebuildWidgets();
        }).bounds(x, y, buttonW, toolbarH).build()).active = inspectedSample != null;
        manageButton = addRenderableWidget(Button.builder(
                Component.translatable("screen.build_samples.library.manage"), btn ->
                        minecraft.gui.setScreen(new SampleLibraryScreen(this, inspectedSample.id())))
                .bounds(x + step, y, buttonW, toolbarH).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.build_samples.edit"), btn ->
                ClientNetworkHandler.editSample(inspectedSample.id()))
                .bounds(x + 2 * step, y, buttonW, toolbarH).build())
                .active = inspectedSample != null && ClientNetworkHandler.canEditSamples();
        addRenderableWidget(Button.builder(Component.translatable("screen.build_samples.batch.open"), btn ->
                minecraft.gui.setScreen(new BatchPlacementScreen(this, selectedCategory, searchQuery)))
                .bounds(x + 3 * step, y, toolbarW - 3 * step, toolbarH).build())
                .active = inspectedSample != null;
        updateManageButton();
    }

    private void initCaptureTab(int margin, int startY) {
        var state = GhostPreviewState.get();
        editingSampleId = state.editingSampleId();
        var category = editingSampleId == null ? captureCategory : ClientSampleStore.get().find(editingSampleId)
                .map(BuildingSample::category).orElse(captureCategory);
        int panelW = Math.min(360, width - margin * 2);
        int panelX = (width - panelW) / 2;
        var layout = CapturePanelLayout.fit(height - startY - margin);
        int buttonH = layout.buttonHeight();
        int cornerY = startY + layout.cornerY();

        int thirdW = (panelW - 24) / 3;
        addRenderableWidget(Button.builder(
                Component.translatable("screen.build_samples.capture.set_pos1"),
                btn -> {
                    if (minecraft != null && minecraft.player != null && minecraft.level != null) {
                        state.setCapturePos1(BuildSamplesClient.captureTarget(minecraft), minecraft.level.dimension());
                        captureError = "";
                        rebuildWidgets();
                    }
                }).bounds(panelX + 8, cornerY, thirdW, buttonH).build());

        addRenderableWidget(Button.builder(
                Component.translatable("screen.build_samples.capture.set_pos2"),
                btn -> {
                    if (minecraft != null && minecraft.player != null && minecraft.level != null) {
                        state.setCapturePos2(BuildSamplesClient.captureTarget(minecraft), minecraft.level.dimension());
                        captureError = "";
                        rebuildWidgets();
                    }
                }).bounds(panelX + 12 + thirdW, cornerY, thirdW, buttonH).build());

        addRenderableWidget(Button.builder(
                Component.translatable("screen.build_samples.capture.clear_pos"),
                btn -> {
                    state.clearCaptureBounds();
                    captureError = "";
                    rebuildWidgets();
                }).bounds(panelX + 16 + thirdW * 2, cornerY, thirdW, buttonH).build());

        int halfW = (panelW - 20) / 2;
        addCaptureNudgePair(panelX + 8, startY + layout.lookY(), halfW, buttonH,
                Component.translatable("screen.build_samples.capture.look_shrink"),
                Component.translatable("screen.build_samples.capture.look_expand"), null);

        int sixthW = (panelW - 36) / 6;
        int axisY = startY + layout.axisY();
        addCaptureNudgePair(panelX + 8, axisY, sixthW, buttonH,
                Component.literal("X -1"), Component.literal("X +1"), Direction.EAST);
        addCaptureNudgePair(panelX + 16 + sixthW * 2, axisY, sixthW, buttonH,
                Component.literal("Y -1"), Component.literal("Y +1"), Direction.UP);
        addCaptureNudgePair(panelX + 24 + sixthW * 4, axisY, sixthW, buttonH,
                Component.literal("Z -1"), Component.literal("Z +1"), Direction.SOUTH);

        int idW = layout.compact() ? halfW : panelW - 16;
        captureIdBox = new EditBox(font, panelX + 8, startY + layout.idY(), idW, buttonH,
                Component.translatable("screen.build_samples.capture.id"));
        captureIdBox.setMaxLength(128);
        captureIdBox.setValue(editingSampleId == null ? captureIdText : editingSampleId.toString());
        captureIdBox.setEditable(editingSampleId == null);
        captureIdBox.setResponder(val -> {
            captureIdText = val;
            captureError = "";
        });
        addRenderableWidget(captureIdBox);

        int categoryX = layout.compact() ? panelX + 12 + idW : panelX + 8;
        addRenderableWidget(Button.builder(
                Component.literal(Component.translatable("screen.build_samples.capture.category").getString()
                        + ": " + categoryLabel(category).getString()),
                btn -> {
                    Category[] values = Category.values();
                    captureCategory = values[(captureCategory.ordinal() + 1) % values.length];
                    rebuildWidgets();
                }).bounds(categoryX, startY + layout.categoryY(), panelX + panelW - 8 - categoryX, buttonH).build())
                .active = editingSampleId == null;

        addRenderableWidget(Button.builder(
                Component.translatable(editingSampleId == null
                        ? "screen.build_samples.capture.submit" : "screen.build_samples.capture.save_edit"),
                btn -> submitCapture())
                .bounds(panelX + 8, startY + layout.submitY(),
                        editingSampleId == null ? panelW - 16 : halfW, layout.submitHeight()).build());
        if (editingSampleId != null) {
            addRenderableWidget(Button.builder(Component.translatable("screen.build_samples.capture.cancel_edit"),
                    btn -> {
                        state.clearCaptureSelection();
                        switchTab(false);
                    }).bounds(panelX + 12 + halfW, startY + layout.submitY(),
                            panelW - 20 - halfW, layout.submitHeight()).build());
        }
    }

    record CapturePanelLayout(boolean compact, int panelHeight, int buttonHeight, int cornerY, int idLabelY,
                              int idY, int categoryY, int submitY, int submitHeight, int errorY) {
        static CapturePanelLayout fit(int availableHeight) {
            if (availableHeight >= 196) {
                return new CapturePanelLayout(false, 196, 18, 38, 100, 111, 133, 155, 22, 181);
            }
            int buttonHeight = Math.clamp((availableHeight - 58) / 5, 12, 16);
            int cornerY = 26;
            int idLabelY = cornerY + 3 * buttonHeight + 6;
            int idY = idLabelY + 11;
            int submitY = idY + buttonHeight + 2;
            int errorY = submitY + buttonHeight + 2;
            return new CapturePanelLayout(true, errorY + 11, buttonHeight, cornerY, idLabelY,
                    idY, idY, submitY, buttonHeight, errorY);
        }

        int lookY() {
            return cornerY + buttonHeight + 2;
        }

        int axisY() {
            return lookY() + buttonHeight + 2;
        }
    }

    private void addCaptureNudgePair(int x, int y, int buttonW, int buttonH,
                                     Component shrink, Component expand, Direction face) {
        boolean active = GhostPreviewState.get().captureSelection() != null;
        addRenderableWidget(Button.builder(shrink, btn -> nudgeCapture(face, false))
                .bounds(x, y, buttonW, buttonH).build()).active = active;
        addRenderableWidget(Button.builder(expand, btn -> nudgeCapture(face, true))
                .bounds(x + buttonW + 4, y, buttonW, buttonH).build()).active = active;
    }

    private void nudgeCapture(Direction face, boolean expand) {
        if (minecraft != null && minecraft.player != null && minecraft.level != null) {
            var state = GhostPreviewState.get();
            state.ensureCaptureDimension(minecraft.level.dimension());
            state.nudgeCaptureSelection(face == null ? BuildSamplesClient.captureFacing(minecraft) : face, expand);
            captureError = "";
        }
    }

    private void cycleCategory(int delta) {
        int idx = ALL_CATEGORIES.indexOf(selectedCategory);
        if (idx < 0) {
            idx = 0;
        }
        int next = Math.floorMod(idx + delta, ALL_CATEGORIES.size());
        selectedCategory = ALL_CATEGORIES.get(next);
        scrollOffset = 0;
    }

    private void switchTab(boolean toCapture) {
        captureTab = toCapture;
        previewDragging = false;
        lastPreviewFrameNanos = 0;
        captureError = "";
        rebuildWidgets();
    }

    private void startPreviewAndClose() {
        var state = GhostPreviewState.get();
        if (state.selectedSample() != null) {
            pendingSampleId = null;
            state.startSingle();
            onClose();
        }
    }

    private void submitCapture() {
        var state = GhostPreviewState.get();
        if (minecraft != null && minecraft.level != null) {
            state.ensureCaptureDimension(minecraft.level.dimension());
        }
        var selection = state.captureSelection();
        if (selection == null) {
            captureError = Component.translatable("screen.build_samples.capture.err_pos").getString();
            return;
        }
        if (editingSampleId != null) {
            if (editingSampleId.equals(state.editingSampleId())) {
                ClientSampleStore.get().showClientNotice(true, "");
                captureError = "";
                ClientNetworkHandler.saveSampleEdit(editingSampleId, selection);
            }
            return;
        }
        String rawId = captureIdText == null ? "" : captureIdText.strip().toLowerCase(Locale.ROOT);
        if (rawId.isEmpty()) {
            captureError = Component.translatable("screen.build_samples.capture.err_id").getString();
            return;
        }
        String normalized = rawId.contains(":") ? rawId : "custom:" + rawId;
        Identifier id = Identifier.tryParse(normalized);
        if (id == null || id.getPath().isEmpty()) {
            captureError = Component.translatable("screen.build_samples.capture.err_id").getString();
            return;
        }
        ClientNetworkHandler.sendCapture(id, captureCategory, selection.pos1(), selection.pos2());
        captureTab = false;
        rebuildWidgets();
    }

    @Override
    public void tick() {
        finishSampleSync();
        if (captureTab) {
            if (editingSampleId != null && GhostPreviewState.get().editingSampleId() == null) {
                switchTab(false);
            }
        } else {
            var selected = GhostPreviewState.get().selectedSample();
            if (inspectedSample != selected) {
                rebuildWidgets();
            }
            updateManageButton();
        }
    }

    private void updateManageButton() {
        manageButton.active = inspectedSample != null && ClientNetworkHandler.canManageSamples()
                && ClientSampleStore.get().isCustom(inspectedSample.id());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0xCC0B111C);
        graphics.fill(0, 0, width, topBarBottom, 0xEE111A2B);
        graphics.horizontalLine(0, width, topBarBottom, 0xFF28374E);

        if (captureTab) {
            renderCapturePanel(graphics);
        } else {
            renderBrowsePanels(graphics, mouseX, mouseY);
        }

        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    private void renderBrowsePanels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        var state = GhostPreviewState.get();
        var store = ClientSampleStore.get();
        var filtered = store.filter(selectedCategory, searchQuery, favoritesOnly);

        renderModelPreview(graphics, state);

        // Left sample grid backdrop
        graphics.fill(gridX, gridY, gridX + gridW, gridY + gridH, 0xAA0E1624);
        graphics.outline(gridX, gridY, gridW, gridH, 0xFF233248);

        int cardW = (gridW - (gridCols + 1) * CARD_GAP) / gridCols;
        int visibleOffset = clampScrollOffset(scrollOffset, filtered.size(), gridCols, gridH);
        if (!awaitingSampleSync) {
            scrollOffset = visibleOffset;
        }

        graphics.enableScissor(gridX + 1, gridY + 1, gridX + gridW - 1, gridY + gridH - 1);
        if (filtered.isEmpty()) {
            graphics.centeredText(font, Component.translatable("screen.build_samples.no_matches"),
                    gridX + gridW / 2, gridY + 24, 0xFF94A3B8);
        } else {
            for (int i = 0; i < filtered.size(); i++) {
                BuildingSample sample = filtered.get(i);
                int row = i / gridCols;
                int col = i % gridCols;
                int cx = gridX + CARD_GAP + col * (cardW + CARD_GAP);
                int cy = gridY + CARD_GAP + row * (CARD_HEIGHT + CARD_GAP) - visibleOffset;
                if (cy + CARD_HEIGHT < gridY || cy > gridY + gridH) {
                    continue;
                }
                boolean selected = state.selectedSample() != null && state.selectedSample().id().equals(sample.id());
                boolean hovered = mouseX >= cx && mouseX < cx + cardW && mouseY >= cy && mouseY < cy + CARD_HEIGHT
                        && mouseY >= gridY && mouseY <= gridY + gridH;
                int bg = selected ? 0xDD17304A : (hovered ? 0xCC182538 : 0xBB111B2B);
                int border = selected ? 0xFF38D9FF : (hovered ? 0xFF476285 : 0xFF223146);

                graphics.fill(cx, cy, cx + cardW, cy + CARD_HEIGHT, bg);
                graphics.outline(cx, cy, cardW, CARD_HEIGHT, border);

                graphics.item(ClientSampleStore.iconFor(sample), cx + 5, cy + 12);

                String name = truncate((store.isFavorite(sample.id()) ? "★ " : "")
                        + prettyName(sample.id().getPath()), cardW - 28);
                var dims = ClientSampleStore.dimensionsOf(sample);
                String meta = categoryLabel(sample.category()).getString() + " | " + dims.label()
                        + " (" + sample.cells().size() + ")";
                graphics.text(font, name, cx + 25, cy + 7, selected ? 0xFF7CE8FF : 0xFFF1F5F9, true);
                graphics.text(font, truncate(meta, cardW - 28), cx + 25, cy + 19, 0xFF94A3B8, false);
                graphics.text(font, truncate(sample.id().getNamespace(), cardW - 28), cx + 25, cy + 29, 0xFF64748B, false);
            }
        }
        graphics.disableScissor();

        // Right inspector panel backdrop & header
        graphics.fill(insX, insY, insX + insW, insY + insH, 0xCC101929);
        graphics.outline(insX, insY, insW, insH, 0xFF28374E);

        boolean compact = width < 460 || height < 290;
        BuildingSample selected = state.selectedSample();
        if (selected != null) {
            var dims = ClientSampleStore.dimensionsOf(selected);
            int headerWidth = insW - 12 - inspectorToggleWidth;
            graphics.text(font, truncate(prettyName(selected.id().getPath()), headerWidth),
                    insX + 6, insY + 4, 0xFF7CE8FF, true);
            String info = categoryLabel(selected.category()).getString() + " | " + dims.label()
                    + " | " + selected.cells().size() + " blk";
            graphics.text(font, truncate(info, headerWidth),
                    insX + 6, insY + 14, 0xFFCBD5E1, false);
            if (!compact) {
                graphics.text(font, truncate(selected.id().toString(), insW - 12),
                        insX + 6, insY + 24, 0xFF94A3B8, false);
            }
        } else {
            graphics.text(font, Component.translatable("screen.build_samples.select_prompt"),
                    insX + 6, insY + 8, 0xFF94A3B8, false);
        }
    }

    private void renderModelPreview(GuiGraphicsExtractor graphics, GhostPreviewState state) {
        if (previewLayout == null) {
            return;
        }
        var panel = previewLayout.panel();
        var viewport = previewLayout.viewport();
        graphics.fill(panel.left(), panel.top(), panel.right(), panel.bottom(), 0xFF101929);
        graphics.outline(panel.left(), panel.top(), panel.width(), panel.height(), 0xFF28374E);
        graphics.fillGradient(viewport.left(), viewport.top(), viewport.right(), viewport.bottom(),
                0xFF24344B, 0xFF131D2D);
        String hint = Component.translatable(PREVIEW_LABEL + "hint").getString();
        graphics.text(font, truncate(hint, panel.width() - 10), panel.left() + 5, panel.top() + 3, 0xFFCBD5E1, false);

        long now = System.nanoTime();
        if (previewAutoRotate && !previewDragging && lastPreviewFrameNanos != 0) {
            previewCamera = previewCamera.advance(Math.min(0.1, (now - lastPreviewFrameNanos) * 1e-9));
        }
        lastPreviewFrameNanos = now;
        if (viewport.height() <= 0) {
            return;
        }
        if (previewSnapshot == null) {
            previewSnapshot = SamplePreviewGeometry.resolve(inspectedSample, BlockPos.ZERO, state.transform(),
                    state.materials().buildRuleTokens(inspectedSample),
                    minecraft.level == null ? null : minecraft.level.registryAccess());
        }
        SamplePreviewRenderer.extract(graphics, viewport, previewSnapshot, previewCamera);
    }

    private void renderCapturePanel(GuiGraphicsExtractor graphics) {
        var state = GhostPreviewState.get();
        int panelW = Math.min(360, width - margin * 2);
        int panelX = (width - panelW) / 2;
        int panelY = topBarBottom + 4;
        var layout = CapturePanelLayout.fit(height - panelY - margin);
        int panelH = layout.panelHeight();

        graphics.fill(panelX, panelY, panelX + panelW, panelY + panelH, 0xCC101929);
        graphics.outline(panelX, panelY, panelW, panelH, 0xFF4ADE80);

        graphics.text(font, Component.translatable("screen.build_samples.capture.header"),
                panelX + 8, panelY + (layout.compact() ? 4 : 8), 0xFF86EFAC, true);

        BlockPos p1 = state.capturePos1();
        BlockPos p2 = state.capturePos2();
        var selection = state.captureSelection();
        String posText;
        if (selection != null) {
            posText = selection.dimensions() + " (" + selection.volume() + ")  |  "
                    + p1.toShortString() + " -> " + p2.toShortString();
        } else if (p1 == null && p2 == null) {
            posText = Component.translatable("screen.build_samples.capture.hint_hotkey",
                    BuildSamplesClient.capturePositionKey()).getString();
        } else if (p1 != null) {
            posText = "Pos1: " + p1.toShortString() + "  |  Pos2: (not set)";
        } else {
            posText = "Pos1: (not set)  |  Pos2: " + p2.toShortString();
        }
        graphics.text(font, truncate(posText, panelW - 16), panelX + 8, panelY + (layout.compact() ? 15 : 22),
                0xFFE2E8F0, false);

        graphics.text(font, Component.translatable("screen.build_samples.capture.id_label"),
                panelX + 8, panelY + layout.idLabelY(), 0xFFCBD5E1, false);

        String error = captureError;
        if (error.isEmpty() && editingSampleId != null) {
            error = ClientSampleStore.get().activeFeedback().filter(feedback -> !feedback.success())
                    .map(ClientSampleStore.Feedback::message).orElse("");
        }
        if (!error.isEmpty()) {
            graphics.text(font, truncate(error, panelW - 16), panelX + 8, panelY + layout.errorY(),
                    0xFFF87171, true);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && isOverModelPreview(event.x(), event.y())) {
            setFocused(null);
            lastClickedId = null;
            previewDragging = true;
            return true;
        }
        if (!captureTab && event.button() == InputConstants.MOUSE_BUTTON_LEFT
                && event.x() >= gridX && event.x() < gridX + gridW
                && event.y() >= gridY && event.y() < gridY + gridH) {
            var filtered = ClientSampleStore.get().filter(selectedCategory, searchQuery, favoritesOnly);
            int visibleOffset = clampScrollOffset(scrollOffset, filtered.size(), gridCols, gridH);
            int cardW = (gridW - (gridCols + 1) * CARD_GAP) / gridCols;
            for (int i = 0; i < filtered.size(); i++) {
                int row = i / gridCols;
                int col = i % gridCols;
                int cx = gridX + CARD_GAP + col * (cardW + CARD_GAP);
                int cy = gridY + CARD_GAP + row * (CARD_HEIGHT + CARD_GAP) - visibleOffset;
                if (event.x() >= cx && event.x() < cx + cardW && event.y() >= cy && event.y() < cy + CARD_HEIGHT) {
                    BuildingSample clicked = filtered.get(i);
                    long now = System.currentTimeMillis();
                    boolean isDouble = clicked.id().equals(lastClickedId) && (now - lastCardClickMs) < 350L;
                    lastClickedId = clicked.id();
                    lastCardClickMs = now;
                    rolePage = 0;
                    pendingSampleId = null;
                    GhostPreviewState.get().selectSample(clicked, isDouble);
                    if (isDouble) {
                        onClose();
                    } else {
                        rebuildWidgets();
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (previewDragging && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            previewCamera = previewCamera.drag(dx, dy);
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (previewDragging && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            previewDragging = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    private boolean isOverModelPreview(double mouseX, double mouseY) {
        if (captureTab || previewLayout == null) {
            return false;
        }
        var viewport = previewLayout.viewport();
        return mouseX >= viewport.left() && mouseX < viewport.right()
                && mouseY >= viewport.top() && mouseY < viewport.bottom();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (isOverModelPreview(mouseX, mouseY)) {
            previewCamera = previewCamera.scroll(scrollY);
            return true;
        }
        if (!captureTab && mouseX >= gridX && mouseX < gridX + gridW
                && mouseY >= gridY && mouseY < gridY + gridH) {
            var filtered = ClientSampleStore.get().filter(selectedCategory, searchQuery, favoritesOnly);
            int visibleOffset = clampScrollOffset(scrollOffset, filtered.size(), gridCols, gridH);
            scrollOffset = clampScrollOffset((long) visibleOffset - (int) (scrollY * 24),
                    filtered.size(), gridCols, gridH);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    static int clampScrollOffset(long offset, int sampleCount, int columns, int viewportHeight) {
        int rows = (sampleCount + columns - 1) / columns;
        int contentHeight = rows * (CARD_HEIGHT + CARD_GAP) + CARD_GAP;
        return Math.clamp(offset, 0, Math.max(0, contentHeight - viewportHeight));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private String truncate(String text, int maxWidth) {
        if (font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int limit = Math.max(0, maxWidth - font.width(ellipsis));
        return font.plainSubstrByWidth(text, limit) + ellipsis;
    }

    static Component categoryLabel(Category cat) {
        return cat == null
                ? Component.translatable("category.build_samples.all")
                : Component.translatable("category.build_samples." + cat.getSerializedName());
    }

    static String themeLabel(String themeName) {
        String key = "theme.build_samples." + themeName;
        String translated = Component.translatable(key).getString();
        return translated.equals(key) ? prettyName(themeName.replaceFirst("^theme_", "")) : translated;
    }

    static String weatheringLabel(WeatheringMode mode) {
        String key = "weathering.build_samples." + mode.serializedName();
        String translated = Component.translatable(key).getString();
        return translated.equals(key) ? prettyName(mode.serializedName()) : translated;
    }

    static String cycleOption(List<String> options, String current) {
        if (options.isEmpty()) {
            return null;
        }
        if (current == null) {
            return options.getFirst();
        }
        int idx = options.indexOf(current);
        if (idx < 0 || idx + 1 >= options.size()) {
            return null;
        }
        return options.get(idx + 1);
    }

    static String stepOption(List<String> options, String current, int delta) {
        int index = current == null ? -1 : options.indexOf(current);
        int next = Math.floorMod(index + 1 + delta, options.size() + 1);
        return next == 0 ? null : options.get(next - 1);
    }

    private static Component materialLabel(String name) {
        return Component.translatable("screen.build_samples." + name);
    }

    private static Component defaultMaterialLabel() {
        return Component.translatable(BlockPickerOptions.LABEL + "default");
    }

    private void openMaterialPicker(Component slot, Scope scope, String current, Consumer<String> change) {
        minecraft.gui.setScreen(new BlockIconPickerScreen(this, slot, scope, current, chosen -> {
            change.accept(chosen);
            GhostPreviewState.get().invalidateCache();
        }));
    }

    private void addMaterialSlot(Component slot, Scope scope, String current, Consumer<String> change,
                                 int x, int y, int width, int height) {
        var entry = BlockPickerOptions.selected(scope, current);
        Component value = entry != null ? entry.label() : current == null
                ? defaultMaterialLabel() : Component.literal(prettyName(current));
        Component message = slot.copy().append(": ").append(value);
        ItemStack icon = entry == null ? ItemStack.EMPTY : new ItemStack(entry.item());
        var button = new MaterialSlotButton(x, y, width, height, message, slot, icon,
                ignored -> openMaterialPicker(slot, scope, current, change));
        button.setTooltip(Tooltip.create(message));
        addRenderableWidget(button);
    }

    private final class MaterialSlotButton extends Button {
        private final Component slot;
        private final ItemStack icon;

        MaterialSlotButton(int x, int y, int width, int height, Component message, Component slot,
                           ItemStack icon, OnPress onPress) {
            super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
            this.slot = slot;
            this.icon = icon;
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
            extractDefaultSprite(graphics);
            int iconSpace = icon.isEmpty() ? 0 : 20;
            int labelWidth = getWidth() - iconSpace - 6;
            String label = getMessage().getString();
            if (iconSpace > 0) {
                graphics.item(icon, getX() + 3, getY() + (getHeight() - 16) / 2);
                if (font.width(label) > labelWidth) {
                    label = slot.getString();
                }
            }
            graphics.centeredText(font, truncate(label, labelWidth),
                    getX() + (getWidth() + iconSpace) / 2, getY() + (getHeight() - 8) / 2, 0xFFFFFFFF);
        }
    }

    static String prettyName(String raw) {
        String[] parts = raw.replace(':', ' ').split("_");
        var sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return sb.toString();
    }

    private static List<Category> buildCategoryOptions() {
        var list = new ArrayList<Category>(Category.values().length + 1);
        list.add(null);
        list.addAll(List.of(Category.values()));
        return Collections.unmodifiableList(list);
    }
}

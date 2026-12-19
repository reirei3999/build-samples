package dev.buildsamples.client.ui;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.client.ClientNetworkHandler;
import dev.buildsamples.client.ClientSampleStore;
import dev.buildsamples.client.GhostPreviewState;
import dev.buildsamples.swap.MaterialPresets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class SampleBrowserScreen extends Screen {
    private static final int CARD_HEIGHT = 42;
    private static final int CARD_GAP = 6;
    private static final List<String> ROLE_FAMILY_OPTIONS = buildRoleFamilyOptions();

    private boolean captureTab;
    private Category selectedCategory;
    private String searchQuery = "";
    private int scrollOffset;
    private long lastCardClickMs;
    private Identifier lastClickedId;

    private String captureIdText = "sao:custom_sample";
    private Category captureCategory = Category.WALL;
    private String captureError = "";

    private EditBox searchBox;
    private EditBox customRulesBox;
    private EditBox captureIdBox;

    // Layout bounds for sample grid click/scroll handling
    private int gridX;
    private int gridY;
    private int gridW;
    private int gridH;
    private int gridCols = 2;

    public SampleBrowserScreen(boolean captureTab) {
        super(Component.translatable("screen.build_samples.title"));
        this.captureTab = captureTab;
    }

    @Override
    protected void init() {
        super.init();
        var state = GhostPreviewState.get();
        var store = ClientSampleStore.get();
        if (state.selectedSample() == null && !store.all().isEmpty()) {
            state.selectSample(store.all().getFirst(), false);
        }

        int margin = 14;
        int topY = 12;

        // Top navigation bar
        addRenderableWidget(Button.builder(
                Component.translatable("screen.build_samples.tab.browse"),
                btn -> switchTab(false))
                .bounds(margin, topY, 110, 20)
                .build()).active = captureTab;

        addRenderableWidget(Button.builder(
                Component.translatable("screen.build_samples.tab.capture"),
                btn -> switchTab(true))
                .bounds(margin + 114, topY, 110, 20)
                .build()).active = !captureTab;

        int rightX = width - margin;
        addRenderableWidget(Button.builder(
                Component.translatable("screen.build_samples.close"),
                btn -> onClose())
                .bounds(rightX - 54, topY, 54, 20)
                .build());

        addRenderableWidget(Button.builder(
                Component.literal(Component.translatable("screen.build_samples.redo").getString()
                        + " (" + store.redoCount() + ")"),
                btn -> {
                    ClientNetworkHandler.sendHistory(true);
                    rebuildWidgets();
                })
                .bounds(rightX - 134, topY, 76, 20)
                .build());

        addRenderableWidget(Button.builder(
                Component.literal(Component.translatable("screen.build_samples.undo").getString()
                        + " (" + store.undoCount() + ")"),
                btn -> {
                    ClientNetworkHandler.sendHistory(false);
                    rebuildWidgets();
                })
                .bounds(rightX - 214, topY, 76, 20)
                .build());

        if (captureTab) {
            initCaptureTab(margin, topY + 32);
        } else {
            initBrowseTab(margin, topY + 30);
        }
    }

    private void initBrowseTab(int margin, int startY) {
        var state = GhostPreviewState.get();
        int totalW = width - margin * 2;
        int inspectorW = Math.min(230, Math.max(185, totalW / 3));
        int leftW = totalW - inspectorW - 10;

        // Category tabs + search
        int catY = startY;
        Category[] categories = {null, Category.WALL, Category.WINDOW, Category.ROOF, Category.FLOOR, Category.OTHER};
        int tabW = Math.min(56, Math.max(38, (leftW - 10) / categories.length - 2));
        int curX = margin;
        for (Category cat : categories) {
            Component label = cat == null
                    ? Component.translatable("category.build_samples.all")
                    : Component.translatable("category.build_samples." + cat.getSerializedName());
            Button tabBtn = addRenderableWidget(Button.builder(label, btn -> {
                selectedCategory = cat;
                scrollOffset = 0;
                rebuildWidgets();
            }).bounds(curX, catY, tabW, 18).build());
            tabBtn.active = (selectedCategory != cat);
            curX += tabW + 2;
        }

        searchBox = new EditBox(font, margin, catY + 22, leftW, 18,
                Component.translatable("screen.build_samples.search"));
        searchBox.setHint(Component.translatable("screen.build_samples.search_hint"));
        searchBox.setValue(searchQuery);
        searchBox.setResponder(value -> {
            searchQuery = value;
            scrollOffset = 0;
        });
        addRenderableWidget(searchBox);

        gridX = margin;
        gridY = catY + 46;
        gridW = leftW;
        gridH = Math.max(80, height - gridY - 14);
        gridCols = leftW >= 360 ? 3 : (leftW >= 210 ? 2 : 1);

        // Right inspector panel
        int insX = margin + leftW + 10;
        int insY = startY + 42;
        int btnW = inspectorW - 12;
        int halfW = (btnW - 4) / 2;

        // Transform buttons
        addRenderableWidget(Button.builder(
                Component.literal(Component.translatable("screen.build_samples.rotate").getString()
                        + ": " + GhostPreviewState.rotationLabel(state.rotation())),
                btn -> {
                    state.rotateClockwise();
                    rebuildWidgets();
                }).bounds(insX + 6, insY, halfW, 18).build());

        addRenderableWidget(Button.builder(
                Component.literal(Component.translatable("screen.build_samples.mirror").getString()
                        + ": " + GhostPreviewState.mirrorLabel(state.mirror())),
                btn -> {
                    state.cycleMirror();
                    rebuildWidgets();
                }).bounds(insX + 6 + halfW + 4, insY, halfW, 18).build());
        insY += 22;

        addRenderableWidget(Button.builder(
                Component.literal(Component.translatable("screen.build_samples.snap").getString()
                        + ": " + state.gridSnap() + "x"),
                btn -> {
                    state.cycleGridSnap();
                    rebuildWidgets();
                }).bounds(insX + 6, insY, halfW, 18).build());

        addRenderableWidget(Button.builder(
                Component.translatable("screen.build_samples.reset_transform"),
                btn -> {
                    state.resetTransform();
                    rebuildWidgets();
                }).bounds(insX + 6 + halfW + 4, insY, halfW, 18).build());
        insY += 28;

        // Global Wood & Stone material pickers
        var materials = state.materials();
        String woodLabel = materials.woodTarget() == null ? "Default" : prettyName(materials.woodTarget());
        addRenderableWidget(Button.builder(
                Component.literal(Component.translatable("screen.build_samples.wood").getString() + ": " + woodLabel),
                btn -> {
                    materials.setWoodTarget(cycleOption(MaterialPresets.woodFamilies(), materials.woodTarget()));
                    state.invalidateCache();
                    rebuildWidgets();
                }).bounds(insX + 6, insY, btnW, 18).build());
        insY += 21;

        String stoneLabel = materials.stoneTarget() == null ? "Default" : prettyName(materials.stoneTarget());
        addRenderableWidget(Button.builder(
                Component.literal(Component.translatable("screen.build_samples.stone").getString() + ": " + stoneLabel),
                btn -> {
                    materials.setStoneTarget(cycleOption(MaterialPresets.stoneFamilies(), materials.stoneTarget()));
                    state.invalidateCache();
                    rebuildWidgets();
                }).bounds(insX + 6, insY, btnW, 18).build());
        insY += 24;

        // Role-specific independent material pickers (@roof, @wall, @floor, @window, etc.)
        BuildingSample selected = state.selectedSample();
        if (selected != null) {
            List<String> roles = ClientSampleStore.rolesOf(selected);
            int maxRoles = Math.min(roles.size(), 3);
            for (int i = 0; i < maxRoles; i++) {
                String role = roles.get(i);
                String current = materials.roleTarget(role);
                String roleVal = current == null ? "Default" : prettyName(current);
                addRenderableWidget(Button.builder(
                        Component.literal("@" + role + ": " + roleVal),
                        btn -> {
                            materials.setRoleTarget(role, cycleOption(ROLE_FAMILY_OPTIONS, current));
                            state.invalidateCache();
                            rebuildWidgets();
                        }).bounds(insX + 6, insY, btnW, 18).build());
                insY += 21;
            }
        }

        // Custom rule input box
        int rulesY = Math.min(insY + 4, height - 88);
        customRulesBox = new EditBox(font, insX + 6, rulesY, btnW, 18,
                Component.translatable("screen.build_samples.custom_rules"));
        customRulesBox.setMaxLength(256);
        customRulesBox.setHint(Component.translatable("screen.build_samples.custom_rules_hint"));
        customRulesBox.setValue(materials.customRules());
        customRulesBox.setResponder(value -> {
            materials.setCustomRules(value);
            state.invalidateCache();
        });
        addRenderableWidget(customRulesBox);

        // Reset materials + Start Ghost Preview buttons pinned near bottom of inspector
        int bottomY = height - 62;
        addRenderableWidget(Button.builder(
                Component.translatable("screen.build_samples.reset_materials"),
                btn -> {
                    materials.reset();
                    state.invalidateCache();
                    rebuildWidgets();
                }).bounds(insX + 6, bottomY, btnW, 18).build());

        int actionY = height - 38;
        if (state.isPreviewActive()) {
            addRenderableWidget(Button.builder(
                    Component.translatable("screen.build_samples.start_preview"),
                    btn -> startPreviewAndClose())
                    .bounds(insX + 6, actionY, halfW, 22).build()).active = selected != null;
            addRenderableWidget(Button.builder(
                    Component.translatable("screen.build_samples.stop_preview"),
                    btn -> {
                        state.cancelPreview();
                        rebuildWidgets();
                    }).bounds(insX + 6 + halfW + 4, actionY, halfW, 22).build());
        } else {
            addRenderableWidget(Button.builder(
                    Component.translatable("screen.build_samples.start_preview"),
                    btn -> startPreviewAndClose())
                    .bounds(insX + 6, actionY, btnW, 22).build()).active = selected != null;
        }
    }

    private void initCaptureTab(int margin, int startY) {
        var state = GhostPreviewState.get();
        int panelW = Math.min(360, width - margin * 2);
        int panelX = (width - panelW) / 2;
        int y = startY + 18;

        int thirdW = (panelW - 24) / 3;
        addRenderableWidget(Button.builder(
                Component.translatable("screen.build_samples.capture.set_pos1"),
                btn -> {
                    if (minecraft != null && minecraft.player != null) {
                        state.setCapturePos1(minecraft.player.blockPosition());
                        captureError = "";
                        rebuildWidgets();
                    }
                }).bounds(panelX + 8, y + 36, thirdW, 20).build());

        addRenderableWidget(Button.builder(
                Component.translatable("screen.build_samples.capture.set_pos2"),
                btn -> {
                    if (minecraft != null && minecraft.player != null) {
                        state.setCapturePos2(minecraft.player.blockPosition());
                        captureError = "";
                        rebuildWidgets();
                    }
                }).bounds(panelX + 12 + thirdW, y + 36, thirdW, 20).build());

        addRenderableWidget(Button.builder(
                Component.translatable("screen.build_samples.capture.clear_pos"),
                btn -> {
                    state.clearCaptureSelection();
                    captureError = "";
                    rebuildWidgets();
                }).bounds(panelX + 16 + thirdW * 2, y + 36, thirdW, 20).build());

        captureIdBox = new EditBox(font, panelX + 8, y + 84, panelW - 16, 20,
                Component.translatable("screen.build_samples.capture.id"));
        captureIdBox.setMaxLength(128);
        captureIdBox.setValue(captureIdText);
        captureIdBox.setResponder(val -> {
            captureIdText = val;
            captureError = "";
        });
        addRenderableWidget(captureIdBox);

        addRenderableWidget(Button.builder(
                Component.literal(Component.translatable("screen.build_samples.capture.category").getString()
                        + ": " + Component.translatable("category.build_samples." + captureCategory.getSerializedName()).getString()),
                btn -> {
                    Category[] values = Category.values();
                    captureCategory = values[(captureCategory.ordinal() + 1) % values.length];
                    rebuildWidgets();
                }).bounds(panelX + 8, y + 114, panelW - 16, 20).build());

        addRenderableWidget(Button.builder(
                Component.translatable("screen.build_samples.capture.submit"),
                btn -> submitCapture())
                .bounds(panelX + 8, y + 146, panelW - 16, 24).build());
    }

    private void switchTab(boolean toCapture) {
        captureTab = toCapture;
        captureError = "";
        rebuildWidgets();
    }

    private void startPreviewAndClose() {
        var state = GhostPreviewState.get();
        if (state.selectedSample() != null) {
            state.setPreviewActive(true);
            onClose();
        }
    }

    private void submitCapture() {
        var state = GhostPreviewState.get();
        BlockPos p1 = state.capturePos1();
        BlockPos p2 = state.capturePos2();
        if (p1 == null || p2 == null) {
            captureError = Component.translatable("screen.build_samples.capture.err_pos").getString();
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
        ClientNetworkHandler.sendCapture(id, captureCategory, p1, p2);
        captureTab = false;
        rebuildWidgets();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0xCC0B111C);
        graphics.fill(0, 0, width, 38, 0xEE111A2B);
        graphics.horizontalLine(0, width, 38, 0xFF28374E);

        if (captureTab) {
            renderCapturePanel(graphics);
        } else {
            renderBrowsePanels(graphics, mouseX, mouseY);
        }

        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    private void renderBrowsePanels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        var state = GhostPreviewState.get();
        var filtered = ClientSampleStore.get().filter(selectedCategory, searchQuery);

        // Left sample grid backdrop
        graphics.fill(gridX, gridY, gridX + gridW, gridY + gridH, 0xAA0E1624);
        graphics.outline(gridX, gridY, gridW, gridH, 0xFF233248);

        int cardW = (gridW - (gridCols + 1) * CARD_GAP) / gridCols;
        int totalRows = (filtered.size() + gridCols - 1) / gridCols;
        int contentH = totalRows * (CARD_HEIGHT + CARD_GAP) + CARD_GAP;
        int maxScroll = Math.max(0, contentH - gridH);
        scrollOffset = Math.max(0, Math.min(scrollOffset, maxScroll));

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
                int cy = gridY + CARD_GAP + row * (CARD_HEIGHT + CARD_GAP) - scrollOffset;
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

                graphics.item(ClientSampleStore.iconFor(sample), cx + 6, cy + 13);

                String name = truncate(prettyName(sample.id().getPath()), cardW - 30);
                var dims = ClientSampleStore.dimensionsOf(sample);
                String meta = sample.category().getSerializedName() + " | " + dims.label() + " (" + sample.cells().size() + ")";
                graphics.text(font, name, cx + 26, cy + 8, selected ? 0xFF7CE8FF : 0xFFF1F5F9, true);
                graphics.text(font, truncate(meta, cardW - 30), cx + 26, cy + 20, 0xFF94A3B8, false);
                graphics.text(font, truncate(sample.id().getNamespace(), cardW - 30), cx + 26, cy + 31, 0xFF64748B, false);
            }
        }
        graphics.disableScissor();

        // Right inspector panel backdrop & header
        int insX = gridX + gridW + 10;
        int insY = 42;
        int insW = width - 14 - insX;
        int insH = height - insY - 14;
        graphics.fill(insX, insY, insX + insW, insY + insH, 0xCC101929);
        graphics.outline(insX, insY, insW, insH, 0xFF28374E);

        BuildingSample selected = state.selectedSample();
        if (selected != null) {
            var dims = ClientSampleStore.dimensionsOf(selected);
            graphics.text(font, truncate(prettyName(selected.id().getPath()), insW - 14),
                    insX + 8, insY + 8, 0xFF7CE8FF, true);
            graphics.text(font, truncate(selected.id().toString(), insW - 14),
                    insX + 8, insY + 19, 0xFF94A3B8, false);
            graphics.text(font, selected.category().getSerializedName() + " | " + dims.label()
                    + " | " + selected.cells().size() + " blocks",
                    insX + 8, insY + 30, 0xFFCBD5E1, false);
        } else {
            graphics.text(font, Component.translatable("screen.build_samples.select_prompt"),
                    insX + 8, insY + 12, 0xFF94A3B8, false);
        }
    }

    private void renderCapturePanel(GuiGraphicsExtractor graphics) {
        var state = GhostPreviewState.get();
        int panelW = Math.min(360, width - 28);
        int panelX = (width - panelW) / 2;
        int panelY = 48;
        int panelH = 210;

        graphics.fill(panelX, panelY, panelX + panelW, panelY + panelH, 0xCC101929);
        graphics.outline(panelX, panelY, panelW, panelH, 0xFF4ADE80);

        graphics.text(font, Component.translatable("screen.build_samples.capture.header"),
                panelX + 10, panelY + 10, 0xFF86EFAC, true);

        BlockPos p1 = state.capturePos1();
        BlockPos p2 = state.capturePos2();
        String posText;
        if (p1 == null && p2 == null) {
            posText = Component.translatable("screen.build_samples.capture.hint_hotkey").getString();
        } else if (p1 != null && p2 == null) {
            posText = "Pos1: " + p1.toShortString() + "  |  Pos2: (not set)";
        } else if (p1 == null) {
            posText = "Pos1: (not set)  |  Pos2: " + p2.toShortString();
        } else {
            long w = Math.abs((long) p2.getX() - p1.getX()) + 1;
            long h = Math.abs((long) p2.getY() - p1.getY()) + 1;
            long l = Math.abs((long) p2.getZ() - p1.getZ()) + 1;
            long vol = w * h * l;
            posText = p1.toShortString() + " -> " + p2.toShortString() + " (" + w + "x" + h + "x" + l + ", " + vol + ")";
        }
        graphics.text(font, truncate(posText, panelW - 20), panelX + 10, panelY + 26, 0xFFE2E8F0, false);

        graphics.text(font, Component.translatable("screen.build_samples.capture.id_label"),
                panelX + 10, panelY + 84, 0xFFCBD5E1, false);

        if (!captureError.isEmpty()) {
            graphics.text(font, truncate(captureError, panelW - 20), panelX + 10, panelY + 190, 0xFFF87171, true);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!captureTab && event.button() == 0
                && event.x() >= gridX && event.x() < gridX + gridW
                && event.y() >= gridY && event.y() < gridY + gridH) {
            var filtered = ClientSampleStore.get().filter(selectedCategory, searchQuery);
            int cardW = (gridW - (gridCols + 1) * CARD_GAP) / gridCols;
            for (int i = 0; i < filtered.size(); i++) {
                int row = i / gridCols;
                int col = i % gridCols;
                int cx = gridX + CARD_GAP + col * (cardW + CARD_GAP);
                int cy = gridY + CARD_GAP + row * (CARD_HEIGHT + CARD_GAP) - scrollOffset;
                if (event.x() >= cx && event.x() < cx + cardW && event.y() >= cy && event.y() < cy + CARD_HEIGHT) {
                    BuildingSample clicked = filtered.get(i);
                    long now = System.currentTimeMillis();
                    boolean isDouble = clicked.id().equals(lastClickedId) && (now - lastCardClickMs) < 350L;
                    lastClickedId = clicked.id();
                    lastCardClickMs = now;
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
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!captureTab && mouseX >= gridX && mouseX < gridX + gridW
                && mouseY >= gridY && mouseY < gridY + gridH) {
            scrollOffset -= (int) (scrollY * 24);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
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

    private static String cycleOption(List<String> options, String current) {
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

    private static String prettyName(String raw) {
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

    private static List<String> buildRoleFamilyOptions() {
        var list = new ArrayList<String>();
        list.addAll(MaterialPresets.woodFamilies());
        list.addAll(MaterialPresets.stoneFamilies());
        return List.copyOf(list);
    }
}

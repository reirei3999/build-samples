package dev.buildsamples.client.ui;

import static dev.buildsamples.client.ui.BlockPickerOptions.LABEL;

import com.mojang.blaze3d.platform.InputConstants;
import dev.buildsamples.client.ui.BlockPickerOptions.Entry;
import dev.buildsamples.client.ui.BlockPickerOptions.Scope;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.ItemStack;

final class BlockIconPickerScreen extends Screen {
    private static final int CELL = 22;
    private static final int PAD = 10;
    private static final int HEADER = 84;
    private static final int FOOTER = 30;
    private static final int INVENTORY_FOOTER = 42;
    private static final int FOOTER_BUTTON_WIDTH = 65;
    private static final int TRACK_GAP = 4;
    private static final int TRACK_WIDTH = 7;

    private final Screen parent;
    private final Scope scope;
    private final String selected;
    private final Consumer<String> apply;
    private final List<GridCell> cells = new ArrayList<>();
    private BlockPickerCategory category = BlockPickerCategory.ALL;
    private String query = "";
    private List<Entry> entries;
    private List<Entry> inventoryEntries = List.of();
    private List<Entry> matches = List.of();
    private EditBox search;
    private Button heldButton;
    private Entry heldEntry;
    private int panelX;
    private int panelY;
    private int panelWidth;
    private int panelHeight;
    private int gridX;
    private int gridY;
    private int columns;
    private int rows;
    private int firstRow;
    private boolean draggingScrollbar;

    BlockIconPickerScreen(Screen parent, Component slot, Scope scope, String selected, Consumer<String> apply) {
        super(Component.translatable(LABEL + "title", slot));
        this.parent = parent;
        this.scope = scope;
        this.selected = selected;
        this.apply = apply;
    }

    @Override
    protected void init() {
        var features = enabledFeatures();
        entries = BlockPickerOptions.entries(scope).stream()
                .filter(entry -> entry.item().isEnabled(features)).toList();
        int footer = scope == Scope.THEME ? FOOTER : INVENTORY_FOOTER;
        panelWidth = Math.min(366, width - 12);
        columns = Math.max(1, (panelWidth - PAD * 2 - TRACK_GAP - TRACK_WIDTH) / CELL);
        rows = Math.clamp((height - 12 - HEADER - footer) / CELL, 1, 7);
        panelHeight = HEADER + rows * CELL + footer;
        panelX = (width - panelWidth) / 2;
        panelY = (height - panelHeight) / 2;
        gridX = panelX + (panelWidth - columns * CELL - TRACK_GAP - TRACK_WIDTH) / 2;
        gridY = panelY + HEADER;

        var searchLabel = Component.translatable(LABEL + "search");
        int labelWidth = font.width(searchLabel) + 8;
        search = new EditBox(font, panelX + PAD + labelWidth, panelY + 22, panelWidth - PAD * 2 - labelWidth, 18,
                searchLabel);
        search.setHint(Component.translatable(LABEL + "search_hint"));
        search.setValue(query);
        search.setResponder(value -> {
            query = value;
            filter(0);
        });
        addRenderableWidget(search);

        addCategoryRow(panelY + 44, BlockPickerCategory.ALL, BlockPickerCategory.STONE, BlockPickerCategory.WOOD,
                BlockPickerCategory.ROOF);
        if (scope == Scope.THEME) {
            addCategoryRow(panelY + 63, BlockPickerCategory.GLASS, BlockPickerCategory.FOLIAGE,
                    BlockPickerCategory.DECOR);
        } else {
            addCategoryRow(panelY + 63, BlockPickerCategory.GLASS, BlockPickerCategory.FOLIAGE,
                    BlockPickerCategory.DECOR, BlockPickerCategory.INVENTORY);
        }

        cells.clear();
        for (int i = 0; i < columns * rows; i++) {
            cells.add(addRenderableWidget(new GridCell(gridX + i % columns * CELL, gridY + i / columns * CELL)));
        }
        int footerY = gridY + rows * CELL + 6;
        var defaultButton = addRenderableWidget(Button.builder(Component.translatable(LABEL + "default"),
                button -> choose(null)).bounds(panelX + PAD, footerY, FOOTER_BUTTON_WIDTH, 18).build());
        defaultButton.setOverrideRenderHighlightedSprite(() -> selected == null || defaultButton.isHoveredOrFocused());
        if (scope != Scope.THEME) {
            int heldX = PAD + FOOTER_BUTTON_WIDTH + 4;
            int heldWidth = Math.max(1, panelWidth - 2 * heldX);
            heldButton = addRenderableWidget(Button.builder(fitLabel(Component.translatable(LABEL + "use_held"),
                    heldWidth), button -> {
                var current = currentHeldEntry();
                if (current != null) {
                    choose(current.value());
                }
            }).bounds(panelX + heldX, footerY, heldWidth, 18).build());
            heldEntry = null;
            updateHeldButton();
        }
        addRenderableWidget(Button.builder(Component.translatable("screen.build_samples.close"),
                button -> onClose()).bounds(panelX + panelWidth - PAD - FOOTER_BUTTON_WIDTH, footerY,
                FOOTER_BUTTON_WIDTH, 18).build());
        refreshCategory();
    }

    private void addCategoryRow(int y, BlockPickerCategory... categories) {
        List<Component> labels = new ArrayList<>();
        int desiredWidth = 0;
        for (var tab : categories) {
            Component label = Component.translatable(tab.translationKey());
            labels.add(label);
            desiredWidth += font.width(label) + 10;
        }
        int availableWidth = panelWidth - PAD * 2 - (categories.length - 1) * 2;
        int x = panelX + PAD;
        int used = 0;
        int desiredSoFar = 0;
        for (int i = 0; i < categories.length; i++) {
            var tab = categories[i];
            var fullLabel = labels.get(i);
            desiredSoFar += font.width(fullLabel) + 10;
            int end = desiredSoFar * availableWidth / desiredWidth;
            int tabWidth = end - used;
            var button = addRenderableWidget(Button.builder(fitLabel(fullLabel, tabWidth), ignored -> {
                category = tab;
                refreshCategory();
            }).tooltip(Tooltip.create(fullLabel)).bounds(x, y, tabWidth, 17).build());
            button.setOverrideRenderHighlightedSprite(() -> category == tab || button.isHoveredOrFocused());
            used = end;
            x += tabWidth + 2;
        }
    }

    private Component fitLabel(Component label, int buttonWidth) {
        return font.width(label) <= buttonWidth - 6 ? label :
                Component.literal(font.plainSubstrByWidth(label.getString(), Math.max(0, buttonWidth - 12)) + "…");
    }

    private FeatureFlagSet enabledFeatures() {
        return minecraft.level == null ? FeatureFlags.DEFAULT_FLAGS : minecraft.level.enabledFeatures();
    }

    private List<Entry> currentInventoryEntries() {
        var player = minecraft.player;
        return player == null ? List.of() : BlockPickerOptions.inventoryEntries(scope,
                player.getInventory().getNonEquipmentItems(), enabledFeatures());
    }

    private Entry currentHeldEntry() {
        var player = minecraft.player;
        return player == null ? null : BlockPickerOptions.heldEntry(scope, player.getMainHandItem(),
                player.getOffhandItem(), enabledFeatures());
    }

    private void updateHeldButton() {
        var current = currentHeldEntry();
        heldButton.visible = heldButton.active = current != null;
        if (current != null && !Objects.equals(heldEntry, current)) {
            heldButton.setTooltip(Tooltip.create(Component.translatable(LABEL + "held_tooltip", current.label())));
        }
        heldEntry = current;
    }

    @Override
    public void tick() {
        if (heldButton != null) {
            updateHeldButton();
        }
        if (category == BlockPickerCategory.INVENTORY) {
            var current = currentInventoryEntries();
            if (!inventoryEntries.equals(current)) {
                inventoryEntries = current;
                filter(firstRow);
            }
        }
    }

    private void refreshCategory() {
        if (category == BlockPickerCategory.INVENTORY) {
            inventoryEntries = currentInventoryEntries();
        }
        filter(0);
    }

    private void filter(int row) {
        var options = category == BlockPickerCategory.INVENTORY ? inventoryEntries : entries;
        matches = options.stream()
                .filter(entry -> category == BlockPickerCategory.INVENTORY || category == BlockPickerCategory.ALL
                        || category == entry.category())
                .filter(entry -> query.isBlank() || BlockPickerCategory.matches(query,
                        entry.blockId() + " " + entry.value(), entry.label().getString()))
                .toList();
        scrollTo(row);
    }

    private int maxScroll() {
        return Math.max(0, Math.ceilDiv(matches.size(), columns) - rows);
    }

    private void scrollTo(int row) {
        firstRow = Math.clamp(row, 0, maxScroll());
        for (int i = 0; i < cells.size(); i++) {
            int index = firstRow * columns + i;
            cells.get(i).setEntry(index < matches.size() ? matches.get(index) : null);
        }
    }

    private int trackX() {
        return gridX + columns * CELL + TRACK_GAP;
    }

    private int thumbHeight() {
        return Math.max(10, rows * CELL * rows / (rows + maxScroll()));
    }

    private void dragScrollbar(double y) {
        scrollTo((int) Math.round((y - gridY - thumbHeight() / 2.0) * maxScroll() /
                (rows * CELL - thumbHeight())));
    }

    @Override
    protected void setInitialFocus() {
        setInitialFocus(search);
    }

    @Override
    public void resize(int width, int height) {
        parent.resize(width, height);
        super.resize(width, height);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        parent.extractRenderState(graphics, -1, -1, delta);
        graphics.nextStratum();
        graphics.fill(0, 0, width, height, 0xB0000000);
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, 0xFF182336);
        graphics.outline(panelX, panelY, panelWidth, panelHeight, 0xFF667A98);
        graphics.centeredText(font, title, width / 2, panelY + 8, 0xFFFFFFFF);
        graphics.text(font, Component.translatable(LABEL + "search"), panelX + PAD, panelY + 27, 0xFFCBD5E1);
        graphics.fill(gridX, gridY, gridX + columns * CELL, gridY + rows * CELL, 0xFF101929);

        if (matches.isEmpty()) {
            graphics.centeredText(font, Component.translatable(LABEL + "no_matches"), width / 2,
                    gridY + (rows * CELL - 8) / 2, 0xFFCBD5E1);
        }
        if (maxScroll() > 0) {
            int thumbY = gridY + (rows * CELL - thumbHeight()) * firstRow / maxScroll();
            graphics.fill(trackX(), gridY, trackX() + TRACK_WIDTH, gridY + rows * CELL, 0xFF0E1521);
            graphics.fill(trackX(), thumbY, trackX() + TRACK_WIDTH, thumbY + thumbHeight(), 0xFF8096B6);
        }
        graphics.centeredText(font, Component.translatable(LABEL + "results", matches.size()), width / 2,
                gridY + rows * CELL + (heldButton == null ? 11 : 27), 0xFFCBD5E1);
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && maxScroll() > 0
                && event.x() >= trackX() && event.x() < trackX() + TRACK_WIDTH
                && event.y() >= gridY && event.y() < gridY + rows * CELL) {
            draggingScrollbar = true;
            dragScrollbar(event.y());
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
        if (draggingScrollbar && event.button() == InputConstants.MOUSE_BUTTON_LEFT && maxScroll() > 0) {
            dragScrollbar(event.y());
            return true;
        }
        return super.mouseDragged(event, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (draggingScrollbar && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            draggingScrollbar = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0 && mouseX >= gridX && mouseX < trackX() + TRACK_WIDTH
                && mouseY >= gridY && mouseY < gridY + rows * CELL) {
            scrollTo(firstRow - (int) Math.copySign(Math.ceil(Math.abs(scrollY)), scrollY));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private void choose(String value) {
        apply.accept(value);
        onClose();
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private final class GridCell extends Button {
        private Entry entry;
        private ItemStack icon;

        GridCell(int x, int y) {
            super(x, y, CELL, CELL, Component.empty(),
                    button -> choose(((GridCell) button).entry.value()), DEFAULT_NARRATION);
        }

        void setEntry(Entry entry) {
            this.entry = entry;
            icon = entry == null ? ItemStack.EMPTY : new ItemStack(entry.item());
            visible = active = entry != null;
            setMessage(entry == null ? Component.empty() : entry.label());
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
            int x = getX();
            int y = getY();
            boolean chosen = Objects.equals(selected, entry.value());
            graphics.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1,
                    isHoveredOrFocused() ? 0xFF435875 : 0xFF29394F);
            if (chosen || isFocused()) {
                graphics.outline(x + 1, y + 1, CELL - 2, CELL - 2, chosen ? 0xFF8AE1A6 : 0xFFCCD9ED);
            }
            graphics.item(icon, x + (CELL - 16) / 2, y + (CELL - 16) / 2);
            if ((scope == Scope.ROLE || scope == Scope.ROOF) && !entry.value().equals(entry.blockId())) {
                graphics.fill(x + CELL - 6, y + 2, x + CELL - 2, y + 6, 0xFFFFCB73);
            }
            if (isHovered()) {
                graphics.setComponentTooltipForNextFrame(font,
                        List.of(entry.label(), Component.literal(entry.blockId()).withColor(0x929DB0)), mouseX, mouseY);
            }
        }
    }
}

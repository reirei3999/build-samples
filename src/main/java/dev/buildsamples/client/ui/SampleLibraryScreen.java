package dev.buildsamples.client.ui;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.client.ClientNetworkHandler;
import dev.buildsamples.client.ClientSampleStore;
import dev.buildsamples.importer.SchematicImporter;
import dev.buildsamples.network.BuildSamplesPayloads.SchematicFilesPayload;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

final class SampleLibraryScreen extends Screen {
    private static final String LABEL = "screen.build_samples.library.";

    private final SampleBrowserScreen parent;
    private final Identifier managedId;
    private String name;
    private String filename;
    private Category category = Category.OTHER;
    private SchematicFilesPayload files;
    private int page;
    private int statusY;
    private final SampleDeleteConfirmation deleteConfirmation = new SampleDeleteConfirmation();
    private Button renameButton;
    private Button deleteButton;

    SampleLibraryScreen(SampleBrowserScreen parent, Identifier managedId) {
        super(Component.translatable(LABEL + (managedId == null ? "import_title" : "manage")));
        this.parent = parent;
        this.managedId = managedId;
        this.name = managedId == null ? "" : managedId.toString();
    }

    @Override
    protected void init() {
        int panelWidth = Math.min(340, width - 24);
        int x = (width - panelWidth) / 2;
        int y = managedId == null ? initImport(x, panelWidth) : initManagement(x, panelWidth);
        statusY = y;
        addRenderableWidget(Button.builder(Component.translatable(LABEL + "back"), button -> onClose())
                .bounds(x, y + 18, panelWidth, 20).build());
    }

    private int initImport(int x, int panelWidth) {
        files = ClientSampleStore.get().schematicFiles();
        List<String> filenames = files == null ? List.of() : files.files();
        int rows = Math.clamp((height - 180) / 22, 1, 5);
        int pageCount = Math.max(1, (filenames.size() + rows - 1) / rows);
        page = Math.min(page, pageCount - 1);
        for (int i = 0; i < rows && page * rows + i < filenames.size(); i++) {
            String file = filenames.get(page * rows + i);
            var button = Button.builder(Component.literal(ellipsize(file, panelWidth - 12)), btn -> {
                filename = file;
                name = SchematicImporter.defaultSampleId(file).toString();
                rebuildWidgets();
            }).bounds(x, 38 + i * 22, panelWidth, 20).build();
            button.setTooltip(Tooltip.create(Component.literal(file)));
            addRenderableWidget(button).active = !file.equals(filename);
        }

        int y = 38 + rows * 22;
        addRenderableWidget(Button.builder(Component.literal("<"), btn -> {
            page--;
            rebuildWidgets();
        }).bounds(x, y, 22, 20).build()).active = page > 0;
        addRenderableWidget(Button.builder(Component.literal(">"), btn -> {
            page++;
            rebuildWidgets();
        }).bounds(x + panelWidth - 22, y, 22, 20).build()).active = page + 1 < pageCount;
        addRenderableWidget(Button.builder(Component.translatable(LABEL + "refresh", page + 1, pageCount), btn -> {
            ClientNetworkHandler.requestSchematicFiles();
        }).bounds(x + 26, y, panelWidth - 52, 20).build());

        addNameBox(x, y + 24, panelWidth);
        addRenderableWidget(CycleButton.builder(SampleBrowserScreen::categoryLabel, category)
                .withValues(Category.values()).create(x, y + 48, panelWidth, 20,
                        Component.translatable("screen.build_samples.capture.category"),
                        (button, value) -> category = value));
        addRenderableWidget(Button.builder(Component.translatable(LABEL + "import"), btn -> {
            var id = parseName("imported");
            if (id != null) {
                ClientSampleStore.get().showClientNotice(true, "");
                ClientNetworkHandler.importSample(filename, id, category);
            }
        }).bounds(x, y + 72, panelWidth, 20).build()).active = filename != null && filenames.contains(filename);
        return y + 98;
    }

    private int initManagement(int x, int panelWidth) {
        addNameBox(x, 46, panelWidth);
        int halfWidth = (panelWidth - 4) / 2;
        renameButton = addRenderableWidget(Button.builder(Component.translatable(LABEL + "rename"), btn -> {
            deleteConfirmation.cancel();
            updateDeleteLabel();
            var id = parseName(managedId.getNamespace());
            if (id != null) {
                ClientSampleStore.get().showClientNotice(true, "");
                ClientNetworkHandler.renameSample(managedId, id);
            }
        }).bounds(x, 70, halfWidth, 20).build());
        deleteButton = addRenderableWidget(Button.builder(
                Component.translatable(LABEL + "delete"), btn -> {
                    if (deleteConfirmation.click(deletableSample())) {
                        ClientSampleStore.get().showClientNotice(true, "");
                        ClientNetworkHandler.deleteSample(managedId);
                    }
                    updateDeleteLabel();
                }).bounds(x + halfWidth + 4, 70, panelWidth - halfWidth - 4, 20).build());
        updateManagementButtons();
        return 96;
    }

    private void addNameBox(int x, int y, int panelWidth) {
        var label = Component.translatable(LABEL + "name");
        var nameBox = new EditBox(font, x, y, panelWidth, 20, label);
        nameBox.setMaxLength(1024);
        nameBox.setHint(label);
        nameBox.setValue(name);
        nameBox.setResponder(value -> name = value);
        addRenderableWidget(nameBox);
    }

    private Identifier parseName(String defaultNamespace) {
        String value = name.strip().toLowerCase(Locale.ROOT);
        var id = Identifier.tryParse(value.contains(":") ? value : defaultNamespace + ":" + value);
        if (id == null || id.getPath().isEmpty()) {
            ClientSampleStore.get().showClientNotice(false, Component.translatable(LABEL + "invalid_name").getString());
            return null;
        }
        return id;
    }

    @Override
    public void tick() {
        if (managedId == null) {
            if (files != ClientSampleStore.get().schematicFiles()) {
                rebuildWidgets();
            }
        } else {
            updateManagementButtons();
        }
    }

    private void updateManagementButtons() {
        BuildingSample current = deletableSample();
        renameButton.active = deleteButton.active = current != null;
        deleteConfirmation.cancelIfChanged(current);
        updateDeleteLabel();
    }

    private BuildingSample deletableSample() {
        var store = ClientSampleStore.get();
        return store.isCustom(managedId) && ClientNetworkHandler.canManageSamples()
                ? store.find(managedId).orElse(null) : null;
    }

    private void updateDeleteLabel() {
        boolean override = ClientSampleStore.get().isBuiltInOverride(managedId);
        String label = override
                ? (deleteConfirmation.isPending() ? "confirm_reset" : "reset")
                : (deleteConfirmation.isPending() ? "confirm_delete" : "delete");
        deleteButton.setMessage(Component.translatable(LABEL + label));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0xEE101929);
        graphics.centeredText(font, title, width / 2, 8, 0xFFF1F5F9);
        String detail;
        if (managedId != null) {
            detail = managedId.toString();
        } else if (files == null) {
            detail = Component.translatable(LABEL + "loading").getString();
        } else if (!files.error().isEmpty()) {
            detail = files.error();
        } else if (files.files().isEmpty()) {
            detail = Component.translatable(LABEL + "empty").getString();
        } else {
            detail = filename == null ? Component.translatable(LABEL + "choose_file").getString() : filename;
        }
        graphics.centeredText(font, ellipsize(detail, width - 24), width / 2, 22, 0xFFCBD5E1);
        ClientSampleStore.get().activeFeedback().ifPresent(feedback ->
                graphics.centeredText(font, ellipsize(feedback.message(), width - 24), width / 2, statusY,
                        feedback.success() ? 0xFFA7F3D0 : 0xFFFECACA));
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    private String ellipsize(String text, int maxWidth) {
        return font.width(text) <= maxWidth ? text : font.plainSubstrByWidth(text, maxWidth - font.width("...")) + "...";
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

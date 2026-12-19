package dev.buildsamples.client;

import dev.buildsamples.BuildSamples;
import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.network.BuildSamplesPayloads.SchematicFilesPayload;
import java.io.IOException;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

public final class ClientSampleStore {
    private static final long FEEDBACK_DURATION_MS = 4_000L;
    private static final ClientSampleStore INSTANCE = new ClientSampleStore();

    private List<BuildingSample> samples = sortedBuiltIns();
    private boolean receivedServerSamples;
    private Set<Identifier> customIds = Set.of();
    private Set<Identifier> overrideIds = Set.of();
    private SchematicFilesPayload schematicFiles;
    private final SampleFavorites favorites = new SampleFavorites(
            FabricLoader.getInstance().getConfigDir().resolve("build_samples").resolve("favorites.txt"));
    private int undoCount;
    private int redoCount;
    private String feedbackMessage = "";
    private boolean feedbackSuccess = true;
    private long feedbackExpireAtMs;

    private ClientSampleStore() {}

    public static ClientSampleStore get() {
        return INSTANCE;
    }

    public synchronized void updateFromServer(List<BuildingSample> synced, int undo, int redo) {
        this.samples = synced.stream()
                .sorted(Comparator.comparing(BuildingSample::id))
                .toList();
        this.receivedServerSamples = true;
        this.undoCount = Math.max(0, undo);
        this.redoCount = Math.max(0, redo);
    }

    public synchronized void resetToBuiltIns() {
        this.samples = sortedBuiltIns();
        this.receivedServerSamples = false;
        this.customIds = Set.of();
        this.overrideIds = Set.of();
        this.schematicFiles = null;
        this.undoCount = 0;
        this.redoCount = 0;
        this.feedbackMessage = "";
        this.feedbackExpireAtMs = 0L;
    }

    public synchronized void setFeedback(boolean success, String message, int undo, int redo) {
        this.feedbackSuccess = success;
        this.feedbackMessage = message == null ? "" : message;
        this.feedbackExpireAtMs = System.currentTimeMillis() + FEEDBACK_DURATION_MS;
        if (undo >= 0) {
            this.undoCount = undo;
        }
        if (redo >= 0) {
            this.redoCount = redo;
        }
    }

    public synchronized void showClientNotice(boolean success, String message) {
        setFeedback(success, message, -1, -1);
    }

    public synchronized List<BuildingSample> all() {
        return samples;
    }

    public synchronized boolean hasReceivedServerSamples() {
        return receivedServerSamples;
    }

    public synchronized List<BuildingSample> filter(Category category, String search, boolean favoritesOnly) {
        String query = search == null ? "" : search.strip().toLowerCase(Locale.ROOT);
        return samples.stream()
                .filter(sample -> category == null || sample.category() == category)
                .filter(sample -> !favoritesOnly || isFavorite(sample.id()))
                .filter(sample -> query.isEmpty()
                        || sample.id().toString().toLowerCase(Locale.ROOT).contains(query)
                        || sample.category().getSerializedName().contains(query))
                .toList();
    }

    public synchronized void setCustomIds(List<Identifier> ids) {
        customIds = Set.copyOf(ids);
    }

    public synchronized boolean isCustom(Identifier id) {
        return customIds.contains(id);
    }

    public synchronized void setOverrideIds(List<Identifier> ids) {
        overrideIds = Set.copyOf(ids);
    }

    public synchronized boolean isBuiltInOverride(Identifier id) {
        return overrideIds.contains(id) && customIds.contains(id);
    }

    public synchronized void setSchematicFiles(SchematicFilesPayload files) {
        schematicFiles = files;
    }

    public synchronized SchematicFilesPayload schematicFiles() {
        return schematicFiles;
    }

    public synchronized boolean isFavorite(Identifier id) {
        try {
            return favorites.contains(id);
        } catch (IOException e) {
            return false;
        }
    }

    public synchronized void toggleFavorite(Identifier id) {
        try {
            favorites.toggle(id);
        } catch (IOException e) {
            showClientNotice(false, "Could not save favorites");
        }
    }

    public synchronized Optional<BuildingSample> find(Identifier id) {
        return samples.stream().filter(s -> s.id().equals(id)).findFirst();
    }

    public synchronized int undoCount() {
        return undoCount;
    }

    public synchronized int redoCount() {
        return redoCount;
    }

    public synchronized Optional<Feedback> activeFeedback() {
        if (feedbackMessage.isEmpty() || System.currentTimeMillis() > feedbackExpireAtMs) {
            return Optional.empty();
        }
        return Optional.of(new Feedback(feedbackSuccess, feedbackMessage));
    }

    public static Dimensions dimensionsOf(BuildingSample sample) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (var cell : sample.cells()) {
            BlockPos p = cell.offset();
            minX = Math.min(minX, p.getX());
            minY = Math.min(minY, p.getY());
            minZ = Math.min(minZ, p.getZ());
            maxX = Math.max(maxX, p.getX());
            maxY = Math.max(maxY, p.getY());
            maxZ = Math.max(maxZ, p.getZ());
        }
        return new Dimensions(maxX - minX + 1, maxY - minY + 1, maxZ - minZ + 1);
    }

    public static List<String> rolesOf(BuildingSample sample) {
        Set<String> roles = new LinkedHashSet<>();
        for (var cell : sample.cells()) {
            if (cell.role() != null && !cell.role().isEmpty()) {
                roles.add(cell.role());
            }
        }
        return List.copyOf(roles);
    }

    public static ItemStack iconFor(BuildingSample sample) {
        for (var cell : sample.cells()) {
            BlockState state = cell.state();
            var item = state.getBlock().asItem();
            if (item != Items.AIR) {
                return new ItemStack(item);
            }
        }
        return new ItemStack(Items.BRICKS);
    }

    private static List<BuildingSample> sortedBuiltIns() {
        return BuildSamples.registry().builtIns().stream()
                .sorted(Comparator.comparing(BuildingSample::id))
                .toList();
    }

    public record Dimensions(int width, int height, int length) {
        public String label() {
            return width + "x" + height + "x" + length;
        }
    }

    public record Feedback(boolean success, String message) {}
}

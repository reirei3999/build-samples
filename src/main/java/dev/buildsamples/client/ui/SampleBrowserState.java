package dev.buildsamples.client.ui;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.Identifier;
import net.minecraft.util.StringRepresentable;

record SampleBrowserState(Category category, boolean favoritesOnly, String searchQuery,
                          int scrollOffset, Identifier selectedSampleId, boolean captureTab) {
    static final SampleBrowserState DEFAULT = new SampleBrowserState(null, false, "", 0, null, false);

    private static final Codec<SampleBrowserState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            StringRepresentable.fromEnum(Category::values).lenientOptionalFieldOf("category")
                    .forGetter(state -> Optional.ofNullable(state.category())),
            Codec.BOOL.lenientOptionalFieldOf("favoritesOnly", false).forGetter(SampleBrowserState::favoritesOnly),
            Codec.STRING.lenientOptionalFieldOf("searchQuery", "").forGetter(SampleBrowserState::searchQuery),
            Codec.intRange(0, Integer.MAX_VALUE).lenientOptionalFieldOf("scrollOffset", 0)
                    .forGetter(SampleBrowserState::scrollOffset),
            Identifier.CODEC.lenientOptionalFieldOf("selectedSampleId")
                    .forGetter(state -> Optional.ofNullable(state.selectedSampleId())),
            Codec.BOOL.lenientOptionalFieldOf("captureTab", false).forGetter(SampleBrowserState::captureTab)
    ).apply(instance, (category, favoritesOnly, searchQuery, scrollOffset, selectedSampleId, captureTab) ->
            new SampleBrowserState(category.orElse(null), favoritesOnly, searchQuery, scrollOffset,
                    selectedSampleId.orElse(null), captureTab)));

    static SampleBrowserState load(Path file) throws IOException {
        if (Files.notExists(file)) {
            return DEFAULT;
        }
        try (var reader = Files.newBufferedReader(file)) {
            return CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader))
                    .getOrThrow(IllegalArgumentException::new);
        } catch (RuntimeException e) {
            throw new IOException("Invalid browser state in " + file, e);
        }
    }

    void save(Path file) throws IOException {
        var json = CODEC.encodeStart(JsonOps.INSTANCE, this).getOrThrow(IllegalArgumentException::new);
        Files.createDirectories(file.toAbsolutePath().getParent());
        Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(json) + "\n");
    }

    static Selection resolveSelection(Identifier requestedId, List<BuildingSample> samples, boolean awaitingSync) {
        if (requestedId != null) {
            for (var sample : samples) {
                if (sample.id().equals(requestedId)) {
                    return new Selection(sample, null);
                }
            }
        }
        return new Selection(samples.isEmpty() ? null : samples.getFirst(), awaitingSync ? requestedId : null);
    }

    record Selection(BuildingSample sample, Identifier pendingId) {}
}

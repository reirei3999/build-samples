package dev.buildsamples.registry;

import com.mojang.serialization.Codec;
import dev.buildsamples.api.BuildingSample;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

final class WorldSamples extends SavedData {
    static final SavedDataType<WorldSamples> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("build_samples", "samples"),
            () -> new WorldSamples(Map.of()),
            Codec.unboundedMap(Identifier.CODEC, BuildingSample.CODEC).fieldOf("samples").codec()
                    .xmap(WorldSamples::new, data -> data.samples),
            DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    private final Map<Identifier, BuildingSample> samples;

    private WorldSamples(Map<Identifier, BuildingSample> samples) {
        this.samples = new HashMap<>(samples);
    }

    static WorldSamples get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    Collection<BuildingSample> samples() {
        return samples.values();
    }

    BuildingSample find(Identifier id) {
        return samples.get(id);
    }

    boolean add(BuildingSample sample) {
        if (samples.putIfAbsent(sample.id(), sample) != null) {
            return false;
        }
        setDirty();
        return true;
    }

    boolean remove(Identifier id) {
        if (samples.remove(id) == null) {
            return false;
        }
        setDirty();
        return true;
    }

    void put(BuildingSample sample) {
        samples.put(sample.id(), sample);
        setDirty();
    }
}

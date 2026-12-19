package dev.buildsamples.registry;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.buildsamples.api.BuildingSample;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;

public final class SampleRegistry {
    private final Map<Identifier, BuildingSample> builtIns;

    private SampleRegistry(Map<Identifier, BuildingSample> builtIns) {
        this.builtIns = Map.copyOf(builtIns);
    }

    public static SampleRegistry loadBuiltIns() {
        String path = "/data/build_samples/samples/catalog.json";
        try (var input = SampleRegistry.class.getResourceAsStream(path)) {
            if (input == null) {
                throw new IllegalStateException("Missing built-in sample catalog: " + path);
            }
            var json = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8));
            var samples = new HashMap<Identifier, BuildingSample>();
            for (BuildingSample sample : BuildingSample.CODEC.listOf().parse(JsonOps.INSTANCE, json).getOrThrow()) {
                if (samples.putIfAbsent(sample.id(), sample) != null) {
                    throw new IllegalStateException("Duplicate built-in sample: " + sample.id());
                }
            }
            return new SampleRegistry(samples);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read built-in sample catalog: " + path, e);
        }
    }

    public Collection<BuildingSample> builtIns() {
        return builtIns.values();
    }

    public List<BuildingSample> list(MinecraftServer server) {
        return Stream.concat(builtIns.values().stream(), WorldSamples.get(server).samples().stream())
                .sorted(Comparator.comparing(BuildingSample::id)).toList();
    }

    public Optional<BuildingSample> find(MinecraftServer server, Identifier id) {
        BuildingSample builtIn = builtIns.get(id);
        return Optional.ofNullable(builtIn != null ? builtIn : WorldSamples.get(server).find(id));
    }

    public void register(MinecraftServer server, BuildingSample sample) {
        sample.validate().getOrThrow(IllegalArgumentException::new);
        if (builtIns.containsKey(sample.id()) || !WorldSamples.get(server).add(sample)) {
            throw new IllegalArgumentException("Sample already exists: " + sample.id());
        }
    }
}

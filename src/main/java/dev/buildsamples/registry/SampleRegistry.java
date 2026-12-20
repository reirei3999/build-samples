package dev.buildsamples.registry;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.placement.HouseComposer;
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
    private static final List<String> CATALOGS = List.of(
            "catalog", "facades", "roofs_and_floors", "supports_and_passages", "fortifications", "props",
            "roof_architecture", "vegetation", "relief_patterns", "expansion_80");
    private final Map<Identifier, BuildingSample> builtIns;

    private SampleRegistry(Map<Identifier, BuildingSample> builtIns) {
        this.builtIns = Map.copyOf(builtIns);
    }

    public static SampleRegistry loadBuiltIns() {
        var samples = new HashMap<Identifier, BuildingSample>();
        for (String catalog : CATALOGS) {
            loadCatalog("/data/build_samples/samples/" + catalog + ".json", samples);
        }
        return new SampleRegistry(samples);
    }

    private static void loadCatalog(String path, Map<Identifier, BuildingSample> samples) {
        try (var input = SampleRegistry.class.getResourceAsStream(path)) {
            if (input == null) {
                throw new IllegalStateException("Missing built-in sample catalog: " + path);
            }
            var json = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8));
            for (BuildingSample sample : BuildingSample.CODEC.listOf().parse(JsonOps.INSTANCE, json).getOrThrow()) {
                if (samples.putIfAbsent(sample.id(), HouseComposer.withParts(sample)) != null) {
                    throw new IllegalStateException("Duplicate built-in sample in " + path + ": " + sample.id());
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read built-in sample catalog: " + path, e);
        }
    }

    public Collection<BuildingSample> builtIns() {
        return builtIns.values();
    }

    public Optional<BuildingSample> findBuiltIn(Identifier id) {
        return Optional.ofNullable(builtIns.get(id));
    }

    public List<BuildingSample> list(MinecraftServer server) {
        return listForWorld(WorldSamples.get(server));
    }

    public List<Identifier> customIds(MinecraftServer server) {
        return WorldSamples.get(server).samples().stream().map(BuildingSample::id).sorted().toList();
    }

    public List<Identifier> overrideIds(MinecraftServer server) {
        return customIds(server).stream().filter(builtIns::containsKey).toList();
    }

    List<BuildingSample> listForWorld(WorldSamples saved) {
        var visibleBuiltIns = builtIns.values().stream().filter(sample -> saved.find(sample.id()) == null);
        return Stream.concat(visibleBuiltIns, saved.samples().stream())
                .sorted(Comparator.comparing(BuildingSample::id)).toList();
    }

    public Optional<BuildingSample> find(MinecraftServer server, Identifier id) {
        return findForWorld(WorldSamples.get(server), id);
    }

    Optional<BuildingSample> findForWorld(WorldSamples saved, Identifier id) {
        return Optional.ofNullable(saved.find(id)).or(() -> Optional.ofNullable(builtIns.get(id)));
    }

    public void register(MinecraftServer server, BuildingSample sample) {
        sample.validate().getOrThrow(IllegalArgumentException::new);
        if (builtIns.containsKey(sample.id()) || !WorldSamples.get(server).add(HouseComposer.withParts(sample))) {
            throw new IllegalArgumentException("Sample already exists: " + sample.id());
        }
    }

    public void saveEdit(MinecraftServer server, BuildingSample sample) {
        saveEditForWorld(WorldSamples.get(server), sample);
    }

    void saveEditForWorld(WorldSamples saved, BuildingSample sample) {
        sample.validate().getOrThrow(IllegalArgumentException::new);
        if (findForWorld(saved, sample.id()).isEmpty()) {
            throw new IllegalArgumentException("Unknown sample: " + sample.id());
        }
        saved.put(HouseComposer.withParts(sample));
    }

    public void rename(MinecraftServer server, Identifier id, Identifier newId) {
        renameForWorld(WorldSamples.get(server), id, newId);
    }

    void renameForWorld(WorldSamples saved, Identifier id, Identifier newId) {
        BuildingSample sample = saved.find(id);
        if (sample == null) {
            throw new IllegalArgumentException("Not a custom sample: " + id);
        }
        if (newId.getPath().isEmpty()) {
            throw new IllegalArgumentException("Sample name cannot be empty");
        }
        if (builtIns.containsKey(newId) || !saved.add(new BuildingSample(newId, sample.category(), sample.cells()))) {
            throw new IllegalArgumentException("Sample already exists: " + newId);
        }
        saved.remove(id);
    }

    public void delete(MinecraftServer server, Identifier id) {
        deleteForWorld(WorldSamples.get(server), id);
    }

    void deleteForWorld(WorldSamples saved, Identifier id) {
        if (!saved.remove(id)) {
            throw new IllegalArgumentException("Not a custom sample: " + id);
        }
    }
}

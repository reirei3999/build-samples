package dev.buildsamples.swap;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;

public final class MaterialPaletteStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final Path directory;

    public MaterialPaletteStore(Path directory) {
        this.directory = directory;
    }

    public static MaterialPaletteStore defaultStore() {
        return new MaterialPaletteStore(defaultDirectory());
    }

    public static Path defaultDirectory() {
        var loader = FabricLoader.getInstance();
        Path configDir = loader != null ? loader.getConfigDir() : null;
        if (configDir == null) {
            return Path.of("config", "build_samples", "palettes");
        }
        return configDir.resolve("build_samples").resolve("palettes");
    }

    public Path directory() {
        return directory;
    }

    public List<MaterialPalette> list() throws IOException {
        if (Files.notExists(directory)) {
            return List.of();
        }
        var palettes = new ArrayList<MaterialPalette>();
        try (var stream = Files.list(directory)) {
            for (Path file : stream.toList()) {
                if (!Files.isRegularFile(file)) {
                    continue;
                }
                String name = file.getFileName().toString();
                if (!name.endsWith(".json")) {
                    continue;
                }
                String idFromFile = name.substring(0, name.length() - ".json".length());
                try {
                    palettes.add(readFile(file, idFromFile));
                } catch (IllegalArgumentException | JsonParseException ignored) {
                    // Skip malformed files so one bad file doesn't break the palette list.
                }
            }
        }
        palettes.sort(Comparator.comparing(MaterialPalette::id));
        return List.copyOf(palettes);
    }

    public Optional<MaterialPalette> find(String id) throws IOException {
        String validId = MaterialPalette.validateId(id);
        Path file = resolveFile(validId);
        if (Files.notExists(file)) {
            return Optional.empty();
        }
        return Optional.of(readFile(file, validId));
    }

    public MaterialPalette save(MaterialPalette palette) throws IOException {
        Path file = resolveFile(palette.id());
        Files.createDirectories(directory);
        String json = toJson(palette);
        Path temp = Files.createTempFile(directory, "palette-", ".tmp");
        try {
            Files.writeString(temp, json, StandardCharsets.UTF_8);
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
        return palette;
    }

    public MaterialPalette rename(String oldId, String newId, String newDisplayName) throws IOException {
        String validOld = MaterialPalette.validateId(oldId);
        String validNew = MaterialPalette.validateId(newId);
        Path oldFile = resolveFile(validOld);
        if (Files.notExists(oldFile)) {
            throw new IllegalArgumentException("Unknown palette: " + validOld);
        }
        MaterialPalette existing = readFile(oldFile, validOld);
        String display = (newDisplayName == null || newDisplayName.isBlank()) ? validNew : newDisplayName.strip();
        if (validOld.equals(validNew)) {
            MaterialPalette updated = existing.withId(validNew, display);
            return save(updated);
        }
        Path newFile = resolveFile(validNew);
        if (Files.exists(newFile)) {
            throw new IllegalArgumentException("Palette already exists: " + validNew);
        }
        MaterialPalette renamed = existing.withId(validNew, display);
        save(renamed);
        Files.deleteIfExists(oldFile);
        return renamed;
    }

    public void delete(String id) throws IOException {
        String validId = MaterialPalette.validateId(id);
        Path file = resolveFile(validId);
        if (!Files.deleteIfExists(file)) {
            throw new IllegalArgumentException("Unknown palette: " + validId);
        }
    }

    public static String toJson(MaterialPalette palette) {
        var dto = new PaletteDto();
        dto.id = palette.id();
        dto.displayName = palette.displayName();
        dto.themePreset = palette.themePreset();
        dto.wood = palette.wood();
        dto.stone = palette.stone();
        dto.wall = palette.wall();
        dto.roof = palette.roof();
        dto.roofFamily = palette.roofFamily();
        dto.frame = palette.frame();
        dto.trim = palette.trim();
        dto.floor = palette.floor();
        dto.glass = palette.glass();
        dto.foliage = palette.foliage();
        dto.extraRoles = palette.extraRoles().isEmpty() ? null : new LinkedHashMap<>(palette.extraRoles());
        dto.customRules = palette.customRules().isEmpty() ? null : palette.customRules();
        dto.weathering = palette.weathering().isEnabled() ? palette.weathering().serializedName() : null;
        dto.seedMode = palette.seedMode() == VariationSeedMode.WORLD_COORDS
                ? palette.seedMode().serializedName() : null;
        return GSON.toJson(dto) + "\n";
    }

    public static MaterialPalette fromJson(String json, String fallbackId) {
        PaletteDto dto = GSON.fromJson(json, PaletteDto.class);
        if (dto == null) {
            throw new IllegalArgumentException("Empty palette JSON");
        }
        String id = (dto.id == null || dto.id.isBlank()) ? fallbackId : dto.id;
        WeatheringMode weathering = WeatheringMode.fromName(dto.weathering).orElse(WeatheringMode.OFF);
        VariationSeedMode seedMode = VariationSeedMode.fromName(dto.seedMode).orElse(VariationSeedMode.PER_PLACEMENT);
        return new MaterialPalette(
                id, dto.displayName, dto.themePreset, dto.wood, dto.stone,
                dto.wall, dto.roof, dto.frame, dto.trim, dto.floor, dto.glass, dto.foliage,
                dto.extraRoles == null ? Map.of() : dto.extraRoles,
                dto.customRules, weathering, seedMode, dto.roofFamily);
    }

    private MaterialPalette readFile(Path file, String fallbackId) throws IOException {
        String content = Files.readString(file, StandardCharsets.UTF_8);
        return fromJson(content, fallbackId);
    }

    private Path resolveFile(String id) {
        String validId = MaterialPalette.validateId(id);
        Path base = directory.toAbsolutePath().normalize();
        Path resolved = base.resolve(validId + ".json").normalize();
        if (!resolved.startsWith(base)) {
            throw new IllegalArgumentException("Invalid palette path: " + id);
        }
        return resolved;
    }

    private static final class PaletteDto {
        String id;
        String displayName;
        String themePreset;
        String wood;
        String stone;
        String wall;
        String roof;
        String roofFamily;
        String frame;
        String trim;
        String floor;
        String glass;
        String foliage;
        Map<String, String> extraRoles;
        String customRules;
        String weathering;
        String seedMode;
    }
}

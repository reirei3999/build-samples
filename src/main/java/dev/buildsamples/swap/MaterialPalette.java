package dev.buildsamples.swap;

import dev.buildsamples.api.BuildingSample;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public record MaterialPalette(
        String id,
        String displayName,
        String themePreset,
        String wood,
        String stone,
        String wall,
        String roof,
        String frame,
        String trim,
        String floor,
        String glass,
        String foliage,
        Map<String, String> extraRoles,
        String customRules,
        WeatheringMode weathering,
        VariationSeedMode seedMode,
        String roofFamily) {

    public static final Pattern VALID_ID = Pattern.compile("[a-z0-9][a-z0-9_-]{0,63}");
    public static final List<String> CORE_ROLES = List.of("wall", "roof", "frame", "trim", "floor", "glass", "foliage");

    public MaterialPalette(String id, String displayName, String themePreset, String wood, String stone,
                           String wall, String roof, String frame, String trim, String floor, String glass,
                           String foliage, Map<String, String> extraRoles, String customRules,
                           WeatheringMode weathering, VariationSeedMode seedMode) {
        this(id, displayName, themePreset, wood, stone, wall, roof, frame, trim, floor, glass, foliage, extraRoles,
                customRules, weathering, seedMode, null);
    }

    public MaterialPalette {
        id = validateId(id);
        displayName = normalize(displayName);
        if (displayName == null) {
            displayName = id;
        }
        themePreset = normalize(themePreset);
        wood = normalize(wood);
        stone = normalize(stone);
        wall = normalize(wall);
        roof = normalize(roof);
        roofFamily = normalize(roofFamily);
        if (roofFamily == null && roof != null && MaterialPresets.roofRoleToken("roof", roof).isPresent()) {
            roofFamily = roof;
            roof = null;
        }
        frame = normalize(frame);
        trim = normalize(trim);
        floor = normalize(floor);
        glass = normalize(glass);
        foliage = normalize(foliage);
        var cleanExtra = new LinkedHashMap<String, String>();
        if (extraRoles != null) {
            extraRoles.forEach((k, v) -> {
                String nk = normalize(k);
                String nv = normalize(v);
                if (nk != null && nv != null && !CORE_ROLES.contains(nk)) {
                    cleanExtra.put(nk, nv);
                }
            });
        }
        extraRoles = Map.copyOf(cleanExtra);
        customRules = customRules == null ? "" : customRules.strip();
        weathering = weathering == null ? WeatheringMode.OFF : weathering;
        seedMode = seedMode == null ? VariationSeedMode.PER_PLACEMENT : seedMode;
    }

    public static String validateId(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Palette name cannot be empty");
        }
        String normalized = raw.strip().toLowerCase(Locale.ROOT);
        if (!VALID_ID.matcher(normalized).matches()) {
            throw new IllegalArgumentException(
                    "Invalid palette ID '" + raw + "' (use lowercase letters, digits, '_' or '-')");
        }
        return normalized;
    }

    public static String sanitizeId(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String lowered = raw.strip().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9_-]+", "_")
                .replaceAll("^[_-]+|[_-]+$", "");
        if (lowered.length() > 64) {
            lowered = lowered.substring(0, 64);
        }
        return lowered;
    }

    public MaterialPalette withId(String newId, String newDisplayName) {
        return new MaterialPalette(
                newId, newDisplayName, themePreset, wood, stone,
                wall, roof, frame, trim, floor, glass, foliage,
                extraRoles, customRules, weathering, seedMode, roofFamily);
    }

    public String coreRole(String role) {
        return switch (role) {
            case "wall" -> wall;
            case "roof" -> roof == null ? roofFamily : roof;
            case "frame" -> frame;
            case "trim" -> trim;
            case "floor" -> floor;
            case "glass" -> glass;
            case "foliage" -> foliage;
            default -> extraRoles.get(role);
        };
    }

    public Map<String, String> allRoleTargets() {
        var map = new LinkedHashMap<String, String>();
        if (wall != null) map.put("wall", wall);
        if (roof != null) map.put("roof", roof);
        if (frame != null) map.put("frame", frame);
        if (trim != null) map.put("trim", trim);
        if (floor != null) map.put("floor", floor);
        if (glass != null) map.put("glass", glass);
        if (foliage != null) map.put("foliage", foliage);
        map.putAll(extraRoles);
        return Map.copyOf(map);
    }

    public List<String> toRuleTokens(BuildingSample sample, Long seedOverride) {
        if (sample == null) {
            return List.of();
        }
        var tokens = new ArrayList<String>();
        Set<String> sampleRoles = new LinkedHashSet<>();
        Set<String> allWood = new LinkedHashSet<>();
        Set<String> allStone = new LinkedHashSet<>();
        Set<String> allGlass = new LinkedHashSet<>();
        Set<String> allFoliage = new LinkedHashSet<>();
        Map<String, Set<String>> roleWood = new LinkedHashMap<>();
        Map<String, Set<String>> roleStone = new LinkedHashMap<>();
        Map<String, Set<String>> roleGlass = new LinkedHashMap<>();
        Map<String, Set<String>> roleFoliage = new LinkedHashMap<>();

        for (var cell : sample.cells()) {
            String role = cell.role();
            boolean hasRole = role != null && !role.isEmpty();
            if (hasRole) {
                sampleRoles.add(role);
            }
            var block = cell.state().getBlock();
            MaterialPresets.woodFamilyOf(block).ifPresent(family -> {
                allWood.add(family);
                if (hasRole) roleWood.computeIfAbsent(role, ignored -> new LinkedHashSet<>()).add(family);
            });
            MaterialPresets.stoneFamilyOf(block).ifPresent(family -> {
                allStone.add(family);
                if (hasRole) roleStone.computeIfAbsent(role, ignored -> new LinkedHashSet<>()).add(family);
            });
            MaterialPresets.glassFamilyOf(block).ifPresent(family -> {
                allGlass.add(family);
                if (hasRole) roleGlass.computeIfAbsent(role, ignored -> new LinkedHashSet<>()).add(family);
            });
            MaterialPresets.foliageFamilyOf(block).ifPresent(family -> {
                allFoliage.add(family);
                if (hasRole) roleFoliage.computeIfAbsent(role, ignored -> new LinkedHashSet<>()).add(family);
            });
        }

        var woodSet = Set.copyOf(MaterialPresets.woodFamilies());
        var stoneSet = Set.copyOf(MaterialPresets.stoneFamilies());
        var glassSet = Set.copyOf(MaterialPresets.glassFamilies());
        var foliageSet = Set.copyOf(MaterialPresets.foliageFamilies());

        // Expanded role map: glass also maps to window role if present; foliage also maps to leaves/plant roles
        var effectiveRoles = new LinkedHashMap<String, String>();
        if (wall != null) effectiveRoles.put("wall", wall);
        if (roof != null) effectiveRoles.put("roof", roof);
        if (frame != null) effectiveRoles.put("frame", frame);
        if (trim != null) effectiveRoles.put("trim", trim);
        if (floor != null) effectiveRoles.put("floor", floor);
        boolean glassMatchedRole = false;
        if (glass != null) {
            if (sampleRoles.contains("glass")) {
                effectiveRoles.put("glass", glass);
                glassMatchedRole = true;
            }
            if (sampleRoles.contains("window") && !extraRoles.containsKey("window")) {
                effectiveRoles.put("window", glass);
                glassMatchedRole = true;
            }
        }
        boolean foliageMatchedRole = false;
        if (foliage != null) {
            for (String foliageRole : List.of("foliage", "leaves", "plant")) {
                if (sampleRoles.contains(foliageRole) && !extraRoles.containsKey(foliageRole)) {
                    effectiveRoles.put(foliageRole, foliage);
                    foliageMatchedRole = true;
                }
            }
        }
        effectiveRoles.putAll(extraRoles);

        for (var entry : effectiveRoles.entrySet()) {
            String role = entry.getKey();
            String target = entry.getValue();
            if (!sampleRoles.contains(role)) {
                continue;
            }
            var roofToken = MaterialPresets.roofRoleToken(role, target);
            if (roofToken.isPresent()) {
                tokens.add(roofToken.get());
            } else if (woodSet.contains(target)) {
                for (String source : roleWood.getOrDefault(role, Set.of())) {
                    if (!source.equals(target)) {
                        tokens.add("@" + role + "=%" + source + "_to_" + target);
                    }
                }
            } else if (stoneSet.contains(target)) {
                for (String source : roleStone.getOrDefault(role, Set.of())) {
                    if (!source.equals(target)) {
                        tokens.add("@" + role + "=%" + source + "_to_" + target);
                    }
                }
            } else if (glassSet.contains(target)) {
                for (String source : roleGlass.getOrDefault(role, Set.of())) {
                    if (!source.equals(target)) {
                        tokens.add("@" + role + "=%" + source + "_to_" + target);
                    }
                }
            } else if (foliageSet.contains(target)) {
                for (String source : roleFoliage.getOrDefault(role, Set.of())) {
                    if (!source.equals(target)) {
                        tokens.add("@" + role + "=%" + source + "_to_" + target);
                    }
                }
            } else {
                tokens.add("@" + role + "=" + target);
            }
        }

        if (sampleRoles.contains("roof")) {
            MaterialPresets.roofRoleToken("roof", roofFamily).ifPresent(tokens::add);
        }

        if (!customRules.isEmpty()) {
            for (String token : customRules.split("\\s+")) {
                if (token.isEmpty()) {
                    continue;
                }
                if (token.startsWith("@")) {
                    int eq = token.indexOf('=');
                    if (eq > 1 && !sampleRoles.contains(token.substring(1, eq))) {
                        continue;
                    }
                }
                tokens.add(token);
            }
        }

        if (wood != null && woodSet.contains(wood)) {
            for (String source : allWood) {
                if (!source.equals(wood) || themePreset != null) {
                    tokens.add(source + "_to_" + wood);
                }
            }
        }
        if (stone != null && stoneSet.contains(stone)) {
            for (String source : allStone) {
                if (!source.equals(stone) || themePreset != null) {
                    tokens.add(source + "_to_" + stone);
                }
            }
        }
        if (glass != null && !glassMatchedRole && glassSet.contains(glass)) {
            for (String source : allGlass) {
                if (!source.equals(glass)) {
                    tokens.add(source + "_to_" + glass);
                }
            }
        }
        if (foliage != null && !foliageMatchedRole && foliageSet.contains(foliage)) {
            for (String source : allFoliage) {
                if (!source.equals(foliage)) {
                    tokens.add(source + "_to_" + foliage);
                }
            }
        }
        if (themePreset != null && MaterialPresets.isTheme(themePreset)) {
            tokens.add(themePreset);
        }
        if (weathering.isEnabled()) {
            tokens.add(weathering.presetName());
            if (seedOverride != null) {
                tokens.add("seed=" + seedOverride);
            } else if (seedMode == VariationSeedMode.WORLD_COORDS) {
                tokens.add("seed=world");
            } else {
                tokens.add("seed=random");
            }
        }
        return List.copyOf(tokens);
    }

    public String summary() {
        var parts = new ArrayList<String>();
        if (themePreset != null) parts.add("theme=" + themePreset.replaceFirst("^theme_", ""));
        if (wall != null) parts.add("wall=" + wall);
        if (roof != null) parts.add("roof=" + roof);
        if (roofFamily != null) parts.add("roof_family=" + roofFamily);
        if (frame != null) parts.add("frame=" + frame);
        if (trim != null) parts.add("trim=" + trim);
        if (floor != null) parts.add("floor=" + floor);
        if (glass != null) parts.add("glass=" + glass);
        if (foliage != null) parts.add("foliage=" + foliage);
        if (wood != null) parts.add("wood=" + wood);
        if (stone != null) parts.add("stone=" + stone);
        if (weathering.isEnabled()) {
            parts.add("weather=" + weathering.serializedName());
        }
        return parts.isEmpty() ? "(empty)" : String.join(", ", parts);
    }

    public static MaterialPalette parseSpec(String id, String spec) {
        String displayName = id;
        String themePreset = null;
        String wood = null;
        String stone = null;
        String wall = null;
        String roof = null;
        String roofFamily = null;
        String frame = null;
        String trim = null;
        String floor = null;
        String glass = null;
        String foliage = null;
        var extraRoles = new LinkedHashMap<String, String>();
        var customTokens = new ArrayList<String>();
        WeatheringMode weathering = WeatheringMode.OFF;
        VariationSeedMode seedMode = VariationSeedMode.PER_PLACEMENT;

        if (spec != null && !spec.isBlank()) {
            for (String raw : spec.strip().split("\\s+")) {
                if (raw.isEmpty()) continue;
                int eq = raw.indexOf('=');
                if (eq < 0) {
                    if (MaterialPresets.isTheme(raw)) {
                        themePreset = raw;
                    } else if (WeatheringPresets.isWeathering(raw)) {
                        weathering = WeatheringMode.fromName(raw).orElse(WeatheringMode.OFF);
                    } else {
                        customTokens.add(raw);
                    }
                    continue;
                }
                String rawKey = raw.substring(0, eq).toLowerCase(Locale.ROOT);
                String key = rawKey.startsWith("@") && rawKey.length() > 1 ? rawKey.substring(1) : rawKey;
                String val = raw.substring(eq + 1);
                if (val.isEmpty()) {
                    throw new IllegalArgumentException("Empty value for palette field: " + rawKey);
                }
                switch (key) {
                    case "name", "display" -> displayName = val.replace('_', ' ');
                    case "theme" -> {
                        String themeName = val.startsWith("theme_") ? val : "theme_" + val;
                        if (!MaterialPresets.isTheme(themeName)) {
                            throw new IllegalArgumentException("Unknown theme: " + val);
                        }
                        themePreset = themeName;
                    }
                    case "wood" -> wood = val;
                    case "stone" -> stone = val;
                    case "wall" -> wall = val;
                    case "roof" -> roof = val;
                    case "roof_family" -> roofFamily = val;
                    case "frame" -> frame = val;
                    case "trim" -> trim = val;
                    case "floor" -> floor = val;
                    case "glass", "window" -> glass = val;
                    case "foliage", "leaves" -> foliage = val;
                    case "weather", "weathering" -> weathering = WeatheringMode.fromName(val)
                            .orElseThrow(() -> new IllegalArgumentException("Unknown weathering mode: " + val));
                    case "seed", "seedmode", "seed_mode" -> seedMode = VariationSeedMode.fromName(val)
                            .orElseThrow(() -> new IllegalArgumentException("Unknown seed mode: " + val));
                    default -> {
                        if (rawKey.startsWith("@") && rawKey.length() > 1) {
                            extraRoles.put(key, val);
                        } else {
                            customTokens.add(raw);
                        }
                    }
                }
            }
        }
        return new MaterialPalette(
                id, displayName, themePreset, wood, stone,
                wall, roof, frame, trim, floor, glass, foliage,
                extraRoles, String.join(" ", customTokens), weathering, seedMode, roofFamily);
    }

    private static String normalize(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }
}

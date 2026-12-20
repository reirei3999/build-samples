package dev.buildsamples.client;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.swap.MaterialPalette;
import dev.buildsamples.swap.MaterialPresets;
import dev.buildsamples.swap.VariationSeedMode;
import dev.buildsamples.swap.WeatheringMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class MaterialOverrideConfig {
    private String activePaletteId;
    private String themePreset;
    private String woodTarget;
    private String stoneTarget;
    private String roofFamily;
    private final Map<String, String> roleTargets = new LinkedHashMap<>();
    private final Map<String, String> mixes = new LinkedHashMap<>();
    private String customRules = "";
    private WeatheringMode weatheringMode = WeatheringMode.OFF;
    private VariationSeedMode variationSeedMode = VariationSeedMode.PER_PLACEMENT;
    private long variationSeed = 1L;

    public String activePaletteId() {
        return activePaletteId;
    }

    public void setActivePaletteId(String activePaletteId) {
        this.activePaletteId = normalize(activePaletteId);
    }

    public String themePreset() {
        return themePreset;
    }

    public void setThemePreset(String themePreset) {
        this.themePreset = normalize(themePreset);
    }

    public String woodTarget() {
        return woodTarget;
    }

    public void setWoodTarget(String woodTarget) {
        this.woodTarget = normalize(woodTarget);
    }

    public String stoneTarget() {
        return stoneTarget;
    }

    public void setStoneTarget(String stoneTarget) {
        this.stoneTarget = normalize(stoneTarget);
    }

    public String roofFamily() {
        return roofFamily;
    }

    public void setRoofFamily(String family) {
        roofFamily = normalize(family);
    }

    public Map<String, String> roleTargets() {
        return Map.copyOf(roleTargets);
    }

    public String roleTarget(String role) {
        String target = roleTargets.get(role);
        return target == null && "roof".equals(role) ? roofFamily : target;
    }

    public String roofOverride() {
        return roleTargets.get("roof");
    }

    public void setRoleTarget(String role, String target) {
        String normalized = normalize(target);
        if (normalized == null) {
            roleTargets.remove(role);
        } else {
            roleTargets.put(role, normalized);
        }
    }

    public String mix(String scope) {
        return mixes.getOrDefault(scope, "");
    }

    public void setMix(String scope, String value) {
        String normalized = normalize(value);
        if (normalized == null) {
            mixes.remove(scope);
        } else {
            mixes.put(scope, normalized);
        }
    }

    public String customRules() {
        return customRules;
    }

    public void setCustomRules(String customRules) {
        this.customRules = customRules == null ? "" : customRules.strip();
    }

    public WeatheringMode weatheringMode() {
        return weatheringMode;
    }

    public void setWeatheringMode(WeatheringMode mode) {
        this.weatheringMode = mode == null ? WeatheringMode.OFF : mode;
    }

    public void cycleWeatheringMode() {
        this.weatheringMode = weatheringMode.next();
    }

    public VariationSeedMode variationSeedMode() {
        return variationSeedMode;
    }

    public void setVariationSeedMode(VariationSeedMode mode) {
        this.variationSeedMode = mode == null ? VariationSeedMode.PER_PLACEMENT : mode;
    }

    public void toggleVariationSeedMode() {
        this.variationSeedMode = variationSeedMode.toggle();
    }

    public long variationSeed() {
        return variationSeed;
    }

    public void setVariationSeed(long seed) {
        this.variationSeed = seed;
    }

    public long advanceVariationSeed() {
        variationSeed = variationSeed == Long.MAX_VALUE ? 1L : variationSeed + 1L;
        return variationSeed;
    }

    public void applyPalette(MaterialPalette palette) {
        reset();
        if (palette == null) {
            return;
        }
        this.activePaletteId = palette.id();
        this.themePreset = palette.themePreset();
        this.woodTarget = palette.wood();
        this.stoneTarget = palette.stone();
        this.roofFamily = palette.roofFamily();
        palette.allRoleTargets().forEach(this::setRoleTarget);
        this.customRules = palette.customRules();
        this.weatheringMode = palette.weathering();
        this.variationSeedMode = palette.seedMode();
    }

    public MaterialPalette toPalette(String id, String displayName) {
        var extraRoles = new LinkedHashMap<String, String>();
        for (var entry : roleTargets.entrySet()) {
            if (!MaterialPalette.CORE_ROLES.contains(entry.getKey())) {
                extraRoles.put(entry.getKey(), entry.getValue());
            }
        }
        return new MaterialPalette(
                id,
                displayName,
                themePreset,
                woodTarget,
                stoneTarget,
                roleTargets.get("wall"),
                roleTargets.get("roof"),
                roleTargets.get("frame"),
                roleTargets.get("trim"),
                roleTargets.get("floor"),
                roleTargets.get("glass"),
                roleTargets.get("foliage"),
                extraRoles,
                customRules,
                weatheringMode,
                variationSeedMode,
                roofFamily);
    }

    public void reset() {
        activePaletteId = null;
        themePreset = null;
        woodTarget = null;
        stoneTarget = null;
        roofFamily = null;
        roleTargets.clear();
        mixes.clear();
        customRules = "";
        weatheringMode = WeatheringMode.OFF;
        variationSeedMode = VariationSeedMode.PER_PLACEMENT;
        variationSeed = 1L;
    }

    public boolean hasAnyOverrides() {
        return activePaletteId != null || themePreset != null || woodTarget != null || stoneTarget != null || roofFamily != null
                || !roleTargets.isEmpty() || !mixes.isEmpty() || !customRules.isEmpty() || weatheringMode.isEnabled();
    }

    public List<String> buildRuleTokens(BuildingSample sample) {
        if (sample == null) {
            return List.of();
        }
        return buildGroupRuleTokens(List.of(sample));
    }

    List<String> buildGroupRuleTokens(List<BuildingSample> samples) {
        var tokens = new ArrayList<String>();
        boolean hasTheme = themePreset != null && MaterialPresets.isTheme(themePreset);
        Set<String> sampleRoles = new LinkedHashSet<>();
        Set<String> sampleParts = new LinkedHashSet<>();
        Set<String> allWoodFamilies = new LinkedHashSet<>();
        Set<String> allStoneFamilies = new LinkedHashSet<>();
        Set<String> allGlassFamilies = new LinkedHashSet<>();
        Set<String> allFoliageFamilies = new LinkedHashSet<>();
        Map<String, Set<String>> roleWoodFamilies = new LinkedHashMap<>();
        Map<String, Set<String>> roleStoneFamilies = new LinkedHashMap<>();
        Map<String, Set<String>> roleGlassFamilies = new LinkedHashMap<>();
        Map<String, Set<String>> roleFoliageFamilies = new LinkedHashMap<>();

        Iterable<BuildingSample.Cell> cells = () -> samples.stream().flatMap(sample -> sample.cells().stream()).iterator();
        for (var cell : cells) {
            if (!cell.part().isEmpty()) {
                sampleParts.add("part/" + cell.part());
            }
            String role = cell.role();
            boolean hasRole = role != null && !role.isEmpty();
            if (hasRole) {
                sampleRoles.add(role);
            }
            var block = cell.state().getBlock();
            MaterialPresets.woodFamilyOf(block).ifPresent(family -> {
                allWoodFamilies.add(family);
                if (hasRole) {
                    roleWoodFamilies.computeIfAbsent(role, ignored -> new LinkedHashSet<>()).add(family);
                }
            });
            MaterialPresets.stoneFamilyOf(block).ifPresent(family -> {
                allStoneFamilies.add(family);
                if (hasRole) {
                    roleStoneFamilies.computeIfAbsent(role, ignored -> new LinkedHashSet<>()).add(family);
                }
            });
            MaterialPresets.glassFamilyOf(block).ifPresent(family -> {
                allGlassFamilies.add(family);
                if (hasRole) {
                    roleGlassFamilies.computeIfAbsent(role, ignored -> new LinkedHashSet<>()).add(family);
                }
            });
            MaterialPresets.foliageFamilyOf(block).ifPresent(family -> {
                allFoliageFamilies.add(family);
                if (hasRole) {
                    roleFoliageFamilies.computeIfAbsent(role, ignored -> new LinkedHashSet<>()).add(family);
                }
            });
        }

        for (String scope : sampleParts) {
            if (mixes.containsKey(scope)) {
                tokens.add("@" + scope + "=" + mixes.get(scope));
            }
        }
        for (String scope : sampleRoles) {
            if (mixes.containsKey(scope)) {
                tokens.add("@" + scope + "=" + mixes.get(scope));
            }
        }

        // Role-specific overrides before global defaults
        var woodSet = Set.copyOf(MaterialPresets.woodFamilies());
        var stoneSet = Set.copyOf(MaterialPresets.stoneFamilies());
        var glassSet = Set.copyOf(MaterialPresets.glassFamilies());
        var foliageSet = Set.copyOf(MaterialPresets.foliageFamilies());

        var effectiveRoles = new LinkedHashMap<String, String>(roleTargets);
        String glassTarget = roleTargets.get("glass");
        boolean glassMatchedRole = false;
        if (glassTarget != null) {
            if (sampleRoles.contains("glass")) {
                glassMatchedRole = true;
            }
            if (sampleRoles.contains("window") && !effectiveRoles.containsKey("window")) {
                effectiveRoles.put("window", glassTarget);
                glassMatchedRole = true;
            }
        }
        String foliageTarget = roleTargets.get("foliage");
        boolean foliageMatchedRole = false;
        if (foliageTarget != null) {
            for (String foliageRole : List.of("foliage", "leaves", "plant")) {
                if (sampleRoles.contains(foliageRole)) {
                    effectiveRoles.putIfAbsent(foliageRole, foliageTarget);
                    foliageMatchedRole = true;
                }
            }
        }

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
                for (String source : roleWoodFamilies.getOrDefault(role, Set.of())) {
                    tokens.add("@" + role + "=%" + source + "_to_" + target);
                }
            } else if (stoneSet.contains(target)) {
                for (String source : roleStoneFamilies.getOrDefault(role, Set.of())) {
                    tokens.add("@" + role + "=%" + source + "_to_" + target);
                }
            } else if (glassSet.contains(target)) {
                for (String source : roleGlassFamilies.getOrDefault(role, Set.of())) {
                    tokens.add("@" + role + "=%" + source + "_to_" + target);
                }
            } else if (foliageSet.contains(target)) {
                for (String source : roleFoliageFamilies.getOrDefault(role, Set.of())) {
                    tokens.add("@" + role + "=%" + source + "_to_" + target);
                }
            } else {
                tokens.add("@" + role + "=" + target);
            }
        }

        if (sampleRoles.contains("roof")) {
            MaterialPresets.roofRoleToken("roof", roofFamily).ifPresent(tokens::add);
        }

        // Optional custom rules (evaluated before global presets & theme so explicit rules win;
        // skip @role=... rules whose role does not exist on the currently selected sample)
        if (!customRules.isEmpty()) {
            for (String token : customRules.split("\\s+")) {
                if (token.isEmpty()) {
                    continue;
                }
                if (token.startsWith("@")) {
                    int eq = token.indexOf('=');
                    if (eq > 1 && !sampleRoles.contains(token.substring(1, eq))
                            && !sampleParts.contains(token.substring(1, eq))) {
                        continue;
                    }
                }
                tokens.add(token);
            }
        }

        // Global wood preset
        if (woodTarget != null && woodSet.contains(woodTarget)) {
            for (String source : allWoodFamilies) {
                if (!source.equals(woodTarget) || hasTheme) {
                    tokens.add(source + "_to_" + woodTarget);
                }
            }
        }

        // Global stone preset
        if (stoneTarget != null && stoneSet.contains(stoneTarget)) {
            for (String source : allStoneFamilies) {
                if (!source.equals(stoneTarget) || hasTheme) {
                    tokens.add(source + "_to_" + stoneTarget);
                }
            }
        }

        // Fallback global glass & foliage presets when a palette specifies them for samples without those role names
        if (glassTarget != null && !glassMatchedRole && glassSet.contains(glassTarget)) {
            for (String source : allGlassFamilies) {
                if (!source.equals(glassTarget) || hasTheme) {
                    tokens.add(source + "_to_" + glassTarget);
                }
            }
        }
        if (foliageTarget != null && !foliageMatchedRole && foliageSet.contains(foliageTarget)) {
            for (String source : allFoliageFamilies) {
                if (!source.equals(foliageTarget) || hasTheme) {
                    tokens.add(source + "_to_" + foliageTarget);
                }
            }
        }

        // Theme preset (lowest priority so role/custom/wood/stone overrides win on top of a theme)
        if (hasTheme) {
            tokens.add(themePreset);
        }

        // Weathering post-pass + deterministic per-placement or world-coordinate seed
        if (weatheringMode.isEnabled()) {
            tokens.add(weatheringMode.presetName());
            if (variationSeedMode == VariationSeedMode.WORLD_COORDS) {
                tokens.add("seed=world");
            } else {
                tokens.add("seed=" + variationSeed);
            }
        }
        return List.copyOf(tokens);
    }

    public String summaryText() {
        var parts = new ArrayList<String>();
        if (activePaletteId != null) {
            parts.add("Set:" + activePaletteId);
        }
        if (themePreset != null) {
            parts.add("Theme:" + themePreset.replaceFirst("^theme_", ""));
        }
        if (woodTarget != null) {
            parts.add("Wood:" + woodTarget);
        }
        if (stoneTarget != null) {
            parts.add("Stone:" + stoneTarget);
        }
        if (roofFamily != null) {
            parts.add("Roof:" + roofFamily);
        }
        roleTargets.forEach((role, target) -> parts.add("@" + role + ":" + target));
        mixes.keySet().forEach(scope -> parts.add("@" + scope));
        if (!customRules.isEmpty()) {
            parts.add("Custom");
        }
        if (weatheringMode.isEnabled()) {
            String seedTag = variationSeedMode == VariationSeedMode.WORLD_COORDS
                    ? "World" : "#" + variationSeed;
            parts.add("W:" + weatheringMode.serializedName() + "(" + seedTag + ")");
        }
        return parts.isEmpty() ? "Default" : String.join(" | ", parts);
    }

    private static String normalize(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }
}

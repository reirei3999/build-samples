package dev.buildsamples.client;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.swap.MaterialPresets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class MaterialOverrideConfig {
    private String themePreset;
    private String woodTarget;
    private String stoneTarget;
    private final Map<String, String> roleTargets = new LinkedHashMap<>();
    private final Map<String, String> mixes = new LinkedHashMap<>();
    private String customRules = "";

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

    public Map<String, String> roleTargets() {
        return Map.copyOf(roleTargets);
    }

    public String roleTarget(String role) {
        return roleTargets.get(role);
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

    public void reset() {
        themePreset = null;
        woodTarget = null;
        stoneTarget = null;
        roleTargets.clear();
        mixes.clear();
        customRules = "";
    }

    public boolean hasAnyOverrides() {
        return themePreset != null || woodTarget != null || stoneTarget != null
                || !roleTargets.isEmpty() || !mixes.isEmpty() || !customRules.isEmpty();
    }

    public List<String> buildRuleTokens(BuildingSample sample) {
        if (sample == null) {
            return List.of();
        }
        return buildGroupRuleTokens(List.of(sample));
    }

    List<String> buildGroupRuleTokens(List<BuildingSample> samples) {
        var tokens = new ArrayList<String>();
        Set<String> sampleRoles = new LinkedHashSet<>();
        Set<String> sampleParts = new LinkedHashSet<>();
        Set<String> allWoodFamilies = new LinkedHashSet<>();
        Set<String> allStoneFamilies = new LinkedHashSet<>();
        Map<String, Set<String>> roleWoodFamilies = new LinkedHashMap<>();
        Map<String, Set<String>> roleStoneFamilies = new LinkedHashMap<>();

        Iterable<BuildingSample.Cell> cells = () -> samples.stream().flatMap(sample -> sample.cells().stream()).iterator();
        for (var cell : cells) {
            if (!cell.part().isEmpty()) {
                sampleParts.add("part/" + cell.part());
            }
            String role = cell.role();
            if (role != null && !role.isEmpty()) {
                sampleRoles.add(role);
            }
            var block = cell.state().getBlock();
            MaterialPresets.woodFamilyOf(block).ifPresent(family -> {
                allWoodFamilies.add(family);
                if (role != null && !role.isEmpty()) {
                    roleWoodFamilies.computeIfAbsent(role, ignored -> new LinkedHashSet<>()).add(family);
                }
            });
            MaterialPresets.stoneFamilyOf(block).ifPresent(family -> {
                allStoneFamilies.add(family);
                if (role != null && !role.isEmpty()) {
                    roleStoneFamilies.computeIfAbsent(role, ignored -> new LinkedHashSet<>()).add(family);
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
        for (var entry : roleTargets.entrySet()) {
            String role = entry.getKey();
            String target = entry.getValue();
            if (!sampleRoles.contains(role)) {
                continue;
            }
            if (woodSet.contains(target)) {
                for (String source : roleWoodFamilies.getOrDefault(role, Set.of())) {
                    tokens.add("@" + role + "=%" + source + "_to_" + target);
                }
            } else if (stoneSet.contains(target)) {
                for (String source : roleStoneFamilies.getOrDefault(role, Set.of())) {
                    tokens.add("@" + role + "=%" + source + "_to_" + target);
                }
            } else {
                tokens.add("@" + role + "=" + target);
            }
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
                if (!source.equals(woodTarget)) {
                    tokens.add(source + "_to_" + woodTarget);
                }
            }
        }

        // Global stone preset
        if (stoneTarget != null && stoneSet.contains(stoneTarget)) {
            for (String source : allStoneFamilies) {
                if (!source.equals(stoneTarget)) {
                    tokens.add(source + "_to_" + stoneTarget);
                }
            }
        }

        // Theme preset (lowest priority so role/custom/wood/stone overrides win on top of a theme)
        if (themePreset != null && MaterialPresets.isTheme(themePreset)) {
            tokens.add(themePreset);
        }
        return List.copyOf(tokens);
    }

    public String summaryText() {
        var parts = new ArrayList<String>();
        if (themePreset != null) {
            parts.add("Theme:" + themePreset.replaceFirst("^theme_", ""));
        }
        if (woodTarget != null) {
            parts.add("Wood:" + woodTarget);
        }
        if (stoneTarget != null) {
            parts.add("Stone:" + stoneTarget);
        }
        roleTargets.forEach((role, target) -> parts.add("@" + role + ":" + target));
        mixes.keySet().forEach(scope -> parts.add("@" + scope));
        if (!customRules.isEmpty()) {
            parts.add("Custom");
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

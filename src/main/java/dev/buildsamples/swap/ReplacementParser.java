package dev.buildsamples.swap;

import dev.buildsamples.api.BuildingSample;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

public final class ReplacementParser {
    private ReplacementParser() {}

    public static List<Replacement> parse(String rawRules, BuildingSample sample, HolderLookup.Provider registries) {
        if (rawRules == null || rawRules.isBlank()) {
            return List.of();
        }
        return parse(List.of(rawRules.strip().split("\\s+")), sample, registries);
    }

    public static List<Replacement> parse(List<String> tokens, BuildingSample sample, HolderLookup.Provider registries) {
        if (tokens == null || tokens.isEmpty()) {
            return List.of();
        }
        var rules = new ArrayList<Replacement>(tokens.size());
        for (String raw : tokens) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String token = raw.strip();
            String[] pair = token.split("=", -1);
            if (pair.length == 1) {
                if (sample == null && MaterialPresets.isTheme(token)) {
                    throw new IllegalArgumentException(
                            "Theme presets require sample roles and are only available during placement");
                }
                rules.add(MaterialPresets.find(token)
                        .orElseThrow(() -> new IllegalArgumentException("Unknown material preset: " + token)));
            } else if (pair.length == 2 && !pair[0].isEmpty() && !pair[1].isEmpty()) {
                rules.add(parseReplacement(registries, sample, pair[0], pair[1]));
            } else {
                throw new IllegalArgumentException("Expected source=target or a named preset: " + token);
            }
        }
        return List.copyOf(rules);
    }

    public static List<Replacement> parseForScatter(List<String> tokens, BuildingSample sample,
                                                    HolderLookup.Provider registries) {
        var applicable = tokens.stream().filter(token -> {
            String role = scatterRole(token);
            return role == null || sample.cells().stream().anyMatch(cell -> role.equals(cell.role()));
        }).toList();
        return parse(applicable, sample, registries);
    }

    public static void validateScatterRoles(List<String> tokens, List<BuildingSample> candidates) {
        var missing = new LinkedHashSet<String>();
        for (String token : tokens) {
            String role = scatterRole(token);
            if (role != null) {
                missing.add(role);
            }
        }
        if (missing.isEmpty()) {
            return;
        }
        for (var sample : candidates) {
            for (var cell : sample.cells()) {
                if (missing.remove(cell.role()) && missing.isEmpty()) {
                    return;
                }
            }
        }
        throw new IllegalArgumentException("Unknown role for scatter group: @" + missing.getFirst());
    }

    private static String scatterRole(String raw) {
        if (raw == null) {
            return null;
        }
        String token = raw.strip();
        int equals = token.indexOf('=');
        return token.startsWith("@") && equals > 1 ? token.substring(1, equals) : null;
    }

    private static Replacement parseReplacement(HolderLookup.Provider registries, BuildingSample sample,
                                                String from, String to) {
        if (from.startsWith("@")) {
            String role = from.substring(1);
            if (sample == null) {
                throw new IllegalArgumentException("Sample roles are only available during placement");
            }
            if (role.isEmpty() || sample.cells().stream().noneMatch(cell -> cell.role().equals(role))) {
                throw new IllegalArgumentException("Unknown role for " + sample.id() + ": " + from);
            }
            if (to.startsWith("%")) {
                var preset = MaterialPresets.find(to.substring(1))
                        .orElseThrow(() -> new IllegalArgumentException("Unknown material preset: " + to));
                return Replacement.forRole(role, preset);
            }
            return Replacement.role(role, block(to));
        }
        if (from.startsWith("#")) {
            var tag = TagKey.create(Registries.BLOCK, identifier(from.substring(1)));
            if (registries != null && registries.lookupOrThrow(Registries.BLOCK).get(tag).isEmpty()) {
                throw new IllegalArgumentException("Unknown block tag: " + from);
            }
            return Replacement.tag(tag, block(to));
        }
        return Replacement.block(block(from), block(to));
    }

    private static Identifier identifier(String text) {
        var id = Identifier.tryParse(text);
        if (text.isEmpty() || id == null || id.getPath().isEmpty()) {
            throw new IllegalArgumentException("Invalid ID: " + text);
        }
        return id;
    }

    private static Block block(String text) {
        return BuiltInRegistries.BLOCK.getOptional(identifier(text))
                .orElseThrow(() -> new IllegalArgumentException("Unknown block: " + text));
    }
}

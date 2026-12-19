package dev.buildsamples.swap;

import dev.buildsamples.api.BuildingSample;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

public final class ReplacementParser {
    private static final String PALETTE_PREFIX = "palette:";
    private static final String SEED_PREFIX = "seed=";
    private static final int MAX_PALETTE_DEPTH = 4;
    private static final int MAX_EXPANDED_TOKENS = 256;

    private ReplacementParser() {}

    public static List<Replacement> parse(String rawRules, BuildingSample sample, HolderLookup.Provider registries) {
        return parse(rawRules, sample, registries, null);
    }

    public static List<Replacement> parse(String rawRules, BuildingSample sample, HolderLookup.Provider registries,
                                          MaterialPaletteStore paletteStore) {
        if (rawRules == null || rawRules.isBlank()) {
            return List.of();
        }
        return parse(List.of(rawRules.strip().split("\\s+")), sample, registries, paletteStore);
    }

    public static List<Replacement> parse(List<String> tokens, BuildingSample sample, HolderLookup.Provider registries) {
        return parse(tokens, sample, registries, null);
    }

    public static List<Replacement> parse(List<String> tokens, BuildingSample sample, HolderLookup.Provider registries,
                                          MaterialPaletteStore paletteStore) {
        if (tokens == null || tokens.isEmpty()) {
            return List.of();
        }
        boolean hasExplicitSeed = tokens.stream().anyMatch(t -> t != null && isSeedToken(t.strip()));
        var expanded = new ArrayList<String>(tokens.size());
        expandPalettes(tokens, sample, paletteStore, new HashSet<>(), 0, hasExplicitSeed, expanded);
        long seed = extractSeed(expanded);

        var rules = new ArrayList<Replacement>(expanded.size());
        for (String token : expanded) {
            if (isSeedToken(token)) {
                continue;
            }
            String[] pair = token.split("=", -1);
            if (pair.length == 1) {
                if (sample == null && MaterialPresets.isTheme(token)) {
                    throw new IllegalArgumentException(
                            "Theme presets require sample roles and are only available during placement");
                }
                if (WeatheringPresets.isWeathering(token)) {
                    rules.add(WeatheringPresets.find(token, seed)
                            .orElseThrow(() -> new IllegalArgumentException("Unknown weathering preset: " + token)));
                } else {
                    rules.add(MaterialPresets.find(token)
                            .orElseThrow(() -> new IllegalArgumentException("Unknown material preset: " + token)));
                }
            } else if (pair.length == 2 && !pair[0].isEmpty() && !pair[1].isEmpty()) {
                rules.add(parseReplacement(registries, sample, pair[0], pair[1], seed));
            } else {
                throw new IllegalArgumentException("Expected source=target or a named preset: " + token);
            }
        }
        return List.copyOf(rules);
    }

    private static void expandPalettes(List<String> tokens, BuildingSample sample, MaterialPaletteStore paletteStore,
                                       Set<String> visitedPalettes, int depth, boolean suppressPaletteSeed, List<String> out) {
        if (depth > MAX_PALETTE_DEPTH) {
            throw new IllegalArgumentException("Material palette nesting exceeds maximum depth of " + MAX_PALETTE_DEPTH);
        }
        for (String raw : tokens) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String token = raw.strip();
            if (depth > 0 && suppressPaletteSeed && isSeedToken(token)) {
                continue;
            }
            if (token.startsWith(PALETTE_PREFIX)) {
                String paletteId = token.substring(PALETTE_PREFIX.length());
                if (sample == null) {
                    throw new IllegalArgumentException(
                            "Material palettes require sample roles and are only available during placement");
                }
                String validId = MaterialPalette.validateId(paletteId);
                if (!visitedPalettes.add(validId)) {
                    throw new IllegalArgumentException("Cyclic palette reference: " + validId);
                }
                MaterialPalette palette = loadPalette(paletteStore, validId);
                expandPalettes(palette.toRuleTokens(sample, null), sample, paletteStore, visitedPalettes,
                        depth + 1, suppressPaletteSeed, out);
                visitedPalettes.remove(validId);
            } else {
                if (out.size() >= MAX_EXPANDED_TOKENS) {
                    throw new IllegalArgumentException(
                            "Expanded replacement rules exceed maximum of " + MAX_EXPANDED_TOKENS + " tokens");
                }
                out.add(token);
            }
        }
    }

    private static MaterialPalette loadPalette(MaterialPaletteStore paletteStore, String id) {
        MaterialPaletteStore resolved = paletteStore != null ? paletteStore : MaterialPaletteStore.defaultStore();
        try {
            return resolved.find(id)
                    .orElseThrow(() -> new IllegalArgumentException("Unknown material palette: " + id));
        } catch (IOException e) {
            throw new IllegalArgumentException("Could not load material palette '" + id + "': " + e.getMessage());
        }
    }

    private static boolean isSeedToken(String token) {
        return token.toLowerCase(Locale.ROOT).startsWith(SEED_PREFIX);
    }

    private static long extractSeed(List<String> tokens) {
        long seed = 0L;
        for (String token : tokens) {
            if (!isSeedToken(token)) {
                continue;
            }
            String rawValue = token.substring(SEED_PREFIX.length()).strip().toLowerCase(Locale.ROOT);
            if (rawValue.isEmpty() || rawValue.equals("world")) {
                seed = 0L;
            } else if (rawValue.equals("random")) {
                seed = ThreadLocalRandom.current().nextLong();
            } else {
                try {
                    seed = Long.parseLong(rawValue);
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("Invalid variation seed: " + token);
                }
            }
        }
        return seed;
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
                                                String from, String to, long seed) {
        if (from.startsWith("@")) {
            String role = from.substring(1);
            if (sample == null) {
                throw new IllegalArgumentException("Sample roles are only available during placement");
            }
            if (role.isEmpty() || sample.cells().stream().noneMatch(cell -> cell.role().equals(role))) {
                throw new IllegalArgumentException("Unknown role for " + sample.id() + ": " + from);
            }
            if (to.startsWith("%")) {
                String presetName = to.substring(1);
                var preset = WeatheringPresets.isWeathering(presetName)
                        ? WeatheringPresets.find(presetName, seed)
                                .orElseThrow(() -> new IllegalArgumentException("Unknown weathering preset: " + to))
                        : MaterialPresets.find(presetName)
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

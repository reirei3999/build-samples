package dev.buildsamples.swap;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class WeatheringPresets {
    private static final List<String> NAMES = buildNames();
    private static final Map<WeatheringMode, Map<Block, List<WeightedVariant>>> TABLES = buildTables();

    private WeatheringPresets() {}

    public static List<String> names() {
        return NAMES;
    }

    public static boolean isWeathering(String name) {
        return WeatheringMode.fromName(name).filter(WeatheringMode::isEnabled)
                .map(mode -> mode.presetName().equals(name))
                .orElse(false);
    }

    public static Optional<Replacement> find(String name) {
        return find(name, 0L);
    }

    public static Optional<Replacement> find(String name, long seed) {
        if (!isWeathering(name)) {
            return Optional.empty();
        }
        return WeatheringMode.fromName(name).map(mode -> forMode(mode, seed));
    }

    public static Replacement forMode(WeatheringMode mode, long seed) {
        if (mode == null || !mode.isEnabled()) {
            return (state, role) -> Optional.empty();
        }
        Map<Block, List<WeightedVariant>> table = TABLES.getOrDefault(mode, Map.of());
        return new WeatheringReplacement(table, seed);
    }

    static long mixHash(BlockPos pos, long seed) {
        long h = seed * 0x9E3779B97F4A7C15L + 0x517CC1B727220A95L;
        h ^= pos.getX() * 0xBF58476D1CE4E5B9L;
        h = Long.rotateLeft(h, 27) * 0x94D049BB133111EBL;
        h ^= pos.getY() * 0x9E3779B97F4A7C15L;
        h = Long.rotateLeft(h, 31) * 0xBF58476D1CE4E5B9L;
        h ^= pos.getZ() * 0x94D049BB133111EBL;
        h ^= (h >>> 30);
        h *= 0xBF58476D1CE4E5B9L;
        h ^= (h >>> 27);
        h *= 0x94D049BB133111EBL;
        h ^= (h >>> 31);
        return h;
    }

    private static double roll(BlockPos pos, long seed) {
        return (mixHash(pos, seed) >>> 11) * 0x1.0p-53d;
    }

    private static List<String> buildNames() {
        var list = new ArrayList<String>();
        for (WeatheringMode mode : WeatheringMode.values()) {
            if (mode.isEnabled()) {
                list.add(mode.presetName());
            }
        }
        return List.copyOf(list);
    }

    private static Map<WeatheringMode, Map<Block, List<WeightedVariant>>> buildTables() {
        var tables = new EnumMap<WeatheringMode, Map<Block, List<WeightedVariant>>>(WeatheringMode.class);
        tables.put(WeatheringMode.SUBTLE, buildTable(0.10, 0.05, 0.04, 0.06, 0.08));
        tables.put(WeatheringMode.CRACKED, buildTable(0.28, 0.04, 0.08, 0.08, 0.05));
        tables.put(WeatheringMode.MOSSY, buildTable(0.08, 0.28, 0.06, 0.12, 0.10));
        tables.put(WeatheringMode.WEATHERED, buildTable(0.18, 0.16, 0.10, 0.18, 0.12));
        tables.put(WeatheringMode.OVERGROWN, buildTable(0.14, 0.36, 0.10, 0.22, 0.18));
        return tables;
    }

    private static Map<Block, List<WeightedVariant>> buildTable(
            double crackRate, double mossRate, double wearRate, double copperRate, double accentRate) {
        var map = new HashMap<Block, List<WeightedVariant>>();

        // Stone bricks (full + shapes)
        add(map, "stone_bricks",
                v("cracked_stone_bricks", crackRate),
                v("mossy_stone_bricks", mossRate),
                v("cobblestone", wearRate * 0.7),
                v("andesite", wearRate * 0.4));
        for (String shape : List.of("stairs", "slab", "wall")) {
            add(map, "stone_brick_" + shape,
                    v("mossy_stone_brick_" + shape, mossRate),
                    v("cobblestone_" + shape, (crackRate + wearRate) * 0.45),
                    v("andesite_" + shape, wearRate * 0.35));
        }

        // Mossy stone bricks (blend back subtly so moss isn't uniform)
        add(map, "mossy_stone_bricks",
                v("cracked_stone_bricks", crackRate * 0.8),
                v("stone_bricks", wearRate * 0.8),
                v("mossy_cobblestone", mossRate * 0.4));
        for (String shape : List.of("stairs", "slab", "wall")) {
            add(map, "mossy_stone_brick_" + shape,
                    v("stone_brick_" + shape, wearRate * 0.7),
                    v("mossy_cobblestone_" + shape, mossRate * 0.35));
        }

        // Cobblestone (full + shapes)
        add(map, "cobblestone",
                v("mossy_cobblestone", mossRate),
                v("andesite", wearRate + crackRate * 0.35),
                v("stone", wearRate * 0.6),
                v("tuff", wearRate * 0.3));
        for (String shape : List.of("stairs", "slab", "wall")) {
            add(map, "cobblestone_" + shape,
                    v("mossy_cobblestone_" + shape, mossRate),
                    v("andesite_" + shape, wearRate * 0.8));
        }

        // Stone
        add(map, "stone",
                v("andesite", wearRate + crackRate * 0.4),
                v("cobblestone", crackRate * 0.5),
                v("mossy_cobblestone", mossRate * 0.4),
                v("tuff", wearRate * 0.3));
        for (String shape : List.of("stairs", "slab")) {
            add(map, "stone_" + shape,
                    v("andesite_" + shape, wearRate + crackRate * 0.3),
                    v("cobblestone_" + shape, crackRate * 0.4));
        }

        // Deepslate bricks & tiles & cobbled
        add(map, "deepslate_bricks",
                v("cracked_deepslate_bricks", crackRate),
                v("cobbled_deepslate", wearRate + mossRate * 0.3),
                v("deepslate_tiles", accentRate * 0.5));
        for (String shape : List.of("stairs", "slab", "wall")) {
            add(map, "deepslate_brick_" + shape,
                    v("cobbled_deepslate_" + shape, (crackRate + wearRate) * 0.5),
                    v("deepslate_tile_" + shape, accentRate * 0.4));
        }
        add(map, "deepslate_tiles",
                v("cracked_deepslate_tiles", crackRate),
                v("deepslate_bricks", wearRate + accentRate * 0.4),
                v("cobbled_deepslate", wearRate * 0.6));
        for (String shape : List.of("stairs", "slab", "wall")) {
            add(map, "deepslate_tile_" + shape,
                    v("deepslate_brick_" + shape, (crackRate + wearRate) * 0.45),
                    v("cobbled_deepslate_" + shape, wearRate * 0.4));
        }
        add(map, "cobbled_deepslate",
                v("deepslate_bricks", wearRate * 0.6),
                v("tuff", wearRate * 0.5 + mossRate * 0.2),
                v("polished_deepslate", accentRate * 0.3));

        // Polished blackstone bricks & blackstone
        add(map, "polished_blackstone_bricks",
                v("cracked_polished_blackstone_bricks", crackRate),
                v("blackstone", wearRate + mossRate * 0.25),
                v("polished_blackstone", accentRate * 0.4));
        for (String shape : List.of("stairs", "slab", "wall")) {
            add(map, "polished_blackstone_brick_" + shape,
                    v("blackstone_" + shape, (crackRate + wearRate) * 0.5),
                    v("polished_blackstone_" + shape, accentRate * 0.4));
        }

        // Nether bricks
        add(map, "nether_bricks",
                v("cracked_nether_bricks", crackRate),
                v("red_nether_bricks", accentRate * 0.6),
                v("blackstone", wearRate * 0.5));
        for (String shape : List.of("stairs", "slab", "wall")) {
            add(map, "nether_brick_" + shape,
                    v("red_nether_brick_" + shape, accentRate * 0.6));
        }

        // Clay bricks
        add(map, "bricks",
                v("granite", (crackRate + wearRate) * 0.45),
                v("polished_granite", accentRate * 0.5),
                v("terracotta", wearRate * 0.4));
        for (String shape : List.of("stairs", "slab", "wall")) {
            add(map, "brick_" + shape,
                    v("granite_" + shape, (crackRate + wearRate) * 0.4));
        }

        // Sandstone & red sandstone
        add(map, "sandstone",
                v("smooth_sandstone", wearRate + accentRate * 0.4),
                v("cut_sandstone", crackRate * 0.4));
        add(map, "red_sandstone",
                v("smooth_red_sandstone", wearRate + accentRate * 0.4),
                v("cut_red_sandstone", crackRate * 0.4));

        // Tuff bricks & tuff
        add(map, "tuff_bricks",
                v("tuff", crackRate * 0.6 + wearRate * 0.5),
                v("polished_tuff", accentRate * 0.5),
                v("mossy_cobblestone", mossRate * 0.35));
        for (String shape : List.of("stairs", "slab", "wall")) {
            add(map, "tuff_brick_" + shape,
                    v("tuff_" + shape, (crackRate + wearRate) * 0.45),
                    v("polished_tuff_" + shape, accentRate * 0.4));
        }

        // Copper weathering stages (unwaxed & waxed)
        addCopperSet(map, "", copperRate);
        addCopperSet(map, "waxed_", copperRate);

        // Subtle plank wear accents (full blocks only, preserving structural shapes)
        double woodAccent = Math.min(0.14, (wearRate + accentRate) * 0.45);
        add(map, "oak_planks", v("stripped_oak_wood", woodAccent));
        add(map, "spruce_planks", v("stripped_spruce_wood", woodAccent));
        add(map, "dark_oak_planks", v("stripped_dark_oak_wood", woodAccent));
        add(map, "birch_planks", v("stripped_birch_wood", woodAccent));
        add(map, "jungle_planks", v("stripped_jungle_wood", woodAccent));
        add(map, "acacia_planks", v("stripped_acacia_wood", woodAccent));
        add(map, "mangrove_planks", v("stripped_mangrove_wood", woodAccent));

        // Foliage accents (leaves to leaves keeps persistent/distance properties)
        double leafAccent = Math.min(0.28, accentRate + mossRate * 0.4);
        add(map, "oak_leaves",
                v("azalea_leaves", leafAccent * 0.7),
                v("flowering_azalea_leaves", leafAccent * 0.3));
        add(map, "spruce_leaves",
                v("dark_oak_leaves", leafAccent * 0.6),
                v("oak_leaves", leafAccent * 0.35));
        add(map, "birch_leaves",
                v("oak_leaves", leafAccent * 0.55),
                v("azalea_leaves", leafAccent * 0.35));
        add(map, "dark_oak_leaves",
                v("spruce_leaves", leafAccent * 0.55),
                v("oak_leaves", leafAccent * 0.35));
        add(map, "azalea_leaves",
                v("flowering_azalea_leaves", leafAccent * 0.5),
                v("oak_leaves", leafAccent * 0.4));

        return Map.copyOf(map);
    }

    private static void addCopperSet(Map<Block, List<WeightedVariant>> map, String prefix, double rate) {
        add(map, prefix + "copper_block",
                v(prefix + "exposed_copper", rate),
                v(prefix + "weathered_copper", rate * 0.6),
                v(prefix + "oxidized_copper", rate * 0.3));
        add(map, prefix + "exposed_copper",
                v(prefix + "weathered_copper", rate * 0.9),
                v(prefix + "oxidized_copper", rate * 0.4));
        for (String suffix : List.of("cut_copper", "cut_copper_stairs", "cut_copper_slab")) {
            add(map, prefix + suffix,
                    v(prefix + "exposed_" + suffix, rate),
                    v(prefix + "weathered_" + suffix, rate * 0.6),
                    v(prefix + "oxidized_" + suffix, rate * 0.3));
            add(map, prefix + "exposed_" + suffix,
                    v(prefix + "weathered_" + suffix, rate * 0.9),
                    v(prefix + "oxidized_" + suffix, rate * 0.4));
        }
    }

    private static void add(Map<Block, List<WeightedVariant>> map, String sourceName, VariantSpec... specs) {
        var source = BuiltInRegistries.BLOCK.getOptional(Identifier.withDefaultNamespace(sourceName));
        if (source.isEmpty()) {
            return;
        }
        var variants = new ArrayList<WeightedVariant>(specs.length);
        for (VariantSpec spec : specs) {
            if (spec.probability() <= 0.0) {
                continue;
            }
            BuiltInRegistries.BLOCK.getOptional(Identifier.withDefaultNamespace(spec.blockName()))
                    .ifPresent(block -> variants.add(new WeightedVariant(block, spec.probability())));
        }
        if (!variants.isEmpty()) {
            map.put(source.get(), List.copyOf(variants));
        }
    }

    private static VariantSpec v(String blockName, double probability) {
        return new VariantSpec(blockName, probability);
    }

    private record VariantSpec(String blockName, double probability) {}

    private record WeightedVariant(Block block, double probability) {}

    private record WeatheringReplacement(Map<Block, List<WeightedVariant>> table, long seed) implements Replacement {
        @Override
        public boolean isPostPass() {
            return true;
        }

        @Override
        public Optional<BlockState> replace(BlockState state, String role) {
            return replace(state, role, BlockPos.ZERO, 0L);
        }

        @Override
        public Optional<BlockState> replace(BlockState state, String role, BlockPos worldPos, long extraSeed) {
            var variants = table.get(state.getBlock());
            if (variants == null || variants.isEmpty()) {
                return Optional.empty();
            }
            double value = roll(worldPos == null ? BlockPos.ZERO : worldPos, seed ^ extraSeed);
            double cursor = 0.0;
            for (WeightedVariant variant : variants) {
                cursor += variant.probability();
                if (value < cursor) {
                    return Optional.of(variant.block().withPropertiesOf(state));
                }
            }
            return Optional.empty();
        }
    }
}

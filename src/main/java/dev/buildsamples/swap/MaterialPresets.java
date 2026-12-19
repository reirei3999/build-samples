package dev.buildsamples.swap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;

public final class MaterialPresets {
    private static final List<String> WOOD_SUFFIXES = List.of(
            "planks", "stairs", "slab", "fence", "fence_gate", "door", "trapdoor",
            "button", "pressure_plate", "sign", "wall_sign", "hanging_sign", "wall_hanging_sign");
    static final Map<String, Map<String, Block>> WOOD = woods();
    static final Map<String, Map<String, Block>> STONE = stones();
    static final Map<String, Map<String, Block>> GLASS = glasses();
    static final Map<String, Map<String, Block>> FOLIAGE = foliages();
    private static final List<String> ROOF_TARGETS = List.of("spruce", "dark_oak", "deepslate_tile",
            "copper", "brick", "nether_brick", "terracotta", "prismarine", "dark_prismarine");
    private static final String ROOF_PREFIX = "roof_to_";
    private static final Map<String, Map<String, Block>> ROOFS = roofs();
    private static final List<Map<String, Map<String, Block>>> FAMILIES = List.of(WOOD, STONE, GLASS, FOLIAGE);
    private static final List<String> SWAP_NAMES = namesFor(FAMILIES);

    private MaterialPresets() {}

    public static List<String> names() {
        return AllNames.NAMES;
    }

    public static List<String> swapNames() {
        return SWAP_NAMES;
    }

    public static List<String> themeNames() {
        return ThemePresets.names();
    }

    public static List<String> weatheringNames() {
        return WeatheringPresets.names();
    }

    public static boolean isTheme(String name) {
        return ThemePresets.names().contains(name);
    }

    public static boolean isWeathering(String name) {
        return WeatheringPresets.isWeathering(name);
    }

    private static final class AllNames {
        private static final List<String> NAMES = Stream.concat(
                Stream.concat(themeNames().stream(), weatheringNames().stream()),
                SWAP_NAMES.stream()).toList();
    }

    public static List<String> woodFamilies() {
        return List.copyOf(WOOD.keySet());
    }

    public static List<String> stoneFamilies() {
        return List.copyOf(STONE.keySet());
    }

    public static List<String> roofFamilies() {
        return ROOF_TARGETS;
    }

    public static Optional<Block> roofFamilyIcon(String family) {
        return Optional.ofNullable(ROOFS.get(family)).map(parts -> parts.get("full"));
    }

    public static Optional<String> roofRoleToken(String role, String family) {
        return "roof".equals(role) && ROOFS.containsKey(family)
                ? Optional.of("@roof=%" + ROOF_PREFIX + family) : Optional.empty();
    }

    public static List<String> glassFamilies() {
        return List.copyOf(GLASS.keySet());
    }

    public static List<String> foliageFamilies() {
        return List.copyOf(FOLIAGE.keySet());
    }

    public static Optional<Block> familyIcon(String family) {
        var wood = WOOD.get(family);
        if (wood != null) {
            return Optional.ofNullable(wood.get("planks"));
        }
        var stone = STONE.get(family);
        return stone == null ? Optional.empty() : Optional.ofNullable(stone.get("full"));
    }
    public static Optional<String> woodFamilyOf(Block block) {
        return familyOf(WOOD, block);
    }

    public static Optional<String> stoneFamilyOf(Block block) {
        return familyOf(STONE, block);
    }

    public static Optional<String> glassFamilyOf(Block block) {
        return familyOf(GLASS, block);
    }

    public static Optional<String> foliageFamilyOf(Block block) {
        return familyOf(FOLIAGE, block);
    }

    private static Optional<String> familyOf(Map<String, Map<String, Block>> families, Block block) {
        for (var entry : families.entrySet()) {
            if (entry.getValue().containsValue(block)) {
                return Optional.of(entry.getKey());
            }
        }
        return Optional.empty();
    }

    public static Optional<Replacement> find(String name) {
        if (isTheme(name)) {
            return ThemePresets.find(name);
        }
        if (isWeathering(name)) {
            return WeatheringPresets.find(name);
        }
        if (name.startsWith(ROOF_PREFIX)) {
            return Optional.ofNullable(ROOFS.get(name.substring(ROOF_PREFIX.length())))
                    .map(MaterialPresets::roofReplacement);
        }
        String[] pair = name.split("_to_", -1);
        if (pair.length != 2) {
            return Optional.empty();
        }
        for (var families : FAMILIES) {
            var source = families.get(pair[0]);
            var target = families.get(pair[1]);
            if (source != null && target != null) {
                var replacement = new HashMap<Block, Block>();
                source.forEach((part, block) -> {
                    Block mapped = target.get(part);
                    if (mapped == null && pair[1].equals("bamboo")) {
                        mapped = switch (part) {
                            case "wood" -> target.get("log");
                            case "stripped_wood" -> target.get("stripped_log");
                            default -> null;
                        };
                    }
                    if (mapped != null) {
                        replacement.put(block, mapped);
                    }
                });
                return Optional.of(Replacement.palette(replacement));
            }
        }
        return Optional.empty();
    }

    private static Map<String, Map<String, Block>> woods() {
        var families = new LinkedHashMap<String, Map<String, Block>>();
        for (String name : List.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove",
                "cherry", "pale_oak", "crimson", "warped", "bamboo")) {
            var parts = new HashMap<String, Block>();
            WOOD_SUFFIXES.forEach(part -> add(parts, part, name + "_" + part));
            switch (name) {
                case "crimson", "warped" -> addWood(parts, name + "_stem", name + "_hyphae");
                case "bamboo" -> addWood(parts, "bamboo_block", null);
                default -> addWood(parts, name + "_log", name + "_wood");
            }
            families.put(name, parts);
        }
        return families;
    }

    private static void addWood(Map<String, Block> parts, String log, String wood) {
        add(parts, "log", log);
        add(parts, "stripped_log", "stripped_" + log);
        if (wood != null) {
            add(parts, "wood", wood);
            add(parts, "stripped_wood", "stripped_" + wood);
        }
    }

    private static Map<String, Map<String, Block>> stones() {
        var families = new LinkedHashMap<String, Map<String, Block>>();
        stone(families, "stone", "stone", "stone");
        stone(families, "cobblestone", "cobblestone", "cobblestone");
        stone(families, "stone_brick", "stone_bricks", "stone_brick");
        stone(families, "mossy_stone_brick", "mossy_stone_bricks", "mossy_stone_brick");
        stone(families, "cobbled_deepslate", "cobbled_deepslate", "cobbled_deepslate");
        stone(families, "deepslate_brick", "deepslate_bricks", "deepslate_brick");
        stone(families, "deepslate_tile", "deepslate_tiles", "deepslate_tile");
        stone(families, "polished_blackstone", "polished_blackstone", "polished_blackstone");
        stone(families, "polished_blackstone_brick", "polished_blackstone_bricks", "polished_blackstone_brick");
        stone(families, "brick", "bricks", "brick");
        stone(families, "sandstone", "sandstone", "sandstone");
        stone(families, "red_sandstone", "red_sandstone", "red_sandstone");
        stone(families, "polished_andesite", "polished_andesite", "polished_andesite");
        stone(families, "polished_diorite", "polished_diorite", "polished_diorite");
        stone(families, "polished_granite", "polished_granite", "polished_granite");
        stone(families, "tuff_brick", "tuff_bricks", "tuff_brick");
        stone(families, "mud_brick", "mud_bricks", "mud_brick");
        stone(families, "quartz", "quartz_block", "quartz");
        stone(families, "prismarine_brick", "prismarine_bricks", "prismarine_brick");
        stone(families, "nether_brick", "nether_bricks", "nether_brick");
        stone(families, "mossy_cobblestone", "mossy_cobblestone", "mossy_cobblestone");
        stone(families, "andesite", "andesite", "andesite");
        stone(families, "diorite", "diorite", "diorite");
        stone(families, "granite", "granite", "granite");
        stone(families, "polished_deepslate", "polished_deepslate", "polished_deepslate");
        stone(families, "blackstone", "blackstone", "blackstone");
        stone(families, "red_nether_brick", "red_nether_bricks", "red_nether_brick");
        stone(families, "tuff", "tuff", "tuff");
        stone(families, "polished_tuff", "polished_tuff", "polished_tuff");
        stone(families, "end_stone_brick", "end_stone_bricks", "end_stone_brick");
        stone(families, "prismarine", "prismarine", "prismarine");
        stone(families, "dark_prismarine", "dark_prismarine", "dark_prismarine");
        stone(families, "purpur", "purpur_block", "purpur");
        stone(families, "smooth_stone", "smooth_stone", "smooth_stone");
        stone(families, "smooth_sandstone", "smooth_sandstone", "smooth_sandstone");
        stone(families, "smooth_red_sandstone", "smooth_red_sandstone", "smooth_red_sandstone");
        stone(families, "cut_sandstone", "cut_sandstone", "cut_sandstone");
        stone(families, "cut_red_sandstone", "cut_red_sandstone", "cut_red_sandstone");
        add(families.get("stone_brick"), "chiseled", "chiseled_stone_bricks");
        add(families.get("stone_brick"), "cracked", "cracked_stone_bricks");
        add(families.get("sandstone"), "chiseled", "chiseled_sandstone");
        add(families.get("red_sandstone"), "chiseled", "chiseled_red_sandstone");
        add(families.get("polished_blackstone"), "chiseled", "chiseled_polished_blackstone");
        add(families.get("deepslate_brick"), "cracked", "cracked_deepslate_bricks");
        add(families.get("deepslate_tile"), "cracked", "cracked_deepslate_tiles");
        add(families.get("polished_blackstone_brick"), "cracked", "cracked_polished_blackstone_bricks");
        add(families.get("nether_brick"), "cracked", "cracked_nether_bricks");
        add(families.get("quartz"), "chiseled", "chiseled_quartz_block");
        add(families.get("quartz"), "brick", "quartz_bricks");
        add(families.get("quartz"), "pillar", "quartz_pillar");
        add(families.get("purpur"), "pillar", "purpur_pillar");
        return families;
    }

    private static Map<String, Map<String, Block>> roofs() {
        var families = new LinkedHashMap<String, Map<String, Block>>();
        WOOD.forEach((name, parts) -> {
            var roof = new HashMap<String, Block>();
            roof.put("full", parts.get("planks"));
            roof.put("stairs", parts.get("stairs"));
            roof.put("slab", parts.get("slab"));
            families.put(name, roof);
        });
        families.putAll(STONE);
        for (String prefix : List.of("", "exposed_", "weathered_", "oxidized_")) {
            stone(families, prefix + "copper", prefix + "cut_copper", prefix + "cut_copper");
        }
        stone(families, "terracotta", "terracotta", "terracotta");
        for (String color : List.of("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
                "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black")) {
            String terracotta = color + "_terracotta";
            stone(families, terracotta, terracotta, terracotta);
        }
        return families;
    }

    private static Replacement roofReplacement(Map<String, Block> target) {
        var replacement = new HashMap<Block, Block>();
        for (var source : ROOFS.values()) {
            source.forEach((shape, block) -> {
                Block mapped = target.getOrDefault(shape, switch (shape) {
                    case "chiseled", "cracked", "brick", "pillar" -> target.get("full");
                    default -> block;
                });
                if (block != null && mapped != null) {
                    replacement.put(block, mapped);
                }
            });
        }
        return Replacement.palette(replacement);
    }

    private static Map<String, Map<String, Block>> glasses() {
        var families = new LinkedHashMap<String, Map<String, Block>>();
        for (String color : List.of("clear", "white", "orange", "magenta", "light_blue", "yellow", "lime",
                "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black")) {
            String name = color.equals("clear") ? "glass" : color + "_stained_glass";
            var parts = new HashMap<String, Block>();
            add(parts, "full", name);
            add(parts, "pane", name + "_pane");
            families.put(color.equals("clear") ? "clear_glass" : name, parts);
        }
        return families;
    }

    private static Map<String, Map<String, Block>> foliages() {
        var families = new LinkedHashMap<String, Map<String, Block>>();
        for (String name : List.of("oak_leaves", "spruce_leaves", "birch_leaves", "jungle_leaves",
                "acacia_leaves", "dark_oak_leaves", "mangrove_leaves", "cherry_leaves",
                "pale_oak_leaves", "azalea_leaves", "flowering_azalea_leaves")) {
            var parts = new HashMap<String, Block>();
            add(parts, "leaves", name);
            if (!parts.isEmpty()) {
                families.put(name, parts);
            }
        }
        return families;
    }

    private static void stone(Map<String, Map<String, Block>> families, String name, String full, String prefix) {
        var parts = new HashMap<String, Block>();
        add(parts, "full", full);
        for (String part : List.of("stairs", "slab", "wall")) {
            add(parts, part, prefix + "_" + part);
        }
        families.put(name, parts);
    }

    private static void add(Map<String, Block> parts, String part, String block) {
        BuiltInRegistries.BLOCK.getOptional(Identifier.withDefaultNamespace(block))
                .ifPresent(value -> parts.put(part, value));
    }

    private static List<String> namesFor(List<Map<String, Map<String, Block>>> groups) {
        var names = new ArrayList<String>();
        for (var group : groups) {
            for (String from : group.keySet()) {
                for (String to : group.keySet()) {
                    if (!from.equals(to)) {
                        names.add(from + "_to_" + to);
                    }
                }
            }
        }
        return List.copyOf(names);
    }
}

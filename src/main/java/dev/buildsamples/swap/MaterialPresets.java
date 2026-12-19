package dev.buildsamples.swap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;

public final class MaterialPresets {
    private static final List<String> WOOD_SUFFIXES = List.of(
            "planks", "stairs", "slab", "fence", "fence_gate", "door", "trapdoor",
            "button", "pressure_plate", "sign", "wall_sign", "hanging_sign", "wall_hanging_sign");
    private static final Map<String, Map<String, Block>> WOOD = woods();
    private static final Map<String, Map<String, Block>> STONE = stones();
    private static final List<String> NAMES = namesFor(WOOD, STONE);

    private MaterialPresets() {}

    public static List<String> names() {
        return NAMES;
    }

    public static List<String> woodFamilies() {
        return List.copyOf(WOOD.keySet());
    }

    public static List<String> stoneFamilies() {
        return List.copyOf(STONE.keySet());
    }

    public static Optional<String> woodFamilyOf(Block block) {
        return familyOf(WOOD, block);
    }

    public static Optional<String> stoneFamilyOf(Block block) {
        return familyOf(STONE, block);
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
        String[] pair = name.split("_to_", -1);
        if (pair.length != 2 || pair[0].equals(pair[1])) {
            return Optional.empty();
        }
        var families = WOOD.containsKey(pair[0]) ? WOOD : STONE;
        var source = families.get(pair[0]);
        var target = families.get(pair[1]);
        if (source == null || target == null) {
            return Optional.empty();
        }
        var replacement = new HashMap<Block, Block>();
        source.forEach((part, block) -> {
            if (target.containsKey(part)) {
                replacement.put(block, target.get(part));
            }
        });
        return Optional.of(Replacement.palette(replacement));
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
        stone(families, "quartz", "quartz_block", "quartz");
        stone(families, "prismarine_brick", "prismarine_bricks", "prismarine_brick");
        stone(families, "nether_brick", "nether_bricks", "nether_brick");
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

    @SafeVarargs
    private static List<String> namesFor(Map<String, Map<String, Block>>... groups) {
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

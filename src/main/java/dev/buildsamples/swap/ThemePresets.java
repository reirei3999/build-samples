package dev.buildsamples.swap;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.LeavesBlock;

final class ThemePresets {
    private static final Map<String, Replacement> THEMES = themes();
    private static final List<String> NAMES = List.copyOf(THEMES.keySet());

    private ThemePresets() {}

    static List<String> names() {
        return NAMES;
    }

    static Optional<Replacement> find(String name) {
        return Optional.ofNullable(THEMES.get(name));
    }

    private static Map<String, Replacement> themes() {
        var themes = new LinkedHashMap<String, Replacement>();
        theme(themes, "aincrad_stone_town", "stone_brick", "deepslate_tile", "polished_andesite",
                "spruce", "dark_oak", "light_gray_stained_glass", Blocks.LANTERN, Blocks.GLOWSTONE,
                Blocks.OAK_LEAVES, Blocks.POPPY);
        theme(themes, "starting_city", "stone_brick", "brick", "polished_granite",
                "oak", "dark_oak", "yellow_stained_glass", Blocks.LANTERN, Blocks.GLOWSTONE,
                Blocks.AZALEA_LEAVES, Blocks.DANDELION);
        theme(themes, "dark_elf_castle", "deepslate_brick", "deepslate_tile", "polished_blackstone_brick",
                "dark_oak", "crimson", "purple_stained_glass", Blocks.SOUL_LANTERN, Blocks.SEA_LANTERN,
                Blocks.DARK_OAK_LEAVES, Blocks.ALLIUM);
        theme(themes, "forest_village", "mossy_stone_brick", "mossy_cobblestone", "polished_tuff",
                "spruce", "dark_oak", "green_stained_glass", Blocks.LANTERN, Blocks.SHROOMLIGHT,
                Blocks.FLOWERING_AZALEA_LEAVES, Blocks.OXEYE_DAISY);
        theme(themes, "desert_caravan", "sandstone", "red_sandstone", "smooth_sandstone",
                "oak", "acacia", "orange_stained_glass", Blocks.LANTERN, Blocks.GLOWSTONE,
                Blocks.ACACIA_LEAVES, Blocks.ORANGE_TULIP);
        theme(themes, "snow_keep", "quartz", "deepslate_tile", "polished_diorite",
                "spruce", "birch", "light_blue_stained_glass", Blocks.SOUL_LANTERN, Blocks.SEA_LANTERN,
                Blocks.SPRUCE_LEAVES, Blocks.AZURE_BLUET);
        theme(themes, "nether_citadel", "polished_blackstone_brick", "red_nether_brick", "blackstone",
                "crimson", "dark_oak", "red_stained_glass", Blocks.SOUL_LANTERN, Blocks.SHROOMLIGHT,
                Blocks.MANGROVE_LEAVES, Blocks.RED_TULIP);
        return themes;
    }

    private static void theme(Map<String, Replacement> themes, String name, String stone, String roofStone,
                              String trimStone, String wood, String trimWood, String glass,
                              Block lantern, Block lightBlock, Block leaf, Block flower) {
        var structure = palette(stone, wood, glass);
        var roof = palette(roofStone, trimWood, glass);
        var trim = palette(trimStone, trimWood, glass);
        var lights = Replacement.palette(Map.of(Blocks.LANTERN, lantern, Blocks.SOUL_LANTERN, lantern,
                Blocks.GLOWSTONE, lightBlock, Blocks.SEA_LANTERN, lightBlock, Blocks.SHROOMLIGHT, lightBlock));
        themes.put("theme_" + name, (state, role) -> switch (role) {
            case "wall", "base", "floor", "arch", "gate", "tower", "balcony", "window", "prop", "awning", "wood" ->
                    structure.replace(state, role);
            case "roof" -> roof.replace(state, role);
            case "frame", "trim", "accent", "stair", "pillar", "post" -> trim.replace(state, role);
            case "light" -> lights.replace(state, role);
            case "leaf" -> state.getBlock() instanceof LeavesBlock
                    ? Optional.of(leaf.withPropertiesOf(state)) : Optional.empty();
            case "flower" -> state.getBlock() instanceof FlowerBlock
                    ? Optional.of(flower.withPropertiesOf(state)) : Optional.empty();
            default -> Optional.empty();
        });
    }

    private static Replacement palette(String stone, String wood, String glass) {
        var blocks = new HashMap<Block, Block>();
        var masonry = MaterialPresets.STONE.get(stone);
        addFamily(blocks, MaterialPresets.STONE, stone, masonry.get("full"));
        addFamily(blocks, MaterialPresets.WOOD, wood, null);
        addFamily(blocks, MaterialPresets.GLASS, glass, null);
        blocks.put(Blocks.CALCITE, masonry.get("full"));
        blocks.put(Blocks.DYED_TERRACOTTA.white(), masonry.get("full"));
        return Replacement.palette(blocks);
    }

    private static void addFamily(Map<Block, Block> blocks, Map<String, Map<String, Block>> families,
                                  String family, Block decorativeFallback) {
        var target = families.get(family);
        for (var source : families.values()) {
            source.forEach((part, block) -> {
                Block variant = switch (part) {
                    case "chiseled", "cracked", "brick" -> decorativeFallback;
                    default -> null;
                };
                Block replacement = target.getOrDefault(part, variant);
                if (replacement != null) {
                    blocks.put(block, replacement);
                }
            });
        }
    }
}

package dev.buildsamples.client.ui;

import java.util.Locale;

enum BlockPickerCategory {
    ALL, STONE, WOOD, ROOF, GLASS, FOLIAGE, DECOR, INVENTORY;

    String translationKey() {
        return "screen.build_samples.block_picker.category." + name().toLowerCase(Locale.ROOT);
    }

    static BlockPickerCategory classify(String path) {
        String words = "_" + path + "_";
        if (has(words, "glass", "lantern", "torch", "candle", "lamp", "glowstone", "shroomlight",
                "froglight", "end_rod", "sea_pickle", "jack_o_lantern", "glow_lichen") || path.equals("light")) {
            return GLASS;
        }
        if (has(words, "terracotta", "copper")) {
            return ROOF;
        }
        if (has(words, "leaves", "sapling", "flower", "tulip", "orchid", "dandelion", "poppy", "daisy",
                "rose", "peony", "lilac", "cornflower", "allium", "sunflower", "torchflower", "azalea",
                "grass", "fern", "moss", "roots", "vine", "vines", "bush", "dripleaf", "mushroom",
                "fungus", "nether_wart", "kelp", "seagrass", "lily_pad", "cactus", "sugar_cane", "coral")
                || path.equals("bamboo")) {
            return FOLIAGE;
        }
        if (has(words, "planks", "wood", "log", "hyphae", "bamboo_mosaic") || path.equals("bamboo_block")
                || path.equals("stripped_bamboo_block") || has(words, "crimson_stem", "warped_stem")
                || (has(words, "oak", "spruce", "birch", "jungle", "acacia", "mangrove", "cherry",
                        "crimson", "warped", "bamboo")
                && has(words, "stairs", "slab", "fence", "door", "trapdoor", "button", "pressure_plate", "sign"))) {
            return WOOD;
        }
        if (has(words, "stone", "cobblestone", "sandstone", "blackstone", "deepslate", "tuff", "brick",
                "bricks", "andesite", "diorite", "granite", "quartz", "prismarine", "purpur", "calcite",
                "dripstone", "basalt", "obsidian", "netherrack", "bedrock")) {
            return STONE;
        }
        return DECOR;
    }

    static boolean matches(String query, String id, String name) {
        String text = normalize(id + " " + name);
        for (String term : normalize(query).split("\\s+")) {
            if (!text.contains(term)) {
                return false;
            }
        }
        return true;
    }

    private static String normalize(String text) {
        return text.strip().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    private static boolean has(String words, String... terms) {
        for (String term : terms) {
            if (words.contains("_" + term + "_")) {
                return true;
            }
        }
        return false;
    }
}

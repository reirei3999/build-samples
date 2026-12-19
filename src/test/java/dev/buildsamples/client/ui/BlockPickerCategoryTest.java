package dev.buildsamples.client.ui;

import static dev.buildsamples.client.ui.BlockPickerCategory.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BlockPickerCategoryTest {
    @Test
    void classifiesBuildingBlocksAndKeepsSpecificMatchesAheadOfTheirFamilies() {
        assertEquals(STONE, classify("mossy_stone_brick_stairs"));
        assertEquals(WOOD, classify("dark_oak_planks"));
        assertEquals(WOOD, classify("stripped_warped_hyphae"));
        assertEquals(ROOF, classify("weathered_cut_copper_stairs"));
        assertEquals(ROOF, classify("light_blue_glazed_terracotta"));
        assertEquals(GLASS, classify("light_gray_stained_glass_pane"));
        assertEquals(GLASS, classify("soul_lantern"));
        assertEquals(GLASS, classify("copper_torch"));
        assertEquals(FOLIAGE, classify("flowering_azalea_leaves"));
        assertEquals(FOLIAGE, classify("warped_fungus"));
        assertEquals(DECOR, classify("bookshelf"));
        assertEquals(DECOR, classify("spruce_bed"));
    }

    @Test
    void searchMatchesLocalizedNamesAndRegistryIdsWithoutCaseOrUnderscoreSensitivity() {
        assertTrue(matches("  OAK_STAIRS ", "minecraft:dark_oak_stairs", "ダークオークの階段"));
        assertTrue(matches("階段", "minecraft:dark_oak_stairs", "ダークオークの階段"));
        assertTrue(matches("stairs minecraft:dark", "minecraft:dark_oak_stairs", "Dark Oak Stairs"));
        assertTrue(matches("", "minecraft:dark_oak_stairs", "Dark Oak Stairs"));
        assertFalse(matches("spruce stairs", "minecraft:dark_oak_stairs", "Dark Oak Stairs"));
    }
}

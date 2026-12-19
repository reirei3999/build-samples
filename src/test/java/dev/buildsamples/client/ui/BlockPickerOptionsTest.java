package dev.buildsamples.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.buildsamples.client.ui.BlockPickerOptions.Scope;
import dev.buildsamples.swap.MaterialPresets;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class BlockPickerOptionsTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void allExistingPresetsRemainAvailableWithRepresentativeIcons() {
        assertEquals(MaterialPresets.themeNames().size(), BlockPickerOptions.entries(Scope.THEME).size());
        assertEquals(MaterialPresets.woodFamilies().size(), BlockPickerOptions.entries(Scope.WOOD).size());
        assertEquals(MaterialPresets.stoneFamilies().size(), BlockPickerOptions.entries(Scope.STONE).size());
        for (Scope scope : Scope.values()) {
            assertTrue(BlockPickerOptions.entries(scope).stream().noneMatch(entry -> entry.item() == Items.AIR));
        }
    }

    @Test
    void rolePickerDistinguishesExactBlocksFromShapePreservingFamilies() {
        var planks = BlockPickerOptions.selected(Scope.ROLE, "minecraft:dark_oak_planks");
        var family = BlockPickerOptions.selected(Scope.ROLE, "dark_oak");
        assertNotNull(planks);
        assertNotNull(family);
        assertEquals("minecraft:dark_oak_planks", family.blockId());
        assertSame(Items.DARK_OAK_PLANKS, family.item());
        assertSame(Items.DARK_OAK_PLANKS, planks.item());
        var copperStairs = BlockPickerOptions.selected(Scope.ROLE, "minecraft:weathered_cut_copper_stairs");
        assertNotNull(copperStairs);
        assertEquals(BlockPickerCategory.ROOF, copperStairs.category());
    }

    @Test
    void exactRolePickerOmitsBlocksThatRequireOtherParts() {
        assertNull(BlockPickerOptions.selected(Scope.ROLE, "minecraft:oak_door"));
        assertNull(BlockPickerOptions.selected(Scope.ROLE, "minecraft:red_bed"));
        assertNull(BlockPickerOptions.selected(Scope.ROLE, "minecraft:sunflower"));
        assertNull(BlockPickerOptions.selected(Scope.ROLE, "minecraft:small_dripleaf"));
        assertNull(BlockPickerOptions.selected(Scope.ROLE, "minecraft:tall_seagrass"));
        assertNull(BlockPickerOptions.selected(Scope.ROLE, "minecraft:piston_head"));
        assertNotNull(BlockPickerOptions.selected(Scope.ROLE, "minecraft:oak_trapdoor"));
        assertNotNull(BlockPickerOptions.selected(Scope.ROLE, "minecraft:oak_stairs"));
    }
}

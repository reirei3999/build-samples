package dev.buildsamples.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.client.MaterialOverrideConfig;
import dev.buildsamples.client.ui.BlockPickerOptions.Scope;
import dev.buildsamples.registry.SampleRegistry;
import dev.buildsamples.swap.MaterialPresets;
import dev.buildsamples.swap.Replacement;
import dev.buildsamples.swap.ReplacementParser;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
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
    void themePickerAndArrowsKeepOverridesMadeWithNoThemeUntilReset() {
        var wall = new BuildingSample.Cell(BlockPos.ZERO, Blocks.COBBLESTONE.defaultBlockState(), "wall");
        var trim = new BuildingSample.Cell(BlockPos.ZERO.east(), Blocks.OAK_PLANKS.defaultBlockState(), "trim");
        var sample = new BuildingSample(Identifier.parse("test:theme_switch"), BuildingSample.Category.WALL,
                List.of(wall, trim));
        var materials = new MaterialOverrideConfig();
        assertNull(materials.themePreset());
        materials.setRoleTarget("wall", BlockPickerOptions.selected(Scope.ROLE, "minecraft:iron_block").value());

        var themes = MaterialPresets.themeNames();
        String picked = BlockPickerOptions.selected(Scope.THEME, themes.getFirst()).value();
        materials.setThemePreset(picked);
        for (int delta : List.of(0, 1, -1, -1)) {
            if (delta != 0) {
                materials.setThemePreset(SampleBrowserScreen.stepOption(themes, materials.themePreset(), delta));
            }
            var rules = ReplacementParser.parse(materials.buildRuleTokens(sample), sample, null);
            assertSame(Blocks.IRON_BLOCK, Replacement.apply(rules, wall).getBlock());
            assertSame(materials.themePreset() == null ? Blocks.OAK_PLANKS : Blocks.DARK_OAK_PLANKS,
                    Replacement.apply(rules, trim).getBlock());
        }
        assertNull(materials.themePreset());

        materials.setThemePreset(picked);
        materials.reset();
        assertNull(materials.themePreset());
        assertTrue(materials.roleTargets().isEmpty());
        assertTrue(materials.buildRuleTokens(sample).isEmpty());
    }

    @Test
    void plantRolesOfferCompatibleIconsAndProduceRoleScopedRules() {
        var leaf = BlockPickerOptions.selected(Scope.forRole("leaf"), "minecraft:cherry_leaves");
        var flower = BlockPickerOptions.selected(Scope.forRole("flower"), "minecraft:azure_bluet");
        var wood = BlockPickerOptions.selected(Scope.forRole("wood"), "spruce");
        assertSame(Items.CHERRY_LEAVES, leaf.item());
        assertSame(Items.AZURE_BLUET, flower.item());
        assertSame(Items.SPRUCE_PLANKS, wood.item());
        assertEquals(BlockPickerCategory.FOLIAGE, leaf.category());
        assertEquals(BlockPickerCategory.FOLIAGE, flower.category());
        assertNull(BlockPickerOptions.selected(Scope.forRole("leaf"), "minecraft:poppy"));
        assertNull(BlockPickerOptions.selected(Scope.forRole("flower"), "minecraft:sunflower"));
        assertNull(BlockPickerOptions.selected(Scope.forRole("wood"), "minecraft:spruce_planks"));

        var arch = SampleRegistry.loadBuiltIns().builtIns().stream()
                .filter(sample -> sample.id().getPath().equals("rose_garden_arch")).findFirst().orElseThrow();
        var materials = new MaterialOverrideConfig();
        materials.setRoleTarget("leaf", leaf.value());
        materials.setRoleTarget("flower", flower.value());
        materials.setRoleTarget("wood", wood.value());
        assertEquals(List.of("@leaf=minecraft:cherry_leaves", "@flower=minecraft:azure_bluet",
                "@wood=%oak_to_spruce"), materials.buildRuleTokens(arch));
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

    @Test
    void inventoryKeepsFirstSlotOrderAndSkipsDuplicateAndInvalidBlocks() {
        var slots = List.of(ItemStack.EMPTY, stack(Items.STONE), stack(Items.STICK),
                stack(Items.OAK_STAIRS), ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
                ItemStack.EMPTY, ItemStack.EMPTY,
                new ItemStack(Holder.direct(Items.STONE), 24), stack(Items.OAK_DOOR), stack(Items.GLASS));
        var options = BlockPickerOptions.inventoryEntries(Scope.ROLE, slots, FeatureFlags.DEFAULT_FLAGS);
        assertEquals(List.of("minecraft:stone", "minecraft:oak_stairs", "minecraft:glass"),
                options.stream().map(BlockPickerOptions.Entry::value).toList());
        assertSame(Items.OAK_STAIRS, options.get(1).item());
        assertEquals("minecraft:oak_stairs", options.get(1).blockId());
        assertTrue(BlockPickerOptions.inventoryEntries(Scope.ROLE, slots, FeatureFlagSet.of()).isEmpty());
    }

    @Test
    void inventoryOnlyOffersSlotCompatibleBlocksAndPreservesFamilyValues() {
        var slots = List.of(stack(Items.SPRUCE_STAIRS), stack(Items.SPRUCE_PLANKS),
                stack(Items.STONE_BRICK_SLAB), stack(Items.CHERRY_LEAVES), stack(Items.POPPY),
                stack(Items.SUNFLOWER));
        var features = FeatureFlags.DEFAULT_FLAGS;
        var wood = BlockPickerOptions.inventoryEntries(Scope.WOOD, slots, features);
        assertEquals(List.of("spruce", "spruce"), wood.stream().map(BlockPickerOptions.Entry::value).toList());
        assertSame(Items.SPRUCE_STAIRS, wood.getFirst().item());
        assertEquals("stone_brick", BlockPickerOptions.inventoryEntries(Scope.STONE, slots, features)
                .getFirst().value());
        assertEquals("minecraft:cherry_leaves", BlockPickerOptions.inventoryEntries(Scope.LEAF, slots, features)
                .getFirst().value());
        assertEquals("minecraft:poppy", BlockPickerOptions.inventoryEntries(Scope.FLOWER, slots, features)
                .getFirst().value());
        assertTrue(BlockPickerOptions.inventoryEntries(Scope.THEME, slots, features).isEmpty());
    }

    @Test
    void multipartWoodBlockCanSelectItsFamilyButNotAnExactReplacement() {
        var door = stack(Items.SPRUCE_DOOR);
        var features = FeatureFlags.DEFAULT_FLAGS;
        var options = BlockPickerOptions.inventoryEntries(Scope.WOOD, List.of(door), features);
        assertEquals(List.of("spruce"), options.stream().map(BlockPickerOptions.Entry::value).toList());
        assertSame(Items.SPRUCE_DOOR, options.getFirst().item());
        assertEquals(options.getFirst(), BlockPickerOptions.heldEntry(Scope.WOOD, door, ItemStack.EMPTY, features));
        assertNull(BlockPickerOptions.heldEntry(Scope.ROLE, door, ItemStack.EMPTY, features));
    }

    @Test
    void heldBlockPrefersMainHandAndFallsBackToValidOffhand() {
        var features = FeatureFlags.DEFAULT_FLAGS;
        var main = stack(Items.STONE);
        var offhand = stack(Items.GLASS);
        assertSame(Items.STONE, BlockPickerOptions.heldEntry(Scope.ROLE, main, offhand, features).item());
        assertSame(Items.GLASS, BlockPickerOptions.heldEntry(Scope.ROLE,
                stack(Items.STICK), offhand, features).item());
        assertSame(Items.CHERRY_LEAVES, BlockPickerOptions.heldEntry(Scope.LEAF,
                main, stack(Items.CHERRY_LEAVES), features).item());
        assertNull(BlockPickerOptions.heldEntry(Scope.ROLE, stack(Items.OAK_DOOR), ItemStack.EMPTY, features));
    }

    private static ItemStack stack(Item item) {
        return new ItemStack(Holder.direct(item));
    }
}

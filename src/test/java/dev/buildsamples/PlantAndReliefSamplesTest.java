package dev.buildsamples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.client.MaterialOverrideConfig;
import dev.buildsamples.registry.SampleRegistry;
import dev.buildsamples.swap.MaterialPresets;
import dev.buildsamples.swap.Replacement;
import dev.buildsamples.swap.ReplacementParser;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class PlantAndReliefSamplesTest {
    private static Map<Identifier, BuildingSample> samples;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        samples = SampleRegistry.loadBuiltIns().builtIns().stream()
                .collect(Collectors.toMap(BuildingSample::id, sample -> sample));
    }

    @Test
    void plantLibraryHasVarietyAndValidMaterialRoles() {
        var plants = samples.values().stream().filter(sample -> sample.category() == Category.PLANT)
                .filter(sample -> !sample.id().getPath().startsWith("hedge_relief_")).toList();
        assertTrue(plants.size() >= 25);
        for (String kind : List.of("oak_tree", "spruce_tree", "sakura_blossom", "willow_tree", "cypress_tree",
                "fantasy_oak", "medieval_", "_bush", "_hedge", "_flower_bed", "_planter", "_trellis",
                "_pergola", "vine_", "_boulder", "_stump", "_garden_arch")) {
            assertTrue(plants.stream().anyMatch(sample -> sample.id().getPath().contains(kind)), kind);
        }
        var shapes = plants.stream().map(sample -> sample.cells().stream()
                .collect(Collectors.toMap(BuildingSample.Cell::offset, BuildingSample.Cell::role)))
                .collect(Collectors.toSet());
        assertEquals(plants.size(), shapes.size());
        for (var sample : plants) {
            assertEquals(sample, sample.validate().getOrThrow());
            for (var cell : sample.cells()) {
                var state = cell.state();
                boolean valid = switch (cell.role()) {
                    case "leaf" -> state.getBlock() instanceof LeavesBlock
                            && state.getValue(BlockStateProperties.PERSISTENT);
                    case "wood" -> MaterialPresets.woodFamilyOf(state.getBlock()).isPresent();
                    case "flower" -> state.getBlock() instanceof FlowerBlock;
                    case "base", "trim", "light", "accent", "wall", "floor", "frame" -> !state.isAir();
                    case "" -> state.is(Blocks.WATER);
                    default -> false;
                };
                assertTrue(valid, sample.id() + " " + cell);
            }
        }
    }

    @Test
    void plantRoleOverridesUseExistingRulesAndPreserveBlockShapes() {
        var arch = sample("rose_garden_arch");
        var materials = new MaterialOverrideConfig();
        materials.setRoleTarget("wood", "spruce");
        materials.setRoleTarget("leaf", "cherry_leaves");
        materials.setRoleTarget("flower", "allium");
        materials.setThemePreset("theme_desert_caravan");
        var rules = ReplacementParser.parse(materials.buildRuleTokens(arch), arch, null);

        assertSame(Blocks.SPRUCE_FENCE, replace(rules, arch, new BlockPos(1, 1, 0)).getBlock());
        var slab = replace(rules, arch, new BlockPos(3, 4, 0));
        assertSame(Blocks.SPRUCE_SLAB, slab.getBlock());
        assertEquals(cell(arch, new BlockPos(3, 4, 0)).state().getValue(BlockStateProperties.SLAB_TYPE),
                slab.getValue(BlockStateProperties.SLAB_TYPE));
        var leaf = replace(rules, arch, new BlockPos(3, 5, 0));
        assertSame(Blocks.CHERRY_LEAVES, leaf.getBlock());
        assertTrue(leaf.getValue(BlockStateProperties.PERSISTENT));
        assertSame(Blocks.ALLIUM, replace(rules, arch, new BlockPos(1, 1, 1)).getBlock());
        assertSame(Blocks.GRASS_BLOCK, replace(rules, arch, new BlockPos(1, 0, 1)).getBlock());

        materials.setRoleTarget("wood", "oak");
        materials.setWoodTarget("spruce");
        var sameWood = ReplacementParser.parse(materials.buildRuleTokens(arch), arch, null);
        assertSame(Blocks.OAK_SLAB, replace(sameWood, arch, new BlockPos(3, 4, 0)).getBlock());
    }

    @Test
    void vineDecorationsDoNotSpreadByRandomTick() {
        var plants = samples.values().stream().filter(sample -> sample.category() == Category.PLANT).toList();
        assertTrue(plants.stream().flatMap(sample -> sample.cells().stream())
                .noneMatch(cell -> cell.state().is(Blocks.VINE)));
        var nook = sample("glowberry_vine_nook");
        var tips = nook.cells().stream().filter(cell -> cell.state().is(Blocks.CAVE_VINES)).toList();
        assertEquals(4, tips.size());
        for (var tip : tips) {
            assertEquals(BlockStateProperties.MAX_AGE_25, tip.state().getValue(BlockStateProperties.AGE_25));
            assertFalse(tip.state().isRandomlyTicking(), tip.toString());
        }
        var ivy = sample("hanging_ivy_panel").cells().stream()
                .filter(cell -> cell.state().is(Blocks.GLOW_LICHEN)).toList();
        assertFalse(ivy.isEmpty());
        assertTrue(ivy.stream().noneMatch(cell -> cell.state().isRandomlyTicking()));
    }

    @Test
    void reliefFamiliesAddSuccessiveDepthAndShapedBlocks() {
        Map.of("wall", Category.WALL, "hedge", Category.PLANT, "facade", Category.WALL, "roof", Category.ROOF)
                .forEach((family, category) -> {
                    ToIntFunction<BlockPos> axis = family.equals("roof") ? BlockPos::getY : BlockPos::getZ;
                    int depth = 1;
                    for (String tier : List.of("flat", "layered", "deep")) {
                        var sample = sample(family + "_relief_" + tier);
                        assertEquals(category, sample.category());
                        int expectedDepth = family.equals("roof") && tier.equals("deep") ? 4 : depth;
                        assertEquals(expectedDepth, sample.cells().stream().map(BuildingSample.Cell::offset)
                                .mapToInt(axis).distinct().count(), sample.id().toString());
                        depth++;
                    }
                });
        var relief = samples.values().stream().filter(sample -> sample.id().getPath().contains("_relief_"))
                .flatMap(sample -> sample.cells().stream()).map(cell -> cell.state().getBlock().getClass())
                .collect(Collectors.toSet());
        assertTrue(relief.containsAll(Set.of(StairBlock.class, SlabBlock.class, WallBlock.class, TrapDoorBlock.class)));
    }

    @Test
    void deepRoofReliefStartsAtThePlacementOriginHeight() {
        var roof = sample("roof_relief_deep");
        var heights = roof.cells().stream().map(cell -> cell.offset().getY()).collect(Collectors.toSet());
        assertEquals(Set.of(0, 1, 2, 3), heights);
    }

    @Test
    void editedOakLanternUsesEveryThemeLightPalette() {
        var oak = sample("ancient_fantasy_oak");
        assertEquals(211, oak.cells().size());
        var lantern = oak.cells().stream().filter(cell -> cell.state().is(Blocks.LANTERN))
                .findFirst().orElseThrow();
        assertEquals("light", lantern.role());
        for (String themeName : MaterialPresets.themeNames()) {
            var config = new MaterialOverrideConfig();
            config.setThemePreset(themeName);
            var rules = ReplacementParser.parse(config.buildRuleTokens(oak), oak, null);
            var theme = MaterialPresets.find(themeName).orElseThrow();
            assertSame(theme.replace(lantern).orElseThrow(), Replacement.apply(rules, lantern), themeName);
        }
    }

    private static BuildingSample sample(String id) {
        return samples.get(Identifier.fromNamespaceAndPath("build_samples", id));
    }

    private static BuildingSample.Cell cell(BuildingSample sample, BlockPos offset) {
        return sample.cells().stream().filter(cell -> cell.offset().equals(offset)).findFirst().orElseThrow();
    }

    private static BlockState replace(List<Replacement> rules, BuildingSample sample, BlockPos offset) {
        var cell = cell(sample, offset);
        return Replacement.apply(rules, cell.state(), cell.role());
    }
}

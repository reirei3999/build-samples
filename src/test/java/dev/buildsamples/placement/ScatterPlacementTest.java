package dev.buildsamples.placement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.swap.ReplacementParser;
import java.util.List;
import java.util.OptionalInt;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ScatterPlacementTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void seedAndSortedCandidatesReproduceLayoutWithSpacingAndTerrain() {
        var oak = sample("oak");
        var spruce = sample("spruce");
        var center = new BlockPos(100, 60, 100);
        var settings = new ScatterPlacement.Settings(12, 15, 3, true, true, true, -42);
        var placed = ScatterPlacement.plan(List.of(oak, spruce), center, settings,
                anchor -> OptionalInt.of(anchor.getX() - 30));
        assertEquals(placed, ScatterPlacement.plan(List.of(spruce, oak), center, settings,
                anchor -> OptionalInt.of(anchor.getX() - 30)));
        assertEquals(15, placed.size());
        assertEquals(2, placed.stream().map(PlacementInstance::sample).distinct().count());
        assertTrue(placed.stream().map(PlacementInstance::transform).distinct().count() > 1);
        for (int i = 0; i < placed.size(); i++) {
            BlockPos pos = placed.get(i).origin();
            assertTrue(pos.atY(center.getY()).distSqr(center) <= 144);
            assertEquals(pos.getX() - 28, pos.getY());
            for (int j = 0; j < i; j++) {
                assertTrue(pos.atY(0).distSqr(placed.get(j).origin().atY(0)) >= 9);
            }
        }
    }

    @Test
    void disabledOptionsKeepIdentityAndOriginHeightWithoutTerrainQueries() {
        var plan = ScatterPlacement.plan(List.of(sample("oak")), BlockPos.ZERO,
                new ScatterPlacement.Settings(2, 2, 0, false, false, false, 20),
                pos -> { throw new AssertionError("Terrain was requested with ground snap off"); });
        assertTrue(plan.stream().allMatch(instance -> instance.origin().getY() == 0
                && instance.transform().equals(SampleTransform.IDENTITY)));
        assertEquals(2, plan.stream().map(PlacementInstance::origin).distinct().count());
    }

    @Test
    void rejectsEmptyGroupsImpossibleDensityAndUnavailableGround() {
        var settings = new ScatterPlacement.Settings(1, 1, 0, false, false, true, 0);
        assertThrows(IllegalArgumentException.class,
                () -> ScatterPlacement.plan(List.of(), BlockPos.ZERO, settings, pos -> OptionalInt.empty()));
        assertThrows(IllegalArgumentException.class,
                () -> ScatterPlacement.plan(List.of(sample("oak")), BlockPos.ZERO, settings, pos -> OptionalInt.empty()));
        var crowded = new ScatterPlacement.Settings(1, 6, 0, false, false, false, 0);
        assertThrows(IllegalArgumentException.class,
                () -> ScatterPlacement.plan(List.of(sample("oak")), BlockPos.ZERO, crowded, pos -> OptionalInt.empty()));
        assertThrows(IllegalArgumentException.class,
                () -> new ScatterPlacement.Settings(0, 1, 0, false, false, false, 0));
    }

    @Test
    void validatesRolesAcrossAllCandidatesButSkipsNonmatchingIndividualSamples() {
        var tree = sample("oak");
        var rock = new BuildingSample(Identifier.parse("test:rock"), BuildingSample.Category.PROP,
                List.of(new BuildingSample.Cell(BlockPos.ZERO, Blocks.STONE.defaultBlockState(), "")));
        var candidates = List.of(rock, tree);
        var trunkRule = List.of("@trunk=stone_bricks");
        ReplacementParser.validateScatterRoles(List.of(), candidates);
        ReplacementParser.validateScatterRoles(trunkRule, candidates);
        assertTrue(ReplacementParser.parseForScatter(trunkRule, rock, null).isEmpty());
        assertEquals(1, ReplacementParser.parseForScatter(trunkRule, tree, null).size());
        var error = assertThrows(IllegalArgumentException.class, () -> ReplacementParser.validateScatterRoles(
                List.of("@trunk=stone_bricks", "@typo=stone_bricks"), candidates));
        assertEquals("Unknown role for scatter group: @typo", error.getMessage());
    }

    @Test
    void appliesPartMixesOnlyToMatchingScatterSamples() {
        var tree = sample("oak");
        var house = new BuildingSample(Identifier.parse("test:house"), BuildingSample.Category.OTHER,
                List.of(new BuildingSample.Cell(BlockPos.ZERO, Blocks.OAK_PLANKS.defaultBlockState(), "wall", "wall_north")));
        var tokens = List.of("@part/wall_north=stone_bricks*1,mossy_stone_bricks*1");
        ReplacementParser.validateScatterRoles(tokens, List.of(tree, house));
        assertTrue(ReplacementParser.parseForScatter(tokens, tree, null).isEmpty());
        var layout = BatchPlacement.layout(
                List.of(new PlacementInstance(house, BlockPos.ZERO, SampleTransform.IDENTITY)), 1,
                candidate -> ReplacementParser.parseForScatter(tokens, candidate, null));
        var block = layout.blocks().get(BlockPos.ZERO);
        assertTrue(block.is(Blocks.STONE_BRICKS) || block.is(Blocks.MOSSY_STONE_BRICKS));
    }

    private static BuildingSample sample(String name) {
        return new BuildingSample(Identifier.parse("test:" + name), BuildingSample.Category.PROP,
                List.of(new BuildingSample.Cell(new BlockPos(0, -2, 0), Blocks.OAK_LOG.defaultBlockState(), "trunk"),
                        new BuildingSample.Cell(new BlockPos(0, -3, 0), Blocks.AIR.defaultBlockState(), "")));
    }
}

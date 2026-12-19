package dev.buildsamples.placement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Cell;
import dev.buildsamples.swap.Replacement;
import dev.buildsamples.swap.ReplacementParser;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class WeightedReplacementTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void mixUsesSeedAndOffsetAndNormalizesRatios() {
        var sample = sample();
        var normal = choices(sample, "@wall=stone_bricks*60,cracked_stone_bricks*25,mossy_stone_bricks*15~42");
        assertEquals(normal, choices(sample, "@wall=stone_bricks*12,cracked_stone_bricks*5,mossy_stone_bricks*3~42"));
        assertNotEquals(normal, choices(sample, "@wall=stone_bricks*60,cracked_stone_bricks*25,mossy_stone_bricks*15~43"));
        long stoneCount = normal.stream().filter(block -> block == Blocks.STONE_BRICKS).count();
        long crackedCount = normal.stream().filter(block -> block == Blocks.CRACKED_STONE_BRICKS).count();
        assertTrue(stoneCount > 550 && stoneCount < 650);
        assertTrue(crackedCount > 200 && crackedCount < 300);
    }

    @Test
    void partMixTargetsOnlyThatFaceAndRejectsBadWeights() {
        var sample = sample();
        var rules = ReplacementParser.parse("@part/wall_north=stone_bricks*1,mossy_stone_bricks*2", sample, null);
        assertNotEquals(Blocks.COBBLESTONE, Replacement.apply(rules, sample.cells().get(0)).getBlock());
        assertSame(Blocks.COBBLESTONE, Replacement.apply(rules, sample.cells().get(1)).getBlock());
        assertThrows(IllegalArgumentException.class,
                () -> ReplacementParser.parse("@wall=stone_bricks*0,mossy_stone_bricks*2", sample, null));
        assertThrows(IllegalArgumentException.class,
                () -> ReplacementParser.parse("@part/roof=stone_bricks*1,mossy_stone_bricks*2", sample, null));
    }

    private static BuildingSample sample() {
        return new BuildingSample(Identifier.parse("test:house"), BuildingSample.Category.OTHER,
                IntStream.range(0, 1_000).mapToObj(i -> new Cell(new BlockPos(i % 20, 0, i / 20),
                        Blocks.COBBLESTONE.defaultBlockState(), "wall", i % 2 == 0 ? "wall_north" : "wall_south"))
                        .toList());
    }

    private static List<Block> choices(BuildingSample sample, String token) {
        var rules = ReplacementParser.parse(token, sample, null);
        return sample.cells().stream().map(cell -> Replacement.apply(rules, cell).getBlock()).toList();
    }
}

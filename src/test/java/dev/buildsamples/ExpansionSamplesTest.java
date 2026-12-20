package dev.buildsamples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.registry.SampleRegistry;
import dev.buildsamples.swap.MaterialPresets;
import dev.buildsamples.swap.Replacement;
import dev.buildsamples.swap.ReplacementParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ExpansionSamplesTest {
    private static List<BuildingSample> expansion;

    @BeforeAll
    static void bootstrap() throws IOException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var builtIns = SampleRegistry.loadBuiltIns().builtIns().stream()
                .collect(Collectors.toMap(BuildingSample::id, sample -> sample));
        try (var input = ExpansionSamplesTest.class.getResourceAsStream(
                "/data/build_samples/samples/expansion_80.json")) {
            assertNotNull(input);
            var reader = new InputStreamReader(input, StandardCharsets.UTF_8);
            var json = JsonParser.parseReader(reader);
            expansion = BuildingSample.CODEC.listOf().parse(JsonOps.INSTANCE, json).getOrThrow().stream()
                    .map(sample -> {
                        var registered = builtIns.get(sample.id());
                        assertNotNull(registered, sample.id().toString());
                        assertEquals(sample.category(), registered.category());
                        assertEquals(sample.cells(), registered.cells().stream().map(cell ->
                                new BuildingSample.Cell(cell.offset(), cell.state(), cell.role())).toList());
                        return registered;
                    }).toList();
        }
    }

    @Test
    void allMuseSamplesAreRegisteredWithValidCells() {
        assertEquals(80, expansion.size());
        assertEquals(6146, expansion.stream().mapToInt(sample -> sample.cells().size()).sum());
        assertEquals(Map.of(Category.GATE, 8L, Category.TOWER, 8L, Category.ARCH, 8L, Category.BALCONY, 8L,
                        Category.STAIR, 8L, Category.PLANT, 16L, Category.PROP, 24L),
                expansion.stream().collect(Collectors.groupingBy(BuildingSample::category, Collectors.counting())));
        for (var sample : expansion) {
            assertTrue(sample.cells().stream().noneMatch(cell -> cell.state().isAir()), sample.id().toString());
        }
    }

    @Test
    void openWaterHasABottomAndBanksWithinTheSample() {
        for (var sample : expansion) {
            var blocks = blocks(sample);
            for (var cell : sample.cells()) {
                if (!cell.state().is(Blocks.WATER)) {
                    continue;
                }
                for (var direction : Direction.values()) {
                    if (direction == Direction.UP) {
                        continue;
                    }
                    var neighborPos = cell.offset().relative(direction);
                    var neighbor = blocks.get(neighborPos);
                    assertTrue(neighbor != null && (neighbor.is(Blocks.WATER) || neighbor.is(Blocks.FARMLAND)
                                    || neighbor.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, neighborPos)),
                            sample.id() + " water at " + cell.offset() + " is open toward " + direction);
                }
            }
        }
    }

    private static Map<BlockPos, BlockState> blocks(BuildingSample sample) {
        return sample.cells().stream().collect(Collectors.toMap(BuildingSample.Cell::offset, BuildingSample.Cell::state));
    }

    @Test
    void bedHalvesMatchTheDirectionFromFootToHead() {
        for (var sample : expansion) {
            var blocks = blocks(sample);
            for (var cell : sample.cells()) {
                var state = cell.state();
                if (!(state.getBlock() instanceof AbstractBedBlock)) {
                    continue;
                }
                var facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
                boolean foot = state.getValue(AbstractBedBlock.PART) == BedPart.FOOT;
                var partner = blocks.get(cell.offset().relative(foot ? facing : facing.getOpposite()));
                assertNotNull(partner, sample.id() + " missing bed half at " + cell.offset());
                assertSame(state.setValue(AbstractBedBlock.PART, foot ? BedPart.HEAD : BedPart.FOOT), partner,
                        sample.id() + " mismatched bed half at " + cell.offset());
            }
        }
    }

    @Test
    void wallAttachmentsHaveBackingBlocksWithinTheSample() {
        for (var sample : expansion) {
            var blocks = blocks(sample);
            for (var cell : sample.cells()) {
                var state = cell.state();
                var block = state.getBlock();
                String detail = sample.id() + " " + cell.offset();
                if (state.is(Blocks.LADDER) || block instanceof WallSignBlock || block instanceof WallBannerBlock) {
                    var facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
                    var backingPos = cell.offset().relative(facing.getOpposite());
                    var backing = blocks.get(backingPos);
                    assertNotNull(backing, detail);
                    assertTrue(state.is(Blocks.LADDER)
                            ? backing.isFaceSturdy(EmptyBlockGetter.INSTANCE, backingPos, facing)
                            : backing.isSolid(), detail);
                } else if (block instanceof MultifaceBlock) {
                    for (var face : MultifaceBlock.availableFaces(state)) {
                        var backingPos = cell.offset().relative(face);
                        var backing = blocks.get(backingPos);
                        assertNotNull(backing, detail);
                        assertTrue(MultifaceBlock.canAttachTo(EmptyBlockGetter.INSTANCE, face, backingPos, backing),
                                detail);
                    }
                }
            }
        }
    }

    @Test
    void lanternsHaveSupportOnTheirMountedFace() {
        for (var sample : expansion) {
            var blocks = blocks(sample);
            for (var cell : sample.cells()) {
                if (!(cell.state().getBlock() instanceof LanternBlock)) {
                    continue;
                }
                boolean hanging = cell.state().getValue(BlockStateProperties.HANGING);
                var backingPos = hanging ? cell.offset().above() : cell.offset().below();
                var backing = blocks.get(backingPos);
                String detail = sample.id() + " unsupported lantern at " + cell.offset();
                assertNotNull(backing, detail);
                assertFalse(hanging && backing.is(BlockTags.UNSTABLE_BOTTOM_CENTER), detail);
                assertTrue(backing.isFaceSturdy(EmptyBlockGetter.INSTANCE, backingPos,
                        hanging ? Direction.DOWN : Direction.UP, SupportType.CENTER), detail);
            }
        }
    }

    @Test
    void themesResolveEveryExpansionRoleWithoutBreakingBlockStates() {
        var roles = expansion.stream().flatMap(sample -> sample.cells().stream()).map(BuildingSample.Cell::role)
                .filter(role -> !role.isEmpty()).collect(Collectors.toSet());
        var fixedBlocks = Set.of(Blocks.WATER, Blocks.IRON_BARS, Blocks.IRON_CHAIN, Blocks.WHEAT,
                Blocks.GLOW_LICHEN);
        assertTrue(MaterialPresets.themeNames().size() >= 7);
        for (var name : MaterialPresets.themeNames()) {
            var supported = new HashSet<String>();
            for (var sample : expansion) {
                var rules = ReplacementParser.parse(name, sample, null);
                for (var cell : sample.cells()) {
                    var state = Replacement.apply(rules, cell);
                    String detail = name + " " + sample.id() + " " + cell.offset();
                    assertFalse(state.isAir(), detail);
                    if (cell.role().isEmpty() || fixedBlocks.contains(cell.state().getBlock())
                            || cell.state().getBlock() instanceof AbstractBedBlock) {
                        assertSame(cell.state(), state, detail);
                    }
                    assertEquals(cell.state().getValues().collect(Collectors.toSet()),
                            state.getValues().collect(Collectors.toSet()), detail);
                    if (rules.getFirst().replace(cell).isPresent()) {
                        supported.add(cell.role());
                    }
                }
            }
            assertEquals(roles, supported, name);
        }
    }
}

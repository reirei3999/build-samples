package dev.buildsamples.registry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.buildsamples.api.BuildingSample;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.SavedDataStorage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorldSamplesTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void sampleWithRolesAndBlockPropertiesSurvivesAWorldStorageReopen(@TempDir Path dir) {
        var id = Identifier.parse("test:custom_roof");
        var stairs = Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
        var sample = new BuildingSample(id, BuildingSample.Category.ROOF, List.of(
                new BuildingSample.Cell(BlockPos.ZERO, stairs, "roof"),
                new BuildingSample.Cell(new BlockPos(0, -1, 0), Blocks.OAK_PLANKS.defaultBlockState(), "wall")));
        var registries = HolderLookup.Provider.create(Stream.of(BuiltInRegistries.BLOCK));
        try (var storage = new SavedDataStorage(dir, DataFixers.getDataFixer(), registries)) {
            var samples = storage.computeIfAbsent(WorldSamples.TYPE);
            assertTrue(samples.add(sample));
            assertFalse(samples.add(sample));
            storage.saveAndJoin();
        }
        try (var storage = new SavedDataStorage(dir, DataFixers.getDataFixer(), registries)) {
            assertEquals(sample, storage.computeIfAbsent(WorldSamples.TYPE).find(id));
        }
    }
}

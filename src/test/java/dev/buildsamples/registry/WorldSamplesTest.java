package dev.buildsamples.registry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
import net.minecraft.world.level.block.Block;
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
    void renameAndDeleteCustomSamplesPersistAndProtectBuiltIns(@TempDir Path dir) {
        var id = Identifier.parse("test:custom");
        var newId = Identifier.parse("test:renamed");
        var otherId = Identifier.parse("test:other");
        var registry = SampleRegistry.loadBuiltIns();
        var builtIn = Identifier.parse("build_samples:stone_wall");
        var cells = List.of(new BuildingSample.Cell(BlockPos.ZERO, Blocks.STONE.defaultBlockState(), "wall"));
        var sample = new BuildingSample(id, BuildingSample.Category.WALL, cells);
        var registries = HolderLookup.Provider.create(Stream.of(BuiltInRegistries.BLOCK));
        try (var storage = new SavedDataStorage(dir, DataFixers.getDataFixer(), registries)) {
            var saved = storage.computeIfAbsent(WorldSamples.TYPE);
            assertTrue(saved.add(sample));
            assertTrue(saved.add(new BuildingSample(otherId, sample.category(), cells)));
            assertThrows(IllegalArgumentException.class, () -> registry.renameForWorld(saved, id, otherId));
            assertThrows(IllegalArgumentException.class, () -> registry.renameForWorld(saved, id, builtIn));
            assertThrows(IllegalArgumentException.class, () -> registry.renameForWorld(saved, builtIn, newId));
            assertThrows(IllegalArgumentException.class, () -> registry.deleteForWorld(saved, builtIn));
            assertEquals(sample, registry.findForWorld(saved, id).orElseThrow());
            registry.renameForWorld(saved, id, newId);
            registry.deleteForWorld(saved, otherId);
            assertThrows(IllegalArgumentException.class, () -> registry.deleteForWorld(saved, otherId));
            storage.saveAndJoin();
        }
        try (var storage = new SavedDataStorage(dir, DataFixers.getDataFixer(), registries)) {
            var saved = storage.computeIfAbsent(WorldSamples.TYPE);
            assertTrue(registry.findForWorld(saved, id).isEmpty());
            assertTrue(registry.findForWorld(saved, otherId).isEmpty());
            assertTrue(registry.findForWorld(saved, builtIn).isPresent());
            assertEquals(new BuildingSample(newId, sample.category(), cells),
                    registry.findForWorld(saved, newId).orElseThrow());
        }
    }

    @Test
    void savedSampleRemainsPlaceableWhenAnUpdateAddsTheSameBuiltInId(@TempDir Path dir) {
        var id = Identifier.parse("build_samples:aincrad_gable_roof");
        var savedSample = new BuildingSample(id, BuildingSample.Category.ROOF, List.of(
                new BuildingSample.Cell(BlockPos.ZERO, Blocks.SPRUCE_PLANKS.defaultBlockState(), "roof")));
        var registries = HolderLookup.Provider.create(Stream.of(BuiltInRegistries.BLOCK));
        try (var storage = new SavedDataStorage(dir, DataFixers.getDataFixer(), registries)) {
            assertTrue(storage.computeIfAbsent(WorldSamples.TYPE).add(savedSample));
            storage.saveAndJoin();
        }
        try (var storage = new SavedDataStorage(dir, DataFixers.getDataFixer(), registries)) {
            var saved = storage.computeIfAbsent(WorldSamples.TYPE);
            var registry = SampleRegistry.loadBuiltIns();
            assertTrue(registry.builtIns().stream().anyMatch(sample -> sample.id().equals(id)));
            assertEquals(savedSample, registry.findForWorld(saved, id).orElseThrow());
            assertEquals(List.of(savedSample), registry.listForWorld(saved).stream()
                    .filter(sample -> sample.id().equals(id)).toList());
            assertTrue(registry.findForWorld(saved, Identifier.parse("build_samples:stone_wall")).isPresent());
        }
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

    @Test
    void editingReplacesCustomSampleUnderTheSameIdWithoutCreatingUnknownIds(@TempDir Path dir) {
        var registry = SampleRegistry.loadBuiltIns();
        var id = Identifier.parse("test:custom");
        var original = singleBlock(id, Blocks.STONE);
        var edited = singleBlock(id, Blocks.COBBLESTONE);
        var registries = HolderLookup.Provider.create(Stream.of(BuiltInRegistries.BLOCK));
        try (var storage = new SavedDataStorage(dir, DataFixers.getDataFixer(), registries)) {
            var saved = storage.computeIfAbsent(WorldSamples.TYPE);
            assertThrows(IllegalArgumentException.class, () -> registry.saveEditForWorld(saved, edited));
            assertTrue(saved.add(original));
            registry.saveEditForWorld(saved, edited);
            assertEquals(List.of(edited), List.copyOf(saved.samples()));
            storage.saveAndJoin();
        }
        try (var storage = new SavedDataStorage(dir, DataFixers.getDataFixer(), registries)) {
            assertEquals(edited, registry.findForWorld(storage.computeIfAbsent(WorldSamples.TYPE), id).orElseThrow());
        }
    }

    @Test
    void editedBuiltInShadowsTheCatalogUntilTheOverrideIsRemoved(@TempDir Path dir) {
        var registry = SampleRegistry.loadBuiltIns();
        var id = Identifier.parse("build_samples:stone_wall");
        var edited = singleBlock(id, Blocks.BRICKS);
        var registries = HolderLookup.Provider.create(Stream.of(BuiltInRegistries.BLOCK));
        BuildingSample original;
        try (var storage = new SavedDataStorage(dir, DataFixers.getDataFixer(), registries)) {
            var saved = storage.computeIfAbsent(WorldSamples.TYPE);
            original = registry.findForWorld(saved, id).orElseThrow();
            registry.saveEditForWorld(saved, edited);
            assertEquals(List.of(edited), registry.listForWorld(saved).stream()
                    .filter(sample -> sample.id().equals(id)).toList());
            storage.saveAndJoin();
        }
        try (var storage = new SavedDataStorage(dir, DataFixers.getDataFixer(), registries)) {
            var saved = storage.computeIfAbsent(WorldSamples.TYPE);
            assertEquals(edited, registry.findForWorld(saved, id).orElseThrow());
            registry.deleteForWorld(saved, id);
            assertEquals(original, registry.findForWorld(saved, id).orElseThrow());
            assertThrows(IllegalArgumentException.class, () -> registry.deleteForWorld(saved, id));
            storage.saveAndJoin();
        }
        try (var storage = new SavedDataStorage(dir, DataFixers.getDataFixer(), registries)) {
            assertEquals(original, registry.findForWorld(storage.computeIfAbsent(WorldSamples.TYPE), id).orElseThrow());
        }
    }

    private static BuildingSample singleBlock(Identifier id, Block block) {
        return new BuildingSample(id, BuildingSample.Category.WALL, List.of(
                new BuildingSample.Cell(BlockPos.ZERO, block.defaultBlockState(), "wall")));
    }
}

package dev.buildsamples.importer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.swap.MaterialPresets;
import dev.buildsamples.swap.Replacement;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SchematicImporterTest {
    private static final Identifier ID = Identifier.parse("imported:test");

    @TempDir
    Path directory;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 3})
    void readsSpongeBlockStatesAndNormalizesOccupiedBounds(int version) throws IOException {
        int[] indices = new int[4 * 3 * 3];
        indices[index(4, 3, 1, 1, 1)] = 1;
        indices[index(4, 3, 2, 2, 2)] = 129;
        indices[index(4, 3, 0, 0, 0)] = 2;
        var tag = sponge(version, 4, 3, 3, Map.of("minecraft:air", 0, "minecraft:stone_bricks", 1,
                "minecraft:cave_air", 2, "minecraft:oak_stairs[facing=north,half=top,waterlogged=true]", 129),
                varints(indices));
        var sample = read("offset.schem", tag, version == 3, Category.ROOF);

        assertEquals(ID, sample.id());
        assertEquals(Category.ROOF, sample.category());
        assertEquals(List.of(BlockPos.ZERO, new BlockPos(1, 1, 1)), sample.cells().stream()
                .map(BuildingSample.Cell::offset).toList());
        assertSame(Blocks.STONE_BRICKS, sample.cells().getFirst().state().getBlock());
        var stair = sample.cells().getLast().state();
        assertSame(Blocks.OAK_STAIRS, stair.getBlock());
        assertEquals(Direction.NORTH, stair.getValue(BlockStateProperties.HORIZONTAL_FACING));
        assertEquals(Half.TOP, stair.getValue(BlockStateProperties.HALF));
        assertTrue(stair.getValue(BlockStateProperties.WATERLOGGED));
        assertEquals(List.of("roof", "roof"), sample.cells().stream().map(BuildingSample.Cell::role).toList());
    }

    @Test
    void readsLegacyIdsMetadataAndBothAddBlocksNibbles() throws IOException {
        var tag = dimensions(12, 1, 1);
        tag.putString("Materials", "Alpha");
        tag.putByteArray("Blocks", new byte[]{0, 1, 1, 5, 53, 20, 89, (byte) 160, 44, 1, 17, (byte) 169});
        tag.putByteArray("Data", new byte[]{0, 2, 0, 1, 7, 0, 0, 14, 10, 0, 5, 0});
        tag.putByteArray("AddBlocks", new byte[]{0, 1, 0, 0, 16, 0});
        var sample = read("legacy.schematic", tag, true, Category.OTHER);
        assertEquals(List.of(Blocks.POLISHED_GRANITE, Blocks.SPRUCE_PLANKS, Blocks.OAK_STAIRS, Blocks.GLASS,
                Blocks.GLOWSTONE, Blocks.STAINED_GLASS_PANE.red(), Blocks.PETRIFIED_OAK_SLAB,
                Blocks.SPRUCE_LOG, Blocks.SEA_LANTERN),
                sample.cells().stream().map(cell -> cell.state().getBlock()).toList());
        assertEquals(List.of(0, 2, 3, 4, 5, 6, 7, 9, 10), sample.cells().stream()
                .map(cell -> cell.offset().getX()).toList());
        var stair = at(sample, 3, 0, 0).state();
        assertEquals(Direction.NORTH, stair.getValue(BlockStateProperties.HORIZONTAL_FACING));
        assertEquals(Half.TOP, stair.getValue(BlockStateProperties.HALF));
        assertEquals(SlabType.TOP, at(sample, 7, 0, 0).state().getValue(BlockStateProperties.SLAB_TYPE));
        assertEquals(Direction.Axis.X, at(sample, 9, 0, 0).state().getValue(BlockStateProperties.AXIS));
        assertEquals("window", at(sample, 4, 0, 0).role());
        assertEquals("light", at(sample, 5, 0, 0).role());
    }

    @Test
    void inferredRolesDriveIndependentOverridesAndThemes() throws IOException {
        int[] indices = new int[3 * 3 * 3];
        indices[index(3, 3, 0, 0, 0)] = 1;
        indices[index(3, 3, 1, 0, 1)] = 1;
        indices[index(3, 3, 2, 1, 2)] = 2;
        indices[index(3, 3, 0, 1, 0)] = 3;
        indices[index(3, 3, 1, 1, 0)] = 4;
        indices[index(3, 3, 2, 1, 0)] = 5;
        indices[index(3, 3, 1, 2, 1)] = 6;
        indices[index(3, 3, 2, 2, 2)] = 7;
        var sample = read("house.schem", sponge(3, 3, 3, 3, Map.of("minecraft:air", 0,
                "minecraft:cobblestone", 1, "minecraft:oak_log", 2, "minecraft:glass_pane", 3,
                "minecraft:oak_fence", 4, "minecraft:glowstone", 5,
                "minecraft:cobblestone_stairs[facing=west]", 6, "minecraft:oak_slab", 7), varints(indices)),
                true, Category.OTHER);

        var wall = at(sample, 0, 0, 0);
        var roof = at(sample, 1, 2, 1);
        assertEquals("wall", wall.role());
        assertEquals("roof", roof.role());
        assertEquals("roof", at(sample, 2, 2, 2).role());
        assertEquals("floor", at(sample, 1, 0, 1).role());
        assertEquals("frame", at(sample, 2, 1, 2).role());
        assertEquals("window", at(sample, 0, 1, 0).role());
        assertEquals("trim", at(sample, 1, 1, 0).role());
        assertEquals("light", at(sample, 2, 1, 0).role());

        var overrides = List.of(Replacement.role("wall", Blocks.SPRUCE_PLANKS),
                Replacement.role("roof", Blocks.BRICK_STAIRS));
        assertSame(Blocks.SPRUCE_PLANKS, Replacement.apply(overrides, wall.state(), wall.role()).getBlock());
        assertSame(Blocks.BRICK_STAIRS, Replacement.apply(overrides, roof.state(), roof.role()).getBlock());

        var aincrad = MaterialPresets.find("theme_aincrad_stone_town").orElseThrow();
        assertSame(Blocks.STONE_BRICKS, Replacement.apply(List.of(aincrad), wall.state(), wall.role()).getBlock());
        var aincradRoof = Replacement.apply(List.of(aincrad), roof.state(), roof.role());
        assertSame(Blocks.DEEPSLATE_TILE_STAIRS, aincradRoof.getBlock());
        assertEquals(Direction.WEST, aincradRoof.getValue(BlockStateProperties.HORIZONTAL_FACING));
        var forest = MaterialPresets.find("theme_forest_village").orElseThrow();
        assertSame(Blocks.MOSSY_STONE_BRICKS, Replacement.apply(List.of(forest), wall.state(), wall.role()).getBlock());
        assertSame(Blocks.MOSSY_COBBLESTONE_STAIRS, Replacement.apply(List.of(forest), roof.state(), roof.role()).getBlock());
        var light = at(sample, 2, 1, 0);
        assertSame(Blocks.SHROOMLIGHT, Replacement.apply(List.of(forest), light.state(), light.role()).getBlock());
    }

    @Test
    void rejectsAirOnlyUnknownPaletteIndexAndTruncatedVarint() throws IOException {
        var palette = Map.of("minecraft:air", 0);
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> read("empty.schem", sponge(2, 1, 1, 1, palette, varints(0)), true, Category.OTHER))
                .getMessage().contains("1 to 32768"));
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> read("missing-index.schem", sponge(2, 1, 1, 1, palette, varints(1)), true, Category.OTHER))
                .getMessage().contains("Unknown schematic palette index"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> read("truncated.schem",
                sponge(2, 1, 1, 1, palette, new byte[]{(byte) 128}), true, Category.OTHER))
                .getMessage().contains("Truncated schematic block data"));
    }

    @Test
    void listsAndResolvesOnlyDirectSchematicFiles() throws IOException {
        Path dir = directory.resolve("schematics");
        assertEquals(List.of(), SchematicImporter.listFiles(dir));
        assertTrue(Files.isDirectory(dir));
        Path first = Files.createFile(dir.resolve("A roof.SCHEM"));
        Files.createFile(dir.resolve("z.schematic"));
        Files.createFile(dir.resolve("ignore.txt"));
        Files.createDirectory(dir.resolve("sub.schem"));
        Path outside = Files.createFile(directory.resolve("outside.schem"));

        assertEquals(List.of("A roof.SCHEM", "z.schematic"), SchematicImporter.listFiles(dir));
        assertEquals(first, SchematicImporter.resolveFile(dir, "A roof.SCHEM"));
        assertEquals(Identifier.parse("imported:a_roof"), SchematicImporter.defaultSampleId("A roof.SCHEM"));
        assertThrows(IllegalArgumentException.class, () -> SchematicImporter.resolveFile(dir, "../outside.schem"));
        assertThrows(IllegalArgumentException.class, () -> SchematicImporter.resolveFile(dir, outside.toString()));
        assertThrows(IOException.class, () -> SchematicImporter.resolveFile(dir, "missing.schem"));
        assertThrows(IOException.class,
                () -> SchematicImporter.importFile(dir.resolve("missing.schem"), ID, Category.OTHER));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void doesNotListOrResolveSymbolicLinks() throws IOException {
        Path dir = Files.createDirectory(directory.resolve("schematics"));
        Path outside = Files.createFile(directory.resolve("outside.schem"));
        Files.createSymbolicLink(dir.resolve("link.schem"), outside);
        assertEquals(List.of(), SchematicImporter.listFiles(dir));
        assertThrows(IOException.class, () -> SchematicImporter.resolveFile(dir, "link.schem"));
    }

    @Test
    void reportsCorruptNbtAsAnImportError() throws IOException {
        var path = Files.write(directory.resolve("corrupt.schem"), new byte[]{10, 0, 0, 3});
        assertEquals("Invalid schematic NBT in corrupt.schem", assertThrows(IOException.class,
                () -> SchematicImporter.importFile(path, ID, Category.OTHER)).getMessage());
    }

    @Test
    void rejectsSamplesAboveCellLimit() {
        var tag = sponge(3, 256, 1, 129, Map.of("minecraft:stone", 0), new byte[256 * 129]);
        assertTrue(assertThrows(IllegalArgumentException.class, () -> read("large.schem", tag, true, Category.OTHER))
                .getMessage().contains("1 to 32768"));
    }

    @Test
    void checksFullSchematicVolumeBeforeDiscardingAir() throws IOException {
        var tag = sponge(3, 10, 1, 1, Map.of("minecraft:stone", 0, "minecraft:air", 1),
                new byte[]{0, 1, 1, 1, 1, 1, 1, 1, 1, 1});
        var path = directory.resolve("sparse.schem");
        NbtIo.writeCompressed(tag, path);
        assertEquals(1, SchematicImporter.importFile(path, ID, Category.OTHER, 10).cells().size());
        assertEquals("Schematic volume exceeds 9 blocks", assertThrows(IllegalArgumentException.class,
                () -> SchematicImporter.importFile(path, ID, Category.OTHER, 9)).getMessage());
    }

    private BuildingSample read(String file, CompoundTag tag, boolean gzip, Category category) throws IOException {
        Path path = directory.resolve(file);
        if (gzip) {
            NbtIo.writeCompressed(tag, path);
        } else {
            try (var out = new DataOutputStream(Files.newOutputStream(path))) {
                NbtIo.write(tag, out);
            }
        }
        return SchematicImporter.importFile(path, ID, category);
    }

    private static CompoundTag sponge(int version, int width, int height, int length,
                                      Map<String, Integer> blockIds, byte[] data) {
        var schematic = dimensions(width, height, length);
        schematic.putInt("Version", version);
        schematic.putIntArray("Offset", new int[]{-7, 10, 24});
        var blocks = version == 2 ? schematic : new CompoundTag();
        var palette = new CompoundTag();
        blockIds.forEach(palette::putInt);
        blocks.put("Palette", palette);
        blocks.putByteArray(version == 2 ? "BlockData" : "Data", data);
        if (version == 2) {
            return schematic;
        }
        schematic.put("Blocks", blocks);
        var root = new CompoundTag();
        root.put("Schematic", schematic);
        return root;
    }

    private static CompoundTag dimensions(int width, int height, int length) {
        var tag = new CompoundTag();
        tag.putShort("Width", (short) width);
        tag.putShort("Height", (short) height);
        tag.putShort("Length", (short) length);
        return tag;
    }

    private static int index(int width, int length, int x, int y, int z) {
        return x + width * (z + length * y);
    }

    private static byte[] varints(int... indices) {
        var bytes = new ByteArrayOutputStream();
        for (int index : indices) {
            while (index >= 128) {
                bytes.write((index & 127) | 128);
                index >>>= 7;
            }
            bytes.write(index);
        }
        return bytes.toByteArray();
    }

    private static BuildingSample.Cell at(BuildingSample sample, int x, int y, int z) {
        var pos = new BlockPos(x, y, z);
        return sample.cells().stream().filter(cell -> cell.offset().equals(pos)).findFirst().orElseThrow();
    }
}

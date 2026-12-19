package dev.buildsamples.importer;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtException;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.ReportedNbtException;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

public final class SchematicImporter {
    private static final long MAX_NBT_BYTES = 32L * 1024 * 1024;
    private SchematicImporter() {}

    public static Path defaultDirectory() {
        return FabricLoader.getInstance().getConfigDir().resolve("build_samples").resolve("schematics");
    }

    public static List<String> listFiles(Path dir) throws IOException {
        try (var entries = Files.list(Files.createDirectories(dir))) {
            return entries.filter(file -> Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
                    .map(file -> file.getFileName().toString())
                    .filter(SchematicImporter::supported)
                    .sorted().toList();
        }
    }

    public static Path resolveFile(Path dir, String filename) throws IOException {
        Path name = Path.of(filename);
        if (name.isAbsolute() || name.getNameCount() != 1 || filename.contains("\\")
                || !filename.equals(name.getFileName().toString()) || filename.equals(".") || filename.equals("..")) {
            throw new IllegalArgumentException("Expected a filename inside the schematics folder");
        }
        if (!supported(filename)) {
            throw new IllegalArgumentException("Expected a .schem or .schematic file");
        }
        Path file = Files.createDirectories(dir).toRealPath().resolve(name);
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("No schematic file in the schematics folder named " + filename);
        }
        return file;
    }

    public static Identifier defaultSampleId(String filename) {
        String name = filename.toLowerCase(Locale.ROOT).replaceFirst("\\.(schem|schematic)$", "");
        String path = name.replaceAll("[^a-z0-9._/-]", "_");
        return Identifier.fromNamespaceAndPath("imported", path.isEmpty() ? "sample" : path);
    }

    public static BuildingSample importFile(Path file, Identifier id, Category category) throws IOException {
        return importFile(file, id, category, Integer.MAX_VALUE);
    }

    public static BuildingSample importFile(Path file, Identifier id, Category category, int maxBlockVolume) throws IOException {
        String filename = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (!supported(filename)) {
            throw new IllegalArgumentException("Expected a .schem or .schematic file");
        }
        CompoundTag root = readNbt(file);
        var occupied = new ArrayList<Occupied>();
        if (filename.endsWith(".schematic")) {
            readLegacy(root, occupied, maxBlockVolume);
        } else if (root.getCompound("Schematic").isPresent()) {
            var schematic = compound(root, "Schematic");
            requireVersion(schematic, 3);
            readSponge(schematic, compound(schematic, "Blocks"), "Data", occupied, maxBlockVolume);
        } else {
            requireVersion(root, 2);
            readSponge(root, root, "BlockData", occupied, maxBlockVolume);
        }
        return sample(id, category, occupied);
    }

    private static boolean supported(String filename) {
        String name = filename.toLowerCase(Locale.ROOT);
        return name.endsWith(".schem") || name.endsWith(".schematic");
    }

    private static CompoundTag readNbt(Path file) throws IOException {
        try (var input = new BufferedInputStream(Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS))) {
            input.mark(2);
            boolean gzip = input.read() == 0x1f && input.read() == 0x8b;
            input.reset();
            var accounter = NbtAccounter.create(MAX_NBT_BYTES);
            return gzip ? NbtIo.readCompressed(input, accounter) : NbtIo.read(new DataInputStream(input), accounter);
        } catch (NbtException | ReportedNbtException | NegativeArraySizeException e) {
            throw new IOException("Invalid schematic NBT in " + file.getFileName(), e);
        }
    }

    private static void requireVersion(CompoundTag tag, int expected) {
        int version = tag.getInt("Version").orElse(-1);
        if (version != expected) {
            throw new IllegalArgumentException("Expected Sponge schematic version " + expected + ", found " + version);
        }
    }

    private static CompoundTag compound(CompoundTag tag, String key) {
        return tag.getCompound(key).orElseThrow(() -> new IllegalArgumentException("Missing compound: " + key));
    }

    private static byte[] bytes(CompoundTag tag, String key) {
        return tag.getByteArray(key).orElseThrow(() -> new IllegalArgumentException("Missing byte array: " + key));
    }

    private static void readSponge(CompoundTag dimensions, CompoundTag blocks, String dataKey,
                                   List<Occupied> occupied, int maxBlockVolume) {
        var size = Size.read(dimensions, maxBlockVolume);
        var palette = new HashMap<Integer, BlockState>();
        var entries = compound(blocks, "Palette");
        for (String key : entries.keySet()) {
            int index = entries.getInt(key).orElse(-1);
            if (index < 0 || palette.putIfAbsent(index, parseState(key)) != null) {
                throw new IllegalArgumentException("Invalid or duplicate schematic palette index: " + index);
            }
        }
        byte[] data = bytes(blocks, dataKey);
        var indices = new PaletteIndices(data);
        for (int i = 0; i < size.volume(); i++) {
            int index = indices.next();
            BlockState state = palette.get(index);
            if (state == null) {
                throw new IllegalArgumentException("Unknown schematic palette index: " + index);
            }
            add(occupied, size, i, state);
        }
        if (indices.cursor != data.length) {
            throw new IllegalArgumentException("Schematic block data exceeds its dimensions");
        }
    }

    private static BlockState parseState(String text) {
        int bracket = text.indexOf('[');
        String name = bracket < 0 ? text : text.substring(0, bracket);
        Identifier id = Identifier.tryParse(name);
        if (id == null || id.getPath().isEmpty()) {
            throw new IllegalArgumentException("Invalid schematic block: " + text);
        }
        var block = BuiltInRegistries.BLOCK.getOptional(id)
                .orElseThrow(() -> new IllegalArgumentException("Unknown schematic block: " + name));
        BlockState state = block.defaultBlockState();
        if (bracket < 0) {
            return state;
        }
        if (!text.endsWith("]")) {
            throw new IllegalArgumentException("Invalid schematic block state: " + text);
        }
        String properties = text.substring(bracket + 1, text.length() - 1);
        var seen = new HashSet<String>();
        for (String assignment : properties.split(",", -1)) {
            int equals = assignment.indexOf('=');
            if (equals < 1) {
                throw new IllegalArgumentException("Invalid schematic block state: " + text);
            }
            String key = assignment.substring(0, equals);
            var property = block.getStateDefinition().getProperty(key);
            if (property == null || !seen.add(key)) {
                throw new IllegalArgumentException("Unknown or duplicate block property: " + key + " in " + text);
            }
            state = setProperty(state, property, assignment.substring(equals + 1));
        }
        return state;
    }

    private static <T extends Comparable<T>> BlockState setProperty(BlockState state, Property<T> property, String raw) {
        return state.setValue(property, property.getValue(raw).orElseThrow(
                () -> new IllegalArgumentException("Invalid value for " + property.getName() + ": " + raw)));
    }

    private static void readLegacy(CompoundTag root, List<Occupied> occupied, int maxBlockVolume) {
        var size = Size.read(root, maxBlockVolume);
        byte[] blocks = bytes(root, "Blocks");
        byte[] data = bytes(root, "Data");
        byte[] high = root.contains("AddBlocks") ? bytes(root, "AddBlocks") : null;
        int count = size.volume();
        if (blocks.length != count || data.length != count
                || (high != null && high.length != (count + 1L) / 2)) {
            throw new IllegalArgumentException("Legacy schematic block data does not match its dimensions");
        }
        var states = new HashMap<Integer, BlockState>();
        for (int i = 0; i < count; i++) {
            int id = Byte.toUnsignedInt(blocks[i]);
            if (high != null) {
                id |= ((high[i / 2] >>> (4 * (i % 2))) & 15) << 8;
            }
            int key = (id << 4) | (data[i] & 15);
            add(occupied, size, i, states.computeIfAbsent(key, LegacyBlockStates::get));
        }
    }

    private static void add(List<Occupied> occupied, Size size, int index, BlockState state) {
        if (state.isAir()) {
            return;
        }
        if (occupied.size() == BuildingSample.MAX_CELLS) {
            throw new IllegalArgumentException("A sample must contain 1 to " + BuildingSample.MAX_CELLS + " cells");
        }
        occupied.add(new Occupied(new BlockPos(index % size.width(), index / (size.width() * size.length()),
                (index / size.width()) % size.length()), state));
    }

    private static BuildingSample sample(Identifier id, Category category, List<Occupied> occupied) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = 0, maxY = 0, maxZ = 0;
        for (var cell : occupied) {
            var pos = cell.pos();
            minX = Math.min(minX, pos.getX());
            minY = Math.min(minY, pos.getY());
            minZ = Math.min(minZ, pos.getZ());
            maxX = Math.max(maxX, pos.getX());
            maxY = Math.max(maxY, pos.getY());
            maxZ = Math.max(maxZ, pos.getZ());
        }
        var cells = new ArrayList<BuildingSample.Cell>(occupied.size());
        for (var cell : occupied) {
            BlockPos pos = cell.pos().offset(-minX, -minY, -minZ);
            String role = RoleInferrer.infer(cell.state(), pos, maxX - minX, maxY - minY, maxZ - minZ, category);
            cells.add(new BuildingSample.Cell(pos, cell.state(), role));
        }
        return new BuildingSample(id, category, cells).validate().getOrThrow(IllegalArgumentException::new);
    }

    private record Occupied(BlockPos pos, BlockState state) {}

    private record Size(int width, int height, int length) {
        private static Size read(CompoundTag tag, int maxBlockVolume) {
            int width = dimension(tag, "Width");
            int height = dimension(tag, "Height");
            int length = dimension(tag, "Length");
            long volume = (long) width * height * length;
            if (volume > maxBlockVolume) {
                throw new IllegalArgumentException("Schematic volume exceeds " + maxBlockVolume + " blocks");
            }
            return new Size(width, height, length);
        }

        private static int dimension(CompoundTag tag, String key) {
            int size = tag.getShort(key).map(Short::toUnsignedInt).orElse(0);
            if (size == 0) {
                throw new IllegalArgumentException("Missing or zero schematic dimension: " + key);
            }
            return size;
        }

        private int volume() {
            return width * height * length;
        }
    }

    private static final class PaletteIndices {
        private final byte[] data;
        private int cursor;

        private PaletteIndices(byte[] data) {
            this.data = data;
        }

        private int next() {
            int index = 0;
            for (int shift = 0; shift <= 28; shift += 7) {
                if (cursor == data.length) {
                    throw new IllegalArgumentException("Truncated schematic block data");
                }
                int value = Byte.toUnsignedInt(data[cursor++]);
                if (shift == 28 && value > 7) {
                    break;
                }
                index |= (value & 127) << shift;
                if ((value & 128) == 0) {
                    return index;
                }
            }
            throw new IllegalArgumentException("Invalid schematic palette varint");
        }
    }
}

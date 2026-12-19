package dev.buildsamples;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ServerBuildConfigTest {
    @TempDir
    Path directory;

    @Test
    void createsDefaultsAndReadsPartialOverrides() throws IOException {
        var path = directory.resolve("config").resolve("build-samples.json");
        var defaults = ServerBuildConfig.load(path);
        assertEquals(new ServerBuildConfig(2, true, 32_768, List.of(), 256), defaults);
        assertTrue(Files.isRegularFile(path));
        assertEquals(defaults, ServerBuildConfig.load(path));
        assertDoesNotThrow(() -> defaults.checkDimension(Identifier.parse("custom:building")));

        Files.writeString(path, """
                {"permissionLevel": 3, "allowCreative": false, "maxBlockVolume": 100,
                 "allowedDimensions": ["minecraft:overworld"]}
                """);
        var config = ServerBuildConfig.load(path);
        assertEquals(new ServerBuildConfig(3, false, 100, List.of(Identifier.parse("minecraft:overworld")), 256), config);
        assertDoesNotThrow(() -> config.checkDimension(Identifier.parse("minecraft:overworld")));
        assertThrows(IllegalArgumentException.class, () -> config.checkDimension(Identifier.parse("minecraft:the_nether")));
        assertFalse(config.permits(false, true));
        assertTrue(config.permits(true, false));
        assertTrue(defaults.permits(false, true));
        assertFalse(defaults.permits(false, false));
    }

    @Test
    void rejectsInvalidConfigurationWithoutReplacingIt() throws IOException {
        var path = directory.resolve("build-samples.json");
        String invalid = "{\"permissionLevel\": 5}";
        Files.writeString(path, invalid);
        assertThrows(IOException.class, () -> ServerBuildConfig.load(path));
        assertEquals(invalid, Files.readString(path));
    }

    @Test
    void capsInclusiveVolumeWithoutOverflowingCoordinates() {
        var min = new BlockPos(-2, 5, -3);
        var max = new BlockPos(1, 6, 1);
        assertDoesNotThrow(() -> ServerBuildConfig.checkVolume(min, max, 40, "Region"));
        assertThrows(IllegalArgumentException.class, () -> ServerBuildConfig.checkVolume(min, max, 39, "Region"));
        assertThrows(IllegalArgumentException.class, () -> ServerBuildConfig.checkVolume(
                new BlockPos(Integer.MIN_VALUE, 0, 0), new BlockPos(Integer.MAX_VALUE, 0, 0), 32_768, "Region"));
    }
}

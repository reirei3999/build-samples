package dev.buildsamples.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SampleFavoritesTest {
    @Test
    void togglePersistsAcrossClientStoreReopens(@TempDir Path dir) throws IOException {
        var file = dir.resolve("config").resolve("favorites.txt");
        var builtIn = Identifier.parse("build_samples:stone_wall");
        var custom = Identifier.parse("custom:stone_wall");
        var favorites = new SampleFavorites(file);
        assertFalse(favorites.contains(builtIn));
        favorites.toggle(builtIn);
        favorites.toggle(custom);

        var reopened = new SampleFavorites(file);
        assertTrue(reopened.contains(builtIn));
        assertTrue(reopened.contains(custom));
        reopened.toggle(custom);

        var saved = new SampleFavorites(file);
        assertTrue(saved.contains(builtIn));
        assertFalse(saved.contains(custom));
    }
}

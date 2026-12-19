package dev.buildsamples.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SampleBrowserStateTest {
    @TempDir
    Path directory;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void roundTripsAllViewStateThroughClientJson() throws IOException {
        var file = directory.resolve("build_samples/client.json");
        var state = new SampleBrowserState(Category.ROOF, true, "  Oak roof  ", 144,
                Identifier.parse("custom:oak_roof"), true);

        state.save(file);

        assertEquals(state, SampleBrowserState.load(file));
    }

    @Test
    void replacesPreviousStateWithoutLeavingTemporaryFiles() throws IOException {
        var file = directory.resolve("client.json");
        var first = new SampleBrowserState(Category.ROOF, true, "oak", 144,
                Identifier.parse("custom:oak_roof"), true);
        first.save(file);

        SampleBrowserState.DEFAULT.save(file);

        assertEquals(SampleBrowserState.DEFAULT, SampleBrowserState.load(file));
        try (var files = Files.list(directory)) {
            assertEquals(List.of(file), files.toList());
        }
    }

    @Test
    void missingFileUsesDefaultsAndInvalidFieldsDoNotDiscardValidOnes() throws IOException {
        var file = directory.resolve("client.json");
        assertEquals(SampleBrowserState.DEFAULT, SampleBrowserState.load(file));

        Files.writeString(file, """
                {"category":"removed_category","captureTab":"old_tab","scrollOffset":-12,
                 "selectedSampleId":"custom:invalid id","favoritesOnly":true,"searchQuery":"oak"}
                """);

        assertEquals(new SampleBrowserState(null, true, "oak", 0, null, false), SampleBrowserState.load(file));
    }

    @Test
    void customSelectionWaitsForSyncButFallsBackWhenDeleted() {
        var builtIn = sample("build_samples:roof_edge");
        var custom = sample("custom:oak_roof");

        var pending = SampleBrowserState.resolveSelection(custom.id(), List.of(builtIn), true);
        assertSame(builtIn, pending.sample());
        assertEquals(custom.id(), pending.pendingId());

        var restored = SampleBrowserState.resolveSelection(pending.pendingId(), List.of(builtIn, custom), false);
        assertSame(custom, restored.sample());
        assertNull(restored.pendingId());

        var deleted = SampleBrowserState.resolveSelection(pending.pendingId(), List.of(builtIn), false);
        assertSame(builtIn, deleted.sample());
        assertNull(deleted.pendingId());
        assertNull(SampleBrowserState.resolveSelection(pending.pendingId(), List.of(), false).sample());
    }

    private static BuildingSample sample(String id) {
        return new BuildingSample(Identifier.parse(id), Category.ROOF,
                List.of(new BuildingSample.Cell(BlockPos.ZERO, Blocks.STONE.defaultBlockState(), "")));
    }
}

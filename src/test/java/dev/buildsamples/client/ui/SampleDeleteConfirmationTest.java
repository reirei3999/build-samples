package dev.buildsamples.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.buildsamples.api.BuildingSample;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class SampleDeleteConfirmationTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void aReplacementUnderTheSameIdCannotBeConfirmedBeforeTheNextTick() {
        var original = sample();
        var replacement = sample();
        assertEquals(original, replacement);
        assertNotSame(original, replacement);
        var confirmation = new SampleDeleteConfirmation();
        assertFalse(confirmation.click(original));
        assertTrue(confirmation.isPending());
        assertFalse(confirmation.click(replacement));
        assertFalse(confirmation.isPending());
        assertFalse(confirmation.click(replacement));
        assertTrue(confirmation.click(replacement));
    }

    @Test
    void resyncClearsThePendingConfirmationWhenTheTargetChanges() {
        var original = sample();
        var confirmation = new SampleDeleteConfirmation();
        assertFalse(confirmation.click(original));
        confirmation.cancelIfChanged(original);
        assertTrue(confirmation.isPending());
        confirmation.cancelIfChanged(sample());
        assertFalse(confirmation.isPending());
    }

    private static BuildingSample sample() {
        return new BuildingSample(Identifier.parse("custom:roof"), BuildingSample.Category.ROOF,
                List.of(new BuildingSample.Cell(BlockPos.ZERO, Blocks.OAK_PLANKS.defaultBlockState(), "roof")));
    }
}

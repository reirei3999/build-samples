package dev.buildsamples.placement;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class OverwriteConfirmationTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void onlyChangedNonAirTargetsCount() {
        var air = Blocks.CAVE_AIR.defaultBlockState();
        var stone = Blocks.STONE.defaultBlockState();
        var dirt = Blocks.DIRT.defaultBlockState();
        assertFalse(BuildEdits.isOverwrite(air, stone));
        assertFalse(BuildEdits.isOverwrite(stone, stone));
        assertTrue(BuildEdits.isOverwrite(stone, dirt));
        assertTrue(BuildEdits.isOverwrite(stone, air));
    }

    @Test
    void requiresConfirmationOnlyAboveTheThreshold() {
        assertFalse(OverwriteConfirmation.requiresConfirmation(0, 0));
        assertFalse(OverwriteConfirmation.requiresConfirmation(256, 256));
        assertTrue(OverwriteConfirmation.requiresConfirmation(257, 256));
    }
}

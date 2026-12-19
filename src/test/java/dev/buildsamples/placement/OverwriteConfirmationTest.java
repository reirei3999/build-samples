package dev.buildsamples.placement;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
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

    @Test
    void rejectsAnEditIfAnyTargetIsProtected() {
        var protectedPos = new BlockPos(1, 64, 0);
        var allowedPos = new BlockPos(2, 64, 0);
        var targets = List.of(allowedPos, protectedPos);
        assertDoesNotThrow(() -> BuildEdits.checkSpawnProtection(targets, pos -> false));
        assertEquals("Edit touches a spawn-protected position: 1, 64, 0",
                assertThrows(IllegalArgumentException.class,
                        () -> BuildEdits.checkSpawnProtection(targets, protectedPos::equals)).getMessage());
    }
}

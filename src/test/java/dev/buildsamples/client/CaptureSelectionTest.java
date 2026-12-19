package dev.buildsamples.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class CaptureSelectionTest {
    @Test
    void targetingUsesTheHitBlockItselfAndFallsBackToFeetOnAMiss() {
        var target = new BlockPos(3, 65, -6);
        var feet = new BlockPos(0, 64, -4);
        var location = Vec3.atCenterOf(target);
        assertEquals(target, CaptureSelection.targetBlockOrFeet(
                new BlockHitResult(location, Direction.WEST, target, false), feet));
        assertEquals(feet, CaptureSelection.targetBlockOrFeet(
                BlockHitResult.miss(location, Direction.WEST, target), feet));
        assertEquals(feet, CaptureSelection.targetBlockOrFeet(null, feet));
    }

    @Test
    void boundsAndDimensionsAreInclusiveWithMixedCornerOrder() {
        var selection = new CaptureSelection(new BlockPos(4, -2, -5), new BlockPos(1, 3, -5));
        assertEquals(new BlockPos(1, -2, -5), selection.min());
        assertEquals(new BlockPos(4, 3, -5), selection.max());
        assertEquals("4x6x1", selection.dimensions());
        assertEquals(24L, selection.volume());
    }

    @Test
    void nudgingMovesOnlyTheFacingFaceInEachOfTheSixDirections() {
        var selection = new CaptureSelection(new BlockPos(4, 2, -5), new BlockPos(1, 6, 2));
        for (Direction face : Direction.values()) {
            var expanded = selection.nudge(face, true);
            if (face.getAxisDirection() == Direction.AxisDirection.POSITIVE) {
                assertEquals(selection.min(), expanded.min());
                assertEquals(selection.max().relative(face), expanded.max());
            } else {
                assertEquals(selection.min().relative(face), expanded.min());
                assertEquals(selection.max(), expanded.max());
            }
            assertEquals(selection, expanded.nudge(face, false));
        }
    }

    @Test
    void aOneBlockAxisCannotShrinkOrFlipButCanExpandEitherWay() {
        var pos1 = new BlockPos(4, 2, -5);
        var pos2 = new BlockPos(4, 6, 2);
        var selection = new CaptureSelection(pos1, pos2);
        assertSame(selection, selection.nudge(Direction.WEST, false));
        assertSame(selection, selection.nudge(Direction.EAST, false));
        assertEquals(new CaptureSelection(pos1, pos2.west()), selection.nudge(Direction.WEST, true));
        assertEquals(new CaptureSelection(pos1, pos2.east()), selection.nudge(Direction.EAST, true));
    }
}

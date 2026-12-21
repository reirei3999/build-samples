package dev.buildsamples.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SamplePreviewCameraTest {
    @Test
    void defaultZoomLeavesRoomForTheSteepAFrameAtAnyOrbitAngle() {
        var camera = SamplePreviewCamera.DEFAULT;
        double diameter = Math.sqrt(9 * 9 + 10 * 10 + 9 * 9);
        assertTrue(camera.fitScale(140, 75, 9, 10, 9) * diameter < 75 * 0.91);
        assertTrue(camera.fitScale(75, 140, 9, 10, 9) * diameter < 75 * 0.91);
    }

    @Test
    void dragWrapsYawAndClampsPitchInBothDirections() {
        var camera = SamplePreviewCamera.DEFAULT.drag(-100, 1_000);
        assertEquals(325, camera.yaw(), 1e-9);
        assertEquals(85, camera.pitch());
        assertEquals(-85, camera.drag(0, -1_000).pitch());
    }

    @Test
    void scrollingClampsZoomAndDoesNotChangeTheOrbit() {
        var camera = SamplePreviewCamera.DEFAULT.scroll(100);
        assertEquals(4, camera.zoom());
        assertEquals(0.5, camera.scroll(-100).zoom());
        assertEquals(SamplePreviewCamera.DEFAULT.yaw(), camera.yaw());
        assertEquals(SamplePreviewCamera.DEFAULT.pitch(), camera.pitch());
    }

    @Test
    void rotationKeepsPitchAndZoomAndFitUsesTheSmallerViewportSide() {
        var camera = SamplePreviewCamera.DEFAULT.advance(1);
        assertEquals(65, camera.yaw());
        assertEquals(SamplePreviewCamera.DEFAULT.pitch(), camera.pitch());
        assertEquals(SamplePreviewCamera.DEFAULT.zoom(), camera.zoom());
        assertEquals(camera.fitScale(100, 40, 3, 2, 1), camera.fitScale(40, 100, 3, 2, 1));
        assertTrue(camera.fitScale(100, 40, 3, 2, 1) > camera.fitScale(100, 40, 30, 2, 1));
    }
}

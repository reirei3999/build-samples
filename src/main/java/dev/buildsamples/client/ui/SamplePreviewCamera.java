package dev.buildsamples.client.ui;

record SamplePreviewCamera(double yaw, double pitch, double zoom) {
    static final SamplePreviewCamera DEFAULT = new SamplePreviewCamera(35, 25, 1);
    private static final double MAX_PITCH = 85;
    private static final double MIN_ZOOM = 0.5;
    private static final double MAX_ZOOM = 4;
    private static final double DRAG_SENSITIVITY = 0.7;
    private static final double ROTATION_SPEED = 30;

    SamplePreviewCamera drag(double dx, double dy) {
        return new SamplePreviewCamera(wrap(yaw + dx * DRAG_SENSITIVITY),
                Math.clamp(pitch + dy * DRAG_SENSITIVITY, -MAX_PITCH, MAX_PITCH), zoom);
    }

    SamplePreviewCamera scroll(double steps) {
        return new SamplePreviewCamera(yaw, pitch, Math.clamp(zoom * Math.pow(1.15, steps), MIN_ZOOM, MAX_ZOOM));
    }

    SamplePreviewCamera advance(double seconds) {
        return new SamplePreviewCamera(wrap(yaw + ROTATION_SPEED * seconds), pitch, zoom);
    }

    float fitScale(int width, int height, double sizeX, double sizeY, double sizeZ) {
        double diameter = Math.sqrt(sizeX * sizeX + sizeY * sizeY + sizeZ * sizeZ);
        return (float) (0.9 * Math.min(width, height) * zoom / diameter);
    }

    private static double wrap(double angle) {
        return (angle % 360 + 360) % 360;
    }
}

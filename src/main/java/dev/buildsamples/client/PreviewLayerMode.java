package dev.buildsamples.client;

enum PreviewLayerMode {
    ALL, SINGLE, UP_TO;

    PreviewLayerMode next() {
        return switch (this) {
            case ALL -> SINGLE;
            case SINGLE -> UP_TO;
            case UP_TO -> ALL;
        };
    }

    boolean includes(int y, int layerY) {
        return switch (this) {
            case ALL -> true;
            case SINGLE -> y == layerY;
            case UP_TO -> y <= layerY;
        };
    }
}

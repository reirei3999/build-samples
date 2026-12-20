package dev.buildsamples.placement;

public record RoofDetails(ChimneyStyle chimney, Alignment chimneyX, Alignment chimneyZ,
                          DormerStyle dormer, Face dormerFace, DormerPosition dormerPosition) {
    public static final RoofDetails NONE = new RoofDetails(ChimneyStyle.NONE, Alignment.CENTER, Alignment.CENTER,
            DormerStyle.NONE, Face.NORTH, DormerPosition.CENTER);

    public boolean enabled() {
        return chimney != ChimneyStyle.NONE || dormer != DormerStyle.NONE;
    }

    public RoofDetails withChimney(ChimneyStyle style, Alignment x, Alignment z) {
        return new RoofDetails(style, x, z, dormer, dormerFace, dormerPosition);
    }

    public RoofDetails withDormer(DormerStyle style, Face face, DormerPosition position) {
        return new RoofDetails(chimney, chimneyX, chimneyZ, style, face, position);
    }

    public enum ChimneyStyle { NONE, BRICK, STONE_BRICK, TWIN_FLUE }

    public enum Alignment { NEGATIVE, CENTER, POSITIVE }

    public enum DormerStyle { NONE, GABLED, SHED }

    public enum Face { NORTH, EAST, SOUTH, WEST }

    public enum DormerPosition { LEFT, CENTER, RIGHT, DOUBLE }
}

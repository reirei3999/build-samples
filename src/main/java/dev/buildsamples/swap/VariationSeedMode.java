package dev.buildsamples.swap;

import java.util.Locale;
import java.util.Optional;

public enum VariationSeedMode {
    PER_PLACEMENT("per_placement"),
    WORLD_COORDS("world_coords");

    private final String serializedName;

    VariationSeedMode(String serializedName) {
        this.serializedName = serializedName;
    }

    public String serializedName() {
        return serializedName;
    }

    public VariationSeedMode toggle() {
        return this == PER_PLACEMENT ? WORLD_COORDS : PER_PLACEMENT;
    }

    public static Optional<VariationSeedMode> fromName(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String normalized = raw.strip().toLowerCase(Locale.ROOT);
        if (normalized.equals("world") || normalized.equals("coords") || normalized.equals("world_coords")) {
            return Optional.of(WORLD_COORDS);
        }
        if (normalized.equals("per_placement") || normalized.equals("per_place") || normalized.equals("placement")) {
            return Optional.of(PER_PLACEMENT);
        }
        return Optional.empty();
    }
}

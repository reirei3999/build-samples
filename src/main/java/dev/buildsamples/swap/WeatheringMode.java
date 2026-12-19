package dev.buildsamples.swap;

import java.util.Locale;
import java.util.Optional;

public enum WeatheringMode {
    OFF("off"),
    SUBTLE("subtle"),
    CRACKED("cracked"),
    MOSSY("mossy"),
    WEATHERED("weathered"),
    OVERGROWN("overgrown");

    private final String serializedName;

    WeatheringMode(String serializedName) {
        this.serializedName = serializedName;
    }

    public String serializedName() {
        return serializedName;
    }

    public String presetName() {
        return this == OFF ? null : "weather_" + serializedName;
    }

    public boolean isEnabled() {
        return this != OFF;
    }

    public WeatheringMode next() {
        WeatheringMode[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    public static Optional<WeatheringMode> fromName(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String normalized = raw.strip().toLowerCase(Locale.ROOT);
        if (normalized.startsWith("weather_")) {
            normalized = normalized.substring("weather_".length());
        }
        for (WeatheringMode mode : values()) {
            if (mode.serializedName.equals(normalized)) {
                return Optional.of(mode);
            }
        }
        return Optional.empty();
    }
}

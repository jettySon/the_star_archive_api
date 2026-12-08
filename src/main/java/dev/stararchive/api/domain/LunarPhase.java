package dev.stararchive.api.domain;

import java.time.Instant;
import java.util.Objects;

public record LunarPhase(Instant at, double phaseLongitudeDeg, double illuminatedFraction) {
    private static final double SECTOR_WIDTH_DEG = 45;

    public LunarPhase {
        Objects.requireNonNull(at, "at");
        if (!Double.isFinite(phaseLongitudeDeg) || phaseLongitudeDeg < 0 || phaseLongitudeDeg >= 360
                || !Double.isFinite(illuminatedFraction) || illuminatedFraction < 0 || illuminatedFraction > 1) {
            throw new IllegalArgumentException("Lunar phase coordinates must be in their documented range.");
        }
    }

    public Phase phase() {
        var phases = Phase.values();
        int nearestSector = (int) Math.floor((phaseLongitudeDeg + SECTOR_WIDTH_DEG / 2) / SECTOR_WIDTH_DEG);
        return phases[nearestSector % phases.length];
    }

    public record PrimaryEvent(Instant at, Phase phase) {}

    public enum Phase {
        NEW_MOON, WAXING_CRESCENT, FIRST_QUARTER, WAXING_GIBBOUS,
        FULL_MOON, WANING_GIBBOUS, LAST_QUARTER, WANING_CRESCENT
    }
}

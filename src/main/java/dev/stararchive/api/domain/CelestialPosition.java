package dev.stararchive.api.domain;

import java.time.Instant;
import java.util.Objects;

/** Data contract only. Valid coordinates do not imply validated astronomical accuracy. */
public record CelestialPosition(
        Instant at,
        Body body,
        double longitudeDeg,
        double latitudeDeg,
        Provenance provenance) {

    public CelestialPosition {
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(body, "body");
        Objects.requireNonNull(provenance, "provenance");
        if (!Double.isFinite(longitudeDeg) || longitudeDeg < 0 || longitudeDeg >= 360) {
            throw new IllegalArgumentException("longitudeDeg must be finite and in [0, 360)");
        }
        if (!Double.isFinite(latitudeDeg) || latitudeDeg < -90 || latitudeDeg > 90) {
            throw new IllegalArgumentException("latitudeDeg must be finite and in [-90, 90]");
        }
    }

    public enum Body {
        SUN, MOON, MERCURY, VENUS, MARS, JUPITER, SATURN, URANUS, NEPTUNE, PLUTO
    }

    public enum Provenance {
        SYNTHETIC, COMPUTED, COMPUTED_UNVALIDATED, INDEPENDENT_REFERENCE
    }
}

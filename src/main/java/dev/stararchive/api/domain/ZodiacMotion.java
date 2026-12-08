package dev.stararchive.api.domain;

import dev.stararchive.api.domain.CelestialPosition.Body;
import java.time.Instant;
import java.util.List;

public final class ZodiacMotion {
    private ZodiacMotion() {}

    public enum Sign {
        ARIES, TAURUS, GEMINI, CANCER, LEO, VIRGO, LIBRA, SCORPIO, SAGITTARIUS, CAPRICORN, AQUARIUS, PISCES
    }

    public enum Direction { DIRECT, RETROGRADE }

    public enum StationType { RETROGRADE_START, RETROGRADE_END }

    public record Ingress(Instant at, Body body, Sign fromSign, Sign toSign, Direction direction) {}

    public record Station(Instant at, StationType type) {}

    public record RetrogradeWindow(Direction initialDirection, List<Station> stations) {}
}

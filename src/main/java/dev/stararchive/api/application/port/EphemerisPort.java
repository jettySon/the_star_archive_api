package dev.stararchive.api.application.port;

import dev.stararchive.api.domain.CelestialPosition;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/** Implementations must declare geocentric origin, frame, corrections and validated range. */
public interface EphemerisPort {
    List<CelestialPosition> positionsAt(Instant at, Set<CelestialPosition.Body> bodies);
}

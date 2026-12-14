package dev.stararchive.api.application.port;

import dev.stararchive.api.domain.CelestialPosition;
import dev.stararchive.api.domain.CelestialPosition.Body;
import dev.stararchive.api.domain.LunarPhase;
import dev.stararchive.api.domain.ZodiacMotion.Ingress;
import dev.stararchive.api.domain.ZodiacMotion.RetrogradeWindow;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/** Local position calculations with an explicitly bounded domain. */
public interface EphemerisPort {
    Coverage coverage();

    /** Full coordinate coverage, including bodies available only by explicit request. */
    default Coverage positionCoverage() {
        return coverage();
    }

    default Coverage coverageForPositions(Set<Body> bodies) {
        var defaults = coverage();
        return defaults.bodies().containsAll(bodies) ? defaults : positionCoverage();
    }

    List<CelestialPosition> positionsAt(Instant at, Set<Body> bodies);

    LunarPhase lunarPhaseAt(Instant at);

    /** Major phase crossings, ordered by time within [fromInclusive, toExclusive). */
    List<LunarPhase.PrimaryEvent> lunarPhaseEvents(Instant fromInclusive, Instant toExclusive);

    List<Ingress> zodiacIngresses(Instant fromInclusive, Instant toExclusive, Set<Body> bodies);

    RetrogradeWindow mercuryRetrograde(Instant fromInclusive, Instant toExclusive);

    record Coverage(
            Instant fromInclusive,
            Instant toExclusive,
            List<Body> bodies,
            String coordinateFrame,
            String timeConvention,
            String engine,
            String engineVersion) {

        public Coverage {
            bodies = List.copyOf(bodies);
        }

        public boolean includes(Instant instant) {
            return !instant.isBefore(fromInclusive) && instant.isBefore(toExclusive);
        }
    }
}

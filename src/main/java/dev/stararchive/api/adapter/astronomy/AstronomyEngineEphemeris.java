package dev.stararchive.api.adapter.astronomy;

import dev.stararchive.api.application.port.EphemerisPort;
import dev.stararchive.api.domain.CelestialPosition;
import dev.stararchive.api.domain.CelestialPosition.Body;
import dev.stararchive.api.domain.CelestialPosition.Provenance;
import dev.stararchive.api.domain.LunarPhase;
import io.github.cosinekitty.astronomy.Aberration;
import io.github.cosinekitty.astronomy.Astronomy;
import io.github.cosinekitty.astronomy.Time;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public final class AstronomyEngineEphemeris implements EphemerisPort {
    private static final Coverage COVERAGE = new Coverage(
            Instant.parse("1900-01-01T00:00:00Z"),
            Instant.parse("2051-01-01T00:00:00Z"),
            List.of(Body.SUN, Body.MOON, Body.MERCURY),
            "GEOCENTRIC_TRUE_ECLIPTIC_OF_DATE",
            "UTC_AS_UT_APPROXIMATION",
            "Astronomy Engine",
            "2.1.19");
    private static final Map<Body, io.github.cosinekitty.astronomy.Body> TARGETS = Map.of(
            Body.SUN, io.github.cosinekitty.astronomy.Body.Sun,
            Body.MOON, io.github.cosinekitty.astronomy.Body.Moon,
            Body.MERCURY, io.github.cosinekitty.astronomy.Body.Mercury);

    @Override
    public Coverage coverage() {
        return COVERAGE;
    }

    @Override
    public List<CelestialPosition> positionsAt(Instant at, Set<Body> bodies) {
        Time time = calculationTime(at);
        if (bodies.isEmpty() || !TARGETS.keySet().containsAll(bodies)) {
            throw new IllegalArgumentException("At least one supported celestial body is required.");
        }

        return COVERAGE.bodies().stream()
                .filter(bodies::contains)
                .map(body -> {
                    var vector = Astronomy.geoVector(TARGETS.get(body), time, Aberration.Corrected);
                    var ecliptic = Astronomy.equatorialToEcliptic(vector);
                    return new CelestialPosition(at, body, ecliptic.getElon(), ecliptic.getElat(), Provenance.COMPUTED);
                })
                .toList();
    }

    @Override
    public LunarPhase lunarPhaseAt(Instant at) {
        Time time = calculationTime(at);
        double longitude = Astronomy.moonPhase(time);
        double illuminated = Astronomy.illumination(io.github.cosinekitty.astronomy.Body.Moon, time).getPhaseFraction();
        return new LunarPhase(at, longitude, illuminated);
    }

    private static Time calculationTime(Instant at) {
        if (!COVERAGE.includes(at) || at.getNano() % 1_000_000 != 0) {
            throw new IllegalArgumentException("The instant must be in coverage and at millisecond precision.");
        }
        // The library caches intermediate values on Time, so it belongs to this call.
        return Time.fromMillisecondsSince1970(at.toEpochMilli());
    }
}

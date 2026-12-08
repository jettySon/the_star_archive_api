package dev.stararchive.api.adapter.astronomy;

import dev.stararchive.api.application.port.EphemerisPort;
import dev.stararchive.api.domain.CelestialPosition;
import dev.stararchive.api.domain.CelestialPosition.Body;
import dev.stararchive.api.domain.CelestialPosition.Provenance;
import dev.stararchive.api.domain.LunarPhase;
import dev.stararchive.api.domain.LunarPhase.Phase;
import dev.stararchive.api.domain.LunarPhase.PrimaryEvent;
import io.github.cosinekitty.astronomy.Aberration;
import io.github.cosinekitty.astronomy.Astronomy;
import io.github.cosinekitty.astronomy.MoonQuarterInfo;
import io.github.cosinekitty.astronomy.Time;
import java.time.Instant;
import java.util.ArrayList;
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

    @Override
    public List<PrimaryEvent> lunarPhaseEvents(Instant fromInclusive, Instant toExclusive) {
        if (!COVERAGE.includes(fromInclusive) || !fromInclusive.isBefore(toExclusive)
                || toExclusive.isAfter(COVERAGE.toExclusive())) {
            throw new IllegalArgumentException("The date window must be nonempty and within ephemeris coverage.");
        }

        var events = new ArrayList<PrimaryEvent>();
        // The library searches strictly after its seed. Start a second early to include a crossing at the boundary.
        var seed = Time.fromMillisecondsSince1970(fromInclusive.minusSeconds(1).toEpochMilli());
        for (var quarter = Astronomy.searchMoonQuarter(seed); ; quarter = Astronomy.nextMoonQuarter(quarter)) {
            Instant at = quarterSecond(quarter);
            if (!at.isBefore(toExclusive)) {
                return List.copyOf(events);
            }
            if (!at.isBefore(fromInclusive)) {
                var phase = switch (quarter.getQuarter()) {
                    case 0 -> Phase.NEW_MOON;
                    case 1 -> Phase.FIRST_QUARTER;
                    case 2 -> Phase.FULL_MOON;
                    case 3 -> Phase.LAST_QUARTER;
                    default -> throw new IllegalStateException("Unknown lunar quarter index.");
                };
                events.add(new PrimaryEvent(at, phase));
            }
        }
    }

    private static Instant quarterSecond(MoonQuarterInfo quarter) {
        // The search tolerates 0.1 s. Check the surrounding whole seconds so overlapping
        // queries report the same UTC second and rounding cannot move a crossing across midnight.
        long second = Math.floorDiv(quarter.getTime().toMillisecondsSince1970(), 1_000L);
        double target = 90.0 * quarter.getQuarter();
        if (phaseOffset(second, target) > 0) {
            return Instant.ofEpochSecond(second - 1);
        }
        if (phaseOffset(second + 1, target) <= 0) {
            return Instant.ofEpochSecond(second + 1);
        }
        return Instant.ofEpochSecond(second);
    }

    private static double phaseOffset(long epochSecond, double target) {
        var time = Time.fromMillisecondsSince1970(epochSecond * 1_000);
        return Math.IEEEremainder(Astronomy.moonPhase(time) - target, 360.0);
    }

    private static Time calculationTime(Instant at) {
        if (!COVERAGE.includes(at) || at.getNano() % 1_000_000 != 0) {
            throw new IllegalArgumentException("The instant must be in coverage and at millisecond precision.");
        }
        // The library caches intermediate values on Time, so it belongs to this call.
        return Time.fromMillisecondsSince1970(at.toEpochMilli());
    }
}

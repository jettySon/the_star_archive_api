package dev.stararchive.api.adapter.astronomy;

import dev.stararchive.api.application.port.EphemerisPort;
import dev.stararchive.api.domain.CelestialPosition;
import dev.stararchive.api.domain.CelestialPosition.Body;
import dev.stararchive.api.domain.CelestialPosition.Provenance;
import dev.stararchive.api.domain.LunarPhase;
import dev.stararchive.api.domain.LunarPhase.Phase;
import dev.stararchive.api.domain.LunarPhase.PrimaryEvent;
import dev.stararchive.api.domain.ZodiacMotion.Direction;
import dev.stararchive.api.domain.ZodiacMotion.Ingress;
import dev.stararchive.api.domain.ZodiacMotion.RetrogradeWindow;
import dev.stararchive.api.domain.ZodiacMotion.Station;
import io.github.cosinekitty.astronomy.Aberration;
import io.github.cosinekitty.astronomy.Astronomy;
import io.github.cosinekitty.astronomy.Ecliptic;
import io.github.cosinekitty.astronomy.MoonQuarterInfo;
import io.github.cosinekitty.astronomy.Time;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public final class AstronomyEngineEphemeris implements EphemerisPort {
    private static final Coverage COVERAGE = coverage(List.of(Body.SUN, Body.MOON, Body.MERCURY));
    private static final Coverage POSITION_COVERAGE =
            coverage(List.of(Body.SUN, Body.MOON, Body.MERCURY, Body.VENUS, Body.MARS));
    private static final Map<Body, io.github.cosinekitty.astronomy.Body> TARGETS = Map.of(
            Body.SUN, io.github.cosinekitty.astronomy.Body.Sun,
            Body.MOON, io.github.cosinekitty.astronomy.Body.Moon,
            Body.MERCURY, io.github.cosinekitty.astronomy.Body.Mercury,
            Body.VENUS, io.github.cosinekitty.astronomy.Body.Venus,
            Body.MARS, io.github.cosinekitty.astronomy.Body.Mars);

    private static Coverage coverage(List<Body> bodies) {
        return new Coverage(Instant.parse("1900-01-01T00:00:00Z"), Instant.parse("2051-01-01T00:00:00Z"),
                bodies, "GEOCENTRIC_TRUE_ECLIPTIC_OF_DATE", "UTC_AS_UT_APPROXIMATION", "Astronomy Engine", "2.1.19");
    }

    @Override
    public Coverage coverage() {
        return COVERAGE;
    }

    @Override
    public Coverage positionCoverage() {
        return POSITION_COVERAGE;
    }

    @Override
    public List<CelestialPosition> positionsAt(Instant at, Set<Body> bodies) {
        Time time = calculationTime(at);
        requireBodies(bodies, POSITION_COVERAGE);

        return POSITION_COVERAGE.bodies().stream()
                .filter(bodies::contains)
                .map(body -> {
                    var ecliptic = ecliptic(body, time);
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
        requireWindow(fromInclusive, toExclusive);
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

    @Override
    public List<Ingress> zodiacIngresses(Instant fromInclusive, Instant toExclusive, Set<Body> bodies) {
        requireWindow(fromInclusive, toExclusive);
        requireBodies(bodies, COVERAGE);
        var events = new ArrayList<Ingress>();
        long before = fromInclusive.minusSeconds(1).toEpochMilli();
        long end = toExclusive.toEpochMilli();
        for (var body : bodies) {
            var search = longitudeSearch(body);
            var stations = body == Body.MERCURY ? search.stations(before, end) : List.<LongitudeEventSearch.Turn>of();
            for (var crossing : search.ingresses(before, end, stations)) {
                Instant at = eventSecond(crossing.epochMillis());
                if (inWindow(at, fromInclusive, toExclusive)) {
                    events.add(new Ingress(at, body, crossing.from(), crossing.to(), crossing.direction()));
                }
            }
        }
        events.sort(Comparator.comparing(Ingress::at).thenComparing(Ingress::body));
        return List.copyOf(events);
    }

    @Override
    public RetrogradeWindow mercuryRetrograde(Instant fromInclusive, Instant toExclusive) {
        requireWindow(fromInclusive, toExclusive);
        var search = longitudeSearch(Body.MERCURY);
        // Search before the interval to capture a station whose reported UTC second is the first second of the window.
        long before = fromInclusive.minusSeconds(1).toEpochMilli();
        var stations = search.stations(before, toExclusive.toEpochMilli()).stream()
                .map(turn -> new Station(eventSecond(turn.epochMillis()), turn.type()))
                .filter(station -> inWindow(station.at(), fromInclusive, toExclusive))
                .toList();
        Direction initial = search.directionAt(fromInclusive.toEpochMilli());
        return new RetrogradeWindow(initial, stations);
    }

    private static LongitudeEventSearch longitudeSearch(Body body) {
        return new LongitudeEventSearch(at -> ecliptic(body, Time.fromMillisecondsSince1970(at)).getElon());
    }

    private static Ecliptic ecliptic(Body body, Time time) {
        var vector = Astronomy.geoVector(TARGETS.get(body), time, Aberration.Corrected);
        return Astronomy.equatorialToEcliptic(vector);
    }

    private static Instant eventSecond(long epochMillis) {
        return Instant.ofEpochMilli(epochMillis).truncatedTo(ChronoUnit.SECONDS);
    }

    private static boolean inWindow(Instant at, Instant fromInclusive, Instant toExclusive) {
        return !at.isBefore(fromInclusive) && at.isBefore(toExclusive);
    }

    private static void requireBodies(Set<Body> bodies, Coverage coverage) {
        if (bodies.isEmpty() || !coverage.bodies().containsAll(bodies)) {
            throw new IllegalArgumentException("At least one supported celestial body is required.");
        }
    }

    private static void requireWindow(Instant fromInclusive, Instant toExclusive) {
        if (!COVERAGE.includes(fromInclusive) || !fromInclusive.isBefore(toExclusive)
                || toExclusive.isAfter(COVERAGE.toExclusive())) {
            throw new IllegalArgumentException("The date window must be nonempty and within ephemeris coverage.");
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

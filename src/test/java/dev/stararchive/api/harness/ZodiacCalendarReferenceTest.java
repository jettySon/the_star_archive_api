package dev.stararchive.api.harness;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import dev.stararchive.api.adapter.astronomy.AstronomyEngineEphemeris;
import dev.stararchive.api.domain.CelestialPosition.Body;
import dev.stararchive.api.domain.ZodiacMotion.Direction;
import dev.stararchive.api.domain.ZodiacMotion.Sign;
import dev.stararchive.api.domain.ZodiacMotion.StationType;
import java.io.IOException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ZodiacCalendarReferenceTest {
    private static final String FIXTURES = "/reference/horizons/calendar/";
    private static final Duration INGRESS_TOLERANCE = Duration.ofMinutes(3);
    private static final Duration MERCURY_INGRESS_TOLERANCE = Duration.ofMinutes(5);
    private static final Duration STATION_TOLERANCE = Duration.ofMinutes(5);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuu-MMM-dd HH:mm[:ss]", Locale.ENGLISH);

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final AstronomyEngineEphemeris ephemeris = new AstronomyEngineEphemeris();

    @Test
    void agreesWithCrossingsAndExtremaFromIndependentHorizonsLongitudeSamples() throws Exception {
        var manifest = mapper.readTree(read("requests.json"));
        Instant.parse(manifest.required("retrievedAtUtc").asText());
        var seen = new HashSet<String>();
        for (var fixture : manifest.required("requests")) {
            String name = fixture.required("rawFile").asText();
            assertThat(seen.add(name)).isTrue();
            byte[] raw = read(name);
            var checksum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw));
            assertThat(checksum).isEqualTo(fixture.required("sha256").asText());
            var data = mapper.readTree(raw);
            assertThat(data.required("signature")).isEqualTo(fixture.required("signature"));
            var samples = samples(data.required("result").asText());

            var body = Body.valueOf(fixture.required("body").asText());
            var from = samples.getFirst().at();
            var to = samples.getLast().at();
            String kind = fixture.required("event").asText();
            if (fixture.has("boundaryDeg")) {
                double angle = fixture.required("boundaryDeg").asDouble();
                var direction = kind.equals("DIRECT_INGRESS") ? Direction.DIRECT : Direction.RETROGRADE;
                var expected = interpolateCrossing(samples, angle, direction);
                var events = ephemeris.zodiacIngresses(from, to, Set.of(body)).stream()
                        .filter(event -> event.toSign() == Sign.valueOf(fixture.required("enters").asText())).toList();
                assertThat(events).hasSize(1);
                var event = events.getFirst();
                assertThat(event.direction()).isEqualTo(direction);
                compareTime(name, event.at(), expected,
                        body == Body.MERCURY ? MERCURY_INGRESS_TOLERANCE : INGRESS_TOLERANCE);
            } else {
                var type = StationType.valueOf(kind);
                var expected = interpolateStation(samples, type);
                var stations = ephemeris.mercuryRetrograde(from, to).stations();
                assertThat(stations).hasSize(1);
                assertThat(stations.getFirst().type()).isEqualTo(type);
                compareTime(name, stations.getFirst().at(), expected, STATION_TOLERANCE);
            }
        }
        assertThat(seen).containsExactlyInAnyOrder("sun-aries.json", "moon-aries.json", "mercury-leo.json",
                "mercury-retrograde-start.json", "mercury-retrograde-end.json");
    }

    private static List<Sample> samples(String text) {
        String[] sections = text.split("\\$\\$SOE|\\$\\$EOE", -1);
        assertThat(sections).hasSize(3);
        assertThat(sections[0]).contains("Center body name: Earth (399)", "ObsEcLon", "Date__(UT)");
        return sections[1].strip().lines().map(line -> {
            String[] columns = line.split(",", -1);
            var at = LocalDateTime.parse(columns[0].strip(), DATE).toInstant(ZoneOffset.UTC);
            return new Sample(at, Double.parseDouble(columns[3].strip()));
        }).toList();
    }

    private static Instant interpolateCrossing(List<Sample> rows, double angle, Direction direction) {
        var estimates = new ArrayList<Instant>();
        for (int i = 1; i < rows.size(); i++) {
            var left = rows.get(i - 1);
            var right = rows.get(i);
            double a = Math.IEEEremainder(left.longitude() - angle, 360);
            double b = Math.IEEEremainder(right.longitude() - angle, 360);
            boolean crosses = direction == Direction.DIRECT ? a < 0 && b >= 0 : a > 0 && b <= 0;
            if (crosses && Math.abs(a - b) < 30) {
                long elapsed = Duration.between(left.at(), right.at()).toMillis();
                estimates.add(left.at().plusMillis(Math.round(elapsed * -a / (b - a))));
            }
        }
        assertThat(estimates).hasSize(1);
        return estimates.getFirst();
    }

    private static Instant interpolateStation(List<Sample> rows, StationType type) {
        Comparator<Sample> longitude = Comparator.comparingDouble(Sample::longitude);
        var middle = rows.stream().max(type == StationType.RETROGRADE_START ? longitude : longitude.reversed()).orElseThrow();
        int index = rows.indexOf(middle);
        assertThat(index).isBetween(1, rows.size() - 2);
        var left = rows.get(index - 1);
        var right = rows.get(index + 1);
        long step = Duration.between(left.at(), middle.at()).toMillis();
        assertThat(Duration.between(middle.at(), right.at()).toMillis()).isEqualTo(step);
        double curve = left.longitude() - 2 * middle.longitude() + right.longitude();
        assertThat(curve).isNotZero();
        double shift = 0.5 * step * (left.longitude() - right.longitude()) / curve;
        assertThat(shift).isBetween(-step / 2.0, step / 2.0);
        return middle.at().plusMillis(Math.round(shift));
    }

    private static void compareTime(String name, Instant actual, Instant expected, Duration tolerance) {
        var error = Duration.between(expected, actual).abs();
        System.out.printf(Locale.ROOT, "Calendar JPL %s: expected %s, computed %s, difference %.3f sec%n",
                name, expected, actual, error.toMillis() / 1000.0);
        assertThat(error).as(name).isLessThanOrEqualTo(tolerance);
    }

    private byte[] read(String name) throws IOException {
        try (var stream = getClass().getResourceAsStream(FIXTURES + name)) {
            if (stream == null) {
                throw new IOException("Missing calendar reference: " + name);
            }
            return stream.readAllBytes();
        }
    }

    private record Sample(Instant at, double longitude) {}
}

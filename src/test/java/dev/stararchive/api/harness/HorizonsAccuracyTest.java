package dev.stararchive.api.harness;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import io.github.cosinekitty.astronomy.Aberration;
import io.github.cosinekitty.astronomy.Astronomy;
import io.github.cosinekitty.astronomy.Body;
import io.github.cosinekitty.astronomy.Time;
import java.io.IOException;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.Test;

class HorizonsAccuracyTest {
    private static final double ARCSECONDS_PER_DEGREE = 3600;
    private static final double MAX_LONGITUDE_ERROR_ARCSECONDS = 60;
    private static final double SECONDS_PER_DAY = 86400;
    private static final Instant PILOT_END_EXCLUSIVE = Instant.parse("2051-01-01T00:00:00Z");
    private static final int SAMPLES_PER_BODY = 12;
    private static final DateTimeFormatter HORIZONS_DATE =
            DateTimeFormatter.ofPattern("uuuu-MMM-dd HH:mm:ss.SSS", Locale.ENGLISH);
    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void comparesGeocentricCoordinatesWithFrozenJplSamples() throws Exception {
        var manifest = mapper.readTree(read("requests.json"));
        Instant.parse(manifest.required("retrievedAtUtc").asText());
        var requests = manifest.required("requests");
        assertThat(requests.isArray()).isTrue();
        assertThat(requests).hasSize(3);
        Set<Body> bodies = EnumSet.noneOf(Body.class);
        Set<Instant> comparisonTimes = new HashSet<>();

        for (var request : requests) {
            var body = Body.valueOf(request.required("body").asText());
            assertThat(bodies.add(body)).as("unique Horizons target %s", body).isTrue();

            String rawFile = request.required("rawFile").asText();
            assertThat(rawFile).isEqualTo(body.name().toLowerCase(Locale.ROOT) + ".json");
            byte[] original = read(rawFile);
            String sha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(original));
            assertThat(sha256).as("SHA-256 of %s", rawFile).isEqualTo(request.required("sha256").asText());
            JsonNode response = mapper.readTree(original);
            assertThat(response.required("signature")).isEqualTo(request.required("signature"));

            String table = response.required("result").asText();
            assertThat(table).contains("Target body name: " + body + " (");
            var references = positions(table);
            var uniqueTimes = new HashSet<>(references.stream().map(ReferencePosition::at).toList());
            assertThat(uniqueTimes).hasSize(SAMPLES_PER_BODY);
            if (comparisonTimes.isEmpty()) {
                comparisonTimes.addAll(uniqueTimes);
            }
            assertThat(uniqueTimes).containsExactlyInAnyOrderElementsOf(comparisonTimes);
            if (body == Body.Sun) {
                assertThat(references).anyMatch(position -> position.longitudeDeg() > 359);
                assertThat(references).anyMatch(position -> position.longitudeDeg() < 2);
            }

            var longitudeErrors = new ArrayList<Double>();
            double maxLatitudeError = 0;
            double maxAlignedLongitudeError = 0;
            int aboveThreshold = 0;
            for (var reference : references) {
                var time = Time.fromMillisecondsSince1970(reference.at().toEpochMilli());
                var computed = Astronomy.equatorialToEcliptic(Astronomy.geoVector(body, time, Aberration.Corrected));
                double longitudeError = longitudeErrorArcseconds(computed.getElon(), reference.longitudeDeg());
                var latitudeError = Math.abs(computed.getElat() - reference.latitudeDeg()) * ARCSECONDS_PER_DEGREE;
                assertThat(longitudeError).as("%s at %s, longitude error (arcsec)", body, reference.at()).isFinite();
                if (reference.at().isBefore(PILOT_END_EXCLUSIVE)) {
                    assertThat(longitudeError).as("%s at %s, pilot longitude error (arcsec)", body, reference.at())
                            .isLessThanOrEqualTo(MAX_LONGITUDE_ERROR_ARCSECONDS);
                }
                // TDB and TT differ by about two milliseconds at most for these samples.
                var alignedTime = Time.fromTerrestrialTime(time.getUt() + reference.tdbMinusUt() / SECONDS_PER_DAY);
                var aligned = Astronomy.equatorialToEcliptic(
                        Astronomy.geoVector(body, alignedTime, Aberration.Corrected));
                double alignedError = longitudeErrorArcseconds(aligned.getElon(), reference.longitudeDeg());
                assertThat(alignedError).as("%s at %s, aligned longitude error (arcsec)", body, reference.at())
                        .isBetween(0.0, MAX_LONGITUDE_ERROR_ARCSECONDS);
                maxAlignedLongitudeError = Math.max(maxAlignedLongitudeError, alignedError);
                if (longitudeError > MAX_LONGITUDE_ERROR_ARCSECONDS) {
                    aboveThreshold++;
                    double libraryTtMinusUt = (time.getTt() - time.getUt()) * SECONDS_PER_DAY;
                    System.out.printf(Locale.ROOT,
                            "Horizons %s %s: UT error %.3f arcsec, aligned error %.3f arcsec, "
                                    + "library TT-UT %.3f s, Horizons TDB-UT %.3f s%n",
                            body, reference.at(), longitudeError, alignedError, libraryTtMinusUt, reference.tdbMinusUt());
                }
                assertThat(latitudeError).as("%s at %s, latitude error (arcsec)", body, reference.at()).isFinite();
                longitudeErrors.add(longitudeError);
                maxLatitudeError = Math.max(maxLatitudeError, latitudeError);
            }

            longitudeErrors.sort(Double::compare);
            int midpoint = longitudeErrors.size() / 2;
            double medianLongitudeError = (longitudeErrors.get(midpoint - 1) + longitudeErrors.get(midpoint)) / 2;
            System.out.printf(Locale.ROOT,
                    "Horizons %s (%d samples): longitude median %.3f and max %.3f arcsec, "
                            + "latitude max %.3f arcsec, aligned longitude max %.3f arcsec, above threshold %d%n",
                    body, references.size(), medianLongitudeError, longitudeErrors.getLast(),
                    maxLatitudeError, maxAlignedLongitudeError, aboveThreshold);
        }
        assertThat(bodies).containsExactlyInAnyOrder(Body.Sun, Body.Moon, Body.Mercury);
    }

    private static double longitudeErrorArcseconds(double actual, double reference) {
        return Math.abs(Math.IEEEremainder(actual - reference, 360)) * ARCSECONDS_PER_DEGREE;
    }

    private List<ReferencePosition> positions(String table) {
        String[] sections = table.split("\\$\\$SOE|\\$\\$EOE", -1);
        assertThat(sections).hasSize(3);
        assertThat(sections[0]).contains("Date__(UT)", "Date_________JDUT", "TDB-UT", "ObsEcLon", "ObsEcLat");
        assertThat(sections[0]).containsPattern("Center body name: Earth \\(399\\)")
                .containsPattern("Atmos refraction:\\s+NO \\(AIRLESS\\)");
        var rows = sections[1].strip().lines().toList();
        assertThat(rows).hasSize(SAMPLES_PER_BODY);
        var references = new ArrayList<ReferencePosition>();
        for (var row : rows) {
            String[] fields = row.split(",", -1);
            assertThat(fields).hasSize(8);
            Instant at = LocalDateTime.parse(fields[0].strip(), HORIZONS_DATE).toInstant(ZoneOffset.UTC);
            double tdbMinusUt = Double.parseDouble(fields[4]);
            double longitude = Double.parseDouble(fields[5]);
            double latitude = Double.parseDouble(fields[6]);
            assertThat(tdbMinusUt).isFinite();
            assertThat(longitude).isGreaterThanOrEqualTo(0).isLessThan(360);
            assertThat(latitude).isBetween(-90.0, 90.0);
            references.add(new ReferencePosition(at, tdbMinusUt, longitude, latitude));
        }
        return references;
    }

    private byte[] read(String name) throws IOException {
        try (var stream = getClass().getResourceAsStream("/reference/horizons/" + name)) {
            if (stream == null) {
                throw new IOException("Missing Horizons reference: " + name);
            }
            return stream.readAllBytes();
        }
    }

    private record ReferencePosition(Instant at, double tdbMinusUt, double longitudeDeg, double latitudeDeg) {}
}

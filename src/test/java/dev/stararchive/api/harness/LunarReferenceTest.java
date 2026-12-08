package dev.stararchive.api.harness;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import dev.stararchive.api.adapter.astronomy.AstronomyEngineEphemeris;
import dev.stararchive.api.domain.LunarPhase.Phase;
import java.io.IOException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LunarReferenceTest {
    private static final double MAX_PHASE_ERROR_DEG = 0.05;
    private static final Duration MAX_EVENT_TIME_ERROR = Duration.ofSeconds(90);
    private static final double MAX_ILLUMINATION_ERROR_PERCENTAGE_POINTS = 0.1;
    private static final DateTimeFormatter HORIZONS_DATE =
            DateTimeFormatter.ofPattern("uuuu-MMM-dd HH:mm:ss.SSS", Locale.ENGLISH);
    private static final Map<String, ExpectedPhase> PRIMARY_PHASES = Map.of(
            "New Moon", new ExpectedPhase(Phase.NEW_MOON, 0),
            "First Quarter", new ExpectedPhase(Phase.FIRST_QUARTER, 90),
            "Full Moon", new ExpectedPhase(Phase.FULL_MOON, 180),
            "Last Quarter", new ExpectedPhase(Phase.LAST_QUARTER, 270));
    private final JsonMapper mapper = JsonMapper.builder().build();
    private final AstronomyEngineEphemeris ephemeris = new AstronomyEngineEphemeris();

    @Test
    void agreesWithIndependentPhaseAndIlluminationReferences() throws Exception {
        var manifest = mapper.readTree(read("requests.json"));
        Instant.parse(manifest.required("retrievedAtUtc").asText());
        var requests = manifest.required("requests");
        assertThat(requests).hasSize(4);
        var seen = new HashSet<String>();
        for (var entry : requests) {
            String filename = entry.required("rawFile").asText();
            assertThat(seen.add(filename)).isTrue();
            byte[] raw = read(filename);
            String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw));
            assertThat(digest).isEqualTo(entry.required("sha256").asText());
            JsonNode data = mapper.readTree(raw);
            String apiVersion = entry.required("apiVersion").asText();
            switch (entry.required("source").asText()) {
                case "USNO" -> {
                    assertThat(data.required("apiversion").asText()).isEqualTo(apiVersion);
                    comparePrimaryPhases(filename, data.required("phasedata"));
                }
                case "JPL" -> {
                    assertThat(data.required("signature").required("version").asText()).isEqualTo(apiVersion);
                    compareIllumination(data.required("result").asText());
                }
                default -> throw new AssertionError("Unknown lunar reference source");
            }
        }
        assertThat(seen).containsExactlyInAnyOrder(
                "usno-1900.json", "usno-2024.json", "usno-2050.json", "horizons-illumination.json");
    }

    private void comparePrimaryPhases(String filename, JsonNode phases) {
        assertThat(phases).hasSize(8);
        var instants = new HashSet<Instant>();
        var phaseKinds = new HashSet<Phase>();
        var start = referenceDate(phases.get(0)).atStartOfDay().toInstant(ZoneOffset.UTC);
        var end = referenceDate(phases.get(phases.size() - 1)).plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        var scheduled = ephemeris.lunarPhaseEvents(start, end);
        assertThat(scheduled).hasSize(phases.size());

        double maxAngleError = 0;
        Duration maxTimeError = Duration.ZERO;
        for (int index = 0; index < phases.size(); index++) {
            var reference = phases.get(index);
            var at = referenceDate(reference).atTime(LocalTime.parse(reference.required("time").asText()))
                    .toInstant(ZoneOffset.UTC);
            assertThat(instants.add(at)).isTrue();
            var expected = PRIMARY_PHASES.get(reference.required("phase").asText());
            assertThat(expected).isNotNull();
            phaseKinds.add(expected.phase());
            var computed = ephemeris.lunarPhaseAt(at);
            double angleError = Math.abs(Math.IEEEremainder(computed.phaseLongitudeDeg() - expected.angle(), 360));
            assertThat(angleError).as("%s at %s, phase error in degrees", filename, at)
                    .isLessThanOrEqualTo(MAX_PHASE_ERROR_DEG);
            assertThat(computed.phase()).isEqualTo(expected.phase());
            maxAngleError = Math.max(maxAngleError, angleError);

            var scheduledEvent = scheduled.get(index);
            assertThat(scheduledEvent.phase()).isEqualTo(expected.phase());
            Duration timeError = Duration.between(at, scheduledEvent.at()).abs();
            assertThat(timeError).as("%s event time at %s", filename, at).isLessThanOrEqualTo(MAX_EVENT_TIME_ERROR);
            if (timeError.compareTo(maxTimeError) > 0) {
                maxTimeError = timeError;
            }
        }
        assertThat(phaseKinds).hasSize(4);
        System.out.printf(Locale.ROOT, "Lunar USNO %s: maximum longitude phase error %.6f deg, event time error %d sec%n",
                filename, maxAngleError, maxTimeError.toSeconds());
    }

    @Test
    void includesAnEventAtTheStartAndExcludesItAtTheEnd() {
        var start = Instant.parse("2024-04-08T00:00:00Z");
        var end = Instant.parse("2024-04-09T00:00:00Z");
        var event = ephemeris.lunarPhaseEvents(start, end).getFirst();
        assertThat(ephemeris.lunarPhaseEvents(start, event.at())).isEmpty();
        assertThat(ephemeris.lunarPhaseEvents(event.at(), event.at().plusSeconds(1))).containsExactly(event);
    }

    private static LocalDate referenceDate(JsonNode event) {
        return LocalDate.of(event.required("year").asInt(), event.required("month").asInt(), event.required("day").asInt());
    }

    private void compareIllumination(String text) {
        String[] sections = text.split("\\$\\$SOE|\\$\\$EOE", -1);
        assertThat(sections).hasSize(3);
        assertThat(sections[0]).contains("Target body name: Moon (301)", "Center body name: Earth (399)", "Illu%", "Date__(UT)");
        var rows = sections[1].strip().lines().toList();
        assertThat(rows).hasSize(18);
        var instants = new HashSet<Instant>();
        double maxError = 0;
        for (String row : rows) {
            String[] values = row.split(",", -1);
            assertThat(values).hasSize(6);
            var at = LocalDateTime.parse(values[0].strip(), HORIZONS_DATE).toInstant(ZoneOffset.UTC);
            assertThat(instants.add(at)).isTrue();
            double expectedPercent = Double.parseDouble(values[4]);
            assertThat(expectedPercent).isBetween(0.0, 100.0);
            double error = Math.abs(ephemeris.lunarPhaseAt(at).illuminatedFraction() * 100 - expectedPercent);
            assertThat(error).as("Horizons illumination percentage points at %s", at)
                    .isLessThanOrEqualTo(MAX_ILLUMINATION_ERROR_PERCENTAGE_POINTS);
            maxError = Math.max(maxError, error);
        }
        System.out.printf(Locale.ROOT, "Lunar JPL: maximum illumination error %.6f percentage points%n", maxError);
    }

    private byte[] read(String filename) throws IOException {
        try (var stream = getClass().getResourceAsStream("/reference/lunar/" + filename)) {
            if (stream == null) {
                throw new IOException("Missing lunar reference: " + filename);
            }
            return stream.readAllBytes();
        }
    }

    private record ExpectedPhase(Phase phase, double angle) {}
}

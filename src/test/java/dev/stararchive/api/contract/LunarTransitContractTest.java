package dev.stararchive.api.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.fasterxml.jackson.databind.JsonNode;
import dev.stararchive.api.domain.LunarPhase;
import dev.stararchive.api.domain.LunarPhase.Phase;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("harness")
class LunarTransitContractTest {
    private static final String MOON = "/api/v1/sky/moon-phase";
    private static final String TRANSITS = "/api/v1/charts/transits";

    @Autowired
    private TestRestTemplate http;

    @Test
    void lunarResponseReportsLongitudePhaseAndIlluminatedFraction() {
        var response = http.getForEntity(MOON + "?at=2024-04-08T18:21:00Z", JsonNode.class);
        var result = ok(response);
        assertThat(result.path("at").asText()).isEqualTo("2024-04-08T18:21:00Z");
        assertThat(result.path("phase").asText()).isEqualTo("NEW_MOON");
        double phaseAngle = result.path("phaseLongitudeDeg").asDouble();
        assertThat(Math.abs(Math.IEEEremainder(phaseAngle, 360))).isLessThan(0.05);
        assertThat(result.path("illuminatedFraction").isNumber()).isTrue();
        assertThat(result.path("illuminatedFraction").asDouble()).isBetween(0.0, 0.001);
        assertThat(result.path("coverage").path("engineVersion").asText()).isEqualTo("2.1.19");
    }

    @ParameterizedTest
    @CsvSource({
            "0,NEW_MOON", "22.499,NEW_MOON", "22.5,WAXING_CRESCENT", "90,FIRST_QUARTER",
            "135,WAXING_GIBBOUS", "180,FULL_MOON", "225,WANING_GIBBOUS",
            "270,LAST_QUARTER", "315,WANING_CRESCENT", "337.5,NEW_MOON", "359.999,NEW_MOON"
    })
    void lunarLabelUsesHalfOpenSectors(double degrees, Phase phase) {
        assertThat(new LunarPhase(Instant.EPOCH, degrees, 0.5).phase()).isEqualTo(phase);
    }

    @ParameterizedTest
    @CsvSource({
            "'',INVALID_TIMESTAMP",
            "'?at=2024-04-08T18:21:00Z&at=2024-04-08T18:21:00Z',INVALID_TIMESTAMP",
            "'?at=2051-01-01T00:00:00Z',TIMESTAMP_OUT_OF_RANGE"
    })
    void lunarUsesBoundedSkyTimestampContract(String query, String code) {
        problem(http.getForEntity(MOON + query, JsonNode.class), code, MOON);
    }

    @Test
    void natalTransitMatchesTheJplLongitudesForTwoFixedSkySamples() {
        var input = birth("2024-04-08T18:00:00Z");
        var result = ok(http.postForEntity(TRANSITS, input, JsonNode.class));
        assertThat(result.path("birthAt").asText()).isEqualTo("2024-03-21T12:00:00Z");
        assertThat(result.path("birthTimePrecision").asText()).isEqualTo("MINUTE");
        assertThat(result.path("at").asText()).isEqualTo("2024-04-08T18:00:00Z");
        assertThat(result.path("ruleSet").asText()).isEqualTo("MAJOR_LONGITUDE_ASPECTS_V1");
        assertThat(result.path("maxOrbDeg").asDouble()).isEqualTo(3);
        var matches = result.path("matches");
        assertThat(StreamSupport.stream(matches.spliterator(), false)
                .map(match -> match.path("transitBody").asText() + "/" + match.path("natalBody").asText())
                .toList()).containsExactly("SUN/MERCURY", "MOON/MERCURY", "SUN/MOON", "MOON/MOON");

        var sunMoon = matches.get(2);
        assertThat(sunMoon.path("aspect").asText()).isEqualTo("TRINE");
        assertThat(sunMoon.path("separationDeg").asDouble()).isCloseTo(120.8685311, within(2.0 / 60));
        assertThat(sunMoon.path("orbDeg").asDouble()).isCloseTo(0.8685311, within(2.0 / 60));
        double longitudeDifference = sunMoon.path("transitLongitudeDeg").asDouble()
                - sunMoon.path("natalLongitudeDeg").asDouble();
        assertThat(sunMoon.path("separationDeg").asDouble())
                .isEqualTo(Math.abs(Math.IEEEremainder(longitudeDifference, 360)));
    }

    @ParameterizedTest
    @CsvSource({
            "no-time,BIRTH_TIME_REQUIRED", "bad-query,INVALID_TIMESTAMP",
            "outside,TRANSIT_OUTSIDE_EPHEMERIS_COVERAGE", "overlap,AMBIGUOUS_LOCAL_TIME",
            "gap,NONEXISTENT_LOCAL_TIME"
    })
    void transitUsesBirthTimeRulesAndRejectsInvalidInstants(String change, String code) {
        var input = birth("2024-04-08T18:00:00Z");
        switch (change) {
            case "no-time" -> input.remove("birthTime");
            case "bad-query" -> input.put("at", "2024-04-08T18:00:00");
            case "outside" -> input.put("at", "2051-01-01T00:00:00Z");
            case "overlap" -> input.putAll(
                    Map.of("birthDate", "2024-11-03", "birthTime", "01:30", "timeZone", "America/New_York"));
            case "gap" -> input.putAll(
                    Map.of("birthDate", "2024-03-10", "birthTime", "02:30", "timeZone", "America/New_York"));
            default -> throw new AssertionError(change);
        }
        var error = problem(http.postForEntity(TRANSITS, input, JsonNode.class), code, TRANSITS);
        assertThat(error.toString()).doesNotContain("America/New_York", "2024-03-21", "02:30");
        if (change.equals("overlap")) {
            assertThat(error.path("validOffsets").toString()).isEqualTo("[\"-04:00\",\"-05:00\"]");
        }
    }

    private static Map<String, String> birth(String at) {
        return new LinkedHashMap<>(Map.of(
                "birthDate", "2024-03-21", "birthTime", "21:00", "timeZone", "Asia/Seoul", "at", at));
    }

    private static JsonNode ok(ResponseEntity<JsonNode> response) {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        return response.getBody();
    }

    private static JsonNode problem(ResponseEntity<JsonNode> response, String code, String path) {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(response.getBody().path("code").asText()).isEqualTo(code);
        assertThat(response.getBody().path("instance").asText()).isEqualTo(path);
        return response.getBody();
    }
}

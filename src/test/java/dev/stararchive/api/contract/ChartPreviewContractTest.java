package dev.stararchive.api.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("harness")
class ChartPreviewContractTest {
    private static final String PATH = "/api/v1/charts/preview";

    @Autowired
    private TestRestTemplate http;

    @Test
    void normalizesSeoulTimeAndUsesTheSkyPositions() {
        var response = preview(Map.of("birthDate", "2024-03-21", "birthTime", "21:00", "timeZone", "Asia/Seoul"));
        var chart = ok(response, "MINUTE");
        assertThat(chart.path("at").asText()).isEqualTo("2024-03-21T12:00:00Z");
        assertThat(chart.path("utcOffset").asText()).isEqualTo("+09:00");

        var sky = http.getForEntity("/api/v1/sky?at=2024-03-21T12:00:00Z", JsonNode.class);
        assertThat(sky.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(chart.path("coverage")).isEqualTo(sky.getBody().path("coverage"));
        assertThat(chart.path("positions")).isEqualTo(sky.getBody().path("positions"));
        assertThat(chart.has("timeWindows")).isFalse();
    }

    @Test
    void timedPreviewReturnsTheRequestedVenusAndMarsPositions() {
        var input = Map.of("birthDate", "2024-03-21", "birthTime", "21:00", "timeZone", "Asia/Seoul",
                "bodies", List.of("MARS", "VENUS"));
        var chart = ok(preview(input), "MINUTE");
        var sky = http.getForEntity("/api/v1/sky?at=2024-03-21T12:00:00Z&bodies=VENUS&bodies=MARS", JsonNode.class);
        assertThat(sky.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(chart.path("positions")).isEqualTo(sky.getBody().path("positions"));
        assertThat(chart.path("coverage")).isEqualTo(sky.getBody().path("coverage"));
        assertThat(chart.path("positions")).extracting(position -> position.path("body").asText())
                .containsExactly("VENUS", "MARS");
    }

    @Test
    void dateOnlySamplesOnlyTheSelectedBodiesWithoutChangingTheTimeWindow() {
        var chart = ok(preview(Map.of("birthDate", "2024-11-03", "timeZone", "America/New_York",
                "bodies", List.of("MARS", "MOON", "VENUS"))), "DATE_ONLY");
        var defaults = ok(preview(Map.of("birthDate", "2024-11-03", "timeZone", "America/New_York")), "DATE_ONLY");
        assertThat(chart.path("timeWindows")).isEqualTo(defaults.path("timeWindows"));
        assertThat(chart.path("sampleCount").asInt()).isEqualTo(101);
        assertThat(chart.path("sampledRanges")).extracting(range -> range.path("body").asText())
                .containsExactly("MOON", "VENUS", "MARS");
        assertThat(chart.path("sampledRanges").get(0)).isEqualTo(defaults.path("sampledRanges").get(1));
        assertThat(chart.path("coverage").path("bodies")).extracting(JsonNode::asText)
                .containsExactly("SUN", "MOON", "MERCURY", "VENUS", "MARS");
        assertThat(chart.has("at")).isFalse();
        assertThat(chart.has("positions")).isFalse();
    }

    @ParameterizedTest
    @CsvSource(value = {"[]|INVALID_BODIES", "null|INVALID_BODIES", "123|INVALID_BODIES",
            "[123]|INVALID_BODIES", "[\"JUPITER\"]|UNSUPPORTED_BODY", "[\"MARS\",\"MARS\"]|DUPLICATE_BODY"},
            delimiter = '|')
    void rejectsInvalidBodySelections(String bodies, String error) {
        badRequest(preview("""
                {"birthDate":"2024-03-21","timeZone":"UTC","bodies":%s}
                """.formatted(bodies)), error);
    }

    @Test
    void preservesFractionalSecondsAndHistoricOffsets() {
        var response = preview(Map.of("birthDate", "1900-06-15", "birthTime", "12:00:00.123",
                "timeZone", "Europe/Paris", "utcOffset", "+00:09:21"));
        var chart = ok(response, "FRACTIONAL_SECOND");
        assertThat(chart.path("at").asText()).isEqualTo("1900-06-15T11:50:39.123Z");
        assertThat(chart.path("utcOffset").asText()).isEqualTo("+00:09:21");
    }

    @Test
    void overlapRequiresChoiceAndListsOffsets() {
        var response = preview(Map.of("birthDate", "2024-11-03", "birthTime", "01:30", "timeZone", "America/New_York"));
        var problem = badRequest(response, "AMBIGUOUS_LOCAL_TIME");
        assertThat(StreamSupport.stream(problem.path("validOffsets").spliterator(), false)
                .map(JsonNode::asText).toList()).containsExactly("-04:00", "-05:00");
    }

    @ParameterizedTest
    @CsvSource({"-04:00,2024-11-03T05:30:00Z", "-05:00,2024-11-03T06:30:00Z"})
    void overlapChoiceResolvesTheRequestedOccurrence(String offset, String at) {
        var response = preview(Map.of("birthDate", "2024-11-03", "birthTime", "01:30:00",
                "timeZone", "America/New_York", "utcOffset", offset));
        var chart = ok(response, "SECOND");
        assertThat(chart.path("at").asText()).isEqualTo(at);
        assertThat(chart.path("utcOffset").asText()).isEqualTo(offset);
    }

    @ParameterizedTest
    @CsvSource({
            "2024-03-10,2024-03-10T05:00:00Z,2024-03-11T04:00:00Z,93",
            "2024-11-03,2024-11-03T04:00:00Z,2024-11-04T05:00:00Z,101",
            "2024-03-11,2024-03-11T04:00:00Z,2024-03-12T04:00:00Z,97"
    })
    void dateOnlyUsesTheActualLengthOfTheLocalDay(String date, String start, String end, int samples) {
        var chart = ok(preview(Map.of("birthDate", date, "timeZone", "America/New_York")), "DATE_ONLY");
        var windows = chart.path("timeWindows");
        assertThat(windows).hasSize(1);
        assertThat(windows.get(0).path("fromInclusive").asText()).isEqualTo(start);
        assertThat(windows.get(0).path("toExclusive").asText()).isEqualTo(end);
        assertThat(chart.path("sampleCount").asInt()).isEqualTo(samples);
        assertThat(chart.path("sampleStepMinutes").asInt()).isEqualTo(15);
    }

    @ParameterizedTest
    @CsvSource({
            "1900-01-01,1900-01-02",
            "2050-12-31,2051-01-01"
    })
    void dateOnlyAcceptsWindowsAtUtcCoverageBoundaries(String date, String nextDate) {
        var chart = ok(preview(Map.of("birthDate", date, "timeZone", "UTC")), "DATE_ONLY");
        var windows = chart.path("timeWindows");
        assertThat(windows).hasSize(1);
        assertThat(windows.get(0).path("fromInclusive").asText()).isEqualTo(date + "T00:00:00Z");
        assertThat(windows.get(0).path("toExclusive").asText()).isEqualTo(nextDate + "T00:00:00Z");
        assertThat(chart.path("sampleCount").asInt()).isEqualTo(97);
    }

    @Test
    void midnightRollbackKeepsOnlyInstantsOnTheRequestedDate() {
        var chart = ok(preview(Map.of("birthDate", "1988-10-30", "timeZone", "America/St_Johns")), "DATE_ONLY");
        var windows = chart.path("timeWindows");
        assertThat(windows).hasSize(2);
        assertThat(windows.get(0).path("fromInclusive").asText()).isEqualTo("1988-10-30T01:30:00Z");
        assertThat(windows.get(0).path("toExclusive").asText()).isEqualTo("1988-10-30T01:31:00Z");
        assertThat(windows.get(1).path("fromInclusive").asText()).isEqualTo("1988-10-30T03:30:00Z");
        assertThat(windows.get(1).path("toExclusive").asText()).isEqualTo("1988-10-31T03:30:00Z");
        assertThat(chart.path("sampleCount").asInt()).isEqualTo(99);
    }

    @Test
    void dateOnlyShowsSampledLongitudeAcrossZeroWithoutClaimingAPosition() {
        var chart = ok(preview("{\"birthDate\":\"2024-03-20\",\"timeZone\":\"UTC\",\"birthTime\":null}"), "DATE_ONLY");
        assertThat(chart.has("at")).isFalse();
        assertThat(chart.has("positions")).isFalse();
        assertThat(chart.path("sampledRanges")).hasSize(3);
        var sun = chart.path("sampledRanges").get(0);
        assertThat(sun.path("body").asText()).isEqualTo("SUN");
        var arc = sun.path("longitudeArc");
        assertThat(arc.path("wrapsZero").asBoolean()).isTrue();
        assertThat(arc.path("fromDeg").asDouble()).isBetween(359.0, 360.0);
        assertThat(arc.path("toDeg").asDouble()).isBetween(0.0, 1.0);
        var latitude = sun.path("latitudeRange");
        assertThat(latitude.path("minDeg").isNumber()).isTrue();
        assertThat(latitude.path("maxDeg").asDouble()).isGreaterThanOrEqualTo(latitude.path("minDeg").asDouble());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"birthDate\":\"2024-03-10\",\"timeZone\":\"America/New_York\",\"birthTime\":\"02:30\"}|NONEXISTENT_LOCAL_TIME",
            "{\"birthDate\":\"2024-11-03\",\"timeZone\":\"America/New_York\",\"birthTime\":\"01:30\",\"utcOffset\":\"-06:00\"}|INVALID_UTC_OFFSET",
            "{\"birthDate\":\"2011-12-30\",\"timeZone\":\"Pacific/Apia\"}|NONEXISTENT_LOCAL_DATE",
            "{\"birthDate\":\"1900-01-01\",\"timeZone\":\"Asia/Seoul\"}|OUTSIDE_EPHEMERIS_COVERAGE",
            "{\"birthDate\":\"2050-12-31\",\"timeZone\":\"America/New_York\"}|OUTSIDE_EPHEMERIS_COVERAGE",
            "{\"birthDate\":\"2051-01-01\",\"timeZone\":\"UTC\",\"birthTime\":\"00:00\"}|OUTSIDE_EPHEMERIS_COVERAGE",
            "{\"birthDate\":\"2024-02-30\",\"timeZone\":\"UTC\"}|INVALID_BIRTH_DATE",
            "{\"birthDate\":\"2024-03-21\",\"timeZone\":\"+09:00\"}|INVALID_TIME_ZONE",
            "{\"birthDate\":\"2024-03-21\",\"timeZone\":\"UTC\",\"birthTime\":\"24:00\"}|INVALID_BIRTH_TIME",
            "{\"birthDate\":\"2024-03-21\",\"timeZone\":\"UTC\",\"birthTime\":\"12:00:00.0001\"}|INVALID_BIRTH_TIME",
            "{\"birthDate\":\"2024-03-21\",\"timeZone\":\"UTC\",\"birthTime\":1200}|INVALID_BIRTH_TIME",
            "{\"birthDate\":\"2024-03-21\",\"timeZone\":\"UTC\",\"birthTime\":\"12:00\",\"utcOffset\":\"+19:00\"}|INVALID_UTC_OFFSET",
            "{\"birthDate\":\"2024-03-21\",\"timeZone\":\"UTC\",\"utcOffset\":\"Z\"}|UTC_OFFSET_REQUIRES_BIRTH_TIME",
            "{\"birthDate\":\"2024-03-21\",\"timeZone\":\"UTC\",\"unknown\":\"private-example\"}|INVALID_REQUEST"
    })
    void invalidRequestsReturnStableCodesAndNoInputEcho(String json, String expectedCode) {
        var problem = badRequest(preview(json), expectedCode);
        assertThat(problem.toString()).doesNotContain("private-example", "2024-03-21", "America/New_York");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "[]", "null", "{} {}", "{\"birthDate\":\"2024-03-21\",\"birthDate\":\"2024-03-22\"}"})
    void invalidJsonDoesNotExposeParserDetails(String json) {
        var problem = badRequest(preview(json), "INVALID_REQUEST");
        assertThat(problem.toString()).doesNotContain("2024-03-21", "JsonParseException", "Jackson");
    }

    private ResponseEntity<JsonNode> preview(Object input) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return http.postForEntity(PATH, new HttpEntity<>(input, headers), JsonNode.class);
    }

    private JsonNode ok(ResponseEntity<JsonNode> response, String precision) {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(response.getBody().path("timePrecision").asText()).isEqualTo(precision);
        return response.getBody();
    }

    private JsonNode badRequest(ResponseEntity<JsonNode> response, String code) {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        var problem = response.getBody();
        assertThat(problem.path("instance").asText()).isEqualTo(PATH);
        assertThat(problem.path("code").asText()).isEqualTo(code);
        return problem;
    }
}

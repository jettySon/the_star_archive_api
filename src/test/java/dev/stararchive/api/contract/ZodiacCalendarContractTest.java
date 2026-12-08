package dev.stararchive.api.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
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
class ZodiacCalendarContractTest {
    private static final String INGRESSES = "/api/v1/sky/zodiac-ingresses";
    private static final String RETROGRADES = "/api/v1/sky/retrogrades";

    @Autowired
    private TestRestTemplate http;

    @Test
    void sunCrossesFromPiscesIntoAriesAtTheZeroDegreeBoundary() {
        var response = ok(INGRESSES + "?startDate=2024-03-20&endDate=2024-03-20&timeZone=Asia/Seoul&bodies=SUN");
        assertThat(response.path("timeZone").asText()).isEqualTo("Asia/Seoul");
        assertThat(response.path("events")).singleElement().satisfies(event -> {
            assertThat(event.path("body").asText()).isEqualTo("SUN");
            assertThat(event.path("fromSign").asText()).isEqualTo("PISCES");
            assertThat(event.path("toSign").asText()).isEqualTo("ARIES");
            assertThat(event.path("direction").asText()).isEqualTo("DIRECT");
            assertThat(event.path("localDate").asText()).isEqualTo("2024-03-20");
        });
    }

    @Test
    void retrogradeMercuryCanMoveIntoThePrecedingSignAndChangeItsLocalDate() {
        var utc = ok(INGRESSES + "?startDate=2024-08-15&endDate=2024-08-15&bodies=MERCURY").path("events");
        var local = ok(INGRESSES + "?startDate=2024-08-14&endDate=2024-08-14&bodies=MERCURY&timeZone=America/New_York")
                .path("events");
        assertThat(utc).hasSize(1);
        assertThat(local).hasSize(1);
        var event = utc.get(0);
        assertThat(event.path("fromSign").asText()).isEqualTo("VIRGO");
        assertThat(event.path("toSign").asText()).isEqualTo("LEO");
        assertThat(event.path("direction").asText()).isEqualTo("RETROGRADE");
        assertThat(event.path("localDate").asText()).isEqualTo("2024-08-15");
        assertThat(local.get(0).path("localDate").asText()).isEqualTo("2024-08-14");
        assertThat(local.get(0).path("at")).isEqualTo(event.path("at"));
    }

    @Test
    void sortsAllSupportedBodiesOverAFullLeapYear() {
        var response = ok(INGRESSES + "?startDate=2024-01-01&endDate=2024-12-31");
        var events = StreamSupport.stream(response.path("events").spliterator(), false).toList();
        assertThat(events).extracting(event -> event.path("body").asText()).contains("SUN", "MOON", "MERCURY");
        assertThat(events).extracting(event -> Instant.parse(event.path("at").asText())).isSorted();
        assertThat(events.stream().filter(event -> "SUN".equals(event.path("body").asText())).toList()).hasSize(12);
        assertThat(events.stream()
                .filter(event -> "MERCURY".equals(event.path("body").asText()))
                .map(event -> event.path("direction").asText()).toList()).contains("DIRECT", "RETROGRADE");
        assertThat(events).doesNotHaveDuplicates();
    }

    @Test
    void moonAndSunCanBeSelectedTogether() {
        var response = ok(INGRESSES + "?startDate=2024-04-01&endDate=2024-04-30&bodies=MOON&bodies=SUN");
        assertThat(response.path("events")).extracting(event -> event.path("body").asText())
                .contains("MOON", "SUN").doesNotContain("MERCURY");
    }

    @Test
    void returnsBothStationsAndTheirRetrogradeWindow() {
        var result = ok(RETROGRADES + "?startDate=2024-04-01&endDate=2024-04-30&timeZone=Asia/Seoul");
        assertThat(result.path("body").asText()).isEqualTo("MERCURY");
        var events = result.path("events");
        assertThat(events).extracting(event -> event.path("type").asText())
                .containsExactly("RETROGRADE_START", "RETROGRADE_END");
        assertThat(events).extracting(event -> event.path("localDate").asText())
                .containsExactly("2024-04-02", "2024-04-25");
        assertThat(result.path("retrogradeWindows")).singleElement().satisfies(window -> {
            assertThat(window.path("fromInclusive")).isEqualTo(events.get(0).path("at"));
            assertThat(window.path("toExclusive")).isEqualTo(events.get(1).path("at"));
        });
    }

    @Test
    void includesAClippedRetrogradePeriodWithoutInventingStations() {
        var inside = ok(RETROGRADES + "?startDate=2024-04-10&endDate=2024-04-11");
        assertThat(inside.path("events")).isEmpty();
        assertThat(inside.path("retrogradeWindows")).isEqualTo(inside.path("timeWindows"));
        var ending = ok(RETROGRADES + "?startDate=2024-04-24&endDate=2024-04-26");
        assertThat(ending.path("events")).singleElement().satisfies(station ->
                assertThat(station.path("type").asText()).isEqualTo("RETROGRADE_END"));
        assertThat(ending.path("retrogradeWindows").get(0).path("fromInclusive").asText()).isEqualTo("2024-04-24T00:00:00Z");
        assertThat(ending.path("retrogradeWindows").get(0).path("toExclusive"))
                .isEqualTo(ending.path("events").get(0).path("at"));
        var direct = ok(RETROGRADES + "?startDate=2024-05-01&endDate=2024-05-03");
        assertThat(direct.path("events")).isEmpty();
        assertThat(direct.path("retrogradeWindows")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            /zodiac-ingresses?startDate=2024-03-31&endDate=2024-04-30&bodies=MARS | UNSUPPORTED_BODY
            /zodiac-ingresses?startDate=2024-03-31&endDate=2024-04-30&bodies=SUN&bodies=SUN | DUPLICATE_BODY
            /zodiac-ingresses?startDate=2024-03-31&endDate=2024-04-30&bodies= | UNSUPPORTED_BODY
            /zodiac-ingresses?startDate=1900-01-01&endDate=1900-01-02&timeZone=Asia/Seoul | OUTSIDE_EPHEMERIS_COVERAGE
            /zodiac-ingresses?startDate=2024-04-31&endDate=2024-05-01 | INVALID_DATE
            /retrogrades?startDate=2024-01-01&endDate=2025-01-01 | INVALID_DATE_RANGE
            /retrogrades?startDate=2024-04-01&endDate=2024-04-30&bodies=SUN | INVALID_REQUEST
            /retrogrades?startDate=2024-04-01&endDate=2024-04-30&timeZone=Bad/Zone | INVALID_TIME_ZONE
            """)
    void validatesDateRangesAndBodyFilters(String path, String expected) {
        var response = http.getForEntity("/api/v1/sky" + path, JsonNode.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(response.getBody().path("code").asText()).isEqualTo(expected);
    }

    private JsonNode ok(String path) {
        ResponseEntity<JsonNode> response = http.getForEntity(path, JsonNode.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(response.getBody()).isNotNull();
        return response.getBody();
    }
}

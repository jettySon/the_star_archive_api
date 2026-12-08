package dev.stararchive.api.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.List;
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
class LunarCalendarContractTest {
    private static final String PATH = "/api/v1/sky/moon-phases";

    @Autowired
    private TestRestTemplate http;

    @Test
    void returnsPrimaryQuartersInTimeOrderAndUsesLocalDates() {
        var calendar = ok(get("?startDate=2024-04-01&endDate=2024-04-30&timeZone=Asia/Seoul"));
        assertThat(calendar.path("startDate").asText()).isEqualTo("2024-04-01");
        assertThat(calendar.path("endDate").asText()).isEqualTo("2024-04-30");
        assertThat(calendar.path("timeZone").asText()).isEqualTo("Asia/Seoul");
        assertThat(calendar.path("timeZoneRules").asText()).isNotBlank();
        assertThat(calendar.path("coverage").path("engine").asText()).isEqualTo("Astronomy Engine");
        assertThat(calendar.path("timeWindows")).hasSize(1);
        assertWindow(calendar.path("timeWindows").get(0), "2024-03-31T15:00:00Z", "2024-04-30T15:00:00Z");

        var events = calendar.path("events");
        assertThat(events).extracting(event -> event.path("phase").asText())
                .containsExactly("LAST_QUARTER", "NEW_MOON", "FIRST_QUARTER", "FULL_MOON");
        assertThat(events).extracting(event -> event.path("localDate").asText())
                .containsExactly("2024-04-02", "2024-04-09", "2024-04-16", "2024-04-24");
        List<Instant> instants = StreamSupport.stream(events.spliterator(), false)
                .map(event -> Instant.parse(event.path("at").asText())).toList();
        assertThat(instants).isSorted().doesNotHaveDuplicates();
        assertThat(events.get(3)).isEqualTo(ok(get("?startDate=2024-04-24&endDate=2024-04-24&timeZone=Asia/Seoul"))
                .path("events").get(0));
    }

    @Test
    void handlesInclusiveDatesAndTimeZoneChangesWithoutDuplicatingEvents() {
        var utc = ok(get("?startDate=2024-04-23&endDate=2024-04-23"));
        assertThat(utc.path("timeZone").asText()).isEqualTo("UTC");
        var event = utc.path("events").get(0);
        assertThat(event.path("phase").asText()).isEqualTo("FULL_MOON");
        assertThat(event.path("localDate").asText()).isEqualTo("2024-04-23");
        var seoul = ok(get("?startDate=2024-04-23&endDate=2024-04-24&timeZone=Asia/Seoul"));
        assertThat(seoul.path("events")).hasSize(1);
        assertThat(seoul.path("events").get(0).path("at")).isEqualTo(event.path("at"));
        assertThat(seoul.path("events").get(0).path("localDate").asText()).isEqualTo("2024-04-24");
        assertThat(ok(get("?startDate=2024-04-23&endDate=2024-04-23&timeZone=Asia/Seoul")).path("events")).isEmpty();
        assertThat(ok(get("?startDate=2024-04-24&endDate=2024-04-24")).path("events")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "2024-03-10,America/New_York,2024-03-10T05:00:00Z,2024-03-11T04:00:00Z",
            "2024-11-03,America/New_York,2024-11-03T04:00:00Z,2024-11-04T05:00:00Z",
            "1900-01-01,UTC,1900-01-01T00:00:00Z,1900-01-02T00:00:00Z",
            "2050-12-31,UTC,2050-12-31T00:00:00Z,2051-01-01T00:00:00Z"
    })
    void acceptsDstAndSupportedUtcBoundaries(String day, String zone, String from, String to) {
        var calendar = ok(get("?startDate=%s&endDate=%s&timeZone=%s".formatted(day, day, zone)));
        assertThat(calendar.path("timeWindows")).hasSize(1);
        assertWindow(calendar.path("timeWindows").get(0), from, to);
    }

    @Test
    void accountsForSkippedAndInterruptedLocalDates() {
        var rollback = ok(get("?startDate=1988-10-30&endDate=1988-10-30&timeZone=America/St_Johns")).path("timeWindows");
        assertThat(rollback).hasSize(2);
        assertWindow(rollback.get(0), "1988-10-30T01:30:00Z", "1988-10-30T01:31:00Z");
        assertWindow(rollback.get(1), "1988-10-30T03:30:00Z", "1988-10-31T03:30:00Z");

        var acrossSkip = ok(get("?startDate=2011-12-29&endDate=2011-12-31&timeZone=Pacific/Apia"));
        assertThat(acrossSkip.path("timeWindows")).hasSize(1);
        assertWindow(acrossSkip.path("timeWindows").get(0), "2011-12-29T10:00:00Z", "2011-12-31T10:00:00Z");
        assertThat(acrossSkip.path("events")).allSatisfy(event ->
                assertThat(event.path("localDate").asText()).isNotEqualTo("2011-12-30"));
    }

    @Test
    void acceptsTheWholeLeapYearInOneRequest() {
        var leapYear = ok(get("?startDate=2024-01-01&endDate=2024-12-31"));
        assertThat(leapYear.path("events").size()).isBetween(49, 51);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            ?startDate=2024-04-01 | INVALID_DATE
            ?endDate=2024-04-01 | INVALID_DATE
            ?startDate=2024-02-30&endDate=2024-03-01 | INVALID_DATE
            ?startDate=2024-4-01&endDate=2024-04-02 | INVALID_DATE
            ?startDate=2024-04-02&endDate=2024-04-01 | INVALID_DATE_RANGE
            ?startDate=2024-01-01&endDate=2025-01-01 | INVALID_DATE_RANGE
            ?startDate=2024-04-01&endDate=2024-04-02&timeZone=Bad/Zone | INVALID_TIME_ZONE
            ?startDate=2024-04-01&endDate=2024-04-02&timeZone= | INVALID_TIME_ZONE
            ?startDate=2024-04-01&startDate=2024-04-02&endDate=2024-04-02 | INVALID_REQUEST
            ?startDate=2024-04-01&endDate=2024-04-02&timeZone=UTC&timeZone=Asia/Seoul | INVALID_REQUEST
            ?startDate=2024-04-01&endDate=2024-04-02&extra=private-example | INVALID_REQUEST
            ?startDate=2011-12-30&endDate=2011-12-30&timeZone=Pacific/Apia | NONEXISTENT_LOCAL_DATE
            ?startDate=1900-01-01&endDate=1900-01-02&timeZone=Asia/Seoul | OUTSIDE_EPHEMERIS_COVERAGE
            ?startDate=2050-12-31&endDate=2050-12-31&timeZone=America/New_York | OUTSIDE_EPHEMERIS_COVERAGE
            ?startDate=2051-01-01&endDate=2051-01-01 | OUTSIDE_EPHEMERIS_COVERAGE
            """)
    void rejectsInvalidRangesAndParameters(String query, String code) {
        var response = get(query);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(response.getBody().path("code").asText()).isEqualTo(code);
        assertThat(response.getBody().toString()).doesNotContain("private-example", "Bad/Zone");
    }

    private ResponseEntity<JsonNode> get(String query) {
        return http.getForEntity(PATH + query, JsonNode.class);
    }

    private static JsonNode ok(ResponseEntity<JsonNode> response) {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(response.getBody()).isNotNull();
        return response.getBody();
    }

    private static void assertWindow(JsonNode window, String from, String to) {
        assertThat(window.path("fromInclusive").asText()).isEqualTo(from);
        assertThat(window.path("toExclusive").asText()).isEqualTo(to);
    }
}

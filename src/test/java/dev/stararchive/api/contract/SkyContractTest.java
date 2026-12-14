package dev.stararchive.api.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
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
class SkyContractTest {
    @Autowired
    private TestRestTemplate http;

    @Test
    void returnsPositionsInStableOrderWithFrameAndProvenance() {
        var response = sky("at=2024-03-21T12:00:00Z");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        JsonNode body = response.getBody();
        assertThat(body.path("at").asText()).isEqualTo("2024-03-21T12:00:00Z");
        var coverage = body.path("coverage");
        assertThat(coverage.path("coordinateFrame").asText()).isEqualTo("GEOCENTRIC_TRUE_ECLIPTIC_OF_DATE");
        assertThat(coverage.path("timeConvention").asText()).isEqualTo("UTC_AS_UT_APPROXIMATION");
        assertThat(coverage.path("engine").asText()).isEqualTo("Astronomy Engine");
        assertThat(coverage.path("engineVersion").asText()).isEqualTo("2.1.19");
        assertThat(coverage.path("fromInclusive").asText()).isEqualTo("1900-01-01T00:00:00Z");
        assertThat(coverage.path("toExclusive").asText()).isEqualTo("2051-01-01T00:00:00Z");
        assertThat(StreamSupport.stream(coverage.path("bodies").spliterator(), false)
                .map(JsonNode::asText).toList())
                .containsExactly("SUN", "MOON", "MERCURY");

        var positions = body.path("positions");
        assertThat(StreamSupport.stream(positions.spliterator(), false)
                .map(position -> position.path("body").asText()).toList())
                .containsExactly("SUN", "MOON", "MERCURY");
        for (var position : positions) {
            assertThat(position.path("at")).isEqualTo(body.path("at"));
            assertThat(position.path("provenance").asText()).isEqualTo("COMPUTED");
            assertThat(position.path("longitudeDeg").isNumber()).isTrue();
            assertThat(position.path("longitudeDeg").asDouble()).isGreaterThanOrEqualTo(0).isLessThan(360);
            assertThat(position.path("latitudeDeg").isNumber()).isTrue();
            assertThat(position.path("latitudeDeg").asDouble()).isBetween(-90.0, 90.0);
        }
        assertThat(positions.get(0).path("longitudeDeg").asDouble()).isCloseTo(1.3610261, within(1.0 / 60));
    }

    @Test
    void normalizesOffsetsAndReturnsOnlyRequestedBodies() {
        var offset = sky("at=2024-03-21T21:00:00.123%2B09:00&bodies=MERCURY&bodies=SUN");
        var utc = sky("at=2024-03-21T12:00:00.123Z&bodies=SUN&bodies=MERCURY");

        assertThat(offset.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(utc.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(offset.getBody()).isEqualTo(utc.getBody());
        assertThat(offset.getBody().path("at").asText()).isEqualTo("2024-03-21T12:00:00.123Z");
        var positions = offset.getBody().path("positions");
        assertThat(positions).hasSize(2);
        assertThat(positions.get(0).path("body").asText()).isEqualTo("SUN");
        assertThat(positions.get(1).path("body").asText()).isEqualTo("MERCURY");
    }

    @Test
    void venusAndMarsAreReturnedOnlyWhenSelected() {
        var response = sky("at=2024-03-21T12:00:00Z&bodies=MARS&bodies=VENUS&bodies=MOON");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        var expanded = response.getBody();
        var legacy = sky("at=2024-03-21T12:00:00Z").getBody();
        assertThat(expanded.path("positions")).extracting(position -> position.path("body").asText())
                .containsExactly("MOON", "VENUS", "MARS");
        assertThat(expanded.path("coverage").path("bodies")).extracting(JsonNode::asText)
                .containsExactly("SUN", "MOON", "MERCURY", "VENUS", "MARS");
        assertThat(expanded.path("positions").get(0)).isEqualTo(legacy.path("positions").get(1));
        assertThat(sky("at=2024-03-21T12:00:00Z&bodies=MOON").getBody().path("coverage"))
                .isEqualTo(legacy.path("coverage"));
    }

    @ParameterizedTest
    @CsvSource({
            "1900-01-01T09:00:00%2B09:00,1900-01-01T00:00:00Z",
            "2050-12-31T23:59:59.999Z,2050-12-31T23:59:59.999Z"
    })
    void acceptsFirstAndLastSupportedInstants(String timestamp, String expectedUtc) {
        var response = sky("at=" + timestamp + "&bodies=MOON");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().path("at").asText()).isEqualTo(expectedUtc);
        assertThat(response.getBody().path("positions")).hasSize(1);
        assertThat(response.getBody().path("positions").get(0).path("body").asText()).isEqualTo("MOON");
    }

    @ParameterizedTest
    @CsvSource(value = {
            "'', INVALID_TIMESTAMP",
            "at=, INVALID_TIMESTAMP",
            "at=2024-03-21T12:00:00, INVALID_TIMESTAMP",
            "at=2024-02-30T12:00:00Z, INVALID_TIMESTAMP",
            "at=2024-03-21T12:00:00.0001Z, INVALID_TIMESTAMP",
            "at=2024-03-21T12:00:00Z&at=2024-03-21T12:00:00Z, INVALID_TIMESTAMP",
            "at=1899-12-31T23:59:59.999Z, TIMESTAMP_OUT_OF_RANGE",
            "at=2051-01-01T09:00:00%2B09:00, TIMESTAMP_OUT_OF_RANGE",
            "at=2024-03-21T12:00:00Z&bodies=JUPITER, UNSUPPORTED_BODY",
            "at=2024-03-21T12:00:00Z&bodies=, UNSUPPORTED_BODY",
            "at=2024-03-21T12:00:00Z&bodies=SUN&bodies=SUN, DUPLICATE_BODY"
    })
    void rejectsInvalidRequestsWithoutEchoingInput(String query, String expectedCode) {
        var response = sky(query);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(response.getBody().path("status").asInt()).isEqualTo(400);
        assertThat(response.getBody().path("code").asText()).isEqualTo(expectedCode);
        assertThat(response.getBody().path("instance").asText()).isEqualTo("/api/v1/sky");
    }

    private ResponseEntity<JsonNode> sky(String query) {
        return http.getForEntity(URI.create(http.getRootUri() + "/api/v1/sky?" + query), JsonNode.class);
    }
}

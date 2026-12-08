package dev.stararchive.api.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("harness")
class TarotDrawContractTest {
    private static final String PATH = "/api/v1/draw-sessions";

    @Autowired
    private TestRestTemplate http;

    @Test
    void hidesCardsUntilChoiceAndKeepsTheFirstResultAcrossRetries() {
        var created = http.postForEntity(PATH, null, JsonNode.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(created.getHeaders().getCacheControl()).isEqualTo("no-store");
        var opened = created.getBody();
        String sessionPath = PATH + "/" + UUID.fromString(opened.path("sessionId").asText());
        assertThat(created.getHeaders().getLocation().getPath()).isEqualTo(sessionPath);
        assertThat(opened.path("deckVersion").asText()).isEqualTo("star-archive-1");
        assertThat(opened.path("state").asText()).isEqualTo("OPEN");
        assertThat(opened.path("positionCount").asInt()).isEqualTo(78);
        assertThat(Instant.parse(opened.path("expiresAt").asText())).isAfter(Instant.now());
        assertThat(opened.path("selection").isNull()).isTrue();
        assertThat(opened.has("layout")).isFalse();
        assertThat(http.getForObject(sessionPath, JsonNode.class)).isEqualTo(opened);

        var chosen = put(sessionPath, "{\"position\":78}");
        assertThat(chosen.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(chosen.getHeaders().getCacheControl()).isEqualTo("no-store");
        var view = chosen.getBody();
        var selection = view.path("selection");
        assertThat(view.path("state").asText()).isEqualTo("SELECTED");
        assertThat(view.path("expiresAt")).isEqualTo(opened.path("expiresAt"));
        assertThat(selection.path("position").asInt()).isEqualTo(78);
        assertThat(selection.path("cardId").asText()).matches("[A-Z]{2}[A-Z0-9]{2}");
        assertThat(selection.path("orientation").asText()).isIn("UPRIGHT", "REVERSED");
        assertThat(view.has("layout")).isFalse();
        assertThat(put(sessionPath, "{\"position\":78}").getBody()).isEqualTo(view);
        assertThat(http.getForObject(sessionPath, JsonNode.class)).isEqualTo(view);

        var conflict = put(sessionPath, "{\"position\":1}");
        assertProblem(conflict, HttpStatus.CONFLICT, "DRAW_ALREADY_SELECTED");
        assertThat(http.getForObject(sessionPath, JsonNode.class)).isEqualTo(view);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"position\":0}", "{\"position\":79}", "{\"position\":1.0}",
            "{\"position\":\"1\"}", "{\"position\":1,\"position\":2}", "{\"position\":1,\"other\":true}", "{"})
    void rejectsInvalidPositionWithoutConfirmingTheSession(String body) {
        var sessionPath = PATH + "/" + http.postForObject(PATH, null, JsonNode.class).path("sessionId").asText();
        assertProblem(put(sessionPath, body), HttpStatus.BAD_REQUEST, "INVALID_DRAW_POSITION");
        assertThat(http.getForObject(sessionPath, JsonNode.class).path("state").asText()).isEqualTo("OPEN");
    }

    @Test
    void treatsUnknownSessionAsMissing() {
        var path = PATH + "/" + UUID.randomUUID();
        assertProblem(http.getForEntity(path, JsonNode.class), HttpStatus.NOT_FOUND, "DRAW_SESSION_NOT_FOUND");
        assertProblem(put(path, "{\"position\":1}"), HttpStatus.NOT_FOUND, "DRAW_SESSION_NOT_FOUND");
    }

    private ResponseEntity<JsonNode> put(String sessionPath, String json) {
        var headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return http.exchange(sessionPath + "/selection", HttpMethod.PUT, new HttpEntity<>(json, headers), JsonNode.class);
    }

    private static void assertProblem(ResponseEntity<JsonNode> response, HttpStatus status, String code) {
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(response.getBody().path("code").asText()).isEqualTo(code);
    }
}

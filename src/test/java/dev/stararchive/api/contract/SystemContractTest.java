package dev.stararchive.api.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("harness")
class SystemContractTest {
    @Autowired
    private TestRestTemplate http;

    @Test
    void localProcessStartsWithoutDatabaseOrAiCredentials() {
        var health = http.getForEntity("/actuator/health", JsonNode.class);
        assertThat(health.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(health.getBody().path("status").asText()).isEqualTo("UP");
        assertThat(health.getBody().has("components")).isFalse();

        var status = http.getForEntity("/api/v1/system/status", JsonNode.class);
        assertThat(status.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(status.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(status.getBody().path("stage").asText()).isEqualTo("SKY_PILOT");
        assertThat(status.getBody().path("capabilities"))
                .isEqualTo(new ObjectMapper().valueToTree(Map.of(
                        "astronomy", "PILOT_AVAILABLE",
                        "knowledge", "NOT_LOADED",
                        "reading", "AWAITING_PUBLISHED_KNOWLEDGE",
                        "externalGenerativeAi", "DISABLED")));
    }

    @Test
    void standaloneReportsThatNoKnowledgeReleaseIsPublished() {
        var response = http.getForEntity("/api/v1/knowledge/release", JsonNode.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(response.getBody().path("code").asText()).isEqualTo("NO_PUBLISHED_KNOWLEDGE");
    }

    @Test
    void fortuneReadingRequiresPublishedKnowledgeAfterSelection() {
        String path = "/api/v1/fortune-draw-sessions";
        var open = http.postForEntity(path, Map.of("fortuneType", "DAILY"), JsonNode.class);
        assertThat(open.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String id = open.getBody().path("sessionId").asText();
        var selection = http.exchange(path + "/" + id + "/selection", HttpMethod.PUT,
                new HttpEntity<>(Map.of("positions", List.of(5))), JsonNode.class);
        assertThat(selection.getStatusCode()).isEqualTo(HttpStatus.OK);
        var response = http.postForEntity("/api/v1/fortune-readings", Map.of("requestId", UUID.randomUUID(),
                "drawSessionId", id, "natal", Map.of("sunSign", "VIRGO"), "at", "2024-04-08T18:21:00Z"), JsonNode.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(response.getBody().path("code").asText()).isEqualTo("NO_PUBLISHED_KNOWLEDGE");
    }

    @Test
    void unconfiguredOriginsAreNotGrantedBrowserAccess() {
        var headers = new org.springframework.http.HttpHeaders();
        headers.setOrigin("https://untrusted.example");
        var response = http.exchange("/api/v1/system/status",
                org.springframework.http.HttpMethod.GET,
                new org.springframework.http.HttpEntity<>(headers), String.class);
        assertThat(response.getHeaders().getAccessControlAllowOrigin()).isNull();
    }
}

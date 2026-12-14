package dev.stararchive.api.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.SQLException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("mysql")
@Testcontainers
class MySqlEnvironmentIT {
    private static final String FIXTURE_VERSION = "synthetic-reviewed-1";
    private static final String KNOWLEDGE_PATH = "/api/v1/knowledge/release";

    @TempDir
    static Path releaseDirectory;

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse(
            System.getProperty("test.mysql.image", "mysql:8.4.13.1@sha256:dda33f32f0a2dce4cdbf3ffc3ea4db2a99d8f3fa4f22ad41986995f5b9fa46e5"))
            .asCompatibleSubstituteFor("mysql"))
            .withDatabaseName("astral_harness")
            .withUsername("harness")
            .withPassword("disposable-test-password")
            .withCommand("--character-set-server=utf8mb4", "--collation-server=utf8mb4_0900_ai_ci",
                    "--default-time-zone=+00:00");

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", () -> {
            var url = MYSQL.getJdbcUrl();
            return url + (url.contains("?") ? "&" : "?")
                    + "connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&characterEncoding=UTF-8";
        });
        properties.add("stararchive.knowledge.active-version", () -> FIXTURE_VERSION);
        properties.add("stararchive.knowledge.release-directory", () -> releaseDirectory.toString());
        properties.add("spring.datasource.username", MYSQL::getUsername);
        properties.add("spring.datasource.password", MYSQL::getPassword);
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private Flyway flyway;

    @Autowired
    private TestRestTemplate http;

    @Test
    void migrationIsValidEmptyAndNonDestructive() {
        flyway.validate();
        assertThat(flyway.info().current().getVersion().toString()).isEqualTo("4");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM tarot_draw_session", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM tarot_three_card_draw_session", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM tarot_fortune_draw_session", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM knowledge_release", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT @@session.time_zone", String.class)).isEqualTo("+00:00");
        assertThat(jdbc.queryForObject("SELECT @@character_set_database", String.class)).isEqualTo("utf8mb4");
    }

    @Test
    void databaseKeepsKoreanAndRejectsInvalidPublicationState() {
        var id = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO knowledge_release(id, version, title) VALUES (?, ?, ?)",
                id, "synthetic-contract-only", "검토 전 테스트 🌙");
        try {
            assertThat(jdbc.queryForObject("SELECT title FROM knowledge_release WHERE id = ?",
                    String.class, id)).isEqualTo("검토 전 테스트 🌙");
            assertThatThrownBy(() -> jdbc.update(
                    "UPDATE knowledge_release SET state = 'PUBLISHED' WHERE id = ?", id))
                    .isInstanceOf(DataAccessException.class)
                    .rootCause().isInstanceOf(SQLException.class)
                    .hasMessageContaining("ck_published_release_hash")
                    .satisfies(error -> assertThat(((SQLException) error).getErrorCode()).isEqualTo(3819));
            assertThatThrownBy(() -> jdbc.update(
                    "UPDATE knowledge_release SET state = 'UNKNOWN' WHERE id = ?", id))
                    .isInstanceOf(DataAccessException.class)
                    .rootCause().isInstanceOf(SQLException.class)
                    .hasMessageContaining("ck_knowledge_release_state")
                    .satisfies(error -> assertThat(((SQLException) error).getErrorCode()).isEqualTo(3819));
        } finally {
            jdbc.update("DELETE FROM knowledge_release WHERE id = ?", id);
        }
    }

    @Test
    void servesOnlyTheSelectedReviewedReleaseWithMatchingBytes() throws Exception {
        byte[] bytes;
        try (var fixture = getClass().getResourceAsStream("/knowledge/synthetic-reviewed.json")) {
            bytes = fixture.readAllBytes();
        }
        Path artifact = Files.write(releaseDirectory.resolve(FIXTURE_VERSION + ".json"), bytes);
        String checksum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO knowledge_release (id, version, title, state, content_sha256)
                VALUES (?, ?, 'Synthetic knowledge fixture', 'DRAFT', ?)
                """, id, FIXTURE_VERSION, checksum);
        try {
            assertThat(http.getForEntity(KNOWLEDGE_PATH, JsonNode.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            jdbc.update("UPDATE knowledge_release SET state = 'REVIEWED' WHERE id = ?", id);
            assertThat(http.getForEntity(KNOWLEDGE_PATH, JsonNode.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

            Files.writeString(releaseDirectory.resolve(FIXTURE_VERSION + ".display-labels.json"), """
                    {"schemaVersion":1,"releaseSha256":"%s","labels":[
                        {"cardId":"MA00","orientation":"UPRIGHT","tag":"fixture","label":"Fixture only label"},
                        {"cardId":"MA00","orientation":"REVERSED","tag":"fixture","label":"Fixture only label"}
                    ]}
                    """.formatted(checksum));
            jdbc.update("UPDATE knowledge_release SET state = 'PUBLISHED' WHERE id = ?", id);
            var response = http.getForEntity(KNOWLEDGE_PATH, JsonNode.class);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
            assertThat(response.getBody().path("version").asText()).isEqualTo(FIXTURE_VERSION);
            assertThat(response.getBody().path("contentSha256").asText()).isEqualTo(checksum);
            assertThat(response.getBody().path("content").path("tarot")).hasSize(2);
            assertThat(response.getBody().has("review")).isFalse();
            assertThat(response.getBody().has("cardDisplayLabels")).isFalse();
            assertThat(response.getBody().toString()).doesNotContain("Fixture only label");
            assertThat(knowledgeStatus()).isEqualTo("PUBLISHED_AVAILABLE");
            verifyReadingUsesThePublishedArtifact();
            verifySpreadUsesThePublishedArtifact();
            verifyFortuneUsesThePublishedArtifact();

            Files.writeString(artifact, "{}");
            var unavailable = http.getForEntity(KNOWLEDGE_PATH, JsonNode.class);
            assertThat(unavailable.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
            assertThat(unavailable.getBody().path("code").asText()).isEqualTo("KNOWLEDGE_UNAVAILABLE");
            assertThat(knowledgeStatus()).isEqualTo("UNAVAILABLE");

            jdbc.update("UPDATE knowledge_release SET state = 'RETIRED' WHERE id = ?", id);
            assertThat(http.getForEntity(KNOWLEDGE_PATH, JsonNode.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(knowledgeStatus()).isEqualTo("NOT_LOADED");
        } finally {
            jdbc.update("DELETE FROM knowledge_release WHERE id = ?", id);
            Files.deleteIfExists(artifact);
            Files.deleteIfExists(releaseDirectory.resolve(FIXTURE_VERSION + ".display-labels.json"));
        }
    }

    @Test
    void onlyOneConcurrentSelectionWinsAndMatchesTheStoredLayout() throws Exception {
        String id = http.postForObject("/api/v1/draw-sessions", null, JsonNode.class).path("sessionId").asText();
        String path = "/api/v1/draw-sessions/" + id;
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> chooseWhenReady(path, Map.of("position", 1), ready, start));
            var second = pool.submit(() -> chooseWhenReady(path, Map.of("position", 78), ready, start));
            boolean bothReady = ready.await(5, TimeUnit.SECONDS);
            start.countDown();
            assertThat(bothReady).isTrue();
            var a = first.get(10, TimeUnit.SECONDS);
            var b = second.get(10, TimeUnit.SECONDS);
            assertThat(java.util.List.of(a.getStatusCode(), b.getStatusCode()))
                    .containsExactlyInAnyOrder(HttpStatus.OK, HttpStatus.CONFLICT);
            var winner = a.getStatusCode().equals(HttpStatus.OK) ? a.getBody() : b.getBody();
            var selection = winner.path("selection");
            int position = selection.path("position").asInt();
            assertThat(jdbc.queryForObject("SELECT selected_position FROM tarot_draw_session WHERE id = ?",
                    Integer.class, id)).isEqualTo(position);
            String prefix = "$[" + (position - 1) + "].";
            var layout = jdbc.queryForMap("""
                    SELECT JSON_UNQUOTE(JSON_EXTRACT(deck_layout, ?)) AS card_id,
                           JSON_UNQUOTE(JSON_EXTRACT(deck_layout, ?)) AS card_orientation
                    FROM tarot_draw_session WHERE id = ?
                    """, prefix + "cardId", prefix + "orientation", id);
            assertThat(selection.path("cardId").asText()).isEqualTo(layout.get("card_id"));
            assertThat(selection.path("orientation").asText()).isEqualTo(layout.get("card_orientation"));
            assertThat(http.getForObject(path, JsonNode.class)).isEqualTo(winner);
            assertThat(choose(path, position).getBody()).isEqualTo(winner);
        } finally {
            jdbc.update("DELETE FROM tarot_draw_session WHERE id = ?", id);
        }
    }

    @Test
    void expiredMysqlSessionCannotBeReadOrSelectedAndIsRemovedOnCreation() {
        String id = http.postForObject("/api/v1/draw-sessions", null, JsonNode.class).path("sessionId").asText();
        String path = "/api/v1/draw-sessions/" + id;
        try {
            jdbc.update("UPDATE tarot_draw_session SET expires_at = UTC_TIMESTAMP(3) - INTERVAL 1 SECOND WHERE id = ?", id);
            assertThat(http.getForEntity(path, JsonNode.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(choose(path, 1).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            String next = http.postForObject("/api/v1/draw-sessions", null, JsonNode.class).path("sessionId").asText();
            try {
                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM tarot_draw_session WHERE id = ?",
                        Integer.class, id)).isZero();
            } finally {
                jdbc.update("DELETE FROM tarot_draw_session WHERE id = ?", next);
            }
        } finally {
            jdbc.update("DELETE FROM tarot_draw_session WHERE id = ?", id);
        }
    }

    @Test
    void threeCardSelectionPersistsTheWholeWinningOrderAndExpires() throws Exception {
        String base = "/api/v1/three-card-draw-sessions";
        String id = http.postForObject(base, null, JsonNode.class).path("sessionId").asText();
        String path = base + "/" + id;
        var firstPick = List.of(17, 42, 5);
        var secondPick = List.of(5, 42, 17);
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> chooseWhenReady(path, Map.of("positions", firstPick), ready, start));
            var second = pool.submit(() -> chooseWhenReady(path, Map.of("positions", secondPick), ready, start));
            boolean bothReady = ready.await(5, TimeUnit.SECONDS);
            start.countDown();
            assertThat(bothReady).isTrue();
            var a = first.get(10, TimeUnit.SECONDS);
            var b = second.get(10, TimeUnit.SECONDS);
            assertThat(List.of(a.getStatusCode(), b.getStatusCode()))
                    .containsExactlyInAnyOrder(HttpStatus.OK, HttpStatus.CONFLICT);

            boolean firstWon = a.getStatusCode().equals(HttpStatus.OK);
            var positions = firstWon ? firstPick : secondPick;
            var winner = firstWon ? a.getBody() : b.getBody();
            String stored = jdbc.queryForObject(
                    "SELECT selected_positions FROM tarot_three_card_draw_session WHERE id = ?", String.class, id);
            var mapper = JsonMapper.builder().build();
            assertThat(mapper.readTree(stored)).isEqualTo(mapper.valueToTree(positions));
            assertThat(winner.path("selections")).extracting(item -> item.path("card").path("position").asInt())
                    .containsExactlyElementsOf(positions);
            assertThat(winner.path("selections")).extracting(item -> item.path("card").path("cardId").asText())
                    .doesNotHaveDuplicates();
            assertThat(http.getForObject(path, JsonNode.class)).isEqualTo(winner);
            assertThat(choose(path, Map.of("positions", positions)).getBody()).isEqualTo(winner);

            jdbc.update("UPDATE tarot_three_card_draw_session SET expires_at = UTC_TIMESTAMP(3) - INTERVAL 1 SECOND WHERE id = ?", id);
            assertThat(http.getForEntity(path, JsonNode.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(choose(path, Map.of("positions", positions)).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        } finally {
            jdbc.update("DELETE FROM tarot_three_card_draw_session WHERE id = ?", id);
        }
    }

    private ResponseEntity<JsonNode> chooseWhenReady(String path, Map<String, ?> payload, CountDownLatch ready,
                                                      CountDownLatch start) throws InterruptedException {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Concurrent draw request did not start.");
        }
        return choose(path, payload);
    }

    private ResponseEntity<JsonNode> choose(String path, int position) {
        return choose(path, Map.of("position", position));
    }

    private ResponseEntity<JsonNode> choose(String path, Map<String, ?> payload) {
        return http.exchange(path + "/selection", HttpMethod.PUT, new HttpEntity<>(payload), JsonNode.class);
    }

    private void verifyReadingUsesThePublishedArtifact() {
        String id = http.postForObject("/api/v1/draw-sessions", null, JsonNode.class).path("sessionId").asText();
        try {
            String cardLocation = jdbc.queryForObject("""
                    SELECT JSON_UNQUOTE(JSON_SEARCH(deck_layout, 'one', 'MA00', NULL, '$[*].cardId'))
                    FROM tarot_draw_session WHERE id = ?
                    """, String.class, id);
            int position = Integer.parseInt(cardLocation.substring(2, cardLocation.indexOf(']'))) + 1;
            assertThat(choose("/api/v1/draw-sessions/" + id, position).getStatusCode()).isEqualTo(HttpStatus.OK);

            String requestId = UUID.randomUUID().toString();
            var request = Map.of(
                    "requestId", requestId, "drawSessionId", id, "at", "2024-04-08T18:00:00Z",
                    "birth", Map.of("birthDate", "2024-03-21", "birthTime", "21:00", "timeZone", "Asia/Seoul"));
            var reading = http.postForEntity("/api/v1/readings", request, JsonNode.class);
            assertThat(reading.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(reading.getBody().path("versions").path("knowledge").asText()).isEqualTo(FIXTURE_VERSION);
            assertThat(reading.getBody().path("evidence").get(0).path("id").asText()).startsWith("TAROT:MA00:");
            assertThat(reading.getBody().path("evidence").get(1).path("id").asText()).isEqualTo("ASTROLOGY:fixture-rule");
            assertThat(http.getForObject("/api/v1/readings/" + requestId, JsonNode.class)).isEqualTo(reading.getBody());
        } finally {
            jdbc.update("DELETE FROM tarot_draw_session WHERE id = ?", id);
        }
    }

    private void verifySpreadUsesThePublishedArtifact() {
        String base = "/api/v1/three-card-draw-sessions";
        String id = http.postForObject(base, null, JsonNode.class).path("sessionId").asText();
        try {
            String cardLocation = jdbc.queryForObject("""
                    SELECT JSON_UNQUOTE(JSON_SEARCH(deck_layout, 'one', 'MA00', NULL, '$[*].cardId'))
                    FROM tarot_three_card_draw_session WHERE id = ?
                    """, String.class, id);
            int position = Integer.parseInt(cardLocation.substring(2, cardLocation.indexOf(']'))) + 1;
            var positions = List.of(position, position % 78 + 1, (position + 1) % 78 + 1);
            assertThat(choose(base + "/" + id, Map.of("positions", positions)).getStatusCode()).isEqualTo(HttpStatus.OK);
            String readingId = UUID.randomUUID().toString();
            var request = Map.of("requestId", readingId, "drawSessionId", id, "at", "2024-04-08T18:00:00Z",
                    "birth", Map.of("birthDate", "2024-03-21", "birthTime", "21:00", "timeZone", "Asia/Seoul"));
            var response = http.postForEntity("/api/v1/three-card-readings", request, JsonNode.class);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            var reading = response.getBody();
            assertThat(reading.path("versions").path("knowledge").asText()).isEqualTo(FIXTURE_VERSION);
            var cards = reading.path("cards");
            assertThat(cards).hasSize(3);
            assertThat(cards.get(0).path("interpretation").path("id").asText()).startsWith("TAROT:MA00:");
            for (int index = 1; index < cards.size(); index++) {
                assertThat(cards.get(index).hasNonNull("interpretation")).isFalse();
                assertThat(cards.get(index).path("limitations")).extracting(JsonNode::asText)
                        .containsExactly("CARD_NOT_IN_RELEASE");
            }
            assertThat(reading.path("astrology").get(0).path("id").asText()).isEqualTo("ASTROLOGY:fixture-rule");
            assertThat(http.getForObject("/api/v1/three-card-readings/" + readingId, JsonNode.class)).isEqualTo(reading);
        } finally {
            jdbc.update("DELETE FROM tarot_three_card_draw_session WHERE id = ?", id);
        }
    }

    private void verifyFortuneUsesThePublishedArtifact() {
        String base = "/api/v1/fortune-draw-sessions";
        String id = http.postForObject(base, Map.of("fortuneType", "NEW_YEAR_2027"), JsonNode.class)
                .path("sessionId").asText();
        try {
            assertThat(jdbc.queryForObject("SELECT fortune_type FROM tarot_fortune_draw_session WHERE id = ?",
                    String.class, id)).isEqualTo("NEW_YEAR_2027");
            assertThatThrownBy(() -> jdbc.update(
                    "UPDATE tarot_fortune_draw_session SET selected_positions = '[1]' WHERE id = ?", id))
                    .isInstanceOf(DataAccessException.class).hasMessageContaining("ck_tarot_fortune_positions");
            String cardLocation = jdbc.queryForObject("""
                    SELECT JSON_UNQUOTE(JSON_SEARCH(deck_layout, 'one', 'MA00', NULL, '$[*].cardId'))
                    FROM tarot_fortune_draw_session WHERE id = ?
                    """, String.class, id);
            int position = Integer.parseInt(cardLocation.substring(2, cardLocation.indexOf(']'))) + 1;
            var positions = List.of(position, position % 78 + 1, (position + 1) % 78 + 1);
            var selection = choose(base + "/" + id, Map.of("positions", positions));
            assertThat(selection.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(http.getForObject(base + "/" + id, JsonNode.class)).isEqualTo(selection.getBody());
            var stored = jdbc.queryForObject("SELECT selected_positions FROM tarot_fortune_draw_session WHERE id = ?",
                    String.class, id);
            assertThat(stored.replace(" ", "")).isEqualTo(positions.toString().replace(" ", ""));
            assertThat(choose(base + "/" + id, Map.of("positions", positions.reversed())).getStatusCode())
                    .isEqualTo(HttpStatus.CONFLICT);
            String readingId = UUID.randomUUID().toString();
            var request = Map.of("requestId", readingId, "drawSessionId", id, "natal", Map.of("sunSign", "VIRGO"));
            var response = http.postForEntity("/api/v1/fortune-readings", request, JsonNode.class);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            var reading = response.getBody();
            assertThat(reading.path("versions").path("knowledge").asText()).isEqualTo(FIXTURE_VERSION);
            assertThat(reading.path("cards").get(0).path("evidenceIds").get(0).asText()).startsWith("TAROT:MA00:");
            assertThat(reading.path("cards").get(0).path("roleMeaning").asText()).contains("Fixture only label");
            assertThat(reading.path("cards")).extracting(card -> card.path("interpretationPolicy").asText())
                    .containsExactly("GENERAL", "CARD_NOT_IN_RELEASE", "CARD_NOT_IN_RELEASE");
            assertThat(reading.path("synthesis").path("text").asText()).contains("발행 지식에 없어요.");
            assertThat(reading.path("limitations")).extracting(JsonNode::asText).contains("CARD_NOT_IN_RELEASE");
            assertThat(reading.path("celestial").hasNonNull("dailyMoon")).isFalse();
            assertThat(http.getForObject("/api/v1/fortune-readings/" + readingId, JsonNode.class)).isEqualTo(reading);
        } finally {
            jdbc.update("DELETE FROM tarot_fortune_draw_session WHERE id = ?", id);
        }
    }

    private String knowledgeStatus() {
        return http.getForObject("/api/v1/system/status", JsonNode.class).path("capabilities").path("knowledge").asText();
    }
}

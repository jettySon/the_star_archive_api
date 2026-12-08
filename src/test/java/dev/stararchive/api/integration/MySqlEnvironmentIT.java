package dev.stararchive.api.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("mysql")
@Testcontainers
class MySqlEnvironmentIT {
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
        properties.add("spring.datasource.username", MYSQL::getUsername);
        properties.add("spring.datasource.password", MYSQL::getPassword);
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private Flyway flyway;

    @Test
    void migrationIsValidEmptyAndNonDestructive() {
        flyway.validate();
        assertThat(flyway.info().current().getVersion().toString()).isEqualTo("1");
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
}

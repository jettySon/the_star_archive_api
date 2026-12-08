package dev.stararchive.api.adapter.knowledge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.json.JsonMapper;
import dev.stararchive.api.application.port.KnowledgeReleasePort.PublishedRelease;
import dev.stararchive.api.application.port.KnowledgeReleasePort.ReleaseUnavailable;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ReviewedKnowledgeArtifactTest {
    private static final String VERSION = "synthetic-reviewed-1";
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    @TempDir
    private Path directory;

    @Test
    void readsReviewedContentAndCitations() throws Exception {
        var release = read(fixture());
        assertThat(release.version()).isEqualTo(VERSION);
        assertThat(release.contentSha256()).matches("[0-9a-f]{64}");
        assertThat(release.content().tarot()).hasSize(2);
        assertThat(release.content().astrology()).hasSize(1);
        assertThat(release.content().tarot().getFirst().citations().getFirst().sourceId()).isEqualTo("fixture");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "fixture-reviewer| FIXTURE-AUTHOR |independent review",
            "VERIFIED|PENDING|independent review",
            "PASSED|PENDING|independent review",
            "APPROVED|PENDING|independent review",
            "synthetic-reviewed-1|another-version|version mismatch",
            "Fixture A||inconsistent content",
            "MA00|unknown-card|inconsistent content",
            "REVERSED|UPRIGHT|inconsistent content",
            "SPECIFIC|GENERAL_FALLBACK|inconsistent content"
    })
    void rejectsUnverifiedOrInconsistentArtifactsEvenWithAValidHash(String from, String to, String message)
            throws Exception {
        String original = fixture();
        assertThat(original).contains(from);
        assertThatThrownBy(() -> read(original.replace(from, to == null ? "" : to)))
                .isInstanceOf(ReleaseUnavailable.class).hasMessageContaining(message);
    }

    @Test
    void rejectsDuplicateJsonFieldsAndTrailingValues() throws Exception {
        String original = fixture();
        var edits = new String[] {
                original.replace("\"schemaVersion\": 1,", "\"schemaVersion\": 2, \"schemaVersion\": 1,"),
                original + "{}"
        };
        for (String edited : edits) {
            assertThatThrownBy(() -> read(edited)).isInstanceOf(ReleaseUnavailable.class)
                    .hasMessageContaining("cannot be read");
        }
    }

    private ReviewedKnowledgeArtifact reader() {
        return new ReviewedKnowledgeArtifact(directory, MAPPER);
    }

    private PublishedRelease read(String data) throws Exception {
        var path = Files.writeString(directory.resolve(VERSION + ".json"), data);
        var sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path)));
        return reader().read(VERSION, sha);
    }

    private String fixture() throws Exception {
        try (var stream = getClass().getResourceAsStream("/knowledge/synthetic-reviewed.json")) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}

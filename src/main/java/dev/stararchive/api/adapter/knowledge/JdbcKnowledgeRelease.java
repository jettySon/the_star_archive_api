package dev.stararchive.api.adapter.knowledge;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.stararchive.api.application.port.KnowledgeReleasePort;
import java.nio.file.Path;
import java.util.Optional;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

public final class JdbcKnowledgeRelease implements KnowledgeReleasePort {
    private final JdbcClient jdbc;
    private final ReviewedKnowledgeArtifact artifacts;
    private final String activeVersion;

    public JdbcKnowledgeRelease(JdbcClient jdbc, ObjectMapper mapper, String activeVersion, Path releaseDirectory) {
        this.jdbc = jdbc;
        this.artifacts = new ReviewedKnowledgeArtifact(releaseDirectory, mapper);
        this.activeVersion = activeVersion;
        if (!activeVersion.isEmpty() && !ReviewedKnowledgeArtifact.validVersion(activeVersion)) {
            throw new IllegalArgumentException("Invalid configured knowledge release version.");
        }
    }

    @Override
    public Optional<PublishedRelease> publishedRelease() {
        if (activeVersion.isEmpty()) {
            return Optional.empty();
        }

        try {
            return jdbc.sql("""
                    SELECT content_sha256
                    FROM knowledge_release
                    WHERE version = :version AND state = 'PUBLISHED'
                    """)
                    .param("version", activeVersion)
                    .query(String.class)
                    .optional()
                    .map(checksum -> artifacts.read(activeVersion, checksum));
        } catch (DataAccessException exception) {
            throw new ReleaseUnavailable("Knowledge release registry is unavailable.", exception);
        }
    }
}

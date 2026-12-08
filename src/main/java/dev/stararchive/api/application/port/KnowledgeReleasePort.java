package dev.stararchive.api.application.port;

import dev.stararchive.api.domain.KnowledgeContent;
import java.util.Optional;

/** Read access to the explicitly selected release after its publication gates have passed. */
public interface KnowledgeReleasePort {
    Optional<PublishedRelease> publishedRelease();

    record PublishedRelease(String version, String contentSha256, KnowledgeContent content) {}

    final class ReleaseUnavailable extends RuntimeException {
        public ReleaseUnavailable(String detail) {
            super(detail);
        }

        public ReleaseUnavailable(String detail, Throwable cause) {
            super(detail, cause);
        }
    }
}

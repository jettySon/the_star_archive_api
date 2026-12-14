package dev.stararchive.api.application.port;

import dev.stararchive.api.application.reading.ReadingTopic;
import dev.stararchive.api.domain.KnowledgeContent;
import dev.stararchive.api.domain.TarotOrientation;
import java.util.List;
import java.util.Optional;

/** Read access to the explicitly selected release after its publication gates have passed. */
public interface KnowledgeReleasePort {
    Optional<PublishedRelease> publishedRelease();

    record PublishedRelease(String version, String contentSha256, KnowledgeContent content,
                            List<CardDisplayLabel> cardDisplayLabels) {
        public PublishedRelease(String version, String contentSha256, KnowledgeContent content) {
            this(version, contentSha256, content, List.of());
        }

        public PublishedRelease {
            cardDisplayLabels = List.copyOf(cardDisplayLabels);
        }
    }

    /** A null topic applies to all topics for the given card, orientation and editorial tag. */
    record CardDisplayLabel(String cardId, TarotOrientation orientation, String tag, ReadingTopic topic, String label) {}

    final class ReleaseUnavailable extends RuntimeException {
        public ReleaseUnavailable(String detail) {
            super(detail);
        }

        public ReleaseUnavailable(String detail, Throwable cause) {
            super(detail, cause);
        }
    }
}

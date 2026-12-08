package dev.stararchive.api.application.port;

import java.util.Optional;

/** An implementation may return only a release whose publication gates have passed. */
public interface KnowledgeReleasePort {
    Optional<ReleaseIdentity> publishedRelease();

    record ReleaseIdentity(String version, String contentSha256) {}
}

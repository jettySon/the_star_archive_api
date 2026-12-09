package dev.stararchive.api.application.port;

import dev.stararchive.api.domain.ThreeCardDrawSession;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ThreeCardDrawStore {
    void create(ThreeCardDrawSession session, Instant now);

    Optional<ThreeCardDrawSession> findActive(UUID sessionId, Instant now);

    /** Atomically keep the first ordered selection and return the active session. */
    Optional<ThreeCardDrawSession> selectFirst(UUID sessionId, List<Integer> positions, Instant now);
}

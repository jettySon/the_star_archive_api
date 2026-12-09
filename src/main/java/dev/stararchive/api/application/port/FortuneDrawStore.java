package dev.stararchive.api.application.port;

import dev.stararchive.api.domain.FortuneDrawSession;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FortuneDrawStore {
    void create(FortuneDrawSession session, Instant now);

    Optional<FortuneDrawSession> findActive(UUID sessionId, Instant now);

    /** Atomically keep the first ordered selection and return the active session. */
    Optional<FortuneDrawSession> selectFirst(UUID sessionId, List<Integer> positions, Instant now);
}

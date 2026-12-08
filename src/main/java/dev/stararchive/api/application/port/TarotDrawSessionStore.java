package dev.stararchive.api.application.port;

import dev.stararchive.api.domain.TarotDrawSession;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface TarotDrawSessionStore {
    void create(TarotDrawSession session, Instant now);

    Optional<TarotDrawSession> findActive(UUID sessionId, Instant now);

    /** Set an active session's position at most once and return the persisted decision. */
    Optional<TarotDrawSession> selectFirst(UUID sessionId, int position, Instant now);
}

package dev.stararchive.api.adapter.draw;

import dev.stararchive.api.application.port.TarotDrawSessionStore;
import dev.stararchive.api.domain.TarotDrawSession;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class InMemoryTarotDrawSessionStore implements TarotDrawSessionStore {
    private final ConcurrentHashMap<UUID, TarotDrawSession> sessions = new ConcurrentHashMap<>();

    @Override
    public void create(TarotDrawSession session, Instant now) {
        sessions.values().removeIf(existing -> !existing.activeAt(now));
        if (sessions.putIfAbsent(session.id(), session) != null) {
            throw new IllegalStateException("Duplicate tarot draw session ID.");
        }
    }

    @Override
    public Optional<TarotDrawSession> findActive(UUID sessionId, Instant now) {
        return Optional.ofNullable(sessions.get(sessionId)).filter(session -> session.activeAt(now));
    }

    @Override
    public Optional<TarotDrawSession> selectFirst(UUID sessionId, int position, Instant now) {
        return Optional.ofNullable(sessions.computeIfPresent(sessionId, (id, session) ->
                session.activeAt(now) ? session.selectFirst(position) : null));
    }
}

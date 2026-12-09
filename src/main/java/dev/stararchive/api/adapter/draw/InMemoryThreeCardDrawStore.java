package dev.stararchive.api.adapter.draw;

import dev.stararchive.api.application.port.ThreeCardDrawStore;
import dev.stararchive.api.domain.ThreeCardDrawSession;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class InMemoryThreeCardDrawStore implements ThreeCardDrawStore {
    private final ConcurrentHashMap<UUID, ThreeCardDrawSession> sessions = new ConcurrentHashMap<>();

    @Override
    public void create(ThreeCardDrawSession session, Instant now) {
        sessions.values().removeIf(existing -> !existing.activeAt(now));
        if (sessions.putIfAbsent(session.id(), session) != null) {
            throw new IllegalStateException("Duplicate three-card draw session ID.");
        }
    }

    @Override
    public Optional<ThreeCardDrawSession> findActive(UUID id, Instant now) {
        return Optional.ofNullable(sessions.get(id)).filter(session -> session.activeAt(now));
    }

    @Override
    public Optional<ThreeCardDrawSession> selectFirst(UUID id, List<Integer> positions, Instant now) {
        return Optional.ofNullable(sessions.computeIfPresent(id, (key, session) ->
                session.activeAt(now) ? session.selectFirst(positions) : null));
    }
}

package dev.stararchive.api.adapter.draw;

import dev.stararchive.api.application.port.FortuneDrawStore;
import dev.stararchive.api.domain.FortuneDrawSession;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class InMemoryFortuneDrawStore implements FortuneDrawStore {
    private final ConcurrentHashMap<UUID, FortuneDrawSession> sessions = new ConcurrentHashMap<>();

    @Override
    public void create(FortuneDrawSession session, Instant now) {
        sessions.values().removeIf(existing -> !existing.activeAt(now));
        if (sessions.putIfAbsent(session.id(), session) != null) {
            throw new IllegalStateException("Duplicate fortune draw session ID.");
        }
    }

    @Override
    public Optional<FortuneDrawSession> findActive(UUID id, Instant now) {
        return Optional.ofNullable(sessions.get(id)).filter(session -> session.activeAt(now));
    }

    @Override
    public Optional<FortuneDrawSession> selectFirst(UUID id, List<Integer> positions, Instant now) {
        return Optional.ofNullable(sessions.computeIfPresent(id, (key, session) ->
                session.activeAt(now) ? session.selectFirst(positions) : null));
    }
}

package dev.stararchive.api.adapter.reading;

import dev.stararchive.api.application.port.ReadingSnapshotStore;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class InMemoryReadingSnapshots implements ReadingSnapshotStore {
    private final ConcurrentHashMap<UUID, SavedReading> readings = new ConcurrentHashMap<>();

    @Override
    public Optional<SavedReading> find(UUID readingId, Instant now) {
        return Optional.ofNullable(readings.computeIfPresent(readingId,
                (id, entry) -> entry.snapshot().expiresAt().isAfter(now) ? entry : null));
    }

    @Override
    public SavedReading saveFirst(SavedReading reading, Instant now) {
        readings.values().removeIf(entry -> !entry.snapshot().expiresAt().isAfter(now));
        return readings.computeIfAbsent(reading.snapshot().readingId(), id -> reading);
    }
}

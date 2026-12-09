package dev.stararchive.api.adapter.reading;

import dev.stararchive.api.application.port.ReadingSnapshotStore;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

final class InMemoryReadingSnapshots implements ReadingSnapshotStore {
    private final ExpiringReadingSnapshots<SavedReading> readings = new ExpiringReadingSnapshots<>(
            entry -> entry.snapshot().readingId(), entry -> entry.snapshot().expiresAt());

    @Override
    public Optional<SavedReading> find(UUID readingId, Instant now) {
        return readings.find(readingId, now);
    }

    @Override
    public SavedReading saveFirst(SavedReading reading, Instant now) {
        return readings.saveFirst(reading, now);
    }
}

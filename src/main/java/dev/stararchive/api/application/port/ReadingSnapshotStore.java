package dev.stararchive.api.application.port;

import dev.stararchive.api.application.reading.ReadingSnapshot;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface ReadingSnapshotStore {
    Optional<SavedReading> find(UUID readingId, Instant now);

    /** Keep the first snapshot for an ID and return the stored entry. */
    SavedReading saveFirst(SavedReading reading, Instant now);

    record SavedReading(String requestFingerprint, ReadingSnapshot snapshot) {}
}

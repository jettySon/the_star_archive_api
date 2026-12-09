package dev.stararchive.api.application.port;

import dev.stararchive.api.application.reading.ThreeCardReadingSnapshot;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface ThreeCardReadingStore {
    Optional<SavedReading> find(UUID readingId, Instant now);

    SavedReading saveFirst(SavedReading reading, Instant now);

    record SavedReading(String requestFingerprint, ThreeCardReadingSnapshot snapshot) {}
}

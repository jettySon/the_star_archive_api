package dev.stararchive.api.adapter.reading;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

final class ExpiringReadingSnapshots<T> {
    private final ConcurrentHashMap<UUID, T> readings = new ConcurrentHashMap<>();
    private final Function<T, UUID> idOf;
    private final Function<T, Instant> expiresAtOf;

    ExpiringReadingSnapshots(Function<T, UUID> idOf, Function<T, Instant> expiresAtOf) {
        this.idOf = idOf;
        this.expiresAtOf = expiresAtOf;
    }

    Optional<T> find(UUID readingId, Instant now) {
        return Optional.ofNullable(readings.computeIfPresent(readingId,
                (id, entry) -> expiresAtOf.apply(entry).isAfter(now) ? entry : null));
    }

    T saveFirst(T reading, Instant now) {
        readings.values().removeIf(entry -> !expiresAtOf.apply(entry).isAfter(now));
        return readings.computeIfAbsent(idOf.apply(reading), id -> reading);
    }
}

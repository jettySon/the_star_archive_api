package dev.stararchive.api.adapter.reading;

import static org.assertj.core.api.Assertions.assertThat;

import dev.stararchive.api.application.port.ReadingSnapshotStore.SavedReading;
import dev.stararchive.api.application.reading.ReadingSnapshot;
import dev.stararchive.api.application.reading.ReadingSnapshot.TopicOrigin;
import dev.stararchive.api.application.reading.ReadingTopic;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReadingSnapshotLifetimeTest {
    @Test
    void preservesFirstSnapshotAndExpiresAtItsBoundary() {
        var store = new InMemoryReadingSnapshots();
        var now = Instant.parse("2026-12-08T03:00:00Z");
        var id = UUID.randomUUID();
        var expires = now.plusSeconds(60);
        var snapshot = new ReadingSnapshot(id, expires, now, ReadingTopic.GENERAL, TopicOrigin.QUESTION,
                "NOT_PROVIDED", "REFLECTION", null, null, null, List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of());
        var first = new SavedReading("synthetic-first", snapshot);
        var competitor = new SavedReading("synthetic-second", snapshot);
        assertThat(store.saveFirst(first, now)).isSameAs(first);
        assertThat(store.saveFirst(competitor, now)).isSameAs(first);
        assertThat(store.find(id, expires.minusMillis(1))).contains(first);
        assertThat(store.find(id, expires)).isEmpty();
    }
}

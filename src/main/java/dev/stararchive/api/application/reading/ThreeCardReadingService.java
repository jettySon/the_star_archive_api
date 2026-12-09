package dev.stararchive.api.application.reading;

import dev.stararchive.api.application.chart.ChartPreviewService;
import dev.stararchive.api.application.chart.TransitService;
import dev.stararchive.api.application.draw.ThreeCardDrawService;
import dev.stararchive.api.application.port.EphemerisPort;
import dev.stararchive.api.application.port.KnowledgeReleasePort;
import dev.stararchive.api.application.port.ThreeCardReadingStore;
import dev.stararchive.api.application.port.ThreeCardReadingStore.SavedReading;
import dev.stararchive.api.application.reading.ReadingService.Failure;
import dev.stararchive.api.application.reading.ReadingService.Rejection;
import java.time.Clock;
import java.util.UUID;

public final class ThreeCardReadingService {
    private final ThreeCardDrawService draws;
    private final ReadingInputs inputs;
    private final ThreeCardReadingStore store;
    private final Clock clock;
    private final ReadingEngine engine = new ReadingEngine();

    public ThreeCardReadingService(ThreeCardDrawService draws, ChartPreviewService charts, TransitService transits,
                                   EphemerisPort ephemeris, KnowledgeReleasePort knowledge, ThreeCardReadingStore store,
                                   Clock clock) {
        this.draws = draws;
        this.inputs = new ReadingInputs(charts, transits, ephemeris, knowledge);
        this.store = store;
        this.clock = clock;
    }

    public ThreeCardReadingSnapshot create(ReadingRequest request) {
        String fingerprint = inputs.fingerprint(request);
        var existing = store.find(request.requestId(), clock.instant());
        if (existing.isPresent()) {
            return replay(existing.get(), fingerprint);
        }
        var draw = draws.read(request.drawSessionId());
        if (draw.selections().isEmpty()) {
            throw new Rejection(Failure.DRAW_SELECTION_REQUIRED);
        }

        var snapshot = engine.interpretSpread(request, draw, inputs.resolve(request));
        var now = clock.instant();
        if (!draw.expiresAt().isAfter(now)) {
            throw new Rejection(Failure.DRAW_SESSION_NOT_FOUND);
        }
        return replay(store.saveFirst(new SavedReading(fingerprint, snapshot), now), fingerprint);
    }

    public ThreeCardReadingSnapshot read(UUID readingId) {
        return store.find(readingId, clock.instant()).orElseThrow(() -> new Rejection(Failure.READING_NOT_FOUND))
                .snapshot();
    }

    private static ThreeCardReadingSnapshot replay(SavedReading saved, String fingerprint) {
        ReadingInputs.checkReplay(saved.requestFingerprint(), fingerprint);
        return saved.snapshot();
    }
}

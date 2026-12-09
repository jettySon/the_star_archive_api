package dev.stararchive.api.application.reading;

import dev.stararchive.api.application.chart.ChartPreviewService;
import dev.stararchive.api.application.chart.TransitService;
import dev.stararchive.api.application.draw.TarotDrawService;
import dev.stararchive.api.application.port.EphemerisPort;
import dev.stararchive.api.application.port.KnowledgeReleasePort;
import dev.stararchive.api.application.port.ReadingSnapshotStore;
import dev.stararchive.api.application.port.ReadingSnapshotStore.SavedReading;
import java.time.Clock;
import java.util.UUID;

public final class ReadingService {
    private final TarotDrawService draws;
    private final ReadingInputs inputs;
    private final ReadingSnapshotStore store;
    private final Clock clock;
    private final ReadingEngine engine = new ReadingEngine();

    public ReadingService(TarotDrawService draws, ChartPreviewService charts, TransitService transits,
                          EphemerisPort ephemeris, KnowledgeReleasePort knowledge, ReadingSnapshotStore store,
                          Clock clock) {
        this.draws = draws;
        this.inputs = new ReadingInputs(charts, transits, ephemeris, knowledge);
        this.store = store;
        this.clock = clock;
    }

    public ReadingSnapshot create(ReadingRequest request) {
        String fingerprint = inputs.fingerprint(request);
        var existing = store.find(request.requestId(), clock.instant());
        if (existing.isPresent()) {
            return replay(existing.get(), fingerprint);
        }

        var draw = draws.read(request.drawSessionId());
        if (draw.selection() == null) {
            throw new Rejection(Failure.DRAW_SELECTION_REQUIRED);
        }

        var context = inputs.resolve(request);
        var snapshot = engine.interpret(request, draw, context.release(), context.coverage(), context.moon(),
                context.transit(), context.timeZoneRules());
        var now = clock.instant();
        if (!draw.expiresAt().isAfter(now)) {
            throw new Rejection(Failure.DRAW_SESSION_NOT_FOUND);
        }
        return replay(store.saveFirst(new SavedReading(fingerprint, snapshot), now), fingerprint);
    }

    public ReadingSnapshot read(UUID readingId) {
        return store.find(readingId, clock.instant()).orElseThrow(() -> new Rejection(Failure.READING_NOT_FOUND))
                .snapshot();
    }

    private static ReadingSnapshot replay(SavedReading saved, String fingerprint) {
        ReadingInputs.checkReplay(saved.requestFingerprint(), fingerprint);
        return saved.snapshot();
    }

    public enum Failure {
        READING_NOT_FOUND, DRAW_SESSION_NOT_FOUND, DRAW_SELECTION_REQUIRED, NO_PUBLISHED_KNOWLEDGE,
        READING_OUTSIDE_EPHEMERIS_COVERAGE, READING_REQUEST_CONFLICT
    }

    public static final class Rejection extends RuntimeException {
        private final Failure failure;

        Rejection(Failure failure) {
            super(failure.name());
            this.failure = failure;
        }

        public Failure failure() {
            return failure;
        }
    }
}

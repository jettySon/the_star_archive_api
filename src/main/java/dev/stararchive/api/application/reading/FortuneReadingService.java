package dev.stararchive.api.application.reading;

import dev.stararchive.api.application.draw.FortuneDrawService;
import dev.stararchive.api.application.draw.TarotDrawService;
import dev.stararchive.api.application.port.EphemerisPort;
import dev.stararchive.api.application.port.KnowledgeReleasePort;
import dev.stararchive.api.application.port.FortuneReadingStore;
import dev.stararchive.api.application.port.FortuneReadingStore.SavedReading;
import dev.stararchive.api.application.reading.ReadingService.Failure;
import dev.stararchive.api.application.reading.ReadingService.Rejection;
import dev.stararchive.api.domain.FortuneType;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

public final class FortuneReadingService {
    private final FortuneDrawService draws;
    private final EphemerisPort ephemeris;
    private final KnowledgeReleasePort knowledge;
    private final FortuneReadingStore store;
    private final Clock clock;
    private final FortuneReadingEngine engine = new FortuneReadingEngine();
    private final ReadingFingerprint fingerprints = new ReadingFingerprint();

    public FortuneReadingService(FortuneDrawService draws, EphemerisPort ephemeris, KnowledgeReleasePort knowledge,
                                 FortuneReadingStore store, Clock clock) {
        this.draws = draws;
        this.ephemeris = ephemeris;
        this.knowledge = knowledge;
        this.store = store;
        this.clock = clock;
    }

    public FortuneReadingSnapshot create(FortuneReadingRequest request) {
        var natal = request.natal();
        String fingerprint = fingerprints.hash(new Object[] {request.drawSessionId(), request.at(), request.topic(),
                natal.sunSign(), natal.moonSign(), natal.moonLongitudeDeg()});
        Instant now = clock.instant();
        var existing = store.find(request.requestId(), now);
        if (existing.isPresent()) {
            return replay(existing.get(), fingerprint);
        }
        var draw = draws.read(request.drawSessionId());
        if (draw.selections().isEmpty()) {
            throw new Rejection(Failure.DRAW_SELECTION_REQUIRED);
        }
        boolean daily = draw.fortuneType() == FortuneType.DAILY;
        if ((daily && natal.moonSign() != null) || (!daily && natal.moonLongitudeDeg() != null)) {
            throw new InvalidNatalEvidence();
        }
        Instant at = daily ? (request.at() == null ? now.truncatedTo(ChronoUnit.MILLIS) : request.at()) : null;
        if (daily && !ephemeris.coverage().includes(at)) {
            throw new Rejection(Failure.READING_OUTSIDE_EPHEMERIS_COVERAGE);
        }
        var published = knowledge.publishedRelease().orElseThrow(() -> new Rejection(Failure.NO_PUBLISHED_KNOWLEDGE));
        var snapshot = engine.interpret(request, draw, published, ephemeris, at);
        now = clock.instant();
        if (!draw.expiresAt().isAfter(now)) {
            throw new TarotDrawService.Rejection(TarotDrawService.Failure.NOT_FOUND);
        }
        return replay(store.saveFirst(new SavedReading(fingerprint, snapshot), now), fingerprint);
    }

    public FortuneReadingSnapshot read(UUID readingId) {
        return store.find(readingId, clock.instant()).orElseThrow(() -> new Rejection(Failure.READING_NOT_FOUND))
                .snapshot();
    }

    private static FortuneReadingSnapshot replay(SavedReading saved, String fingerprint) {
        ReadingInputs.checkReplay(saved.requestFingerprint(), fingerprint);
        return saved.snapshot();
    }

    public static final class InvalidNatalEvidence extends RuntimeException {}
}

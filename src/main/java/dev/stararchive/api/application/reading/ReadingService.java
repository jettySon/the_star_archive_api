package dev.stararchive.api.application.reading;

import dev.stararchive.api.application.chart.ChartPreviewService;
import dev.stararchive.api.application.chart.TransitService;
import dev.stararchive.api.application.chart.TransitService.TransitPreview;
import dev.stararchive.api.application.draw.TarotDrawService;
import dev.stararchive.api.application.port.EphemerisPort;
import dev.stararchive.api.application.port.KnowledgeReleasePort;
import dev.stararchive.api.application.port.ReadingSnapshotStore;
import dev.stararchive.api.application.port.ReadingSnapshotStore.SavedReading;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.zone.ZoneRulesProvider;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class ReadingService {
    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private final TarotDrawService draws;
    private final ChartPreviewService charts;
    private final TransitService transits;
    private final EphemerisPort ephemeris;
    private final KnowledgeReleasePort knowledge;
    private final ReadingSnapshotStore store;
    private final Clock clock;
    private final SecretKeySpec fingerprintKey;
    private final ReadingEngine engine = new ReadingEngine();

    public ReadingService(TarotDrawService draws, ChartPreviewService charts, TransitService transits,
                          EphemerisPort ephemeris, KnowledgeReleasePort knowledge, ReadingSnapshotStore store,
                          Clock clock) {
        this.draws = draws;
        this.charts = charts;
        this.transits = transits;
        this.ephemeris = ephemeris;
        this.knowledge = knowledge;
        this.store = store;
        this.clock = clock;
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        this.fingerprintKey = new SecretKeySpec(key, HMAC_ALGORITHM);
    }

    public ReadingSnapshot create(ReadingRequest request) {
        String fingerprint = fingerprint(request);
        var existing = store.find(request.requestId(), clock.instant());
        if (existing.isPresent()) {
            return replay(existing.get(), fingerprint);
        }

        var draw = draws.read(request.drawSessionId());
        if (draw.selection() == null) {
            throw new Rejection(Failure.DRAW_SELECTION_REQUIRED);
        }

        var coverage = ephemeris.coverage();
        if (!coverage.includes(request.at())) {
            throw new Rejection(Failure.READING_OUTSIDE_EPHEMERIS_COVERAGE);
        }
        var release = knowledge.publishedRelease().orElseThrow(() -> new Rejection(Failure.NO_PUBLISHED_KNOWLEDGE));
        TransitPreview transit = null;
        String timeZoneRules = null;
        if (request.birth() != null) {
            var birth = request.birth();
            if (birth.time() == null) {
                charts.validateDateOnly(birth.date(), birth.zone());
            } else {
                var chart = charts.timed(birth.date().atTime(birth.time()), birth.zone(), birth.offset(), birth.precision());
                transit = transits.at(chart, request.at());
            }
            timeZoneRules = ZoneRulesProvider.getVersions(birth.zone().getId()).lastKey();
        }

        var moon = ephemeris.lunarPhaseAt(request.at());
        var snapshot = engine.interpret(request, draw, release, coverage, moon, transit, timeZoneRules);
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
        if (!saved.requestFingerprint().equals(fingerprint)) {
            throw new Rejection(Failure.READING_REQUEST_CONFLICT);
        }
        return saved.snapshot();
    }

    private String fingerprint(ReadingRequest request) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(fingerprintKey);
            update(mac, request.drawSessionId(), request.at(), request.question(), request.topic());
            if (request.birth() != null) {
                var birth = request.birth();
                update(mac, birth.date(), birth.zone(), birth.time(), birth.offset(), birth.precision());
            }
            return HexFormat.of().formatHex(mac.doFinal());
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Java requires HMAC-SHA256.", exception);
        }
    }

    private static void update(Mac mac, Object... values) {
        for (var value : values) {
            byte[] bytes = value == null ? new byte[0] : value.toString().getBytes(StandardCharsets.UTF_8);
            mac.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
            mac.update(bytes);
        }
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

package dev.stararchive.api.application.reading;

import dev.stararchive.api.application.chart.ChartPreviewService;
import dev.stararchive.api.application.chart.TransitService;
import dev.stararchive.api.application.chart.TransitService.TransitPreview;
import dev.stararchive.api.application.port.EphemerisPort;
import dev.stararchive.api.application.port.EphemerisPort.Coverage;
import dev.stararchive.api.application.port.KnowledgeReleasePort;
import dev.stararchive.api.application.port.KnowledgeReleasePort.PublishedRelease;
import dev.stararchive.api.application.reading.ReadingService.Failure;
import dev.stararchive.api.application.reading.ReadingService.Rejection;
import dev.stararchive.api.domain.LunarPhase;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.zone.ZoneRulesProvider;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

final class ReadingInputs {
    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private final ChartPreviewService charts;
    private final TransitService transits;
    private final EphemerisPort ephemeris;
    private final KnowledgeReleasePort knowledge;
    private final SecretKeySpec fingerprintKey;

    ReadingInputs(ChartPreviewService charts, TransitService transits, EphemerisPort ephemeris,
                  KnowledgeReleasePort knowledge) {
        this.charts = charts;
        this.transits = transits;
        this.ephemeris = ephemeris;
        this.knowledge = knowledge;
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        this.fingerprintKey = new SecretKeySpec(key, HMAC_ALGORITHM);
    }

    Context resolve(ReadingRequest request) {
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
        return new Context(release, coverage, ephemeris.lunarPhaseAt(request.at()), transit, timeZoneRules);
    }

    String fingerprint(ReadingRequest request) {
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

    static void checkReplay(String stored, String requested) {
        if (!stored.equals(requested)) {
            throw new Rejection(Failure.READING_REQUEST_CONFLICT);
        }
    }

    private static void update(Mac mac, Object... values) {
        for (var value : values) {
            byte[] bytes = value == null ? new byte[0] : value.toString().getBytes(StandardCharsets.UTF_8);
            mac.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
            mac.update(bytes);
        }
    }

    record Context(PublishedRelease release, Coverage coverage, LunarPhase moon, TransitPreview transit,
                   String timeZoneRules) {}
}

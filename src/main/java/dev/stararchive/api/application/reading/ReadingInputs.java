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
import java.time.zone.ZoneRulesProvider;

final class ReadingInputs {
    private final ChartPreviewService charts;
    private final TransitService transits;
    private final EphemerisPort ephemeris;
    private final KnowledgeReleasePort knowledge;
    private final ReadingFingerprint fingerprints = new ReadingFingerprint();

    ReadingInputs(ChartPreviewService charts, TransitService transits, EphemerisPort ephemeris,
                  KnowledgeReleasePort knowledge) {
        this.charts = charts;
        this.transits = transits;
        this.ephemeris = ephemeris;
        this.knowledge = knowledge;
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
        Object[] requestFields = {request.drawSessionId(), request.at(), request.question(), request.topic()};
        var birth = request.birth();
        return birth == null ? fingerprints.hash(requestFields)
                : fingerprints.hash(requestFields,
                        new Object[] {birth.date(), birth.zone(), birth.time(), birth.offset(), birth.precision()});
    }

    static void checkReplay(String stored, String requested) {
        if (!stored.equals(requested)) {
            throw new Rejection(Failure.READING_REQUEST_CONFLICT);
        }
    }

    record Context(PublishedRelease release, Coverage coverage, LunarPhase moon, TransitPreview transit,
                   String timeZoneRules) {}
}

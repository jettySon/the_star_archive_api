package dev.stararchive.api.application.chart;

import dev.stararchive.api.application.chart.ChartPreviewService.Rejection;
import dev.stararchive.api.application.chart.ChartPreviewService.TimePrecision;
import dev.stararchive.api.application.chart.ChartPreviewService.TimedPreview;
import dev.stararchive.api.application.port.EphemerisPort;
import dev.stararchive.api.application.port.EphemerisPort.Coverage;
import dev.stararchive.api.domain.CelestialPosition;
import dev.stararchive.api.domain.CelestialPosition.Body;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class TransitService {
    public static final String RULE_SET = "MAJOR_LONGITUDE_ASPECTS_V1";
    private static final double MAX_ORB_DEG = 3;
    private final EphemerisPort ephemeris;

    public TransitService(EphemerisPort ephemeris) {
        this.ephemeris = ephemeris;
    }

    public TransitPreview at(TimedPreview natal, Instant at) {
        var coverage = ephemeris.coverage();
        if (!coverage.includes(at)) {
            throw new Rejection("TRANSIT_OUTSIDE_EPHEMERIS_COVERAGE",
                    "The transit instant must fit inside ephemeris coverage.");
        }

        var matches = new ArrayList<AspectMatch>();
        for (var transit : ephemeris.positionsAt(at, Set.copyOf(coverage.bodies()))) {
            for (var birth : natal.positions()) {
                match(transit, birth).ifPresent(matches::add);
            }
        }
        matches.sort(Comparator.comparingDouble(AspectMatch::orbDeg)
                .thenComparing(AspectMatch::transitBody).thenComparing(AspectMatch::natalBody));
        return new TransitPreview(natal.at(), natal.timePrecision(), at, coverage, RULE_SET, MAX_ORB_DEG,
                List.copyOf(matches));
    }

    static Optional<AspectMatch> match(CelestialPosition transit, CelestialPosition natal) {
        return matchLongitudes(transit.body(), transit.longitudeDeg(), natal.body(), natal.longitudeDeg());
    }

    public static Optional<AspectMatch> matchLongitudes(Body transitBody, double transitLongitudeDeg,
                                                          Body natalBody, double natalLongitudeDeg) {
        double separation = Math.abs(Math.IEEEremainder(transitLongitudeDeg - natalLongitudeDeg, 360));
        for (var aspect : Aspect.values()) {
            double orb = Math.abs(separation - aspect.angleDeg);
            if (orb <= MAX_ORB_DEG) {
                return Optional.of(new AspectMatch(transitBody, natalBody, aspect,
                        transitLongitudeDeg, natalLongitudeDeg, separation, aspect.angleDeg, orb));
            }
        }
        return Optional.empty();
    }

    public enum Aspect {
        CONJUNCTION(0), SEXTILE(60), SQUARE(90), TRINE(120), OPPOSITION(180);

        private final double angleDeg;

        Aspect(double angleDeg) {
            this.angleDeg = angleDeg;
        }
    }

    public record TransitPreview(Instant birthAt, TimePrecision birthTimePrecision, Instant at, Coverage coverage,
                                 String ruleSet, double maxOrbDeg, List<AspectMatch> matches) {}

    public record AspectMatch(Body transitBody, Body natalBody, Aspect aspect, double transitLongitudeDeg,
                              double natalLongitudeDeg, double separationDeg, double aspectAngleDeg, double orbDeg) {}
}

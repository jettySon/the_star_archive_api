package dev.stararchive.api.application.chart;

import dev.stararchive.api.application.port.EphemerisPort;
import dev.stararchive.api.application.port.EphemerisPort.Coverage;
import dev.stararchive.api.domain.CelestialPosition;
import dev.stararchive.api.domain.CelestialPosition.Body;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.time.zone.ZoneRules;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public final class ChartPreviewService {
    private static final int SAMPLE_STEP_MINUTES = 15;
    private final EphemerisPort ephemeris;

    public ChartPreviewService(EphemerisPort ephemeris) {
        this.ephemeris = ephemeris;
    }

    public TimedPreview timed(LocalDateTime local, ZoneId zone, ZoneOffset requestedOffset,
                              TimePrecision precision) {
        var validOffsets = zone.getRules().getValidOffsets(local);
        if (validOffsets.isEmpty()) {
            throw new Rejection("NONEXISTENT_LOCAL_TIME", "The local time was skipped in this time zone.");
        }
        if (requestedOffset == null && validOffsets.size() > 1) {
            throw new Rejection("AMBIGUOUS_LOCAL_TIME", "Choose one of the valid UTC offsets.", validOffsets);
        }
        if (requestedOffset != null && !validOffsets.contains(requestedOffset)) {
            throw new Rejection("INVALID_UTC_OFFSET", "The offset does not apply at the local time.", validOffsets);
        }

        ZoneOffset offset = requestedOffset == null ? validOffsets.getFirst() : requestedOffset;
        Instant at = local.toInstant(offset);
        var coverage = ephemeris.coverage();
        if (!coverage.includes(at)) {
            throw outsideCoverage();
        }
        var positions = ephemeris.positionsAt(at, Set.copyOf(coverage.bodies()));
        return new TimedPreview(precision, at, offset, coverage, positions);
    }

    public DateOnlyPreview dateOnly(LocalDate date, ZoneId zone) {
        var coverage = ephemeris.coverage();
        var windows = checkedWindows(date, zone, coverage);
        var instants = new ArrayList<Instant>();
        for (var window : windows) {
            for (Instant at = window.fromInclusive(); at.isBefore(window.toExclusive());
                    at = at.plus(SAMPLE_STEP_MINUTES, ChronoUnit.MINUTES)) {
                instants.add(at);
            }
            Instant lastMillisecond = window.toExclusive().minusMillis(1);
            if (!lastMillisecond.equals(instants.getLast())) {
                instants.add(lastMillisecond);
            }
        }

        var bodies = Set.copyOf(coverage.bodies());
        var samples = instants.stream()
                .flatMap(at -> ephemeris.positionsAt(at, bodies).stream())
                .collect(Collectors.groupingBy(CelestialPosition::body));
        var ranges = coverage.bodies().stream()
                .map(body -> sampledRange(body, samples.get(body)))
                .toList();

        return new DateOnlyPreview("DATE_ONLY", coverage, windows, SAMPLE_STEP_MINUTES, instants.size(), ranges);
    }

    public void validateDateOnly(LocalDate date, ZoneId zone) {
        checkedWindows(date, zone, ephemeris.coverage());
    }

    private static List<TimeWindow> checkedWindows(LocalDate date, ZoneId zone, Coverage coverage) {
        var windows = localDateWindows(date, zone.getRules());
        if (windows.isEmpty()) {
            throw new Rejection("NONEXISTENT_LOCAL_DATE", "The local date was skipped in this time zone.");
        }

        if (windows.getFirst().fromInclusive().isBefore(coverage.fromInclusive())
                || windows.getLast().toExclusive().isAfter(coverage.toExclusive())) {
            throw outsideCoverage();
        }

        return windows;
    }

    private static List<TimeWindow> localDateWindows(LocalDate date, ZoneRules rules) {
        LocalDateTime startOfDate = date.atStartOfDay();
        LocalDateTime endOfDate = date.plusDays(1).atStartOfDay();
        Instant scanStart = startOfDate.toInstant(ZoneOffset.MAX);
        Instant scanEnd = endOfDate.toInstant(ZoneOffset.MIN);
        var windows = new ArrayList<TimeWindow>();

        // Intersect each fixed-offset segment with the requested local date. A rollback
        // across midnight can put part of a different local date between two matches.
        for (Instant segmentStart = scanStart; segmentStart.isBefore(scanEnd); ) {
            var transition = rules.nextTransition(segmentStart);
            Instant segmentEnd = transition == null || transition.getInstant().isAfter(scanEnd)
                    ? scanEnd : transition.getInstant();
            ZoneOffset offset = rules.getOffset(segmentStart);
            Instant start = startOfDate.toInstant(offset);
            Instant end = endOfDate.toInstant(offset);
            Instant intersectionStart = start.isBefore(segmentStart) ? segmentStart : start;
            Instant intersectionEnd = end.isAfter(segmentEnd) ? segmentEnd : end;

            if (intersectionStart.isBefore(intersectionEnd)) {
                if (!windows.isEmpty() && windows.getLast().toExclusive().equals(intersectionStart)) {
                    intersectionStart = windows.removeLast().fromInclusive();
                }
                windows.add(new TimeWindow(intersectionStart, intersectionEnd));
            }
            segmentStart = segmentEnd;
        }
        return List.copyOf(windows);
    }

    private static SampledRange sampledRange(Body body, List<CelestialPosition> samples) {
        // The supported bodies move less than half a circle in a local day.
        double origin = samples.getFirst().longitudeDeg();
        var longitudeOrder = Comparator.comparingDouble(
                (CelestialPosition position) -> Math.IEEEremainder(position.longitudeDeg() - origin, 360));
        var latitudeOrder = Comparator.comparingDouble(CelestialPosition::latitudeDeg);
        double west = Collections.min(samples, longitudeOrder).longitudeDeg();
        double east = Collections.max(samples, longitudeOrder).longitudeDeg();
        return new SampledRange(body,
                new LongitudeArc(west, east, west > east),
                new LatitudeRange(Collections.min(samples, latitudeOrder).latitudeDeg(),
                                  Collections.max(samples, latitudeOrder).latitudeDeg()));
    }

    private static Rejection outsideCoverage() {
        return new Rejection("OUTSIDE_EPHEMERIS_COVERAGE", "The requested time must fit inside ephemeris coverage.");
    }

    public enum TimePrecision {
        MINUTE, SECOND, FRACTIONAL_SECOND
    }

    public record TimedPreview(TimePrecision timePrecision, Instant at, ZoneOffset utcOffset, Coverage coverage,
                               List<CelestialPosition> positions) {}

    public record DateOnlyPreview(String timePrecision, Coverage coverage, List<TimeWindow> timeWindows,
                                  int sampleStepMinutes, int sampleCount, List<SampledRange> sampledRanges) {}

    public record TimeWindow(Instant fromInclusive, Instant toExclusive) {}

    public record SampledRange(Body body, LongitudeArc longitudeArc, LatitudeRange latitudeRange) {}

    public record LongitudeArc(double fromDeg, double toDeg, boolean wrapsZero) {}

    public record LatitudeRange(double minDeg, double maxDeg) {}

    public static final class Rejection extends RuntimeException {
        private final String code;
        private final List<ZoneOffset> validOffsets;

        Rejection(String code, String detail) {
            this(code, detail, List.of());
        }

        Rejection(String code, String detail, List<ZoneOffset> validOffsets) {
            super(detail);
            this.code = code;
            this.validOffsets = List.copyOf(validOffsets);
        }

        public String code() {
            return code;
        }

        public List<ZoneOffset> validOffsets() {
            return validOffsets;
        }
    }
}

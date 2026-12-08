package dev.stararchive.api.application.calendar;

import dev.stararchive.api.application.port.EphemerisPort.Coverage;
import dev.stararchive.api.application.time.LocalDateWindows;
import dev.stararchive.api.application.time.LocalDateWindows.Window;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.zone.ZoneRulesProvider;
import java.util.List;

public record CalendarDates(LocalDate startDate, LocalDate endDate, ZoneId zone) {
    private static final int MAX_DAYS = 366;

    public Bounds resolve(Coverage coverage) {
        long days = ChronoUnit.DAYS.between(startDate, endDate) + 1;
        if (days < 1 || days > MAX_DAYS) {
            throw new Rejection("INVALID_DATE_RANGE",
                    "Use an ordered date range of at most %d local days, including both dates.".formatted(MAX_DAYS));
        }
        var windows = LocalDateWindows.between(startDate, endDate.plusDays(1), zone.getRules());
        if (windows.isEmpty()) {
            throw new Rejection("NONEXISTENT_LOCAL_DATE", "The requested local date range has no instants in this time zone.");
        }
        if (windows.getFirst().fromInclusive().isBefore(coverage.fromInclusive())
                || windows.getLast().toExclusive().isAfter(coverage.toExclusive())) {
            throw new Rejection("OUTSIDE_EPHEMERIS_COVERAGE", "All requested local dates must fit within %s to %s (exclusive)."
                    .formatted(coverage.fromInclusive(), coverage.toExclusive()));
        }
        return new Bounds(ZoneRulesProvider.getVersions(zone.getId()).lastKey(), windows);
    }

    public record Bounds(String zoneVersion, List<Window> windows) {}

    public static final class Rejection extends RuntimeException {
        private final String code;

        Rejection(String code, String detail) {
            super(detail);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }
}

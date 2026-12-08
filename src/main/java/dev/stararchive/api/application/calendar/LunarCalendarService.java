package dev.stararchive.api.application.calendar;

import dev.stararchive.api.application.port.EphemerisPort;
import dev.stararchive.api.application.port.EphemerisPort.Coverage;
import dev.stararchive.api.application.time.LocalDateWindows;
import dev.stararchive.api.application.time.LocalDateWindows.Window;
import dev.stararchive.api.domain.LunarPhase.Phase;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.zone.ZoneRulesProvider;
import java.util.List;

public final class LunarCalendarService {
    private static final int MAX_DAYS = 366;

    private final EphemerisPort ephemeris;

    public LunarCalendarService(EphemerisPort ephemeris) {
        this.ephemeris = ephemeris;
    }

    public MoonPhaseCalendar schedule(LocalDate startDate, LocalDate endDate, ZoneId zone) {
        long days = ChronoUnit.DAYS.between(startDate, endDate) + 1;
        if (days < 1 || days > MAX_DAYS) {
            throw new Rejection("INVALID_DATE_RANGE",
                    "Use an ordered date range of at most %d local days, including both dates.".formatted(MAX_DAYS));
        }
        var windows = LocalDateWindows.between(startDate, endDate.plusDays(1), zone.getRules());
        if (windows.isEmpty()) {
            throw new Rejection("NONEXISTENT_LOCAL_DATE", "The requested local date range has no instants in this time zone.");
        }
        var coverage = ephemeris.coverage();
        if (windows.getFirst().fromInclusive().isBefore(coverage.fromInclusive())
                || windows.getLast().toExclusive().isAfter(coverage.toExclusive())) {
            throw new Rejection("OUTSIDE_EPHEMERIS_COVERAGE", "All requested local dates must fit within %s to %s (exclusive)."
                    .formatted(coverage.fromInclusive(), coverage.toExclusive()));
        }

        var events = windows.stream()
                .flatMap(window -> ephemeris.lunarPhaseEvents(window.fromInclusive(), window.toExclusive()).stream())
                .map(event -> new Event(event.at(), event.at().atZone(zone).toLocalDate(), event.phase()))
                .toList();
        String rulesVersion = ZoneRulesProvider.getVersions(zone.getId()).lastKey();
        return new MoonPhaseCalendar(startDate, endDate, zone.getId(), rulesVersion, coverage, windows, events);
    }

    public record MoonPhaseCalendar(LocalDate startDate, LocalDate endDate, String timeZone, String timeZoneRules,
                                    Coverage coverage, List<Window> timeWindows, List<Event> events) {}

    public record Event(Instant at, LocalDate localDate, Phase phase) {}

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

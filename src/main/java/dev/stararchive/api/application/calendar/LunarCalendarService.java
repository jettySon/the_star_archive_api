package dev.stararchive.api.application.calendar;

import dev.stararchive.api.application.port.EphemerisPort;
import dev.stararchive.api.application.port.EphemerisPort.Coverage;
import dev.stararchive.api.application.time.LocalDateWindows.Window;
import dev.stararchive.api.domain.LunarPhase.Phase;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

public final class LunarCalendarService {
    private final EphemerisPort ephemeris;

    public LunarCalendarService(EphemerisPort ephemeris) {
        this.ephemeris = ephemeris;
    }

    public MoonPhaseCalendar schedule(LocalDate startDate, LocalDate endDate, ZoneId zone) {
        var coverage = ephemeris.coverage();
        var dates = new CalendarDates(startDate, endDate, zone).resolve(coverage);
        var windows = dates.windows();

        var events = windows.stream()
                .flatMap(window -> ephemeris.lunarPhaseEvents(window.fromInclusive(), window.toExclusive()).stream())
                .map(event -> new Event(event.at(), event.at().atZone(zone).toLocalDate(), event.phase()))
                .toList();
        return new MoonPhaseCalendar(startDate, endDate, zone.getId(), dates.zoneVersion(), coverage, windows, events);
    }

    public record MoonPhaseCalendar(LocalDate startDate, LocalDate endDate, String timeZone, String timeZoneRules,
                                    Coverage coverage, List<Window> timeWindows, List<Event> events) {}

    public record Event(Instant at, LocalDate localDate, Phase phase) {}
}

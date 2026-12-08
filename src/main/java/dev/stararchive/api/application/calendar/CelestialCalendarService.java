package dev.stararchive.api.application.calendar;

import dev.stararchive.api.application.port.EphemerisPort;
import dev.stararchive.api.application.port.EphemerisPort.Coverage;
import dev.stararchive.api.application.time.LocalDateWindows.Window;
import dev.stararchive.api.domain.CelestialPosition.Body;
import dev.stararchive.api.domain.ZodiacMotion.Direction;
import dev.stararchive.api.domain.ZodiacMotion.RetrogradeWindow;
import dev.stararchive.api.domain.ZodiacMotion.Sign;
import dev.stararchive.api.domain.ZodiacMotion.StationType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class CelestialCalendarService {
    private final EphemerisPort ephemeris;

    public CelestialCalendarService(EphemerisPort ephemeris) {
        this.ephemeris = ephemeris;
    }

    public IngressSchedule zodiacIngresses(CalendarDates range, Set<Body> bodies) {
        var coverage = ephemeris.coverage();
        var bounds = range.resolve(coverage);
        var events = bounds.windows().stream()
                .flatMap(window -> ephemeris.zodiacIngresses(window.fromInclusive(), window.toExclusive(), bodies).stream())
                .map(event -> new IngressEvent(event.at(), localDate(event.at(), range), event.body(),
                        event.fromSign(), event.toSign(), event.direction()))
                .toList();
        return new IngressSchedule(range.startDate(), range.endDate(), range.zone().getId(), bounds.zoneVersion(),
                coverage, bounds.windows(), events);
    }

    public RetrogradeSchedule mercuryRetrogrades(CalendarDates range) {
        var coverage = ephemeris.coverage();
        var bounds = range.resolve(coverage);
        var events = new ArrayList<StationEvent>();
        var retrogradeWindows = new ArrayList<Window>();
        for (var window : bounds.windows()) {
            var motion = ephemeris.mercuryRetrograde(window.fromInclusive(), window.toExclusive());
            for (var station : motion.stations()) {
                events.add(new StationEvent(station.at(), localDate(station.at(), range), station.type()));
            }
            addRetrogradeWindows(window, motion, retrogradeWindows);
        }
        return new RetrogradeSchedule(range.startDate(), range.endDate(), range.zone().getId(), bounds.zoneVersion(),
                coverage, bounds.windows(), Body.MERCURY, List.copyOf(events), List.copyOf(retrogradeWindows));
    }

    private static void addRetrogradeWindows(Window window, RetrogradeWindow motion, List<Window> result) {
        Instant start = motion.initialDirection() == Direction.RETROGRADE ? window.fromInclusive() : null;
        for (var station : motion.stations()) {
            if (station.type() == StationType.RETROGRADE_START) {
                start = station.at();
            } else {
                if (start != null && start.isBefore(station.at())) {
                    result.add(new Window(start, station.at()));
                }
                start = null;
            }
        }
        if (start != null) {
            result.add(new Window(start, window.toExclusive()));
        }
    }

    private static LocalDate localDate(Instant at, CalendarDates range) {
        return at.atZone(range.zone()).toLocalDate();
    }

    public record IngressSchedule(LocalDate startDate, LocalDate endDate, String timeZone, String timeZoneRules,
                                  Coverage coverage, List<Window> timeWindows, List<IngressEvent> events) {}

    public record RetrogradeSchedule(LocalDate startDate, LocalDate endDate, String timeZone, String timeZoneRules,
                                     Coverage coverage, List<Window> timeWindows, Body body, List<StationEvent> events,
                                     List<Window> retrogradeWindows) {}

    public record IngressEvent(Instant at, LocalDate localDate, Body body, Sign fromSign, Sign toSign, Direction direction) {}

    public record StationEvent(Instant at, LocalDate localDate, StationType type) {}
}

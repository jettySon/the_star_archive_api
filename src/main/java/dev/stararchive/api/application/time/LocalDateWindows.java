package dev.stararchive.api.application.time;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.zone.ZoneRules;
import java.util.ArrayList;
import java.util.List;

public final class LocalDateWindows {
    private LocalDateWindows() {}

    public static List<Window> between(LocalDate startDate, LocalDate endDateExclusive, ZoneRules rules) {
        var start = startDate.atStartOfDay();
        var end = endDateExclusive.atStartOfDay();
        Instant scanStart = start.toInstant(ZoneOffset.MAX);
        Instant scanEnd = end.toInstant(ZoneOffset.MIN);
        var windows = new ArrayList<Window>();

        // A clock rollback across midnight can put a different local date between two matches.
        for (Instant segmentStart = scanStart; segmentStart.isBefore(scanEnd); ) {
            var transition = rules.nextTransition(segmentStart);
            Instant segmentEnd = transition == null || transition.getInstant().isAfter(scanEnd)
                    ? scanEnd : transition.getInstant();
            ZoneOffset offset = rules.getOffset(segmentStart);
            Instant rangeStart = start.toInstant(offset);
            Instant rangeEnd = end.toInstant(offset);
            Instant intersectionStart = rangeStart.isBefore(segmentStart) ? segmentStart : rangeStart;
            Instant intersectionEnd = rangeEnd.isAfter(segmentEnd) ? segmentEnd : rangeEnd;

            if (intersectionStart.isBefore(intersectionEnd)) {
                if (!windows.isEmpty() && windows.getLast().toExclusive().equals(intersectionStart)) {
                    intersectionStart = windows.removeLast().fromInclusive();
                }
                windows.add(new Window(intersectionStart, intersectionEnd));
            }
            segmentStart = segmentEnd;
        }
        return List.copyOf(windows);
    }

    public record Window(Instant fromInclusive, Instant toExclusive) {}
}

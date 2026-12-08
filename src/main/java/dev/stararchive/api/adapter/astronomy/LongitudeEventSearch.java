package dev.stararchive.api.adapter.astronomy;

import dev.stararchive.api.domain.ZodiacMotion.Direction;
import dev.stararchive.api.domain.ZodiacMotion.Sign;
import dev.stararchive.api.domain.ZodiacMotion.StationType;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongPredicate;
import java.util.function.LongToDoubleFunction;

final class LongitudeEventSearch {
    private static final long STEP_MILLIS = Duration.ofHours(12).toMillis();
    private static final long RATE_HALF_WINDOW_MILLIS = Duration.ofMinutes(5).toMillis();
    private static final Sign[] SIGNS = Sign.values();

    private final LongToDoubleFunction longitude;

    LongitudeEventSearch(LongToDoubleFunction longitude) {
        this.longitude = longitude;
    }

    Direction directionAt(long at) {
        double advance = longitude.applyAsDouble(at + RATE_HALF_WINDOW_MILLIS)
                - longitude.applyAsDouble(at - RATE_HALF_WINDOW_MILLIS);
        return Math.IEEEremainder(advance, 360) < 0 ? Direction.RETROGRADE : Direction.DIRECT;
    }

    List<Turn> stations(long from, long to) {
        var stations = new ArrayList<Turn>();
        var direction = directionAt(from);
        for (long left = from; left < to; ) {
            long right = Math.min(to, left + STEP_MILLIS);
            var next = directionAt(right);
            if (direction != next) {
                long at = firstChange(left, right, sample -> directionAt(sample) == next);
                var type = next == Direction.RETROGRADE ? StationType.RETROGRADE_START : StationType.RETROGRADE_END;
                stations.add(new Turn(at, type));
                direction = next;
            }
            left = right;
        }
        return stations;
    }

    List<Crossing> ingresses(long from, long to, List<Turn> stations) {
        var crossings = new ArrayList<Crossing>();
        long start = from;
        // Mercury can cross the same boundary twice between coarse samples near a station.
        for (var station : stations) {
            findCrossings(start, station.epochMillis(), crossings);
            start = station.epochMillis();
        }
        findCrossings(start, to, crossings);
        return crossings;
    }

    private void findCrossings(long from, long to, List<Crossing> crossings) {
        int sign = signAt(from);
        for (long left = from; left < to; ) {
            long right = Math.min(to, left + STEP_MILLIS);
            int next = signAt(right);
            if (sign != next) {
                long at = firstChange(left, right, sample -> signAt(sample) == next);
                var direction = (sign + 1) % SIGNS.length == next ? Direction.DIRECT : Direction.RETROGRADE;
                crossings.add(new Crossing(at, SIGNS[sign], SIGNS[next], direction));
                sign = next;
            }
            left = right;
        }
    }

    private int signAt(long at) {
        return (int) (longitude.applyAsDouble(at) / 30.0);
    }

    private static long firstChange(long before, long after, LongPredicate changed) {
        while (after - before > 1) {
            long middle = before + (after - before) / 2;
            if (changed.test(middle)) {
                after = middle;
            } else {
                before = middle;
            }
        }
        return after;
    }

    record Crossing(long epochMillis, Sign from, Sign to, Direction direction) {}

    record Turn(long epochMillis, StationType type) {}
}

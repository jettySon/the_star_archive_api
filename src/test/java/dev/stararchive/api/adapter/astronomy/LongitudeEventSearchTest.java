package dev.stararchive.api.adapter.astronomy;

import static org.assertj.core.api.Assertions.assertThat;

import dev.stararchive.api.domain.ZodiacMotion.Direction;
import dev.stararchive.api.domain.ZodiacMotion.Sign;
import dev.stararchive.api.domain.ZodiacMotion.StationType;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class LongitudeEventSearchTest {
    private static final long HOUR = Duration.ofHours(1).toMillis();

    @Test
    void crossingZeroDegreesInTheForwardDirectionDoesNotLookRetrograde() {
        var search = new LongitudeEventSearch(at -> (359.9 + 0.2 * at / HOUR) % 360);
        assertThat(search.directionAt(HOUR / 2)).isEqualTo(Direction.DIRECT);
        assertThat(search.ingresses(0, HOUR, List.of())).singleElement().satisfies(crossing -> {
            assertThat(crossing.from()).isEqualTo(Sign.PISCES);
            assertThat(crossing.to()).isEqualTo(Sign.ARIES);
            assertThat(crossing.direction()).isEqualTo(Direction.DIRECT);
            assertThat(crossing.epochMillis()).isEqualTo(HOUR / 2);
        });
    }

    @Test
    void retainsBothCrossingsNearAStationEvenWhenTheOuterSamplesAreInTheSameSign() {
        var search = new LongitudeEventSearch(at -> {
            double hoursFromStation = (at - 6 * HOUR) / (double) HOUR;
            return 150.002 - 0.02 * hoursFromStation * hoursFromStation;
        });
        var stations = search.stations(0, 12 * HOUR);
        assertThat(stations).extracting(LongitudeEventSearch.Turn::type).containsExactly(StationType.RETROGRADE_START);
        var crossings = search.ingresses(0, 12 * HOUR, stations);
        assertThat(crossings).extracting(LongitudeEventSearch.Crossing::direction)
                .containsExactly(Direction.DIRECT, Direction.RETROGRADE);
        assertThat(crossings).extracting(LongitudeEventSearch.Crossing::to).containsExactly(Sign.VIRGO, Sign.LEO);
        assertThat(crossings.getFirst().epochMillis()).isLessThan(stations.getFirst().epochMillis());
        assertThat(crossings.getLast().epochMillis()).isGreaterThan(stations.getFirst().epochMillis());
    }
}

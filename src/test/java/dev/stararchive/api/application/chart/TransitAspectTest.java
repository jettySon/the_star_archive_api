package dev.stararchive.api.application.chart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.stararchive.api.application.chart.TransitService.Aspect;
import dev.stararchive.api.domain.CelestialPosition;
import dev.stararchive.api.domain.CelestialPosition.Body;
import dev.stararchive.api.domain.CelestialPosition.Provenance;
import java.time.Instant;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class TransitAspectTest {
    @ParameterizedTest
    @CsvSource({
            "359,1,CONJUNCTION,2,2",
            "3,0,CONJUNCTION,3,3",
            "1,359,CONJUNCTION,2,2",
            "300,0,SEXTILE,60,0",
            "90,0,SQUARE,90,0",
            "120,0,TRINE,120,0",
            "177,0,OPPOSITION,177,3"
    })
    void recognizesMajorAnglesAndUsesShortestCircularDistance(double transit, double natal, Aspect aspect,
                                                               double separation, double orb) {
        var result = TransitService.match(position(Body.SUN, transit), position(Body.MOON, natal)).orElseThrow();
        assertThat(result.aspect()).isEqualTo(aspect);
        assertThat(result.separationDeg()).isCloseTo(separation, within(1e-12));
        assertThat(result.orbDeg()).isCloseTo(orb, within(1e-12));
        assertThat(result.transitBody()).isEqualTo(Body.SUN);
        assertThat(result.natalBody()).isEqualTo(Body.MOON);
    }

    @ParameterizedTest
    @ValueSource(doubles = {3.00001, 56.99999, 93.00001, 116.99999, 176.99999, 356.99999})
    void excludesAnglesOutsideTheOrb(double longitude) {
        assertThat(TransitService.match(position(Body.SUN, longitude), position(Body.MOON, 0))).isEmpty();
    }

    private static CelestialPosition position(Body body, double longitude) {
        return new CelestialPosition(Instant.EPOCH, body, longitude, 0, Provenance.SYNTHETIC);
    }
}

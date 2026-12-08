package dev.stararchive.api;

import dev.stararchive.api.application.calendar.CelestialCalendarService;
import dev.stararchive.api.application.calendar.LunarCalendarService;
import dev.stararchive.api.application.chart.ChartPreviewService;
import dev.stararchive.api.application.chart.TransitService;
import dev.stararchive.api.application.port.EphemerisPort;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class ApiApplication {
    public static void main(String[] args) {
        SpringApplication.run(ApiApplication.class, args);
    }

    @Bean
    ChartPreviewService chartPreviewService(EphemerisPort ephemeris) {
        return new ChartPreviewService(ephemeris);
    }

    @Bean
    LunarCalendarService lunarCalendarService(EphemerisPort ephemeris) {
        return new LunarCalendarService(ephemeris);
    }

    @Bean
    CelestialCalendarService celestialCalendarService(EphemerisPort ephemeris) {
        return new CelestialCalendarService(ephemeris);
    }

    @Bean
    TransitService transitService(EphemerisPort ephemeris) {
        return new TransitService(ephemeris);
    }
}

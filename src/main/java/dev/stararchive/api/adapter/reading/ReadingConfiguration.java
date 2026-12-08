package dev.stararchive.api.adapter.reading;

import dev.stararchive.api.application.chart.ChartPreviewService;
import dev.stararchive.api.application.chart.TransitService;
import dev.stararchive.api.application.draw.TarotDrawService;
import dev.stararchive.api.application.port.EphemerisPort;
import dev.stararchive.api.application.port.KnowledgeReleasePort;
import dev.stararchive.api.application.reading.ReadingService;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class ReadingConfiguration {
    @Bean
    ReadingService readingService(TarotDrawService draws, ChartPreviewService charts, TransitService transits,
                                  EphemerisPort ephemeris, KnowledgeReleasePort knowledge) {
        return new ReadingService(draws, charts, transits, ephemeris, knowledge, new InMemoryReadingSnapshots(),
                Clock.systemUTC());
    }
}

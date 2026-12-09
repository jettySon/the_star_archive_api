package dev.stararchive.api.adapter.reading;

import dev.stararchive.api.application.chart.ChartPreviewService;
import dev.stararchive.api.application.chart.TransitService;
import dev.stararchive.api.application.draw.FortuneDrawService;
import dev.stararchive.api.application.draw.TarotDrawService;
import dev.stararchive.api.application.draw.ThreeCardDrawService;
import dev.stararchive.api.application.port.EphemerisPort;
import dev.stararchive.api.application.port.KnowledgeReleasePort;
import dev.stararchive.api.application.reading.FortuneReadingService;
import dev.stararchive.api.application.reading.ReadingService;
import dev.stararchive.api.application.reading.ThreeCardReadingService;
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

    @Bean
    FortuneReadingService fortuneReadingService(FortuneDrawService draws, EphemerisPort ephemeris,
                                                KnowledgeReleasePort knowledge) {
        return new FortuneReadingService(draws, ephemeris, knowledge, new InMemoryFortuneReadingSnapshots(),
                Clock.systemUTC());
    }

    @Bean
    ThreeCardReadingService threeCardReadingService(ThreeCardDrawService draws, ChartPreviewService charts,
                                                     TransitService transits, EphemerisPort ephemeris,
                                                     KnowledgeReleasePort knowledge) {
        return new ThreeCardReadingService(draws, charts, transits, ephemeris, knowledge,
                new InMemoryThreeCardReadingSnapshots(), Clock.systemUTC());
    }
}

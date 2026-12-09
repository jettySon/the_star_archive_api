package dev.stararchive.api.adapter.draw;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.stararchive.api.application.draw.FortuneDrawService;
import dev.stararchive.api.application.port.FortuneDrawStore;
import dev.stararchive.api.application.draw.TarotDrawService;
import dev.stararchive.api.application.draw.ThreeCardDrawService;
import dev.stararchive.api.application.port.TarotDrawSessionStore;
import dev.stararchive.api.application.port.ThreeCardDrawStore;
import dev.stararchive.api.domain.TarotDeck;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;

@Configuration(proxyBeanMethods = false)
class TarotDrawConfiguration {
    @Bean
    @Profile("!mysql")
    TarotDrawSessionStore inMemoryTarotDrawSessionStore() {
        return new InMemoryTarotDrawSessionStore();
    }

    @Bean
    @Profile("mysql")
    TarotDrawSessionStore jdbcTarotDrawSessionStore(JdbcClient jdbc, ObjectMapper mapper) {
        return new JdbcTarotDrawSessionStore(jdbc, mapper);
    }

    @Bean
    @Profile("!mysql")
    ThreeCardDrawStore inMemoryThreeCardDrawStore() {
        return new InMemoryThreeCardDrawStore();
    }

    @Bean
    @Profile("mysql")
    ThreeCardDrawStore jdbcThreeCardDrawStore(JdbcClient jdbc, ObjectMapper mapper) {
        return new JdbcThreeCardDrawStore(jdbc, mapper);
    }

    @Bean
    @Profile("!mysql")
    FortuneDrawStore inMemoryFortuneDrawStore() {
        return new InMemoryFortuneDrawStore();
    }

    @Bean
    @Profile("mysql")
    FortuneDrawStore jdbcFortuneDrawStore(JdbcClient jdbc, ObjectMapper mapper) {
        return new JdbcFortuneDrawStore(jdbc, mapper);
    }

    @Bean
    FortuneDrawService fortuneDrawService(TarotDeck deck, FortuneDrawStore sessions) {
        return new FortuneDrawService(deck, Clock.systemUTC(), new SecureRandom(), sessions);
    }

    @Bean
    TarotDeck tarotDeck(ObjectMapper mapper) throws IOException {
        try (var stream = new ClassPathResource("tarot/star-archive-1.json").getInputStream()) {
            return mapper.readValue(stream, TarotDeck.class);
        }
    }

    @Bean
    TarotDrawService tarotDrawService(TarotDeck deck, TarotDrawSessionStore sessions) {
        return new TarotDrawService(deck, Clock.systemUTC(), new SecureRandom(), sessions);
    }

    @Bean
    ThreeCardDrawService threeCardDrawService(TarotDeck deck, ThreeCardDrawStore sessions) {
        return new ThreeCardDrawService(deck, Clock.systemUTC(), new SecureRandom(), sessions);
    }
}

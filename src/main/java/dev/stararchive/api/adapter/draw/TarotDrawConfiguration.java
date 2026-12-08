package dev.stararchive.api.adapter.draw;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.stararchive.api.application.draw.TarotDrawService;
import dev.stararchive.api.application.port.TarotDrawSessionStore;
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
    TarotDrawService tarotDrawService(ObjectMapper mapper, TarotDrawSessionStore sessions) throws IOException {
        try (var stream = new ClassPathResource("tarot/star-archive-1.json").getInputStream()) {
            var deck = mapper.readValue(stream, TarotDeck.class);
            return new TarotDrawService(deck, Clock.systemUTC(), new SecureRandom(), sessions);
        }
    }
}

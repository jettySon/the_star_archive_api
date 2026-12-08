package dev.stararchive.api.adapter.draw;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.json.JsonMapper;
import dev.stararchive.api.application.draw.TarotDrawService;
import dev.stararchive.api.application.draw.TarotDrawService.Failure;
import dev.stararchive.api.application.draw.TarotDrawService.Rejection;
import dev.stararchive.api.domain.TarotDeck;
import dev.stararchive.api.domain.TarotDrawSession.Card;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Random;
import org.junit.jupiter.api.Test;

class TarotDrawLifetimeTest {
    @Test
    void fixesAllHiddenCardsAndExpiresAtTheRecordedInstant() throws Exception {
        TarotDeck deck;
        try (var json = getClass().getResourceAsStream("/tarot/star-archive-1.json")) {
            deck = JsonMapper.builder().build().readValue(json, TarotDeck.class);
        }
        var store = new InMemoryTarotDrawSessionStore();
        var now = Instant.parse("2026-12-08T03:00:00.123Z");
        var clock = Clock.fixed(now, ZoneOffset.UTC);
        var draws = new TarotDrawService(deck, clock, new Random(37), store);

        var created = draws.create();
        assertThat(created.expiresAt()).isEqualTo(now.plusSeconds(1800));
        var hidden = store.findActive(created.sessionId(), now).orElseThrow();
        assertThat(hidden.layout()).extracting(Card::cardId).containsExactlyInAnyOrderElementsOf(deck.cardIds());
        assertThat(hidden.layout()).extracting(Card::cardId).doesNotContainSequence(deck.cardIds());
        var first = hidden.layout().getFirst();
        var confirmed = draws.select(created.sessionId(), 1).selection();
        assertThat(confirmed.cardId()).isEqualTo(first.cardId());
        assertThat(confirmed.orientation()).isEqualTo(first.orientation());

        var justBefore = new TarotDrawService(deck, Clock.offset(clock, Duration.ofMillis(1_799_999)),
                new Random(1), store);
        assertThat(justBefore.read(created.sessionId()).selection()).isEqualTo(confirmed);

        var expired = new TarotDrawService(deck, Clock.offset(clock, Duration.ofMinutes(30)), new Random(1), store);
        assertThatThrownBy(() -> expired.read(created.sessionId())).isInstanceOfSatisfying(
                Rejection.class, rejection -> assertThat(rejection.failure()).isEqualTo(Failure.NOT_FOUND));
        assertThatThrownBy(() -> expired.select(created.sessionId(), 1)).isInstanceOfSatisfying(
                Rejection.class, rejection -> assertThat(rejection.failure()).isEqualTo(Failure.NOT_FOUND));
    }
}

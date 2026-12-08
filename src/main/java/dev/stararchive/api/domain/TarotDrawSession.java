package dev.stararchive.api.domain;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record TarotDrawSession(UUID id, String deckVersion, Instant expiresAt,
                               List<Card> layout, Integer selectedPosition) {
    public TarotDrawSession {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(expiresAt, "expiresAt");
        layout = List.copyOf(layout);
        TarotDeck.validate(deckVersion, layout.stream().map(Card::cardId).toList());
        if (selectedPosition != null && !validPosition(selectedPosition)) {
            throw new IllegalArgumentException("Selected position must be between 1 and 78.");
        }
    }

    public static boolean validPosition(int position) {
        return position >= 1 && position <= TarotDeck.CARD_COUNT;
    }

    public boolean activeAt(Instant now) {
        return expiresAt.isAfter(now);
    }

    public TarotDrawSession selectFirst(int position) {
        return selectedPosition == null ? new TarotDrawSession(id, deckVersion, expiresAt, layout, position) : this;
    }

    public record Card(String cardId, TarotOrientation orientation) {
        public Card {
            Objects.requireNonNull(orientation, "orientation");
        }
    }
}

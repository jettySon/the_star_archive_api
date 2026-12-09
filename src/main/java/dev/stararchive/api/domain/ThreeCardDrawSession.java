package dev.stararchive.api.domain;

import dev.stararchive.api.domain.TarotDrawSession.Card;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record ThreeCardDrawSession(UUID id, String deckVersion, Instant expiresAt, List<Card> layout,
                                   List<Integer> selectedPositions) {
    public static final int CARD_COUNT = 3;

    public ThreeCardDrawSession {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(expiresAt, "expiresAt");
        layout = List.copyOf(layout);
        TarotDeck.validate(deckVersion, layout.stream().map(Card::cardId).toList());
        selectedPositions = List.copyOf(selectedPositions);
        if (!selectedPositions.isEmpty() && !validSelection(selectedPositions)) {
            throw new IllegalArgumentException("Choose three distinct positions from 1 to 78.");
        }
    }

    public static boolean validSelection(List<Integer> positions) {
        return positions != null && positions.size() == CARD_COUNT
                && positions.stream().allMatch(position -> position != null && TarotDrawSession.validPosition(position))
                && new HashSet<>(positions).size() == CARD_COUNT;
    }

    public boolean activeAt(Instant now) {
        return expiresAt.isAfter(now);
    }

    public ThreeCardDrawSession selectFirst(List<Integer> positions) {
        return selectedPositions.isEmpty()
                ? new ThreeCardDrawSession(id, deckVersion, expiresAt, layout, positions) : this;
    }

    public enum SpreadPosition { PAST, PRESENT, NEXT_STEP }
}

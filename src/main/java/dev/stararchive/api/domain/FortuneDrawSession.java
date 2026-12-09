package dev.stararchive.api.domain;

import dev.stararchive.api.domain.TarotDrawSession.Card;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record FortuneDrawSession(UUID id, FortuneType fortuneType, String deckVersion, Instant expiresAt, List<Card> layout,
                                   List<Integer> selectedPositions) {
    public FortuneDrawSession {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(fortuneType, "fortuneType");
        Objects.requireNonNull(expiresAt, "expiresAt");
        layout = List.copyOf(layout);
        TarotDeck.validate(deckVersion, layout.stream().map(Card::cardId).toList());
        selectedPositions = List.copyOf(selectedPositions);
        if (!selectedPositions.isEmpty() && !validSelection(fortuneType, selectedPositions)) {
            throw new IllegalArgumentException("Choose distinct positions from 1 to 78 in the required count.");
        }
    }

    public static boolean validSelection(FortuneType type, List<Integer> positions) {
        int count = type.roles().size();
        return positions != null && positions.size() == count
                && positions.stream().allMatch(position -> position != null && TarotDrawSession.validPosition(position))
                && new HashSet<>(positions).size() == count;
    }

    public boolean activeAt(Instant now) {
        return expiresAt.isAfter(now);
    }

    public FortuneDrawSession selectFirst(List<Integer> positions) {
        return selectedPositions.isEmpty()
                ? new FortuneDrawSession(id, fortuneType, deckVersion, expiresAt, layout, positions) : this;
    }
}

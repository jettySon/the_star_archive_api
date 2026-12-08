package dev.stararchive.api.domain;

import java.util.HashSet;
import java.util.List;
import java.util.regex.Pattern;

public record TarotDeck(String version, List<String> cardIds) {
    public static final int CARD_COUNT = 78;
    private static final Pattern CARD_ID = Pattern.compile(
            "MA(?:0[0-9]|1[0-9]|2[01])|(?:WA|CU|SW|PE)(?:0[1-9]|10|PA|KN|QU|KI)");

    public TarotDeck {
        cardIds = List.copyOf(cardIds);
        validate(version, cardIds);
    }

    static void validate(String version, List<String> cardIds) {
        if (version == null || version.isBlank() || version.length() > 64) {
            throw new IllegalArgumentException("A tarot deck version of at most 64 characters is required.");
        }
        if (cardIds.size() != CARD_COUNT || new HashSet<>(cardIds).size() != CARD_COUNT
                || !cardIds.stream().allMatch(TarotDeck::validCardId)) {
            throw new IllegalArgumentException("The tarot deck needs all 78 distinct card IDs.");
        }
    }

    public static boolean validCardId(String id) {
        return id != null && CARD_ID.matcher(id).matches();
    }
}

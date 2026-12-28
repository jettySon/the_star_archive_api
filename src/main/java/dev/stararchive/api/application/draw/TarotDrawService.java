package dev.stararchive.api.application.draw;

import dev.stararchive.api.application.port.TarotDrawSessionStore;
import dev.stararchive.api.domain.TarotDeck;
import dev.stararchive.api.domain.TarotDrawSession;
import dev.stararchive.api.domain.TarotDrawSession.Card;
import dev.stararchive.api.domain.TarotOrientation;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.random.RandomGenerator;

public final class TarotDrawService {
    static final Duration SESSION_LIFETIME = Duration.ofMinutes(30);

    private static final double REVERSED_PROBABILITY = 0.30;

    private final TarotDeck deck;
    private final Clock clock;
    private final RandomGenerator random;
    private final TarotDrawSessionStore sessions;

    public TarotDrawService(TarotDeck deck, Clock clock, RandomGenerator random, TarotDrawSessionStore sessions) {
        this.deck = deck;
        this.clock = clock;
        this.random = random;
        this.sessions = sessions;
    }

    public DrawView create() {
        var layout = shuffledLayout(deck, random);
        Instant now = now();
        var session = new TarotDrawSession(UUID.randomUUID(), deck.version(), now.plus(SESSION_LIFETIME), layout, null);
        sessions.create(session, now);
        return view(session);
    }

    static List<Card> shuffledLayout(TarotDeck deck, RandomGenerator random) {
        var layout = new ArrayList<Card>(TarotDeck.CARD_COUNT);
        for (var cardId : deck.cardIds()) {
            var orientation = random.nextDouble() < REVERSED_PROBABILITY
                    ? TarotOrientation.REVERSED : TarotOrientation.UPRIGHT;
            layout.add(new Card(cardId, orientation));
        }
        Collections.shuffle(layout, random);
        return layout;
    }

    public DrawView read(UUID sessionId) {
        return view(sessions.findActive(sessionId, now()).orElseThrow(() -> new Rejection(Failure.NOT_FOUND)));
    }

    public DrawView select(UUID sessionId, int position) {
        if (!TarotDrawSession.validPosition(position)) {
            throw new Rejection(Failure.INVALID_POSITION);
        }
        var session = sessions.selectFirst(sessionId, position, now())
                .orElseThrow(() -> new Rejection(Failure.NOT_FOUND));
        if (session.selectedPosition() != position) {
            throw new Rejection(Failure.ALREADY_SELECTED);
        }
        return view(session);
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MILLIS);
    }

    private static DrawView view(TarotDrawSession session) {
        var position = session.selectedPosition();
        Selection selection = null;
        if (position != null) {
            var selectedCard = session.layout().get(position - 1);
            selection = new Selection(position, selectedCard.cardId(), selectedCard.orientation());
        }
        return new DrawView(session.id(), session.deckVersion(), session.expiresAt(), session.layout().size(),
                selection == null ? State.OPEN : State.SELECTED, selection);
    }

    public record DrawView(UUID sessionId, String deckVersion, Instant expiresAt, int positionCount,
                           State state, Selection selection) {}

    public record Selection(int position, String cardId, TarotOrientation orientation) {}

    public enum State { OPEN, SELECTED }

    public enum Failure { INVALID_POSITION, NOT_FOUND, ALREADY_SELECTED }

    public static final class Rejection extends RuntimeException {
        private final Failure failure;

        public Rejection(Failure failure) {
            super(failure.name());
            this.failure = failure;
        }

        public Failure failure() {
            return failure;
        }
    }
}

package dev.stararchive.api.application.draw;

import dev.stararchive.api.application.draw.TarotDrawService.Failure;
import dev.stararchive.api.application.draw.TarotDrawService.Rejection;
import dev.stararchive.api.application.draw.TarotDrawService.Selection;
import dev.stararchive.api.application.draw.TarotDrawService.State;
import dev.stararchive.api.application.port.FortuneDrawStore;
import dev.stararchive.api.domain.TarotDeck;
import dev.stararchive.api.domain.FortuneDrawSession;
import dev.stararchive.api.domain.FortuneType;
import dev.stararchive.api.domain.FortuneType.Role;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.random.RandomGenerator;

public final class FortuneDrawService {
    private final TarotDeck deck;
    private final Clock clock;
    private final RandomGenerator random;
    private final FortuneDrawStore sessions;

    public FortuneDrawService(TarotDeck deck, Clock clock, RandomGenerator random, FortuneDrawStore sessions) {
        this.deck = deck;
        this.clock = clock;
        this.random = random;
        this.sessions = sessions;
    }

    public DrawView create(FortuneType type) {
        var layout = TarotDrawService.shuffledLayout(deck, random);
        var now = now();
        var session = new FortuneDrawSession(UUID.randomUUID(), type, deck.version(),
                now.plus(TarotDrawService.SESSION_LIFETIME), layout, List.of());
        sessions.create(session, now);
        return view(session);
    }

    public DrawView read(UUID id) {
        return view(sessions.findActive(id, now()).orElseThrow(() -> new Rejection(Failure.NOT_FOUND)));
    }

    public DrawView select(UUID id, List<Integer> positions) {
        var now = now();
        var current = sessions.findActive(id, now).orElseThrow(() -> new Rejection(Failure.NOT_FOUND));
        if (!FortuneDrawSession.validSelection(current.fortuneType(), positions)) {
            throw new Rejection(Failure.INVALID_POSITION);
        }
        var selection = List.copyOf(positions);
        var session = sessions.selectFirst(id, selection, now).orElseThrow(() -> new Rejection(Failure.NOT_FOUND));
        if (!session.selectedPositions().equals(selection)) {
            throw new Rejection(Failure.ALREADY_SELECTED);
        }
        return view(session);
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MILLIS);
    }

    private static DrawView view(FortuneDrawSession session) {
        var positions = session.selectedPositions();
        var spreadOrder = session.fortuneType().roles();
        var selections = new ArrayList<SpreadSelection>(positions.size());
        for (int index = 0; index < positions.size(); index++) {
            int position = positions.get(index);
            var card = session.layout().get(position - 1);
            selections.add(new SpreadSelection(spreadOrder.get(index),
                    new Selection(position, card.cardId(), card.orientation())));
        }
        return new DrawView(session.id(), session.deckVersion(), session.expiresAt(), session.layout().size(),
                session.fortuneType(), spreadOrder,
                selections.isEmpty() ? State.OPEN : State.SELECTED, List.copyOf(selections));
    }

    public record DrawView(UUID sessionId, String deckVersion, Instant expiresAt, int positionCount,
                           FortuneType fortuneType, List<Role> roles, State state, List<SpreadSelection> selections) {}

    public record SpreadSelection(Role role, Selection card) {}
}

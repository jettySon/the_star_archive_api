package dev.stararchive.api.application.reading;

import dev.stararchive.api.domain.ZodiacMotion.Sign;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record FortuneReadingRequest(UUID requestId, UUID drawSessionId, Instant at, ReadingTopic topic,
                                    Natal natal) {

    public FortuneReadingRequest {
        Objects.requireNonNull(requestId);
        Objects.requireNonNull(drawSessionId);
        Objects.requireNonNull(topic);
        Objects.requireNonNull(natal);
    }

    public record Natal(Sign sunSign, Sign moonSign, Double moonLongitudeDeg) {
        public Natal {
            Objects.requireNonNull(sunSign);
            if (moonLongitudeDeg != null && (!Double.isFinite(moonLongitudeDeg)
                    || moonLongitudeDeg < 0 || moonLongitudeDeg >= 360 || moonSign != null)) {
                throw new IllegalArgumentException("Provide a single valid natal Moon value.");
            }
        }

        Sign effectiveMoonSign() {
            return moonLongitudeDeg == null ? moonSign : Sign.values()[(int) (moonLongitudeDeg / 30)];
        }
    }
}

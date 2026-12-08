package dev.stararchive.api.application.reading;

import dev.stararchive.api.application.chart.BirthInput;
import java.time.Instant;
import java.util.UUID;

public record ReadingRequest(UUID requestId, UUID drawSessionId, Instant at, String question,
                             ReadingTopic topic, BirthInput birth) {}

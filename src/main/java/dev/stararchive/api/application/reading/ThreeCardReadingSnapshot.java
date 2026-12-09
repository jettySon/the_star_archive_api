package dev.stararchive.api.application.reading;

import dev.stararchive.api.application.draw.TarotDrawService.Selection;
import dev.stararchive.api.application.reading.ReadingSnapshot.Evidence;
import dev.stararchive.api.application.reading.ReadingSnapshot.Limitation;
import dev.stararchive.api.application.reading.ReadingSnapshot.MoonFact;
import dev.stararchive.api.application.reading.ReadingSnapshot.TextBlock;
import dev.stararchive.api.application.reading.ReadingSnapshot.TopicOrigin;
import dev.stararchive.api.application.reading.ReadingSnapshot.TransitFact;
import dev.stararchive.api.application.reading.ReadingSnapshot.Versions;
import dev.stararchive.api.domain.KnowledgeContent.Source;
import dev.stararchive.api.domain.ThreeCardDrawSession.SpreadPosition;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ThreeCardReadingSnapshot(
        UUID readingId, Instant expiresAt, Instant referenceAt, ReadingTopic topic, TopicOrigin topicOrigin,
        String birthTimePrecision, String purpose, String spread, Versions versions, MoonFact moon,
        List<TransitFact> transits, List<CardReading> cards, List<Evidence> astrology, List<Source> sources,
        List<Limitation> limitations, TextBlock reflection) {

    public record CardReading(SpreadPosition spreadPosition, Selection card, Evidence interpretation,
                              String reflection, List<Limitation> limitations) {}
}

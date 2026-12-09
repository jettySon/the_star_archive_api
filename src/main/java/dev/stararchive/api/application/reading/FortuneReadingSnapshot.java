package dev.stararchive.api.application.reading;

import dev.stararchive.api.application.draw.TarotDrawService.Selection;
import dev.stararchive.api.application.reading.ReadingSnapshot.Evidence;
import dev.stararchive.api.application.reading.ReadingSnapshot.Limitation;
import dev.stararchive.api.application.reading.ReadingSnapshot.MoonFact;
import dev.stararchive.api.application.reading.ReadingSnapshot.TransitFact;
import dev.stararchive.api.domain.CelestialPosition.Body;
import dev.stararchive.api.domain.FortuneType;
import dev.stararchive.api.domain.FortuneType.Role;
import dev.stararchive.api.domain.KnowledgeContent.Source;
import dev.stararchive.api.domain.ZodiacMotion.Sign;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record FortuneReadingSnapshot(UUID readingId, Instant expiresAt, FortuneType fortuneType, Period period,
                                     ReadingTopic topic, String purpose, Versions versions, Passage summary,
                                     List<CardDetail> cards, Passage synthesis, Celestial celestial,
                                     List<Evidence> evidence, List<Source> sources, List<Limitation> limitations,
                                     List<Reflection> reflections) {

    public record Period(String label, LocalDate startDate, LocalDate endDate, String timeZone, Instant referenceAt) {}

    public record Versions(String deck, String knowledge, String knowledgeSha256, String inference,
                           String templates, String ephemerisEngine, String ephemeris, String coordinateFrame,
                           String timeConvention, String aspectRuleSet) {}

    public record Passage(String text, List<String> evidenceIds) {}

    public record CardDetail(Role role, String roleLabel, Selection card, TarotInterpretationPolicy interpretationPolicy,
                             String symbolism, String roleMeaning,
                             String lifeExample, List<Passage> celestialConnections, List<String> evidenceIds) {}

    public record Celestial(List<NatalFact> natal, MoonFact dailyMoon, TransitFact dailyNatalMoonAspect) {}

    public record NatalFact(String id, Body body, Sign sign, String provenance) {}

    public record Reflection(Role role, String question, String action, List<String> evidenceIds) {}
}

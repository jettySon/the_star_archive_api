package dev.stararchive.api.application.reading;

import dev.stararchive.api.application.draw.TarotDrawService.Selection;
import dev.stararchive.api.domain.CelestialPosition.Body;
import dev.stararchive.api.domain.KnowledgeContent.Citation;
import dev.stararchive.api.domain.KnowledgeContent.Source;
import dev.stararchive.api.domain.LunarPhase.Phase;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ReadingSnapshot(
        UUID readingId, Instant expiresAt, Instant referenceAt, ReadingTopic topic, TopicOrigin topicOrigin,
        String birthTimePrecision, String purpose, Selection card, Versions versions, MoonFact moon,
        List<TransitFact> transits, List<Evidence> evidence, List<Source> sources, List<String> sharedThemes,
        List<Tension> tensions, List<Limitation> limitations, List<TextBlock> blocks) {

    public record Versions(String deck, String knowledge, String knowledgeSha256, String ephemerisEngine,
                           String ephemeris, String coordinateFrame, String timeConvention, String transitRuleSet,
                           String timeZoneRules, String inference, String templates) {}

    public record MoonFact(String id, Phase phase, double phaseLongitudeDeg, double illuminatedFraction) {}

    public record TransitFact(String id, Body transitBody, Body natalBody, String aspect,
                              double separationDeg, double aspectAngleDeg, double orbDeg) {}

    public record Evidence(String id, EvidenceKind kind, String text, List<String> tags, List<Citation> citations,
                           List<String> factIds) {}

    public record Tension(String tarotTag, String astrologyTag, String tarotEvidenceId, String astrologyEvidenceId) {}

    public record TextBlock(String kind, String text, List<String> evidenceIds, List<String> factIds) {}

    public enum TopicOrigin { QUESTION, EXPLICIT }

    public enum EvidenceKind { TAROT, ASTROLOGY }

    public enum Limitation {
        BIRTH_TIME_NOT_PROVIDED, CARD_NOT_IN_RELEASE, TAROT_GENERAL_FALLBACK, TAROT_SITUATION_UNSUPPORTED,
        NO_MATCHING_ASTROLOGY_RULE, NO_SYMBOLIC_EVIDENCE
    }
}

package dev.stararchive.api.domain;

import java.net.URI;
import java.util.List;
import java.util.Map;

/** Symbolic reading content with its source trail. */
public record KnowledgeContent(List<Source> sources, List<TarotMeaning> tarot, List<AstrologyRule> astrology) {
    public KnowledgeContent {
        sources = List.copyOf(sources);
        tarot = List.copyOf(tarot);
        astrology = List.copyOf(astrology);
    }

    public record Source(String id, String author, String title, String edition, URI url) {}

    public record Citation(String sourceId, String locator) {}

    public record TarotMeaning(String cardId, Orientation orientation, String summary, List<String> tags,
                               List<Citation> citations, Map<Situation, SituationMeaning> situations) {
        public TarotMeaning {
            tags = List.copyOf(tags);
            citations = List.copyOf(citations);
            situations = Map.copyOf(situations);
        }
    }

    public record AstrologyRule(String id, String trigger, String summary, List<String> tags,
                                List<Citation> citations) {
        public AstrologyRule {
            tags = List.copyOf(tags);
            citations = List.copyOf(citations);
        }
    }

    public record SituationMeaning(SituationPolicy policy, String text) {}

    public enum Orientation { UPRIGHT, REVERSED }

    public enum Situation { ROMANCE, RECONNECTION, CAREER, MONEY, RELATIONSHIPS }

    public enum SituationPolicy { SPECIFIC, GENERAL_FALLBACK, UNSUPPORTED }
}

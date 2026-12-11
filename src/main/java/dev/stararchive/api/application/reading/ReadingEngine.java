package dev.stararchive.api.application.reading;

import dev.stararchive.api.application.chart.TransitService.TransitPreview;
import dev.stararchive.api.application.draw.TarotDrawService.DrawView;
import dev.stararchive.api.application.draw.TarotDrawService.Selection;
import dev.stararchive.api.application.draw.ThreeCardDrawService;
import dev.stararchive.api.application.port.EphemerisPort.Coverage;
import dev.stararchive.api.application.port.KnowledgeReleasePort.PublishedRelease;
import dev.stararchive.api.application.reading.ReadingSnapshot.Evidence;
import dev.stararchive.api.application.reading.ReadingSnapshot.EvidenceKind;
import dev.stararchive.api.application.reading.ReadingSnapshot.Limitation;
import dev.stararchive.api.application.reading.ReadingSnapshot.MoonFact;
import dev.stararchive.api.application.reading.ReadingSnapshot.Tension;
import dev.stararchive.api.application.reading.ReadingSnapshot.TextBlock;
import dev.stararchive.api.application.reading.ReadingSnapshot.TopicOrigin;
import dev.stararchive.api.application.reading.ReadingSnapshot.TransitFact;
import dev.stararchive.api.application.reading.ReadingSnapshot.Versions;
import dev.stararchive.api.application.reading.ThreeCardReadingSnapshot.CardReading;
import dev.stararchive.api.domain.KnowledgeContent.AstrologyRule;
import dev.stararchive.api.domain.KnowledgeContent.Source;
import dev.stararchive.api.domain.KnowledgeContent.TarotMeaning;
import dev.stararchive.api.domain.LunarPhase;
import dev.stararchive.api.domain.ThreeCardDrawSession.SpreadPosition;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

final class ReadingEngine {
    private static final String PURPOSE = "REFLECTION";
    private static final String INFERENCE_VERSION = "one-card-transit-v2";
    private static final String TEMPLATE_VERSION = "ko-reflection-v2";
    private static final String MOON_FACT_ID = "FACT:MOON";
    private static final int MAX_ASTROLOGY_EVIDENCE = 3;
    private static final Map<String, String> OPPOSING_TAGS = Map.of(
            "실행", "보류", "접근", "거리두기", "확장", "축소");

    ReadingSnapshot interpret(ReadingRequest request, DrawView draw, PublishedRelease release, Coverage coverage,
                              LunarPhase lunarPhase, TransitPreview transit, String timeZoneRules) {
        var topic = request.topic() == null ? ReadingTopic.infer(request.question()) : request.topic();
        var origin = request.topic() == null ? TopicOrigin.QUESTION : TopicOrigin.EXPLICIT;
        var limits = EnumSet.noneOf(Limitation.class);
        if (transit == null) {
            limits.add(Limitation.BIRTH_TIME_NOT_PROVIDED);
        }

        var facts = transitFacts(transit);
        var moon = new MoonFact(MOON_FACT_ID, lunarPhase.phase(), lunarPhase.phaseLongitudeDeg(),
                lunarPhase.illuminatedFraction());
        var tarot = tarotEvidence(draw.selection(), release, topic, limits);
        var astrology = astrologyEvidence(release.content().astrology(), moon, facts, tarot == null ? List.of() : tarot.tags());
        if (astrology.isEmpty()) {
            limits.add(Limitation.NO_MATCHING_ASTROLOGY_RULE);
        }

        var evidence = new ArrayList<Evidence>();
        if (tarot != null) {
            evidence.add(tarot);
        }
        evidence.addAll(astrology);
        if (evidence.isEmpty()) {
            limits.add(Limitation.NO_SYMBOLIC_EVIDENCE);
        }

        var tensions = tensions(tarot, astrology);
        Set<String> conflictedTags = new HashSet<>();
        for (var tension : tensions) {
            conflictedTags.add(tension.tarotTag());
            conflictedTags.add(tension.astrologyTag());
        }
        var common = tarot == null ? List.<String>of() : tarot.tags().stream()
                .filter(tag -> !conflictedTags.contains(tag))
                .filter(tag -> astrology.stream().anyMatch(item -> item.tags().contains(tag)))
                .toList();

        var versions = versions(draw.deckVersion(), release, coverage, transit, timeZoneRules,
                INFERENCE_VERSION, TEMPLATE_VERSION);
        String precision = birthTimePrecision(request, transit);

        return new ReadingSnapshot(request.requestId(), draw.expiresAt(), request.at(), topic, origin, precision,
                PURPOSE, draw.selection(), versions, moon, facts, List.copyOf(evidence), sources(release, evidence), common, tensions,
                List.copyOf(limits), blocks(topic, evidence, common, tensions, limits));
    }

    ThreeCardReadingSnapshot interpretSpread(ReadingRequest request, ThreeCardDrawService.DrawView draw,
                                             ReadingInputs.Context context) {
        var topic = request.topic() == null ? ReadingTopic.infer(request.question()) : request.topic();
        var origin = request.topic() == null ? TopicOrigin.QUESTION : TopicOrigin.EXPLICIT;
        var limits = EnumSet.noneOf(Limitation.class);
        if (context.transit() == null) {
            limits.add(Limitation.BIRTH_TIME_NOT_PROVIDED);
        }
        var moon = new MoonFact(MOON_FACT_ID, context.moon().phase(), context.moon().phaseLongitudeDeg(),
                context.moon().illuminatedFraction());
        var facts = transitFacts(context.transit());
        var cards = draw.selections().stream().map(selection -> {
            var cardLimits = EnumSet.noneOf(Limitation.class);
            var interpretation = tarotEvidence(selection.card(), context.release(), topic, cardLimits);
            return new CardReading(selection.spreadPosition(), selection.card(), interpretation,
                    spreadReflection(selection.spreadPosition()), List.copyOf(cardLimits));
        }).toList();

        var tarot = cards.stream().map(CardReading::interpretation).filter(Objects::nonNull).toList();
        var tarotTags = tarot.stream().flatMap(item -> item.tags().stream()).distinct().toList();
        var astrology = astrologyEvidence(context.release().content().astrology(), moon, facts, tarotTags);
        if (astrology.isEmpty()) {
            limits.add(Limitation.NO_MATCHING_ASTROLOGY_RULE);
        }
        var evidence = Stream.concat(tarot.stream(), astrology.stream()).toList();
        if (evidence.isEmpty()) {
            limits.add(Limitation.NO_SYMBOLIC_EVIDENCE);
        }
        var references = evidence.stream().map(Evidence::id).toList();
        var versions = versions(draw.deckVersion(), context.release(), context.coverage(), context.transit(),
                context.timeZoneRules(), "three-card-transit-v1", "ko-spread-reflection-v1");
        return new ThreeCardReadingSnapshot(request.requestId(), draw.expiresAt(), request.at(), topic, origin,
                birthTimePrecision(request, context.transit()), PURPOSE, draw.spread(), versions, moon, facts,
                cards, astrology, sources(context.release(), evidence), List.copyOf(limits),
                new TextBlock("REFLECTION", reflection(topic, references), references, List.of()));
    }

    private static String spreadReflection(SpreadPosition position) {
        return switch (position) {
            case PAST -> "지금 상황으로 이어진 경험 중 어떤 선택이나 반복이 기억나나요?";
            case PRESENT -> "지금 직접 확인할 수 있는 사실과 내게 중요한 요구는 무엇인가요?";
            case NEXT_STEP -> "앞으로 내가 조절할 수 있는 작은 행동을 하나 고른다면 무엇인가요?";
        };
    }

    static List<Source> sources(PublishedRelease release, List<Evidence> evidence) {
        var usedSources = new HashSet<String>();
        evidence.forEach(item -> item.citations().forEach(citation -> usedSources.add(citation.sourceId())));
        return release.content().sources().stream().filter(source -> usedSources.contains(source.id())).toList();
    }

    private static Versions versions(String deck, PublishedRelease release, Coverage coverage, TransitPreview transit,
                                     String timeZoneRules, String inference, String templates) {
        return new Versions(deck, release.version(), release.contentSha256(),
                coverage.engine(), coverage.engineVersion(), coverage.coordinateFrame(), coverage.timeConvention(),
                transit == null ? null : transit.ruleSet(), timeZoneRules, inference, templates);
    }

    private static String birthTimePrecision(ReadingRequest request, TransitPreview transit) {
        return transit != null ? transit.birthTimePrecision().name()
                : request.birth() != null ? "DATE_ONLY" : "NOT_PROVIDED";
    }

    static Evidence tarotEvidence(Selection card, PublishedRelease release, ReadingTopic topic,
                                           Set<Limitation> limits) {
        return tarotInterpretation(card, tarotMeaning(card, release), topic, limits).evidence();
    }

    static TarotMeaning tarotMeaning(Selection card, PublishedRelease release) {
        return release.content().tarot().stream()
                .filter(item -> item.cardId().equals(card.cardId()) && item.orientation() == card.orientation())
                .findFirst().orElse(null);
    }

    static TarotInterpretation tarotInterpretation(Selection card, TarotMeaning meaning, ReadingTopic topic,
                                                   Set<Limitation> limits) {
        if (meaning == null) {
            limits.add(Limitation.CARD_NOT_IN_RELEASE);
            return new TarotInterpretation(TarotInterpretationPolicy.CARD_NOT_IN_RELEASE, null);
        }

        String text = meaning.summary();
        var policy = TarotInterpretationPolicy.GENERAL;
        if (topic.situation() != null) {
            var context = meaning.situations().get(topic.situation());
            switch (context.policy()) {
                case SPECIFIC -> {
                    text = context.text();
                    policy = TarotInterpretationPolicy.SPECIFIC;
                }
                case GENERAL_FALLBACK -> {
                    limits.add(Limitation.TAROT_GENERAL_FALLBACK);
                    policy = TarotInterpretationPolicy.GENERAL_FALLBACK;
                }
                case UNSUPPORTED -> {
                    limits.add(Limitation.TAROT_SITUATION_UNSUPPORTED);
                    return new TarotInterpretation(TarotInterpretationPolicy.UNSUPPORTED, null);
                }
            }
        }
        var evidence = new Evidence("TAROT:" + card.cardId() + ":" + card.orientation(), EvidenceKind.TAROT,
                text, tags(meaning.tags()), meaning.citations(), List.of());
        return new TarotInterpretation(policy, evidence);
    }

    record TarotInterpretation(TarotInterpretationPolicy policy, Evidence evidence) {}

    private static List<TransitFact> transitFacts(TransitPreview transit) {
        if (transit == null) {
            return List.of();
        }
        return transit.matches().stream().map(match -> new TransitFact(
                "FACT:ASPECT:" + match.transitBody() + ":" + match.natalBody(),
                match.transitBody(), match.natalBody(), match.aspect().name(), match.separationDeg(),
                match.aspectAngleDeg(), match.orbDeg())).toList();
    }

    static List<Evidence> astrologyEvidence(List<AstrologyRule> rules, MoonFact moon,
                                                    List<TransitFact> transits, List<String> tarotTags) {
        var candidates = new ArrayList<Candidate>();
        for (var rule : rules) {
            var ruleTags = tags(rule.tags());
            int shared = (int) ruleTags.stream().filter(tarotTags::contains).count();
            var matchingTransit = transits.stream()
                    .filter(fact -> rule.trigger().equals("ASPECT." + fact.aspect()))
                    .findFirst();
            if (matchingTransit.isPresent()) {
                var fact = matchingTransit.get();
                candidates.add(new Candidate(rule, ruleTags, shared, fact.orbDeg(), fact.id()));
            } else if (rule.trigger().equals("LUNAR_PHASE." + moon.phase())) {
                candidates.add(new Candidate(rule, ruleTags, shared, Double.POSITIVE_INFINITY, moon.id()));
            }
        }

        return candidates.stream()
                .sorted(Comparator.comparingInt(Candidate::shared).reversed()
                        .thenComparingDouble(Candidate::orbDeg).thenComparing(candidate -> candidate.rule().id()))
                .limit(MAX_ASTROLOGY_EVIDENCE)
                .map(candidate -> new Evidence("ASTROLOGY:" + candidate.rule().id(), EvidenceKind.ASTROLOGY,
                        candidate.rule().summary(), candidate.tags(), candidate.rule().citations(),
                        List.of(candidate.factId())))
                .toList();
    }

    private static List<Tension> tensions(Evidence tarot, List<Evidence> astrology) {
        if (tarot == null) {
            return List.of();
        }
        var result = new ArrayList<Tension>();
        for (var item : astrology) {
            for (var tarotTag : tarot.tags()) {
                for (var astroTag : item.tags()) {
                    if (opposes(tarotTag, astroTag)) {
                        result.add(new Tension(tarotTag, astroTag, tarot.id(), item.id()));
                    }
                }
            }
        }
        return List.copyOf(result);
    }

    static boolean opposes(String first, String second) {
        return first.equals(OPPOSING_TAGS.get(second)) || second.equals(OPPOSING_TAGS.get(first));
    }

    static List<String> tags(List<String> tags) {
        return tagsInEditorialOrder(tags).stream().sorted().toList();
    }

    static List<String> tagsInEditorialOrder(List<String> tags) {
        return tags.stream().map(tag -> Normalizer.normalize(tag, Normalizer.Form.NFKC).strip()
                .toLowerCase(Locale.ROOT)).distinct().toList();
    }

    private static List<TextBlock> blocks(ReadingTopic topic, List<Evidence> evidence, List<String> common,
                                         List<Tension> tensions, Set<Limitation> limits) {
        var blocks = new ArrayList<TextBlock>();
        for (var item : evidence) {
            blocks.add(new TextBlock(item.kind().name(), item.text(), List.of(item.id()), item.factIds()));
        }

        if (!tensions.isEmpty()) {
            var tension = tensions.getFirst();
            blocks.add(new TextBlock("TENSION", "‘%s’와 ‘%s’가 함께 드러납니다. 각각 어떤 조건에서 필요한지 적어 보세요."
                    .formatted(tension.tarotTag(), tension.astrologyTag()),
                    List.of(tension.tarotEvidenceId(), tension.astrologyEvidenceId()), List.of()));
        }
        if (!common.isEmpty()) {
            var references = evidence.stream().filter(item -> item.tags().stream().anyMatch(common::contains))
                    .map(Evidence::id).toList();
            blocks.add(new TextBlock("SHARED_THEME", "카드와 천체 해석에서 함께 나온 주제는 %s입니다. 지금 상황과 맞닿는 부분을 찾아보세요."
                    .formatted(String.join(", ", common)), references, List.of()));
        }

        var references = evidence.stream().map(Evidence::id).toList();
        String limitation = limitationText(limits);
        if (limitation != null) {
            blocks.add(new TextBlock("LIMITATION", limitation, List.of(), List.of()));
        }
        blocks.add(new TextBlock("REFLECTION", reflection(topic, references), references,
                List.of()));
        return List.copyOf(blocks);
    }

    private static String limitationText(Set<Limitation> limits) {
        if (limits.contains(Limitation.NO_SYMBOLIC_EVIDENCE)) {
            return "이 질문에 적용할 수 있는 카드·천체 해석이 없습니다. 아래에는 스스로 상황을 돌아볼 질문을 제시합니다.";
        }
        if (limits.contains(Limitation.TAROT_SITUATION_UNSUPPORTED)) {
            return "이 주제에 맞는 카드 해석이 없어 천체의 상징 해석만 제시합니다.";
        }
        if (limits.contains(Limitation.TAROT_GENERAL_FALLBACK)) {
            return "이 주제에 맞춘 카드 문장이 없어 카드의 기본 해석을 제시합니다.";
        }
        return null;
    }

    private static String reflection(ReadingTopic topic, List<String> evidenceIds) {
        var options = switch (topic) {
            case ROMANCE -> List.of("지금 관계에서 직접 확인하고 싶은 바람은 무엇인가요?",
                    "서로 편안하게 말할 수 있는 경계는 무엇인가요?");
            case RECONNECTION -> List.of("이 관계를 떠올릴 때 내 일상에서 지키고 싶은 것은 무엇인가요?",
                    "상대가 직접 표현한 의사와 내가 지키고 싶은 경계는 각각 무엇인가요?");
            case CAREER -> List.of("지금 일에서 내가 확인하거나 바꿀 수 있는 한 가지는 무엇인가요?",
                    "다음 결정을 내리기 전에 어떤 정보를 더 확인하고 싶나요?");
            case MONEY -> List.of("지금 상황에서 직접 확인할 수 있는 조건은 무엇인가요?",
                    "현재의 지출이나 선택을 돌아볼 때 가장 중요한 기준은 무엇인가요?");
            case RELATIONSHIPS -> List.of("협력하려면 서로 존중할 기준을 어떻게 확인할 수 있을까요?",
                    "상대의 말을 추측하기 전에 직접 묻고 싶은 것은 무엇인가요?");
            case GENERAL -> List.of("이 상황에서 직접 확인할 수 있는 한 가지는 무엇인가요?",
                    "지금 느끼는 것과 실제로 확인한 것은 어떻게 다른가요?");
        };
        int index = Math.floorMod((topic.name() + ":" + String.join(",", evidenceIds)).hashCode(), options.size());
        return options.get(index);
    }

    private record Candidate(AstrologyRule rule, List<String> tags, int shared, double orbDeg, String factId) {}
}

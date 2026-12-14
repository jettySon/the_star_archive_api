package dev.stararchive.api.application.reading;

import static dev.stararchive.api.application.reading.FortuneReadingText.themeLabel;

import dev.stararchive.api.application.chart.TransitService;
import dev.stararchive.api.application.draw.FortuneDrawService.DrawView;
import dev.stararchive.api.application.draw.FortuneDrawService.SpreadSelection;
import dev.stararchive.api.application.draw.TarotDrawService.Selection;
import dev.stararchive.api.application.port.EphemerisPort;
import dev.stararchive.api.application.port.KnowledgeReleasePort.CardDisplayLabel;
import dev.stararchive.api.application.port.KnowledgeReleasePort.PublishedRelease;
import dev.stararchive.api.application.reading.FortuneReadingSnapshot.CardDetail;
import dev.stararchive.api.application.reading.FortuneReadingSnapshot.Passage;
import dev.stararchive.api.application.reading.FortuneReadingSnapshot.Period;
import dev.stararchive.api.application.reading.FortuneReadingSnapshot.Reflection;
import dev.stararchive.api.application.reading.FortuneReadingSnapshot.Versions;
import dev.stararchive.api.application.reading.ReadingSnapshot.Evidence;
import dev.stararchive.api.application.reading.ReadingSnapshot.Limitation;
import dev.stararchive.api.domain.CelestialPosition.Body;
import dev.stararchive.api.domain.FortuneType;
import dev.stararchive.api.domain.FortuneType.Role;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class FortuneReadingEngine {
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    FortuneReadingSnapshot interpret(FortuneReadingRequest request, DrawView draw, PublishedRelease release,
                                     EphemerisPort ephemeris, Instant at) {
        boolean reconnection = request.topic() == ReadingTopic.RECONNECTION;
        var limitations = EnumSet.noneOf(Limitation.class);
        if (request.natal().effectiveMoonSign() == null) {
            limitations.add(Limitation.BIRTH_TIME_NOT_PROVIDED);
        }
        var cards = draw.selections().stream().map(slot -> {
            var meaning = ReadingEngine.tarotMeaning(slot.card(), release);
            var interpretation = ReadingEngine.tarotInterpretation(slot.card(), meaning, request.topic(), limitations);
            var evidence = interpretation.evidence();
            if (evidence == null) {
                return new Card(slot, interpretation.policy(), null, null, List.of(), request.topic(), null);
            }
            var tags = ReadingEngine.tagsInEditorialOrder(meaning.tags()).stream()
                    .filter(tag -> !tag.isBlank()).toList();
            return new Card(slot, interpretation.policy(), evidence, meaning.summary(), tags, request.topic(),
                    cardTheme(slot.card(), request.topic(), tags, evidence, release.cardDisplayLabels()));
        }).toList();
        var tarot = cards.stream().map(Card::evidence).filter(Objects::nonNull).toList();
        var tags = tarot.stream().flatMap(item -> item.tags().stream()).distinct().toList();
        var sky = FortuneCelestialReading.resolve(request.natal(), at, ephemeris, release, tags, request.topic());
        var details = cards.stream().map(card -> detail(card, sky, reconnection)).toList();
        var evidence = Stream.of(tarot, sky.natal(), sky.daily()).flatMap(List::stream).toList();
        var period = period(draw.fortuneType(), at);
        var coverage = at == null ? null : ephemeris.coverage();
        var versions = new Versions(draw.deckVersion(), release.version(), release.contentSha256(),
                "fortune-evidence-v1", reconnection ? "ko-fortune-reconnection-v7" : "ko-fortune-v7",
                coverage == null ? null : coverage.engine(),
                coverage == null ? null : coverage.engineVersion(), coverage == null ? null : coverage.coordinateFrame(),
                coverage == null ? null : coverage.timeConvention(),
                sky.facts().dailyNatalMoonAspect() == null ? null : TransitService.RULE_SET);
        var shared = sharedTheme(cards);
        String duration = switch (draw.fortuneType()) {
            case DAILY -> "기준일은 " + period.startDate() + " (KST)예요.";
            case NEW_YEAR_2027 -> "2027년 한 해의 선택을 살펴봐요.";
            case LIFE_OVERVIEW -> "지나온 경험부터 앞으로의 선택까지 살펴봐요.";
        };
        Passage summary;
        Passage synthesis;
        if (request.topic() == ReadingTopic.CAREER || request.topic() == ReadingTopic.MONEY) {
            var specific = cards.stream().filter(card -> card.policy() == TarotInterpretationPolicy.SPECIFIC).toList();
            String topicLabel = request.topic() == ReadingTopic.CAREER ? "직장" : "금전";
            summary = topicSummary(duration, topicLabel, specific);
            synthesis = topicSynthesis(specific, topicLabel, sky);
        } else {
            summary = summary(duration, cards, tarot, shared);
            synthesis = reconnection ? withDailyPhase(reconnectionSynthesis(cards, tarot), sky) : synthesis(cards, tarot, sky, shared);
        }
        var reflections = cards.stream().map(card -> reflection(card, reconnection)).toList();
        synthesis = new Passage(synthesis.text() + policyNotes(cards), synthesis.evidenceIds());
        return new FortuneReadingSnapshot(request.requestId(), draw.expiresAt(), draw.fortuneType(), period,
                request.topic(), "REFLECTION", versions, summary, details, synthesis,
                sky.facts(), evidence, ReadingEngine.sources(release, evidence), List.copyOf(limitations), reflections);
    }

    private static String cardTheme(Selection card, ReadingTopic topic, List<String> tags,
                                    Evidence evidence, List<CardDisplayLabel> labels) {
        if (tags.isEmpty()) {
            return evidence.text().replaceFirst("[.。!?].*$", "");
        }
        var lead = tags.getFirst();
        return labels.stream()
                .filter(label -> label.cardId().equals(card.cardId()) && label.orientation() == card.orientation()
                        && label.tag().equals(lead) && (label.topic() == null || label.topic() == topic))
                .min(Comparator.comparing(label -> label.topic() == null))
                .map(CardDisplayLabel::label)
                .orElseGet(() -> themeLabel(lead));
    }

    private static Passage summary(String duration, List<Card> cards, List<Evidence> tarot, String shared) {
        var lead = cards.stream().filter(card -> card.evidence() != null).findFirst().orElse(null);
        if (lead == null) {
            return new Passage(duration + " 이 리딩에 적용할 카드 해석은 없어요.", List.of());
        }
        boolean basicOnly = tarot.size() == cards.stream()
                .filter(card -> card.policy() == TarotInterpretationPolicy.GENERAL_FALLBACK).count();
        String scope = basicOnly ? " 카드의 기본 해석에서" : "";
        return new Passage(duration + scope + " ‘" + (shared == null ? lead.theme() : themeLabel(shared)) + "’에 주목해 보세요.",
                shared == null ? List.of(lead.evidence().id())
                        : ids(tarot.stream().filter(item -> item.tags().contains(shared)).toList()));
    }

    private static Passage topicSummary(String duration, String topic, List<Card> specific) {
        if (specific.isEmpty()) {
            return new Passage(duration + " " + noSpecificEvidence(topic), List.of());
        }
        var lead = specific.getFirst();
        return new Passage(duration + " ‘" + label(lead) + "’ 자리의 " + topic + " 단서예요. "
                + quotedReading(lead.evidence().text()), List.of(lead.evidence().id()));
    }

    private static Passage topicSynthesis(List<Card> specific, String topic, FortuneCelestialReading sky) {
        var evidenceIds = new ArrayList<String>();
        String text = noSpecificEvidence(topic);
        if (!specific.isEmpty()) {
            text = specific.stream().map(card -> "‘" + label(card) + "’ 자리의 단서예요. "
                    + quotedReading(card.evidence().text())).collect(Collectors.joining(" "));
            if (specific.size() > 1) {
                text += "직장".equals(topic)
                        ? " 각 자리에서 나온 단서를 바탕으로 먼저 확인할 업무 조건과 내가 할 다음 행동을 하나씩 골라 보세요."
                        : " 각 자리에서 나온 단서를 바탕으로 확인한 금액과 아직 확인해야 할 조건을 나눠 적어 보세요.";
            }
            specific.forEach(card -> evidenceIds.add(card.evidence().id()));
        }
        return withDailyPhase(new Passage(text, List.copyOf(evidenceIds)), sky);
    }

    private static Passage withDailyPhase(Passage passage, FortuneCelestialReading sky) {
        if (sky.facts().dailyMoon() == null) {
            return passage;
        }
        var phase = sky.daily().getFirst();
        String label = FortuneReadingText.phase(sky.facts().dailyMoon().phase()).label();
        return new Passage(passage.text() + " 오늘의 달 위상은 " + label + "이에요. " + sentence(phase.text()),
                Stream.concat(passage.evidenceIds().stream(), Stream.of(phase.id())).toList());
    }

    private static String noSpecificEvidence(String topic) {
        return "이번 리딩에는 " + topic + " 상황에 직접 적용할 카드 근거가 없어요.";
    }

    private static String policyNotes(List<Card> cards) {
        return describePolicy(cards, TarotInterpretationPolicy.GENERAL_FALLBACK, "에는 카드의 기본 해석을 사용했어요.")
                + describePolicy(cards, TarotInterpretationPolicy.UNSUPPORTED, "에는 이 주제의 카드 해석을 생략했어요.")
                + describePolicy(cards, TarotInterpretationPolicy.CARD_NOT_IN_RELEASE, "의 카드 방향은 발행 지식에 없어요.");
    }

    private static String describePolicy(List<Card> cards, TarotInterpretationPolicy policy, String message) {
        String roles = cards.stream().filter(card -> card.policy() == policy)
                .map(card -> "‘" + label(card) + "’").collect(Collectors.joining(" · "));
        return roles.isEmpty() ? "" : " " + roles + " 자리" + message;
    }

    private static Period period(FortuneType type, Instant at) {
        return switch (type) {
            case DAILY -> {
                var date = at.atZone(KST).toLocalDate();
                yield new Period("오늘의 운세", date, date, KST.getId(), at);
            }
            case NEW_YEAR_2027 -> new Period("2027 신년운세",
                    LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31), KST.getId(), null);
            case LIFE_OVERVIEW -> new Period("내 운세 총합", null, null, null, null);
        };
    }

    private static CardDetail detail(Card card, FortuneCelestialReading sky, boolean reconnection) {
        var role = roleText(card, reconnection);
        var item = card.evidence();
        String roleMeaning = item == null || reconnection ? role.purpose() : role.purpose() + " "
                + roleMeaning(card.slot().role(), card.theme());
        if (card.policy() == TarotInterpretationPolicy.GENERAL_FALLBACK) {
            roleMeaning = "이 주제의 전용 문장이 없어 카드의 기본 해석을 참고해요. " + roleMeaning;
        }
        String example = role.example();
        if (item != null && !item.text().equals(card.symbolism())) {
            example = quotedReading(item.text()) + " " + example;
        }
        var connections = new ArrayList<Passage>();
        for (int index = 0; index < sky.natal().size(); index++) {
            var natal = sky.natal().get(index);
            String body = sky.facts().natal().get(index).body() == Body.SUN
                    ? "출생 태양" : "출생 달";
            connections.add(connection(card, role.label(), body, natal));
        }
        if (!sky.daily().isEmpty()) {
            connections.add(connection(card, role.label(), "해당 시점의 달 위상", sky.daily().getFirst()));
            if (sky.daily().size() > 1) {
                connections.add(connection(card, role.label(), "오늘 달과 출생 달의 애스펙트", sky.daily().get(1)));
            }
        }
        String symbolism = switch (card.policy()) {
            case UNSUPPORTED -> "이 카드에는 선택한 주제의 해석을 제공하지 않아요.";
            case CARD_NOT_IN_RELEASE -> "발행 지식에 이 카드 방향의 해석이 없어요.";
            default -> card.symbolism();
        };
        return new CardDetail(card.slot().role(), role.label(), card.slot().card(), card.policy(), symbolism,
                roleMeaning, example, List.copyOf(connections),
                item == null ? List.of() : List.of(item.id()));
    }

    private static String quotedReading(String text) {
        return "“" + sentence(text) + "”";
    }

    private static String sentence(String text) {
        return text.endsWith(".") || text.endsWith("!") || text.endsWith("?") ? text : text + ".";
    }

    private static String roleMeaning(Role role, String theme) {
        String cue = "‘" + theme + "’에 담긴 의미";
        return switch (role) {
            case TODAY -> cue + "를 오늘의 일정과 대화에서 눈여겨보세요.";
            case YEAR_THEME -> cue + "가 중요한 순간을 분기마다 어떻게 알아볼지 생각해 보세요.";
            case OPPORTUNITY -> "이미 보이는 제안이나 관심사 중 " + cue + "를 확인하기 쉬운 곳을 찾아보세요.";
            case ACTION_DIRECTION -> "‘" + theme + "’에 관해 이번에 무엇부터 확인할지 정해 보세요.";
            case PAST -> cue + "가 기억에 남는 결정에 어떤 영향을 주었는지 그때의 조건과 함께 돌아보세요.";
            case PRESENT -> "지금 겪는 장면 하나를 골라 ‘" + theme + "’에 관해 먼저 확인할 점을 짚어 보세요.";
            case RECURRING_PATTERN -> "비슷한 반응을 보인 여러 장면에서 " + cue + "가 언제 나타났는지 비교해 보세요.";
            case PERSONAL_STRENGTH -> "‘" + theme + "’에 비춰, 어려운 순간에 취했던 대응 중 도움이 된 점을 돌아보세요.";
            case FUTURE_DIRECTION -> cue + "를 고려할 만한 선택을 하나 골라 시험할 조건을 정해 보세요.";
        };
    }

    private static Passage connection(Card card, String roleLabel, String anchor, Evidence celestial) {
        var tarot = card.evidence();
        String text = anchor + "에서 가져온 성찰 단서예요. " + celestial.text();
        if (tarot == null) {
            return new Passage(text, List.of(celestial.id()));
        }
        var common = card.editorialTags().stream().filter(celestial.tags()::contains).findFirst();
        var tension = tension(card.editorialTags(), celestial.tags());
        if (common.isPresent()) {
            text = anchor + "의 상징과 " + roleLabel + " 자리는 ‘" + themeLabel(common.get()) + "’에서 만나요. "
                    + celestial.text();
        } else if (tension != null) {
            text = roleLabel + " 자리에서는 ‘" + themeLabel(tension.first()) + "’에, " + anchor
                    + "에서는 ‘" + themeLabel(tension.second()) + "’에 주목해 보세요. 두 단서가 어떤 장면에서 충돌하는지 살펴보세요. "
                    + celestial.text();
        } else {
            text += " 이 단서를 ‘" + card.theme() + "’에 관해 생각해 볼 만한 구체적인 장면에 비춰 보세요.";
        }
        return new Passage(text, List.of(tarot.id(), celestial.id()));
    }

    private static Passage reconnectionSynthesis(List<Card> cards, List<Evidence> tarot) {
        String opening = tarot.isEmpty() ? "이 배치에서 재회에 적용할 수 있는 카드 해석은 없어요. "
                : cards.stream().filter(card -> card.evidence() != null).map(FortuneReadingEngine::label)
                        .collect(Collectors.joining(" · ", "", " 자리에서 떠오른 경험을 돌아보세요. "));
        return new Passage(opening + "내가 바라는 변화와 상대가 직접 밝힌 연락 의사를 나누어 적어 보세요. "
                + "상대가 요청한 거리를 존중하고, 이미 달라진 행동이나 합의가 있었는지 살펴보세요. "
                + "연락 의사가 확인되지 않았거나 상대가 거리를 요청했다면, 상대에게 연락하지 않아도 내 일상에서 정리할 수 있는 일을 하나 골라 보세요.",
                ids(tarot));
    }

    private static Passage synthesis(List<Card> cards, List<Evidence> tarot, FortuneCelestialReading sky, String shared) {
        if (sky.facts().dailyMoon() != null) {
            var phase = sky.daily().getFirst();
            String label = FortuneReadingText.phase(sky.facts().dailyMoon().phase()).label();
            var daily = cards.getFirst();
            if (daily.evidence() == null) {
                return new Passage("오늘의 " + label + " 위상을 하루를 돌아보는 단서로 활용해 보세요. "
                        + sentence(phase.text()), List.of(phase.id()));
            }
            String focal = daily.policy() == TarotInterpretationPolicy.GENERAL_FALLBACK
                    ? "카드의 기본 해석이 담은 ‘" + daily.theme() + "’"
                    : "오늘의 카드가 건넨 ‘" + daily.theme() + "’";
            String bridge = " 그 일을 해볼 때 ‘" + daily.theme() + "’에 관해 무엇을 새로 확인할 수 있을지 생각해 보세요.";
            return new Passage(label + "의 상징을 " + focal + "에 비춰 보세요. " + phase.text() + bridge
                    + " 오늘 밤, 이 초점이 실제 선택에서 언제 도움이 됐는지 한 줄 남겨 보세요.",
                    Stream.concat(tarot.stream(), Stream.of(phase)).map(Evidence::id).toList());
        }
        var evidenceIds = ids(tarot);
        for (int index = 0; index < cards.size(); index++) {
            var left = cards.get(index);
            if (left.evidence() == null) {
                continue;
            }
            for (var right : cards.subList(index + 1, cards.size())) {
                if (right.evidence() == null) {
                    continue;
                }
                var tension = tension(left.editorialTags(), right.editorialTags());
                if (tension != null) {
                    String common = shared == null ? "" : "여러 카드에 나타난 ‘" + themeLabel(shared) + "’도 함께 살펴보세요. ";
                    return new Passage("‘" + label(left) + "’ 자리에선 " + themeLabel(tension.first()) + ", ‘" + label(right)
                            + "’ 자리에선 " + themeLabel(tension.second()) + "에 무게가 실려요. 두 단서 사이에 긴장이 보여요. " + common
                            + "같은 상황에서 두 단서를 적용할 조건을 각각 적어 보면 어떤 선택에 더 준비가 필요한지 가늠할 수 있어요.",
                            tarot.stream().filter(item -> item.equals(left.evidence()) || item.equals(right.evidence())
                                    || shared != null && item.tags().contains(shared)).map(Evidence::id).toList());
                }
            }
        }
        if (shared != null) {
            var repeated = cards.stream().filter(card -> card.evidence() != null && card.evidence().tags().contains(shared))
                    .toList();
            var roles = repeated.stream().map(FortuneReadingEngine::label).collect(Collectors.joining(" · "));
            return new Passage(roles + " 자리에 ‘" + themeLabel(shared) + "’에 관한 단서가 되풀이돼요. 자리마다 이 단서가 어떤 선택으로 "
                    + "이어지는지 비교하고, 나중에도 다시 써 볼 수 있는 기준을 하나 골라 보세요.",
                    repeated.stream().map(Card::evidence).map(Evidence::id).toList());
        }
        var used = cards.stream().filter(card -> card.evidence() != null).toList();
        if (used.size() < 2) {
            return new Passage(used.isEmpty() ? "각 자리의 성찰 질문 중 지금 상황에 닿는 하나를 골라 보세요."
                    : "‘" + label(used.getFirst()) + "’ 자리의 ‘" + used.getFirst().theme()
                    + "’에서 확인할 점을 하나 골라, 다른 자리의 질문과 함께 돌아보세요.", evidenceIds);
        }
        var start = used.getFirst();
        var end = used.getLast();
        String middle = used.size() > 2 ? " 중간에 놓인 "
                + used.subList(1, used.size() - 1).stream()
                    .map(card -> "‘" + label(card) + "’ 자리의 ‘" + card.theme() + "’").collect(Collectors.joining(" · "))
                + "에서 이어지는 단서도 함께 살펴보세요." : "";
        return new Passage("‘" + label(start) + "’ 자리의 ‘" + start.theme()
                + "’에서 먼저 확인할 점을 하나 골라 보세요." + middle
                + " 그 점을 바탕으로 ‘" + label(end) + "’ 자리의 ‘" + end.theme()
                + "’에 관해 다음 선택에 앞서 확인할 조건을 하나 정해 보세요.", evidenceIds);
    }

    private static String sharedTheme(List<Card> cards) {
        var counts = cards.stream().flatMap(card -> card.editorialTags().stream())
                .collect(Collectors.groupingBy(tag -> tag, LinkedHashMap::new, Collectors.counting()));
        return counts.entrySet().stream().filter(entry -> entry.getValue() > 1)
                .sorted(Comparator.<Map.Entry<String, Long>>comparingLong(Map.Entry::getValue).reversed())
                .map(Map.Entry::getKey).findFirst().orElse(null);
    }

    private static ThemePair tension(List<String> first, List<String> second) {
        for (String left : first) {
            for (String right : second) {
                if (ReadingEngine.opposes(left, right)) {
                    return new ThemePair(left, right);
                }
            }
        }
        return null;
    }

    private static Reflection reflection(Card card, boolean reconnection) {
        var role = roleText(card, reconnection);
        if (reconnection) {
            var evidenceIds = card.evidence() == null ? List.<String>of() : List.of(card.evidence().id());
            return new Reflection(card.slot().role(), role.question(), role.action(), evidenceIds);
        }
        if (card.evidence() == null) {
            return new Reflection(card.slot().role(), role.question().replace("이 단서", "살피고 싶은 주제")
                    .replace("이 주제", "살피고 싶은 주제"), role.action(), List.of());
        }
        String question = "‘" + card.theme() + "’에 관해 떠오르는 장면을 생각해 보세요. " + role.question();
        return new Reflection(card.slot().role(), question, role.action(), List.of(card.evidence().id()));
    }

    private static FortuneReadingText.RoleText roleText(Card card, boolean reconnection) {
        var role = card.slot().role();
        if (reconnection) {
            return FortuneReadingText.reconnectionRole(role);
        }
        if (role == Role.OPPORTUNITY && card.topic() == ReadingTopic.MONEY) {
            return FortuneReadingText.moneyOpportunity();
        }
        return FortuneReadingText.role(role);
    }

    private static String label(Card card) {
        return FortuneReadingText.role(card.slot().role()).label();
    }

    private static List<String> ids(List<Evidence> evidence) {
        return evidence.stream().map(Evidence::id).toList();
    }

    private record Card(SpreadSelection slot, TarotInterpretationPolicy policy, Evidence evidence, String symbolism,
                        List<String> editorialTags, ReadingTopic topic, String theme) {}

    private record ThemePair(String first, String second) {}
}

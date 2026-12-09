package dev.stararchive.api.application.reading;

import dev.stararchive.api.application.chart.TransitService;
import dev.stararchive.api.application.draw.FortuneDrawService.DrawView;
import dev.stararchive.api.application.draw.FortuneDrawService.SpreadSelection;
import dev.stararchive.api.application.port.EphemerisPort;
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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class FortuneReadingEngine {
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    FortuneReadingSnapshot interpret(FortuneReadingRequest request, DrawView draw, PublishedRelease release,
                                     EphemerisPort ephemeris, Instant at) {
        boolean reconnectionSpread = request.topic() == ReadingTopic.RECONNECTION
                && draw.fortuneType() != FortuneType.DAILY;
        var limitations = EnumSet.noneOf(Limitation.class);
        if (request.natal().effectiveMoonSign() == null) {
            limitations.add(Limitation.BIRTH_TIME_NOT_PROVIDED);
        }
        var cards = draw.selections().stream().map(slot -> {
            var meaning = ReadingEngine.tarotMeaning(slot.card(), release);
            var evidence = ReadingEngine.tarotEvidence(slot.card(), meaning, request.topic(), limitations);
            return new Card(slot, evidence, evidence == null ? null : meaning.summary());
        }).toList();
        var tarot = cards.stream().map(Card::evidence).filter(Objects::nonNull).toList();
        var tags = tarot.stream().flatMap(item -> item.tags().stream()).distinct().toList();
        var sky = FortuneCelestialReading.resolve(request.natal(), at, ephemeris, release, tags);
        var details = cards.stream().map(card -> detail(card, sky, reconnectionSpread)).toList();
        var evidence = Stream.of(tarot, sky.natal(), sky.daily()).flatMap(List::stream).toList();
        var period = period(draw.fortuneType(), at);
        var coverage = at == null ? null : ephemeris.coverage();
        var versions = new Versions(draw.deckVersion(), release.version(), release.contentSha256(),
                "fortune-evidence-v1", reconnectionSpread ? "ko-fortune-reconnection-v1" : "ko-fortune-v1",
                coverage == null ? null : coverage.engine(),
                coverage == null ? null : coverage.engineVersion(), coverage == null ? null : coverage.coordinateFrame(),
                coverage == null ? null : coverage.timeConvention(),
                sky.facts().dailyNatalMoonAspect() == null ? null : TransitService.RULE_SET);
        var shared = sharedTheme(tarot);
        String duration = switch (draw.fortuneType()) {
            case DAILY -> "기준일은 " + period.startDate() + " (KST)예요.";
            case NEW_YEAR_2027 -> "2027년 한 해의 선택을 살펴봐요.";
            case LIFE_OVERVIEW -> "지나온 경험부터 앞으로의 선택까지 살펴봐요.";
        };
        var lead = cards.stream().filter(card -> card.evidence() != null).findFirst().orElse(null);
        String core = shared != null ? shared : lead == null ? "각 자리에서 살펴볼 질문" : lead.theme();
        var summary = new Passage(duration + " ‘" + core + "’에 주목해 보세요.",
                shared != null ? ids(tarot.stream().filter(item -> item.tags().contains(shared)).toList())
                        : lead == null ? List.of() : List.of(lead.evidence().id()));
        var reflections = cards.stream().map(card -> reflection(card, reconnectionSpread)).toList();
        var synthesis = reconnectionSpread ? reconnectionSynthesis(cards, tarot) : synthesis(cards, tarot, sky, shared);
        return new FortuneReadingSnapshot(request.requestId(), draw.expiresAt(), draw.fortuneType(), period,
                request.topic(), "REFLECTION", versions, summary, details, synthesis,
                sky.facts(), evidence, ReadingEngine.sources(release, evidence), List.copyOf(limitations), reflections);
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

    private static CardDetail detail(Card card, FortuneCelestialReading sky, boolean reconnectionSpread) {
        var role = roleText(card, reconnectionSpread);
        var item = card.evidence();
        String roleMeaning = item == null || reconnectionSpread ? role.purpose() : role.purpose() + " "
                + roleMeaning(card.slot().role(), card.theme());
        String example = role.example();
        if (item != null && !item.text().equals(card.symbolism())) {
            example = sentence(item.text()) + " " + example;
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
        return new CardDetail(card.slot().role(), role.label(), card.slot().card(),
                item == null ? "이 방향과 주제에 적용할 수 있는 발행 카드 해석이 없어요." : card.symbolism(),
                roleMeaning, example, List.copyOf(connections),
                item == null ? List.of() : List.of(item.id()));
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
            case ACTION_DIRECTION -> cue + "를 행동으로 옮길 수 있도록 실제 일과에 시간을 마련해 보세요.";
            case PAST -> cue + "가 기억에 남는 결정에 어떤 영향을 주었는지 그때의 조건과 함께 돌아보세요.";
            case PRESENT -> cue + "가 떠오르는 요즘의 장면을 골라 지금 필요한 것을 짚어 보세요.";
            case RECURRING_PATTERN -> "비슷한 반응을 보인 여러 장면에서 " + cue + "가 언제 나타났는지 비교해 보세요.";
            case PERSONAL_STRENGTH -> "어려운 순간에 " + cue + "가 어떻게 도움이 됐는지 경험을 찾아보세요.";
            case FUTURE_DIRECTION -> cue + "를 고려할 만한 선택을 하나 골라 시험할 조건을 정해 보세요.";
        };
    }

    private static Passage connection(Card card, String roleLabel, String anchor, Evidence celestial) {
        var tarot = card.evidence();
        String text = anchor + "에서 가져온 성찰 단서예요. " + celestial.text();
        if (tarot == null) {
            return new Passage(text, List.of(celestial.id()));
        }
        var common = tarot.tags().stream().filter(celestial.tags()::contains).findFirst();
        var tension = tension(tarot, celestial);
        if (common.isPresent()) {
            text = anchor + "의 상징과 " + roleLabel + " 자리는 ‘" + common.get() + "’에서 만나요. " + celestial.text();
        } else if (tension != null) {
            text = roleLabel + " 자리의 ‘" + tension.first() + "’과 " + anchor + "의 ‘" + tension.second()
                    + "’을 함께 두고 어디에 힘을 쓸지 생각해 보세요. " + celestial.text();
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
            String focal = daily.evidence() == null ? "오늘의 카드 자리에서 다룬 우선순위"
                    : "오늘의 카드가 건넨 ‘" + daily.theme() + "’";
            String bridge = daily.evidence() == null ? ""
                    : " 그 일을 해볼 때 ‘" + daily.theme() + "’에 관해 무엇을 새로 확인할 수 있을지 생각해 보세요.";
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
                var tension = tension(left.evidence(), right.evidence());
                if (tension != null) {
                    String common = shared == null ? "" : "여러 카드에 나타난 ‘" + shared + "’도 함께 살펴보세요. ";
                    return new Passage("‘" + label(left) + "’ 자리에선 " + tension.first() + ", ‘" + label(right)
                            + "’ 자리에선 " + tension.second() + "에 무게가 실려요. 두 단서 사이에 긴장이 보여요. " + common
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
            return new Passage(roles + " 자리에 ‘" + shared + "’에 관한 단서가 되풀이돼요. 자리마다 이 단서가 어떤 선택으로 "
                    + "이어지는지 비교하고, 나중에도 다시 써 볼 수 있는 기준을 하나 골라 보세요.",
                    repeated.stream().map(Card::evidence).map(Evidence::id).toList());
        }
        var used = cards.stream().filter(card -> card.evidence() != null).toList();
        if (used.size() < 2) {
            return new Passage(used.isEmpty() ? "각 자리의 성찰 질문 중 지금 상황에 닿는 하나를 골라 보세요."
                    : label(used.getFirst()) + " 자리의 ‘" + used.getFirst().theme()
                    + "’을 출발점으로 삼아, 다른 자리의 질문에 내 경험을 대입해 보세요.", evidenceIds);
        }
        var start = used.getFirst();
        var end = used.getLast();
        String middle = used.size() > 2 ? " 중간에 놓인 " + used.subList(1, used.size() - 1).stream()
                .map(card -> label(card) + "의 ‘" + card.theme() + "’").collect(Collectors.joining(", "))
                + "에서 살펴볼 조건도 골라 보세요." : "";
        return new Passage(label(start) + "에서 떠올린 ‘" + start.theme() + "’을 " + label(end)
                + "의 ‘" + end.theme() + "’을 살피는 기준으로 써 보세요." + middle
                + " 두 단서를 함께 고려할 수 있는 작은 시도를 하나 정해 보세요.", evidenceIds);
    }

    private static String sharedTheme(List<Evidence> tarot) {
        var counts = tarot.stream().flatMap(item -> item.tags().stream())
                .collect(Collectors.groupingBy(tag -> tag, Collectors.counting()));
        return counts.entrySet().stream().filter(entry -> entry.getValue() > 1)
                .sorted(Comparator.<Map.Entry<String, Long>>comparingLong(Map.Entry::getValue)
                        .reversed().thenComparing(Map.Entry::getKey))
                .map(Map.Entry::getKey).findFirst().orElse(null);
    }

    private static ThemePair tension(Evidence first, Evidence second) {
        for (String left : first.tags()) {
            for (String right : second.tags()) {
                if (ReadingEngine.opposes(left, right)) {
                    return new ThemePair(left, right);
                }
            }
        }
        return null;
    }

    private static Reflection reflection(Card card, boolean reconnectionSpread) {
        var role = roleText(card, reconnectionSpread);
        if (reconnectionSpread) {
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

    private static FortuneReadingText.RoleText roleText(Card card, boolean reconnectionSpread) {
        var role = card.slot().role();
        return reconnectionSpread ? FortuneReadingText.reconnectionRole(role) : FortuneReadingText.role(role);
    }

    private static String label(Card card) {
        return FortuneReadingText.role(card.slot().role()).label();
    }

    private static List<String> ids(List<Evidence> evidence) {
        return evidence.stream().map(Evidence::id).toList();
    }

    private record Card(SpreadSelection slot, Evidence evidence, String symbolism) {
        String theme() {
            return evidence.tags().isEmpty() ? evidence.text().replaceFirst("[.。!?].*$", "") : evidence.tags().getFirst();
        }
    }

    private record ThemePair(String first, String second) {}
}

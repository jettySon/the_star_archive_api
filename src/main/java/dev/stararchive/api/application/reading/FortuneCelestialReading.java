package dev.stararchive.api.application.reading;

import dev.stararchive.api.application.chart.TransitService;
import dev.stararchive.api.application.port.EphemerisPort;
import dev.stararchive.api.application.port.KnowledgeReleasePort.PublishedRelease;
import dev.stararchive.api.application.reading.FortuneReadingRequest.Natal;
import dev.stararchive.api.application.reading.FortuneReadingSnapshot.Celestial;
import dev.stararchive.api.application.reading.FortuneReadingSnapshot.NatalFact;
import dev.stararchive.api.application.reading.ReadingSnapshot.Evidence;
import dev.stararchive.api.application.reading.ReadingSnapshot.EvidenceKind;
import dev.stararchive.api.application.reading.ReadingSnapshot.MoonFact;
import dev.stararchive.api.application.reading.ReadingSnapshot.TransitFact;
import dev.stararchive.api.domain.CelestialPosition.Body;
import dev.stararchive.api.domain.KnowledgeContent.AstrologyRule;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

record FortuneCelestialReading(Celestial facts, List<Evidence> natal, List<Evidence> daily) {
    static FortuneCelestialReading resolve(Natal input, Instant at, EphemerisPort ephemeris,
                                           PublishedRelease release, List<String> tarotTags, ReadingTopic topic) {
        var natalFacts = new ArrayList<NatalFact>();
        natalFacts.add(new NatalFact("FACT:NATAL:SUN", Body.SUN, input.sunSign(), "CLIENT_DERIVED"));
        var moonSign = input.effectiveMoonSign();
        if (moonSign != null) {
            natalFacts.add(new NatalFact("FACT:NATAL:MOON", Body.MOON, moonSign, "CLIENT_DERIVED"));
        }
        var rules = release.content().astrology();
        var natal = natalFacts.stream().map(fact -> natalEvidence(fact, rules, tarotTags)).toList();
        var immutableNatalFacts = List.copyOf(natalFacts);
        if (at == null) {
            return new FortuneCelestialReading(new Celestial(immutableNatalFacts, null, null), natal, List.of());
        }

        var phase = ephemeris.lunarPhaseAt(at);
        var moon = new MoonFact("FACT:DAILY:MOON", phase.phase(), phase.phaseLongitudeDeg(), phase.illuminatedFraction());
        var aspect = compareMoon(ephemeris, at, input.moonLongitudeDeg());
        var transits = aspect == null ? List.<TransitFact>of() : List.of(aspect);
        var published = ReadingEngine.astrologyEvidence(rules, moon, transits, tarotTags);
        var daily = new ArrayList<Evidence>();
        var focus = FortuneReadingText.phaseFocus(moon.phase(), topic);
        daily.add(firstFor(published, moon.id(), new Evidence("LOCAL:LUNAR_PHASE:" + moon.phase(),
                EvidenceKind.ASTROLOGY, "오늘의 성찰 초점은 ‘" + focus + "’이에요.",
                List.of(), List.of(), List.of(moon.id()))));
        if (aspect != null) {
            String text = switch (TransitService.Aspect.valueOf(aspect.aspect())) {
                case CONJUNCTION -> "오늘 눈에 띈 감정에서 익숙하게 반응한 순간을 찾아보세요.";
                case SEXTILE -> "평소 도움이 된 방식 중 오늘 작게 시도해 볼 것이 있는지 확인해 보세요.";
                case SQUARE -> "지금 느끼는 요구와 평소의 대응이 엇갈린 구체적인 장면을 떠올려 보세요.";
                case TRINE -> "별다른 힘을 들이지 않아도 도움이 됐던 습관을 오늘 한 번 써 보세요.";
                case OPPOSITION -> "내가 편안해지는 조건과 지금 상황에서 필요한 조건을 따로 적어 보세요.";
            };
            daily.add(firstFor(published, aspect.id(), new Evidence("LOCAL:MOON_ASPECT:" + aspect.aspect(),
                    EvidenceKind.ASTROLOGY, text, List.of(), List.of(), List.of(aspect.id()))));
        }
        return new FortuneCelestialReading(new Celestial(immutableNatalFacts, moon, aspect), natal, List.copyOf(daily));
    }

    private static Evidence natalEvidence(NatalFact fact, List<AstrologyRule> rules, List<String> tarotTags) {
        String trigger = "NATAL_" + fact.body() + "." + fact.sign();
        var published = rules.stream().filter(rule -> rule.trigger().equals(trigger))
                .min(Comparator.<AstrologyRule>comparingLong(rule -> ReadingEngine.tags(rule.tags()).stream()
                        .filter(tarotTags::contains).count()).reversed().thenComparing(AstrologyRule::id));
        if (published.isPresent()) {
            var rule = published.get();
            return new Evidence("ASTROLOGY:" + rule.id(), EvidenceKind.ASTROLOGY, rule.summary(),
                    ReadingEngine.tags(rule.tags()), rule.citations(), List.of(fact.id()));
        }
        var motif = FortuneReadingText.sign(fact.sign());
        String text = fact.body() == Body.SUN
                ? "선택의 기준으로 살펴볼 점은 ‘" + motif.focus() + "’이에요."
                : "마음이 편했던 장면을 떠올리고 ‘" + motif.focus() + "’에 주목해 보세요.";
        return new Evidence("LOCAL:" + trigger, EvidenceKind.ASTROLOGY, text,
                List.of(motif.label()), List.of(), List.of(fact.id()));
    }

    private static Evidence firstFor(List<Evidence> available, String factId, Evidence fallback) {
        return available.stream().filter(evidence -> evidence.factIds().contains(factId)).findFirst().orElse(fallback);
    }

    private static TransitFact compareMoon(EphemerisPort ephemeris, Instant at, Double natalLongitude) {
        if (natalLongitude == null) {
            return null;
        }
        var moon = ephemeris.positionsAt(at, Set.of(Body.MOON)).getFirst();
        return TransitService.matchLongitudes(Body.MOON, moon.longitudeDeg(), Body.MOON, natalLongitude)
                .map(match -> new TransitFact("FACT:DAILY:NATAL_MOON_ASPECT", Body.MOON, Body.MOON,
                        match.aspect().name(), match.separationDeg(), match.aspectAngleDeg(), match.orbDeg()))
                .orElse(null);
    }
}

package dev.stararchive.api.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.stararchive.api.application.port.EphemerisPort;
import dev.stararchive.api.application.port.FortuneDrawStore;
import dev.stararchive.api.application.port.KnowledgeReleasePort;
import dev.stararchive.api.application.port.KnowledgeReleasePort.CardDisplayLabel;
import dev.stararchive.api.application.reading.ReadingTopic;
import dev.stararchive.api.application.port.KnowledgeReleasePort.PublishedRelease;
import dev.stararchive.api.domain.CelestialPosition.Body;
import dev.stararchive.api.domain.FortuneDrawSession;
import dev.stararchive.api.domain.FortuneType;
import dev.stararchive.api.domain.KnowledgeContent;
import dev.stararchive.api.domain.KnowledgeContent.AstrologyRule;
import dev.stararchive.api.domain.KnowledgeContent.Citation;
import dev.stararchive.api.domain.KnowledgeContent.Situation;
import dev.stararchive.api.domain.KnowledgeContent.SituationMeaning;
import dev.stararchive.api.domain.KnowledgeContent.SituationPolicy;
import dev.stararchive.api.domain.KnowledgeContent.Source;
import dev.stararchive.api.domain.KnowledgeContent.TarotMeaning;
import dev.stararchive.api.domain.TarotDeck;
import dev.stararchive.api.domain.TarotDrawSession.Card;
import dev.stararchive.api.domain.TarotOrientation;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("harness")
class FortuneReadingContractTest {
    private static final String DRAW = "/api/v1/fortune-draw-sessions";
    private static final String READ = "/api/v1/fortune-readings";
    private static final String SAMPLE_AT = "2024-04-08T18:21:00Z";
    private static final List<Integer> ORDER = List.of(5, 3, 2, 4, 1);

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private FortuneDrawStore sessions;
    @Autowired
    private TarotDeck deck;
    @Autowired
    private EphemerisPort ephemeris;
    @Autowired
    private ObjectMapper json;

    @ParameterizedTest
    @EnumSource(FortuneType.class)
    void validatesOrderedDistinctSelectionsAndProducesStructuredSnapshots(FortuneType type) {
        String id = open(type);
        var path = DRAW + "/" + id;
        var open = ok(http.getForEntity(path, JsonNode.class));
        var positions = ORDER.subList(0, type.roles().size());
        var roles = type.roles().stream().map(Enum::name).toList();
        assertThat(open.path("roles")).extracting(JsonNode::asText).containsExactlyElementsOf(roles);
        assertThat(open.path("state").asText()).isEqualTo("OPEN");
        assertThat(open.has("layout")).isFalse();
        var request = request(id, SAMPLE_AT, Map.of("sunSign", "VIRGO"));
        problem(post(request), HttpStatus.CONFLICT, "DRAW_SELECTION_REQUIRED");
        var wrongCount = type == FortuneType.DAILY ? List.of(1, 2) : List.of(1);
        problem(choose(id, wrongCount), HttpStatus.BAD_REQUEST, "INVALID_SPREAD_POSITIONS");
        var invalid = type == FortuneType.DAILY ? List.of(79) : java.util.Collections.nCopies(positions.size(), 3);
        problem(choose(id, invalid), HttpStatus.BAD_REQUEST, "INVALID_SPREAD_POSITIONS");

        var selection = ok(choose(id, positions));
        assertThat(selection.path("state").asText()).isEqualTo("SELECTED");
        assertThat(selection.path("selections")).extracting(card -> card.path("card").path("position").asInt())
                .containsExactlyElementsOf(positions);
        assertThat(selection.path("selections")).extracting(card -> card.path("card").path("cardId").asText())
                .doesNotHaveDuplicates();
        assertThat(ok(choose(id, positions))).isEqualTo(selection);
        assertThat(ok(http.getForEntity(path, JsonNode.class))).isEqualTo(selection);
        var changed = type == FortuneType.DAILY ? List.of(6) : positions.reversed();
        problem(choose(id, changed), HttpStatus.CONFLICT, "DRAW_ALREADY_SELECTED");

        var reading = ok(post(request));
        assertThat(reading.path("cards")).extracting(card -> card.path("role").asText())
                .containsExactlyElementsOf(roles);
        for (int index = 0; index < roles.size(); index++) {
            var card = reading.path("cards").get(index);
            assertThat(card.path("card")).isEqualTo(selection.path("selections").get(index).path("card"));
            assertThat(card.path("interpretationPolicy").asText()).isEqualTo("GENERAL");
            assertThat(card.path("symbolism").asText()).isNotBlank();
            assertThat(card.path("roleMeaning").asText()).contains(". ");
            assertThat(card.path("lifeExample").asText()).contains(". ");
            assertThat(card.path("celestialConnections")).isNotEmpty();
        }
        assertThat(reading.path("celestial").path("natal")).hasSize(1);
        assertThat(reading.path("celestial").hasNonNull("dailyNatalMoonAspect")).isFalse();
        assertThat(reading.path("limitations")).extracting(JsonNode::asText).contains("BIRTH_TIME_NOT_PROVIDED");
        assertThat(reading.path("reflections")).hasSize(roles.size());
        assertThat(reading.path("sources")).hasSize(1);
        assertThat(reading.path("versions").path("knowledge").asText()).isEqualTo("synthetic-fortune-v1");
        assertThat(ok(post(request))).isEqualTo(reading);
        var get = READ + "/" + request.get("requestId");
        assertThat(ok(http.getForEntity(get, JsonNode.class))).isEqualTo(reading);
        request.put("topic", "CAREER");
        problem(post(request), HttpStatus.CONFLICT, "READING_REQUEST_CONFLICT");
    }

    @ParameterizedTest
    @EnumSource(value = FortuneType.class, names = {"NEW_YEAR_2027", "LIFE_OVERVIEW"})
    void natalOnlyBodyStaysTheSameEvenOutsideEphemerisCoverage(FortuneType type) {
        String id = open(type);
        ok(choose(id, ORDER.subList(0, type.roles().size())));
        var natal = Map.of("sunSign", "VIRGO", "moonSign", "CANCER");
        var first = ok(post(request(id, SAMPLE_AT, natal)));
        var second = ok(post(request(id, "2080-01-01T12:00:00Z", natal)));
        for (String field : List.of("period", "summary", "cards", "synthesis", "reflections", "celestial",
                "evidence", "versions")) {
            assertThat(first.get(field)).as(field).isEqualTo(second.get(field));
        }
        assertThat(first.path("period").hasNonNull("referenceAt")).isFalse();
        assertThat(first.path("celestial").hasNonNull("dailyMoon")).isFalse();
        assertThat(first.path("celestial").hasNonNull("dailyNatalMoonAspect")).isFalse();
        assertThat(first.path("celestial").path("natal")).hasSize(2);
        assertThat(first.path("evidence")).extracting(item -> item.path("id").asText())
                .contains("ASTROLOGY:fixture-virgo", "LOCAL:NATAL_MOON.CANCER")
                .noneMatch(idValue -> idValue.contains("LUNAR_PHASE") || idValue.contains("MOON_ASPECT"));
        if (type == FortuneType.NEW_YEAR_2027) {
            assertThat(first.path("period").path("startDate").asText()).isEqualTo("2027-01-01");
            assertThat(first.path("period").path("endDate").asText()).isEqualTo("2027-12-31");
        } else {
            assertThat(first.path("cards").get(1).path("roleMeaning").asText()).contains("지금의 삶");
            assertThat(first.path("period").hasNonNull("startDate")).isFalse();
        }
    }

    @Test
    void dailyUsesReferencePhaseKstBoundaryAndNatalMoonAspect() {
        String id = open(FortuneType.DAILY);
        ok(choose(id, List.of(5)));
        double longitude = ephemeris.positionsAt(Instant.parse(SAMPLE_AT), Set.of(Body.MOON)).getFirst().longitudeDeg();
        var reading = ok(post(request(id, SAMPLE_AT, Map.of("sunSign", "VIRGO", "moonLongitudeDeg", longitude))));
        var period = reading.path("period");
        assertThat(period.path("startDate").asText()).isEqualTo("2024-04-09");
        assertThat(period.path("timeZone").asText()).isEqualTo("Asia/Seoul");
        assertThat(reading.path("celestial").path("dailyMoon").path("phase").asText()).isEqualTo("NEW_MOON");
        assertThat(reading.path("celestial").path("dailyNatalMoonAspect").path("aspect").asText()).isEqualTo("CONJUNCTION");
        assertThat(reading.path("evidence")).extracting(rule -> rule.path("id").asText())
                .contains("ASTROLOGY:fixture-new-moon", "ASTROLOGY:fixture-moon-conjunction");
        assertThat(reading.path("synthesis").path("text").asText()).contains("삭");
        var earlier = ok(post(request(id, "2024-04-08T14:59:59Z", Map.of("sunSign", "VIRGO"))));
        assertThat(earlier.path("period").path("startDate").asText()).isEqualTo("2024-04-08");
        var later = ok(post(request(id, "2024-04-23T23:49:00Z", Map.of("sunSign", "VIRGO"))));
        assertThat(later.path("celestial").path("dailyMoon").path("phase").asText()).isEqualTo("FULL_MOON");
        assertThat(later.path("synthesis").path("text").asText()).contains("보름달");
        assertThat(later.path("evidence")).extracting(rule -> rule.path("id").asText())
                .contains("LOCAL:LUNAR_PHASE:FULL_MOON").doesNotContain("ASTROLOGY:fixture-moon-conjunction");
        problem(post(request(id, "2080-01-01T12:00:00Z", Map.of("sunSign", "VIRGO"))),
                HttpStatus.BAD_REQUEST, "READING_OUTSIDE_EPHEMERIS_COVERAGE");
        var noAt = request(id, null, Map.of("sunSign", "VIRGO"));
        var current = ok(post(noAt));
        assertThat(current.path("period").hasNonNull("referenceAt")).isTrue();
        assertThat(ok(post(noAt))).isEqualTo(current);
    }

    @Test
    void rejectsRawFieldsAndExcessNatalPrecisionWithoutEchoingInput() {
        String id = open(FortuneType.DAILY);
        ok(choose(id, List.of(5)));
        var rawQuestion = request(id, SAMPLE_AT, Map.of("sunSign", "VIRGO"));
        rawQuestion.put("question", "SYNTHETIC_PRIVATE_MARKER");
        var rejected = post(rawQuestion);
        problem(rejected, HttpStatus.BAD_REQUEST, "INVALID_REQUEST");
        assertThat(rejected.getBody().toString()).doesNotContain("SYNTHETIC_PRIVATE_MARKER", "question");
        var rawBirth = request(id, SAMPLE_AT, Map.of("sunSign", "VIRGO", "birthPlace", "SYNTHETIC_PLACE"));
        problem(post(rawBirth), HttpStatus.BAD_REQUEST, "INVALID_REQUEST");
        var query = http.postForEntity(READ + "?question=SYNTHETIC_QUERY",
                request(id, SAMPLE_AT, Map.of("sunSign", "VIRGO")), JsonNode.class);
        problem(query, HttpStatus.BAD_REQUEST, "INVALID_REQUEST");
        assertThat(query.getBody().toString()).doesNotContain("SYNTHETIC_QUERY");
        for (var natal : List.of(Map.of("sunSign", "VIRGO", "moonSign", "CANCER"),
                Map.of("sunSign", "VIRGO", "moonLongitudeDeg", 360),
                Map.of("sunSign", "VIRGO", "moonLongitudeDeg", "20"))) {
            problem(post(request(id, SAMPLE_AT, natal)), HttpStatus.BAD_REQUEST, "INVALID_NATAL_EVIDENCE");
        }
        String annual = open(FortuneType.NEW_YEAR_2027);
        ok(choose(annual, List.of(1, 2, 3)));
        problem(post(request(annual, SAMPLE_AT, Map.of("sunSign", "VIRGO", "moonLongitudeDeg", 20))),
                HttpStatus.BAD_REQUEST, "INVALID_NATAL_EVIDENCE");
    }

    @Test
    void usesTheSameCardDifferentlyByRoleAndExportsActualVirtualExamples() throws Exception {
        var samples = new EnumMap<FortuneType, JsonNode>(FortuneType.class);
        for (var type : FortuneType.values()) {
            int sequence = type.ordinal() + 1;
            UUID id = UUID.fromString("00000000-0000-4000-8000-00000000000" + sequence);
            var at = Instant.now();
            var layout = deck.cardIds().stream().map(card -> new Card(card,
                    card.equals("MA01") ? TarotOrientation.REVERSED : TarotOrientation.UPRIGHT)).toList();
            sessions.create(new FortuneDrawSession(id, type, deck.version(), at.plusSeconds(1800), layout, List.of()), at);
            var positions = ORDER.subList(0, type.roles().size());
            ok(choose(id.toString(), positions));
            var natal = switch (type) {
                case DAILY -> Map.of("sunSign", "VIRGO", "moonLongitudeDeg", 19.0);
                case NEW_YEAR_2027 -> Map.of("sunSign", "VIRGO", "moonSign", "CANCER");
                case LIFE_OVERVIEW -> Map.of("sunSign", "VIRGO");
            };
            var payload = request(id.toString(), SAMPLE_AT, natal);
            payload.put("requestId", "00000000-0000-4000-8000-00000000001" + sequence);
            var snapshot = ok(post(payload));
            samples.put(type, snapshot);
            verifyReferences(snapshot);
            String directory = System.getProperty("stararchive.fortune.examples");
            if (directory != null) {
                var path = Files.createDirectories(Path.of(directory)).resolve(type.name() + ".json");
                json.writerWithDefaultPrettyPrinter().writeValue(path.toFile(), Map.of(
                        "createDraw", Map.of("fortuneType", type), "select", Map.of("positions", positions),
                        "createReading", payload, "readingResponse", snapshot));
            }
        }
        var firstCards = samples.values().stream().map(sample -> sample.path("cards").get(0)).toList();
        assertThat(firstCards).extracting(card -> card.path("card")).containsOnly(firstCards.getFirst().path("card"));
        assertThat(firstCards).extracting(card -> card.path("symbolism")).containsOnly(firstCards.getFirst().path("symbolism"));
        assertThat(firstCards).extracting(card -> card.path("roleMeaning")).doesNotHaveDuplicates();
        assertThat(samples.get(FortuneType.NEW_YEAR_2027).path("synthesis").path("text").asText()).contains("긴장");
        assertThat(samples.get(FortuneType.LIFE_OVERVIEW).path("cards").get(2).path("card").path("orientation").asText())
                .isEqualTo("REVERSED");
    }

    @ParameterizedTest
    @EnumSource(value = FortuneType.class, names = {"NEW_YEAR_2027", "LIFE_OVERVIEW"})
    void reconnectionSpreadsReflectOnKnownBoundariesWithoutSuggestingContact(FortuneType type) {
        String id = drawWithKnownLayout(type);
        var positions = type == FortuneType.NEW_YEAR_2027 ? List.of(5, 3, 2) : List.of(5, 3, 4, 1, 2);
        ok(choose(id, positions));
        var request = request(id, SAMPLE_AT, Map.of("sunSign", "VIRGO"));
        request.put("topic", "RECONNECTION");
        var reading = ok(post(request));
        var lastCard = reading.path("cards").get(positions.size() - 1);
        var lastReflection = reading.path("reflections").get(positions.size() - 1);

        assertThat(reading.path("versions").path("templates").asText()).isEqualTo("ko-fortune-reconnection-v7");
        assertThat(lastCard.path("card").path("cardId").asText()).isEqualTo("MA01");
        assertThat(lastCard.path("lifeExample").asText()).contains("이미 확인한 합의와 내 기대를 따로 적어 보세요.");
        assertThat(lastCard.path("roleMeaning").asText()).doesNotContain("‘재개’", "행동으로 옮길", "시험할 조건");
        assertThat(lastReflection.path("action").asText()).contains("상대에게 연락하지 않아도");
        assertThat(lastReflection.path("question").asText()).doesNotContain("오늘");
        if (type == FortuneType.NEW_YEAR_2027) {
            assertThat(lastReflection.path("question").asText()).contains("지금 정리할 수 있는 일");
        }
        assertThat(reading.path("synthesis").path("text").asText())
                .contains("상대가 직접 밝힌 연락 의사", "상대가 요청한 거리를 존중", "상대에게 연락하지 않아도")
                .doesNotContain("작은 시도를");
        assertThat(reading.path("synthesis").path("evidenceIds")).extracting(JsonNode::asText)
                .containsExactly("TAROT:MA01:REVERSED");
        assertThat(reading.path("reflections").get(1).path("evidenceIds")).isEmpty();
        assertThat(reading.path("reflections").toString()).doesNotContain("부담 없이 물어볼 사람", "작은 실험");
        assertThat(reading.path("limitations")).extracting(JsonNode::asText).contains("TAROT_SITUATION_UNSUPPORTED");
        assertThat(ok(http.getForEntity(READ + "/" + request.get("requestId"), JsonNode.class))).isEqualTo(reading);
    }

    @Test
    void preservesPublishedSituationPolicies() {
        String id = drawWithKnownLayout(FortuneType.DAILY);
        ok(choose(id, List.of(1)));
        var request = request(id, SAMPLE_AT, Map.of("sunSign", "VIRGO"));
        request.put("topic", "CAREER");
        var card = ok(post(request)).path("cards").get(0);
        assertThat(card.path("lifeExample").asText()).contains("업무 요청");
        assertThat(card.path("symbolism").asText()).doesNotContain("업무 요청");
        request.put("requestId", UUID.randomUUID());
        request.put("topic", "MONEY");
        assertThat(ok(post(request)).path("limitations")).extracting(JsonNode::asText)
                .contains("TAROT_GENERAL_FALLBACK");
        request.put("requestId", UUID.randomUUID());
        request.put("topic", "RECONNECTION");
        var unsupported = ok(post(request));
        assertThat(unsupported.path("limitations")).extracting(JsonNode::asText).contains("TAROT_SITUATION_UNSUPPORTED");
        assertThat(unsupported.path("synthesis").path("evidenceIds")).hasSize(1);
        assertThat(unsupported.path("synthesis").path("text").asText()).contains("상대가 요청한 거리를 존중");
        assertThat(unsupported.path("cards").get(0).path("evidenceIds")).isEmpty();
        assertThat(unsupported.path("reflections").get(0).path("evidenceIds")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "RECONNECTION, 상대에게 연락하지 않고 내 생활에서 정리할 일을 하나 고르는 것",
            "MONEY, 돈을 쓰거나 약속하기 전에 금액과 조건을 확인하는 것",
            "GENERAL, 지금 할 수 있는 작은 첫 시도를 고르는 것"
    })
    void dailyCrescentConnectsToTheSelectedTopic(String topic, String phaseFocus) {
        String id = drawWithKnownLayout(FortuneType.DAILY);
        ok(choose(id, List.of(2)));
        var request = request(id, "2026-12-11T05:51:00Z", Map.of("sunSign", "VIRGO"));
        request.put("topic", topic);
        var reading = ok(post(request));
        assertThat(reading.path("celestial").path("dailyMoon").path("phase").asText()).isEqualTo("WAXING_CRESCENT");
        assertThat(reading.path("synthesis").path("text").asText()).contains(phaseFocus);
        assertThat(reading.path("synthesis").path("evidenceIds")).extracting(JsonNode::asText)
                .containsExactly("TAROT:MA01:REVERSED", "LOCAL:LUNAR_PHASE:WAXING_CRESCENT");
        assertThat(reading.path("cards").get(0).path("celestialConnections").toString()).contains(phaseFocus);
        verifyReferences(reading);
    }

    @Test
    void newYearMoneyOpportunityUsesCostAndTermsBeforeAction() {
        String id = drawWithKnownLayout(FortuneType.NEW_YEAR_2027);
        ok(choose(id, List.of(2, 4, 5)));
        var request = request(id, SAMPLE_AT, Map.of("sunSign", "VIRGO"));
        request.put("topic", "MONEY");
        var reading = ok(post(request));
        var opportunity = reading.path("cards").get(1);
        assertThat(opportunity.path("lifeExample").asText()).contains("가격표나 계약서", "비용과 적용 조건")
                .doesNotContain("짧은 체험");
        assertThat(reading.path("reflections").get(1).path("action").asText())
                .contains("금액이나 적용 조건을 확인할 자료");
        verifyReferences(reading);
    }

    @Test
    void moneyReadingWithoutCardEvidenceKeepsTheDailyPhaseSeparate() {
        String id = drawWithKnownLayout(FortuneType.DAILY);
        ok(choose(id, List.of(3)));
        var request = request(id, SAMPLE_AT, Map.of("sunSign", "VIRGO"));
        request.put("topic", "MONEY");
        var reading = ok(post(request));
        var card = reading.path("cards").get(0);
        assertThat(card.path("interpretationPolicy").asText()).isEqualTo("UNSUPPORTED");
        assertThat(card.path("evidenceIds")).isEmpty();
        assertThat(reading.path("summary").path("evidenceIds")).isEmpty();
        assertThat(reading.path("synthesis").path("text").asText())
                .startsWith("이번 리딩에는 금전 상황에 직접 적용할 카드 근거가 없어요.")
                .contains("오늘의 달 위상은 삭이에요.", "‘오늘의 카드’ 자리에는 이 주제의 카드 해석을 생략했어요.")
                .doesNotContain("오늘의 카드 자리에서 다룬 우선순위");
        assertThat(reading.path("synthesis").path("evidenceIds")).extracting(JsonNode::asText)
                .containsExactly("ASTROLOGY:fixture-new-moon");
        verifyReferences(reading);
    }

    @Test
    void careerSynthesisStartsFromSpecificEvidenceEvenWithFallbackAtBothEnds() {
        String id = drawWithKnownLayout(FortuneType.NEW_YEAR_2027);
        ok(choose(id, List.of(2, 4, 5)));
        var request = request(id, SAMPLE_AT, Map.of("sunSign", "VIRGO"));
        request.put("topic", "CAREER");
        var reading = ok(post(request));
        assertThat(reading.path("cards")).extracting(card -> card.path("interpretationPolicy").asText())
                .containsExactly("GENERAL_FALLBACK", "SPECIFIC", "GENERAL_FALLBACK");
        assertThat(reading.path("cards").get(0).path("roleMeaning").asText()).contains("카드의 기본 해석");
        assertThat(reading.path("cards").get(0).path("evidenceIds")).extracting(JsonNode::asText)
                .containsExactly("TAROT:MA01:REVERSED");
        assertThat(reading.path("summary").path("evidenceIds")).extracting(JsonNode::asText)
                .containsExactly("TAROT:MA03:UPRIGHT");
        assertThat(reading.path("synthesis").path("text").asText())
                .startsWith("‘열어볼 기회’ 자리의 단서예요. “새 업무 요청을 받았다면")
                .contains("‘올해의 주제’ · ‘실천 방향’ 자리에는 카드의 기본 해석을 사용했어요.");
        assertThat(reading.path("synthesis").path("evidenceIds")).extracting(JsonNode::asText)
                .containsExactly("TAROT:MA03:UPRIGHT");
        verifyReferences(reading);
        assertThat(ok(http.getForEntity(READ + "/" + request.get("requestId"), JsonNode.class))).isEqualTo(reading);
    }

    @Test
    void moneySynthesisQuotesOnlyApplicableSituationalEvidenceInSpreadOrder() {
        String id = drawWithKnownLayout(FortuneType.LIFE_OVERVIEW);
        ok(choose(id, ORDER));
        var request = request(id, SAMPLE_AT, Map.of("sunSign", "VIRGO"));
        request.put("topic", "MONEY");
        var reading = ok(post(request));
        assertThat(reading.path("cards")).extracting(card -> card.path("interpretationPolicy").asText())
                .containsExactly("GENERAL_FALLBACK", "UNSUPPORTED", "SPECIFIC", "SPECIFIC", "GENERAL_FALLBACK");
        assertThat(reading.path("cards").get(1).path("evidenceIds")).isEmpty();
        assertThat(reading.path("summary").path("evidenceIds")).extracting(JsonNode::asText)
                .containsExactly("TAROT:MA01:REVERSED");
        assertThat(reading.path("synthesis").path("text").asText())
                .startsWith("‘반복되는 패턴’ 자리의 단서예요. “서면으로 확인한 금액")
                .contains("‘내가 가진 힘’ 자리의 단서예요. “줄어든 지출",
                        "‘과거’ · ‘앞으로의 방향’ 자리에는 카드의 기본 해석을 사용했어요.",
                        "‘현재’ 자리에는 이 주제의 카드 해석을 생략했어요.");
        assertThat(reading.path("synthesis").path("evidenceIds")).extracting(JsonNode::asText)
                .containsExactly("TAROT:MA01:REVERSED", "TAROT:MA03:UPRIGHT");
        verifyReferences(reading);
    }

    @Test
    void careerFallbackAloneDoesNotBecomeSituationalSynthesis() {
        String id = drawWithKnownLayout(FortuneType.DAILY);
        ok(choose(id, List.of(2)));
        var request = request(id, SAMPLE_AT, Map.of("sunSign", "VIRGO"));
        request.put("topic", "CAREER");
        var reading = ok(post(request));
        assertThat(reading.path("cards").get(0).path("interpretationPolicy").asText()).isEqualTo("GENERAL_FALLBACK");
        assertThat(reading.path("summary").path("evidenceIds")).isEmpty();
        assertThat(reading.path("synthesis").path("text").asText())
                .startsWith("이번 리딩에는 직장 상황에 직접 적용할 카드 근거가 없어요.")
                .contains("‘오늘의 카드’ 자리에는 카드의 기본 해석을 사용했어요.");
        assertThat(reading.path("synthesis").path("evidenceIds")).extracting(JsonNode::asText)
                .containsExactly("ASTROLOGY:fixture-new-moon");
    }

    @Test
    void actionDirectionAsksWhatToCheckWhenACardRaisesUnfairness() {
        String id = drawWithKnownLayout(FortuneType.NEW_YEAR_2027, Set.of("CUKI"));
        ok(choose(id, List.of(1, 4, deck.cardIds().indexOf("CUKI") + 1)));
        var request = request(id, SAMPLE_AT, Map.of("sunSign", "VIRGO"));
        request.put("topic", "RELATIONSHIPS");
        var reading = ok(post(request));

        var action = reading.path("cards").get(2);
        assertThat(action.path("roleMeaning").asText())
                .contains("당사자 모두가 의견을 말할 기회", "무엇부터 확인할지")
                .doesNotContain("불공정", "행동으로 옮길");
        assertThat(action.path("evidenceIds")).extracting(JsonNode::asText).containsExactly("TAROT:CUKI:REVERSED");
        assertThat(reading.path("synthesis").path("text").asText()).contains("당사자 모두가 의견을 말할 기회");
        assertThat(reading.path("evidence")).filteredOn(e -> e.path("id").asText().equals("TAROT:CUKI:REVERSED"))
                .extracting(e -> e.path("tags").get(0).asText()).containsExactly("불공정");
    }

    @Test
    void currentAndStrengthPositionsKeepSharingBoundariesAndResponsesToDisruption() {
        String id = drawWithKnownLayout(FortuneType.LIFE_OVERVIEW, Set.of("SW06"));
        ok(choose(id, List.of(1, deck.cardIds().indexOf("SW06") + 1, 2, deck.cardIds().indexOf("MA16") + 1, 4)));
        var request = request(id, SAMPLE_AT, Map.of("sunSign", "VIRGO"));
        request.put("topic", "RELATIONSHIPS");
        var reading = ok(post(request));

        var current = reading.path("cards").get(1);
        assertThat(current.path("roleMeaning").asText())
                .contains("이야기를 전할 사람과 설명 범위").doesNotContain("‘공개’");
        var strength = reading.path("cards").get(3);
        assertThat(strength.path("roleMeaning").asText())
                .contains("확인할 수 있었던 사실", "취했던 대응 중 도움이 된 점").doesNotContain("전제붕괴");
        assertThat(reading.path("synthesis").path("text").asText())
                .contains("이야기를 전할 사람과 설명 범위", "확인할 수 있었던 사실");
        verifyReferences(reading);
    }

    @Test
    void synthesisConnectsThemesWithVowelAndConsonantEndingsWithoutFixedParticles() {
        String id = drawWithKnownLayout(FortuneType.NEW_YEAR_2027);
        ok(choose(id, List.of(1, 3, 4)));
        var result = ok(post(request(id, SAMPLE_AT, Map.of("sunSign", "VIRGO"))));
        assertThat(result.path("synthesis").path("text").asText())
                .contains("‘준비’에서 먼저 확인할 점", "‘돌봄’에 관해 다음 선택")
                .doesNotContain("‘준비’을", "‘돌봄’를");
        verifyReferences(result);
    }

    @Test
    void displaysTheCuratedFirstTarotTagWithoutChangingEvidenceTagOrder() {
        String id = drawWithKnownLayout(FortuneType.DAILY, Set.of("CUKN"));
        ok(choose(id, List.of(deck.cardIds().indexOf("CUKN") + 1)));
        var reading = ok(post(request(id, SAMPLE_AT, Map.of("sunSign", "VIRGO"))));

        for (var text : List.of(reading.path("summary").path("text"), reading.path("synthesis").path("text"),
                reading.path("cards").get(0).path("roleMeaning"), reading.path("reflections").get(0).path("question"))) {
            assertThat(text.asText()).contains("표현과 확인된 조건의 차이").doesNotContain("‘과장’", "조건검증");
        }
        var tarot = StreamSupport.stream(reading.path("evidence").spliterator(), false)
                .filter(item -> item.path("id").asText().equals("TAROT:CUKN:REVERSED")).findFirst().orElseThrow();
        assertThat(tarot.path("tags")).extracting(JsonNode::asText).containsExactly("과장", "조건검증");
        assertThat(reading.path("versions").path("templates").asText()).isEqualTo("ko-fortune-v7");
        verifyReferences(reading);
    }

    @ParameterizedTest
    @CsvSource({
            "SWQU, UPRIGHT, 슬픔, 가상 소드 카드 표시, 슬픔",
            "PEKI, REVERSED, 자원남용, 가상 펜타클 카드 표시, 필요 이상으로 쓰고 있는 자원",
            "MA14, UPRIGHT, 조율, 서로 다른 요구의 균형, 가상 메이저 카드 표시",
            "MA14, REVERSED, 조율, 가상 메이저 카드 표시, 서로 다른 요구의 균형"
    })
    void displaysEditorialPhrasesForTheReviewedCardDirections(String cardId, TarotOrientation orientation,
                                                              String rawTag, String phrase, String previousLabel) {
        var reversed = orientation == TarotOrientation.REVERSED ? Set.of(cardId) : Set.<String>of();
        String id = drawWithKnownLayout(FortuneType.DAILY, reversed);
        ok(choose(id, List.of(deck.cardIds().indexOf(cardId) + 1)));
        var reading = ok(post(request(id, SAMPLE_AT, Map.of("sunSign", "VIRGO"))));

        for (var text : List.of(reading.path("summary").path("text"), reading.path("synthesis").path("text"),
                reading.path("cards").get(0).path("roleMeaning"), reading.path("reflections").get(0).path("question"))) {
            assertThat(text.asText()).contains(phrase).doesNotContain("‘" + previousLabel + "’");
        }
        var evidenceId = "TAROT:" + cardId + ":" + orientation.name();
        var tarot = StreamSupport.stream(reading.path("evidence").spliterator(), false)
                .filter(item -> item.path("id").asText().equals(evidenceId)).findFirst().orElseThrow();
        assertThat(tarot.path("tags")).extracting(JsonNode::asText).contains(rawTag);
        verifyReferences(reading);
    }

    @ParameterizedTest
    @CsvSource({
            "CAREER, 가상 직장 주제 표시, 관계에서 다시 살펴볼 점",
            "ROMANCE, 관계에서 다시 살펴볼 점, 가상 직장 주제 표시"
    })
    void displaysTheReversedFiveOfCupsThemeForTheSelectedTopic(String topic, String expected, String other) {
        String id = drawWithKnownLayout(FortuneType.DAILY, Set.of("CU05"));
        ok(choose(id, List.of(deck.cardIds().indexOf("CU05") + 1)));
        var input = request(id, SAMPLE_AT, Map.of("sunSign", "VIRGO"));
        input.put("topic", topic);
        var reading = ok(post(input));

        for (var text : List.of(reading.path("cards").get(0).path("roleMeaning"),
                reading.path("reflections").get(0).path("question"))) {
            assertThat(text.asText()).contains(expected).doesNotContain("‘" + other + "’");
        }
        assertThat(reading.path("evidence")).filteredOn(item -> item.path("id").asText().equals("TAROT:CU05:REVERSED"))
                .extracting(item -> item.path("tags").get(0).asText()).containsExactly("관계재검토");
        verifyReferences(reading);
    }

    @Test
    void presentsSituationEvidenceAsAQuoteInTheReadingProse() {
        String id = drawWithKnownLayout(FortuneType.DAILY);
        ok(choose(id, List.of(deck.cardIds().indexOf("MA14") + 1)));
        var input = request(id, SAMPLE_AT, Map.of("sunSign", "VIRGO"));
        input.put("topic", "CAREER");
        var reading = ok(post(input));
        var text = "확인한 업무 조건을 한 줄 적는다.";

        for (var display : List.of(reading.path("summary").path("text"), reading.path("synthesis").path("text"),
                reading.path("cards").get(0).path("lifeExample"))) {
            assertThat(display.asText()).contains("“" + text + "”");
        }
        assertThat(reading.path("evidence")).filteredOn(item -> item.path("id").asText().equals("TAROT:MA14:UPRIGHT"))
                .extracting(item -> item.path("text").asText()).containsExactly(text);
    }

    private static void verifyReferences(JsonNode snapshot) {
        var evidence = StreamSupport.stream(snapshot.path("evidence").spliterator(), false)
                .map(item -> item.path("id").asText()).toList();
        for (String field : List.of("summary", "synthesis")) {
            assertThat(snapshot.path(field).path("evidenceIds")).extracting(JsonNode::asText)
                    .isSubsetOf(evidence);
        }
        for (var card : snapshot.path("cards")) {
            assertThat(card.path("evidenceIds")).extracting(JsonNode::asText).isSubsetOf(evidence);
            for (var connection : card.path("celestialConnections")) {
                assertThat(connection.path("evidenceIds")).extracting(JsonNode::asText).isSubsetOf(evidence);
            }
        }
    }

    private String drawWithKnownLayout(FortuneType type) {
        return drawWithKnownLayout(type, Set.of("MA01"));
    }

    private String drawWithKnownLayout(FortuneType type, Set<String> reversedCards) {
        var id = UUID.randomUUID();
        var now = Instant.now();
        var layout = deck.cardIds().stream().map(card -> new Card(card,
                reversedCards.contains(card) ? TarotOrientation.REVERSED : TarotOrientation.UPRIGHT)).toList();
        sessions.create(new FortuneDrawSession(id, type, deck.version(), now.plusSeconds(1800), layout, List.of()), now);
        return id.toString();
    }

    private String open(FortuneType type) {
        var response = http.postForEntity(DRAW, Map.of("fortuneType", type), JsonNode.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return response.getBody().path("sessionId").asText();
    }

    private ResponseEntity<JsonNode> choose(String id, List<Integer> positions) {
        return http.exchange(DRAW + "/" + id + "/selection", HttpMethod.PUT,
                new HttpEntity<>(Map.of("positions", positions)), JsonNode.class);
    }

    private static Map<String, Object> request(String id, String at, Map<String, ?> natal) {
        var request = new HashMap<String, Object>();
        request.put("requestId", UUID.randomUUID());
        request.put("drawSessionId", id);
        request.put("natal", natal);
        if (at != null) {
            request.put("at", at);
        }
        return request;
    }

    private ResponseEntity<JsonNode> post(Map<String, Object> payload) {
        return http.postForEntity(READ, payload, JsonNode.class);
    }

    private static JsonNode ok(ResponseEntity<JsonNode> response) {
        assertThat(response.getStatusCode()).as("%s", response.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        return response.getBody();
    }

    private static void problem(ResponseEntity<JsonNode> response, HttpStatus status, String code) {
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getBody().path("code").asText()).isEqualTo(code);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FortuneFixture {
        @Bean
        @Primary
        KnowledgeReleasePort fortuneTestKnowledge(TarotDeck deck) {
            var source = new Source("fortune-fixture", "하네스", "운세 API 가상 지식", "fixture 1",
                    URI.create("https://example.invalid/fortune-fixture"));
            var citations = List.of(new Citation(source.id(), "가상 카드와 천체 규칙"));
            var cards = deck.cardIds().stream().flatMap(card -> Arrays.stream(TarotOrientation.values())
                    .map(orientation -> meaning(card, orientation, citations))).toList();
            var rules = List.of(
                    new AstrologyRule("fixture-virgo", "NATAL_SUN.VIRGO", "무엇을 관찰했고 무엇을 추측했는지 나누어 적어 보세요.",
                            List.of("관찰"), citations),
                    new AstrologyRule("fixture-new-moon", "LUNAR_PHASE.NEW_MOON", "부담 없이 한 번 시도할 일을 하나 정해 보세요.",
                            List.of("실행"), citations),
                    new AstrologyRule("fixture-moon-conjunction", "ASPECT.CONJUNCTION",
                            "오늘 느낀 요구와 평소 익숙한 대응이 만난 순간을 돌아보세요.", List.of("관찰"), citations));
            var labels = List.of(
                    new CardDisplayLabel("SWQU", TarotOrientation.UPRIGHT, "슬픔", null, "가상 소드 카드 표시"),
                    new CardDisplayLabel("PEKI", TarotOrientation.REVERSED, "자원남용", null, "가상 펜타클 카드 표시"),
                    new CardDisplayLabel("MA14", TarotOrientation.REVERSED, "조율", null, "가상 메이저 카드 표시"),
                    new CardDisplayLabel("CU05", TarotOrientation.REVERSED, "관계재검토", ReadingTopic.CAREER,
                            "가상 직장 주제 표시"));
            var release = new PublishedRelease("synthetic-fortune-v1", "f".repeat(64),
                    new KnowledgeContent(List.of(source), cards, rules), labels);
            return () -> Optional.of(release);
        }

        private static TarotMeaning meaning(String card, TarotOrientation orientation, List<Citation> citations) {
            var situations = new EnumMap<Situation, SituationMeaning>(Situation.class);
            for (var situation : Situation.values()) {
                situations.put(situation, new SituationMeaning(SituationPolicy.GENERAL_FALLBACK, null));
            }
            if (!List.of("MA01", "MA04").contains(card)) {
                situations.put(Situation.CAREER, new SituationMeaning(SituationPolicy.SPECIFIC,
                        "새 업무 요청을 받았다면 마감과 완료 조건을 먼저 확인해 보세요."));
            }
            if (card.equals("MA14")) {
                situations.put(Situation.CAREER, new SituationMeaning(SituationPolicy.SPECIFIC,
                        "확인한 업무 조건을 한 줄 적는다."));
            }
            if (card.equals("MA01")) {
                situations.put(Situation.MONEY, new SituationMeaning(SituationPolicy.SPECIFIC,
                        "서면으로 확인한 금액과 들은 금액을 따로 적어 보세요."));
            } else if (card.equals("MA03")) {
                situations.put(Situation.MONEY, new SituationMeaning(SituationPolicy.SPECIFIC,
                        "줄어든 지출이 앞으로도 유지될 조건을 살펴보세요."));
            } else if (card.equals("MA02")) {
                situations.put(Situation.MONEY, new SituationMeaning(SituationPolicy.UNSUPPORTED, null));
            }
            boolean resumedMotif = card.equals("MA01") && orientation == TarotOrientation.REVERSED;
            situations.put(Situation.RECONNECTION, resumedMotif
                    ? new SituationMeaning(SituationPolicy.SPECIFIC, "이미 확인한 합의와 내 기대를 따로 적어 보세요.")
                    : new SituationMeaning(SituationPolicy.UNSUPPORTED, null));
            var tags = switch (card) {
                case "MA04" -> List.of("실행", "관찰");
                case "MA02" -> List.of("보류", "관찰");
                case "MA01" -> resumedMotif ? List.of("재개") : List.of("도구");
                case "MA03" -> List.of("돌봄");
                case "MA16" -> List.of("전제붕괴");
                case "CUKI" -> orientation == TarotOrientation.REVERSED ? List.of("불공정") : List.of("책임");
                case "SW06" -> orientation == TarotOrientation.REVERSED ? List.of("공개") : List.of("이동");
                case "CUKN" -> orientation == TarotOrientation.REVERSED ? List.of("조건검증", "과장") : List.of("제안");
                case "MA14" -> List.of("조율", "절제");
                case "CU05" -> orientation == TarotOrientation.REVERSED ? List.of("관계재검토", "회복") : List.of("아쉬움");
                case "SWQU" -> List.of("슬픔", "분리");
                case "PEKI" -> List.of("자원남용", "권한점검");
                default -> List.of("준비");
            };
            var text = switch (card) {
                case "MA04" -> "왕좌의 인물은 계획을 받쳐 주는 질서와 책임을 떠올리게 해요.";
                case "MA02" -> "기둥 사이에 앉은 인물은 판단을 서두르기 전에 더 살펴볼 여지를 보여 줘요.";
                case "MA01" -> orientation == TarotOrientation.REVERSED
                        ? "탁자 위의 여러 도구는 손에 쥔 자원과 아직 써 보지 않은 자원을 돌아보게 해요."
                        : "탁자 위의 도구는 이미 가진 자원으로 첫 시도를 준비하는 모습을 떠올리게 해요.";
                case "MA03" -> "풍성한 정원은 돌보는 일에 들인 시간과 여유를 떠올리게 해요.";
                default -> "첫걸음 앞에 선 인물은 움직이기 전에 챙길 준비를 떠올리게 해요.";
            };
            return new TarotMeaning(card, orientation, text, tags, citations, situations);
        }
    }
}

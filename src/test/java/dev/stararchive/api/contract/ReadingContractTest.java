package dev.stararchive.api.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.stararchive.api.application.port.KnowledgeReleasePort;
import dev.stararchive.api.application.port.TarotDrawSessionStore;
import dev.stararchive.api.domain.KnowledgeContent;
import dev.stararchive.api.domain.KnowledgeContent.AstrologyRule;
import dev.stararchive.api.domain.KnowledgeContent.Citation;
import dev.stararchive.api.domain.KnowledgeContent.Situation;
import dev.stararchive.api.domain.KnowledgeContent.SituationMeaning;
import dev.stararchive.api.domain.KnowledgeContent.SituationPolicy;
import dev.stararchive.api.domain.KnowledgeContent.Source;
import dev.stararchive.api.domain.KnowledgeContent.TarotMeaning;
import dev.stararchive.api.domain.TarotDeck;
import dev.stararchive.api.domain.TarotDrawSession;
import dev.stararchive.api.domain.TarotDrawSession.Card;
import dev.stararchive.api.domain.TarotOrientation;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("harness")
class ReadingContractTest {
    private static final String PATH = "/api/v1/readings";

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private TarotDrawSessionStore draws;

    @Autowired
    private SyntheticKnowledge knowledge;

    @Test
    void combinesTheSelectedCardWithLocalTransitFactsUsingTraceableRules() throws Exception {
        var draw = seedDraw(TarotOrientation.UPRIGHT, 1);
        var request = request(draw);
        var first = ok(http.postForEntity(PATH, request, JsonNode.class));
        assertThat(first.path("topic").asText()).isEqualTo("CAREER");
        assertThat(first.path("topicOrigin").asText()).isEqualTo("QUESTION");
        assertThat(first.path("birthTimePrecision").asText()).isEqualTo("MINUTE");
        assertThat(first.path("purpose").asText()).isEqualTo("REFLECTION");
        assertThat(first.path("card").path("cardId").asText()).isEqualTo("MA00");
        assertThat(first.path("card").path("orientation").asText()).isEqualTo("UPRIGHT");
        assertThat(first.path("versions").path("knowledge").asText()).isEqualTo("synthetic-reading-1");
        assertThat(first.path("versions").path("knowledgeSha256").asText()).isEqualTo("a".repeat(64));
        assertThat(first.path("versions").path("deck").asText()).isEqualTo("star-archive-1");
        assertThat(first.path("versions").path("transitRuleSet").asText()).isEqualTo("MAJOR_LONGITUDE_ASPECTS_V1");
        assertThat(first.path("versions").path("timeZoneRules").asText()).isNotBlank();
        assertThat(first.path("versions").path("inference").asText()).isEqualTo("one-card-transit-v2");
        assertThat(first.path("versions").path("templates").asText()).isEqualTo("ko-reflection-v2");
        assertThat(first.path("sharedThemes").toString()).isEqualTo("[\"협력\"]");

        var evidence = first.path("evidence");
        assertThat(evidence.get(0).path("text").asText()).isEqualTo("합성 순방향 직장 문장");
        assertThat(evidence.get(1).path("id").asText()).isEqualTo("ASTROLOGY:fixture-trine");
        assertThat(evidence.get(2).path("id").asText()).isEqualTo("ASTROLOGY:fixture-conjunction");
        assertThat(first.path("tensions").get(0).path("tarotTag").asText()).isEqualTo("실행");
        assertThat(first.path("tensions").get(0).path("astrologyTag").asText()).isEqualTo("보류");
        assertThat(first.path("transits")).hasSize(4);
        assertThat(first.path("sources").get(0).path("id").asText()).isEqualTo("synthetic-source");
        verifyLinks(first);

        var sameInput = new LinkedHashMap<>(request);
        sameInput.put("requestId", UUID.randomUUID().toString());
        var another = ok(http.postForEntity(PATH, sameInput, JsonNode.class));
        for (String property : List.of("evidence", "transits", "moon", "blocks", "tensions", "versions")) {
            assertThat(another.path(property)).isEqualTo(first.path(property));
        }
        assertThat(first.toString()).doesNotContain("2024-03-21", "21:00", "Asia/Seoul", "테스트마커");
    }

    @Test
    void orientationAndSelectedTopicChangeTheSymbolicEvidence() throws Exception {
        var request = request(seedDraw(TarotOrientation.REVERSED, 1));
        request.put("topic", "CAREER");
        request.put("question", "요즘 예산이 고민이에요");
        var reading = ok(http.postForEntity(PATH, request, JsonNode.class));
        assertThat(reading.path("topic").asText()).isEqualTo("CAREER");
        assertThat(reading.path("topicOrigin").asText()).isEqualTo("EXPLICIT");
        assertThat(reading.path("card").path("orientation").asText()).isEqualTo("REVERSED");
        assertThat(reading.path("evidence").get(0).path("text").asText()).isEqualTo("합성 역방향 직장 문장");
        assertThat(reading.path("tensions")).isEmpty();
        assertThat(reading.path("sharedThemes").toString()).isEqualTo("[\"보류\"]");
    }

    @Test
    void retainsTheFirstSnapshotWhenTheReleaseDisappearsAndRejectsChangedInputs() throws Exception {
        var request = request(seedDraw(TarotOrientation.UPRIGHT, 1));
        var first = ok(http.postForEntity(PATH, request, JsonNode.class));
        knowledge.available = false;

        assertThat(ok(http.postForEntity(PATH, request, JsonNode.class))).isEqualTo(first);
        assertThat(ok(http.getForEntity(PATH + "/" + first.path("readingId").asText(), JsonNode.class)))
                .isEqualTo(first);

        request.put("question", "바뀐 질문");
        assertProblem(http.postForEntity(PATH, request, JsonNode.class), HttpStatus.CONFLICT, "READING_REQUEST_CONFLICT");
        request.put("requestId", UUID.randomUUID().toString());
        assertProblem(http.postForEntity(PATH, request, JsonNode.class), HttpStatus.SERVICE_UNAVAILABLE, "NO_PUBLISHED_KNOWLEDGE");
    }

    @Test
    void dateOnlyAndUnsupportedSituationLeaveTheRelevantEvidenceOut() throws Exception {
        var request = request(seedDraw(TarotOrientation.UPRIGHT, 1));
        request.put("question", "재회할지 고민이에요");
        request.put("birth", Map.of("birthDate", "2024-03-21", "timeZone", "Asia/Seoul"));
        var reading = ok(http.postForEntity(PATH, request, JsonNode.class));
        assertThat(reading.path("topic").asText()).isEqualTo("RECONNECTION");
        assertThat(reading.path("birthTimePrecision").asText()).isEqualTo("DATE_ONLY");
        assertThat(reading.path("transits")).isEmpty();
        assertThat(reading.path("limitations").toString()).contains(
                "BIRTH_TIME_NOT_PROVIDED", "TAROT_SITUATION_UNSUPPORTED");
        assertThat(reading.path("evidence")).hasSize(1);
        assertThat(reading.path("evidence").get(0).path("factIds").get(0).asText()).isEqualTo("FACT:MOON");
        assertThat(blockText(reading, "LIMITATION")).isEqualTo("이 주제에 맞는 카드 해석이 없어 천체의 상징 해석만 제시합니다.");
        assertThat(blockText(reading, "REFLECTION")).isIn("이 관계를 떠올릴 때 내 일상에서 지키고 싶은 것은 무엇인가요?",
                "상대가 직접 표현한 의사와 내가 지키고 싶은 경계는 각각 무엇인가요?");
    }

    @Test
    void identifiesGeneralCardMeaningWhenTheTopicHasNoSpecificWording() throws Exception {
        var request = request(seedDraw(TarotOrientation.UPRIGHT, 1));
        request.put("topic", "MONEY");
        var reading = ok(http.postForEntity(PATH, request, JsonNode.class));

        assertThat(reading.path("limitations").toString()).contains("TAROT_GENERAL_FALLBACK");
        assertThat(blockText(reading, "TAROT")).isEqualTo("합성 카드 기본 문장");
        assertThat(blockText(reading, "LIMITATION")).isEqualTo("이 주제에 맞춘 카드 문장이 없어 카드의 기본 해석을 제시합니다.");
    }

    private static String blockText(JsonNode reading, String kind) {
        for (var block : reading.path("blocks")) {
            if (block.path("kind").asText().equals(kind)) {
                return block.path("text").asText();
            }
        }
        throw new AssertionError("No reading text block of kind " + kind);
    }

    @Test
    void unsupportedCardAndUnmatchedSkyReturnExplicitLimits() throws Exception {
        var request = request(seedDraw(TarotOrientation.UPRIGHT, 2));
        request.remove("birth");
        request.put("question", "이직과 저축 중 하나가 고민이에요");
        request.put("at", "2024-04-23T23:49:00Z");
        var reading = ok(http.postForEntity(PATH, request, JsonNode.class));
        assertThat(reading.path("topic").asText()).isEqualTo("GENERAL");
        assertThat(reading.path("evidence")).isEmpty();
        assertThat(reading.path("limitations").toString()).contains(
                "CARD_NOT_IN_RELEASE", "NO_MATCHING_ASTROLOGY_RULE", "NO_SYMBOLIC_EVIDENCE");
        assertThat(reading.path("blocks").get(0).path("kind").asText()).isEqualTo("LIMITATION");
        assertThat(reading.path("moon").path("phase").asText()).isEqualTo("FULL_MOON");
    }

    @Test
    void concurrentIdenticalRequestsShareTheSameSnapshot() throws Exception {
        var request = request(seedDraw(TarotOrientation.UPRIGHT, 1));
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> postOnSignal(request, start));
            var second = executor.submit(() -> postOnSignal(request, start));
            start.countDown();
            assertThat(first.get(10, TimeUnit.SECONDS)).isEqualTo(second.get(10, TimeUnit.SECONDS));
        }
    }

    @Test
    void requiresAConfirmedDrawAndRejectsBadBirthAndInstantInputs() throws Exception {
        var sessionId = UUID.fromString(http.postForObject("/api/v1/draw-sessions", null, JsonNode.class)
                .path("sessionId").asText());
        assertProblem(http.postForEntity(PATH, request(sessionId), JsonNode.class), HttpStatus.CONFLICT,
                "DRAW_SELECTION_REQUIRED");

        var request = request(seedDraw(TarotOrientation.UPRIGHT, 1));
        request.put("birth", Map.of("birthDate", "2024-11-03", "timeZone", "America/New_York", "birthTime", "01:30"));
        var problem = assertProblem(http.postForEntity(PATH, request, JsonNode.class), HttpStatus.BAD_REQUEST,
                "AMBIGUOUS_LOCAL_TIME");
        assertThat(problem.path("validOffsets").toString()).isEqualTo("[\"-04:00\",\"-05:00\"]");

        request.put("at", "2051-01-01T00:00:00Z");
        assertProblem(http.postForEntity(PATH, request, JsonNode.class), HttpStatus.BAD_REQUEST,
                "READING_OUTSIDE_EPHEMERIS_COVERAGE");
        assertProblem(http.getForEntity(PATH + "/" + UUID.randomUUID(), JsonNode.class),
                HttpStatus.NOT_FOUND, "READING_NOT_FOUND");
    }

    @AfterEach
    void restoreKnowledge() {
        knowledge.available = true;
    }

    private JsonNode postOnSignal(Map<String, Object> request, CountDownLatch start) throws InterruptedException {
        if (!start.await(5, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Concurrent reading did not start.");
        }
        return ok(http.postForEntity(PATH, request, JsonNode.class));
    }

    private UUID seedDraw(TarotOrientation orientation, int position) throws Exception {
        var mapper = new ObjectMapper();
        TarotDeck deck;
        try (var json = getClass().getResourceAsStream("/tarot/star-archive-1.json")) {
            deck = mapper.readValue(json, TarotDeck.class);
        }
        var layout = deck.cardIds().stream().map(id -> new Card(id, orientation)).toList();
        var now = Instant.now();
        var id = UUID.randomUUID();
        draws.create(new TarotDrawSession(id, deck.version(), now.plusSeconds(120), layout, position), now);
        return id;
    }

    private static Map<String, Object> request(UUID drawSessionId) {
        var body = new LinkedHashMap<String, Object>();
        body.put("requestId", UUID.randomUUID().toString());
        body.put("drawSessionId", drawSessionId.toString());
        body.put("at", "2024-04-08T18:00:00Z");
        body.put("question", "이직할 때 무엇을 확인할까요? 테스트마커");
        body.put("birth", Map.of("birthDate", "2024-03-21", "timeZone", "Asia/Seoul", "birthTime", "21:00"));
        return body;
    }

    private static void verifyLinks(JsonNode reading) {
        var facts = new HashSet<String>();
        facts.add(reading.path("moon").path("id").asText());
        reading.path("transits").forEach(fact -> facts.add(fact.path("id").asText()));
        var evidence = new HashSet<String>();
        reading.path("evidence").forEach(item -> {
            assertThat(evidence.add(item.path("id").asText())).isTrue();
            assertThat(item.path("citations")).isNotEmpty();
            item.path("factIds").forEach(id -> assertThat(facts).contains(id.asText()));
        });
        reading.path("blocks").forEach(block -> {
            assertThat(block.path("text").asText()).isNotBlank();
            block.path("evidenceIds").forEach(id -> assertThat(evidence).contains(id.asText()));
            block.path("factIds").forEach(id -> assertThat(facts).contains(id.asText()));
        });
    }

    private static JsonNode ok(ResponseEntity<JsonNode> response) {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        return response.getBody();
    }

    private static JsonNode assertProblem(ResponseEntity<JsonNode> response, HttpStatus status, String code) {
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(response.getBody().path("code").asText()).isEqualTo(code);
        return response.getBody();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixtureConfiguration {
        @Bean
        @Primary
        SyntheticKnowledge syntheticKnowledge() {
            return new SyntheticKnowledge();
        }
    }

    static final class SyntheticKnowledge implements KnowledgeReleasePort {
        private volatile boolean available = true;
        private final PublishedRelease fixture = fixture();

        @Override
        public Optional<PublishedRelease> publishedRelease() {
            return available ? Optional.of(fixture) : Optional.empty();
        }

        private static PublishedRelease fixture() {
            var source = new Source("synthetic-source", "Synthetic", "Reading integration fixture", "fixture 1",
                    URI.create("https://example.invalid/reading-fixture"));
            var citations = List.of(new Citation(source.id(), "Synthetic fixture paragraph"));
            var tarot = new ArrayList<TarotMeaning>();
            for (var orientation : TarotOrientation.values()) {
                var context = new EnumMap<Situation, SituationMeaning>(Situation.class);
                for (var situation : Situation.values()) {
                    context.put(situation, new SituationMeaning(SituationPolicy.GENERAL_FALLBACK, null));
                }
                var upright = orientation == TarotOrientation.UPRIGHT;
                String career = upright ? "합성 순방향 직장 문장" : "합성 역방향 직장 문장";
                context.put(Situation.CAREER, new SituationMeaning(SituationPolicy.SPECIFIC, career));
                context.put(Situation.RECONNECTION, new SituationMeaning(SituationPolicy.UNSUPPORTED, null));
                tarot.add(new TarotMeaning("MA00", orientation, "합성 카드 기본 문장",
                        upright ? List.of("실행", "협력") : List.of("보류"), citations, context));
            }

            var rules = List.of(
                    new AstrologyRule("fixture-conjunction", "ASPECT.CONJUNCTION", "합성 합 문장", List.of("관찰"), citations),
                    new AstrologyRule("fixture-trine", "ASPECT.TRINE", "합성 삼분 문장", List.of("협력", "보류"), citations),
                    new AstrologyRule("fixture-lunar", "LUNAR_PHASE.NEW_MOON", "합성 삭 문장", List.of("관찰"), citations));
            return new PublishedRelease("synthetic-reading-1", "a".repeat(64),
                    new KnowledgeContent(List.of(source), tarot, rules));
        }
    }
}

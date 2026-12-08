package dev.stararchive.api.harness;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import dev.stararchive.api.application.port.KnowledgeReleasePort;
import dev.stararchive.api.application.port.KnowledgeReleasePort.PublishedRelease;
import dev.stararchive.api.application.reading.ReadingSnapshot;
import dev.stararchive.api.application.reading.ReadingSnapshot.EvidenceKind;
import dev.stararchive.api.application.reading.ReadingSnapshot.TopicOrigin;
import dev.stararchive.api.application.reading.ReadingTopic;
import dev.stararchive.api.domain.KnowledgeContent;
import dev.stararchive.api.domain.KnowledgeContent.AstrologyRule;
import dev.stararchive.api.domain.KnowledgeContent.Citation;
import dev.stararchive.api.domain.KnowledgeContent.Situation;
import dev.stararchive.api.domain.KnowledgeContent.SituationMeaning;
import dev.stararchive.api.domain.KnowledgeContent.SituationPolicy;
import dev.stararchive.api.domain.KnowledgeContent.Source;
import dev.stararchive.api.domain.KnowledgeContent.TarotMeaning;
import dev.stararchive.api.domain.TarotDeck;
import dev.stararchive.api.domain.TarotOrientation;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("harness")
class ReadingDemoTest {
    private static final String DRAW = "/api/v1/draw-sessions";
    private static final String READINGS = "/api/v1/readings";
    private static final String DEMO_VERSION = "synthetic-reading-demo-1";
    private static final String DEMO_SOURCE = "synthetic-demo";
    private static final int POSITION = 17;
    private static final Instant REFERENCE_AT = Instant.parse("2024-04-08T18:00:00Z");
    private static final String QUESTION = "회사를 옮길 때 어떤 조건을 먼저 확인할까요?";
    private static final String UPRIGHT_TEXT = "새로운 역할에서 직접 확인할 조건을 한 가지 적어 보세요.";
    private static final String REVERSED_TEXT = "아직 결정하지 않아도 되는 조건을 한 가지 적어 보세요.";

    @Autowired private TestRestTemplate http;
    @Autowired private ObjectMapper mapper;

    @Test
    void selectsOneCardThenCreatesAndReadsTheSameSnapshot() throws Exception {
        var knowledge = response("데모 지식 조회", HttpStatus.OK,
                http.getForEntity("/api/v1/knowledge/release", JsonNode.class));
        assertThat(knowledge.path("version").asText()).isEqualTo(DEMO_VERSION);
        assertThat(knowledge.path("contentSha256").asText()).matches("[0-9a-f]{64}");
        assertThat(knowledge.path("content").path("tarot").size()).isEqualTo(2 * TarotDeck.CARD_COUNT);

        var opened = response("타로 세션 생성", HttpStatus.CREATED, http.postForEntity(DRAW, null, JsonNode.class));
        var drawId = UUID.fromString(opened.path("sessionId").asText());
        var drawPath = DRAW + "/" + drawId;
        assertThat(opened.path("state").asText()).isEqualTo("OPEN");
        assertThat(opened.path("positionCount").asInt()).isEqualTo(TarotDeck.CARD_COUNT);
        assertThat(opened.hasNonNull("selection")).isFalse();
        assertThat(opened.has("layout")).isFalse();

        var selected = response("카드 선택", HttpStatus.OK, http.exchange(drawPath + "/selection", HttpMethod.PUT,
                new HttpEntity<>(Map.of("position", POSITION)), JsonNode.class));
        var card = selected.path("selection");
        assertThat(selected.path("state").asText()).isEqualTo("SELECTED");
        assertThat(card.path("position").asInt()).isEqualTo(POSITION);
        assertThat(TarotDeck.validCardId(card.path("cardId").asText())).isTrue();
        assertThat(response("선택 재조회", HttpStatus.OK, http.getForEntity(drawPath, JsonNode.class)))
                .isEqualTo(selected);

        var requestId = UUID.randomUUID();
        var request = Map.of("requestId", requestId.toString(), "drawSessionId", drawId.toString(),
                "at", REFERENCE_AT.toString(), "question", QUESTION,
                "birth", Map.of("birthDate", "2024-03-21", "birthTime", "21:00", "timeZone", "Asia/Seoul"));
        var reading = response("리딩 생성", HttpStatus.OK, http.postForEntity(READINGS, request, JsonNode.class));
        var snapshot = mapper.treeToValue(reading, ReadingSnapshot.class);
        assertThat(snapshot.readingId()).isEqualTo(requestId);
        assertThat(snapshot.referenceAt()).isEqualTo(REFERENCE_AT);
        assertThat(snapshot.topic()).isEqualTo(ReadingTopic.CAREER);
        assertThat(snapshot.topicOrigin()).isEqualTo(TopicOrigin.QUESTION);
        assertThat(snapshot.birthTimePrecision()).isEqualTo("MINUTE");
        assertThat(snapshot.purpose()).isEqualTo("REFLECTION");
        assertThat(reading.path("card")).isEqualTo(card);
        assertThat(snapshot.versions().deck()).isEqualTo(selected.path("deckVersion").asText());
        assertThat(snapshot.versions().knowledge()).isEqualTo(DEMO_VERSION);
        assertThat(snapshot.versions().knowledgeSha256()).isEqualTo(knowledge.path("contentSha256").asText());
        verifyEvidence(snapshot);
        assertThat(reading.toString()).doesNotContain(QUESTION, "2024-03-21", "Asia/Seoul");

        var retrieved = response("리딩 스냅샷 재조회", HttpStatus.OK,
                http.getForEntity(READINGS + "/" + snapshot.readingId(), JsonNode.class));
        assertThat(retrieved).isEqualTo(reading);
        assertThat(response("동일 리딩 요청 재시도", HttpStatus.OK, http.postForEntity(READINGS, request, JsonNode.class)))
                .isEqualTo(reading);

        if (Boolean.getBoolean("stararchive.harness.demo-report")) {
            writeReport(selected, reading);
            System.out.printf("Reading demo: PASS (%s %s, %s) — harness/reports/reading-demo.json%n",
                    snapshot.card().cardId(), snapshot.card().orientation(), snapshot.topic());
        }
    }

    private static void verifyEvidence(ReadingSnapshot reading) {
        var tarotId = "TAROT:" + reading.card().cardId() + ":" + reading.card().orientation();
        var astrologyId = "ASTROLOGY:demo-trine";
        assertThat(reading.evidence()).extracting(ReadingSnapshot.Evidence::id).containsExactly(tarotId, astrologyId);
        var tarot = reading.evidence().getFirst();
        var astrology = reading.evidence().getLast();
        assertThat(tarot.kind()).isEqualTo(EvidenceKind.TAROT);
        assertThat(tarot.text()).isEqualTo(reading.card().orientation() == TarotOrientation.UPRIGHT
                ? UPRIGHT_TEXT : REVERSED_TEXT);
        assertThat(astrology.kind()).isEqualTo(EvidenceKind.ASTROLOGY);
        assertThat(astrology.factIds()).singleElement().satisfies(factId ->
                assertThat(reading.transits()).anySatisfy(transit -> {
                    assertThat(transit.id()).isEqualTo(factId);
                    assertThat(transit.aspect()).isEqualTo("TRINE");
                }));
        assertThat(reading.sources()).extracting(Source::id).containsExactly(DEMO_SOURCE);
        assertThat(reading.evidence()).allSatisfy(evidence ->
                assertThat(evidence.citations()).extracting(Citation::sourceId).containsExactly(DEMO_SOURCE));
        assertThat(reading.blocks()).anySatisfy(block -> {
            assertThat(block.kind()).isEqualTo("REFLECTION");
            assertThat(block.text()).isNotBlank();
            assertThat(block.evidenceIds()).containsExactly(tarotId, astrologyId);
        });
    }

    private static JsonNode response(String step, HttpStatus expected, ResponseEntity<JsonNode> response) {
        assertThat(response.getStatusCode()).as(step).isEqualTo(expected);
        assertThat(response.getBody()).as(step).isNotNull();
        return response.getBody();
    }

    private void writeReport(JsonNode selected, JsonNode reading) throws Exception {
        Path directory = Files.createDirectories(Path.of("harness", "reports"));
        Path temporary = Files.createTempFile(directory, "reading-demo-", ".tmp");
        try {
            var report = mapper.createObjectNode()
                    .put("result", "PASS")
                    .put("scope", "SYNTHETIC_READING_DEMO_HTTP")
                    .put("checkedAtUtc", Instant.now().toString())
                    .put("drawReadMatches", true)
                    .put("snapshotReadMatches", true)
                    .put("requestReplayMatches", true);
            report.set("selectedDraw", selected);
            report.set("reading", reading);
            mapper.writerWithDefaultPrettyPrinter().writeValue(temporary.toFile(), report);
            Files.move(temporary, directory.resolve("reading-demo.json"),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class DemoKnowledge {
        @Bean
        @Primary
        KnowledgeReleasePort readingDemoKnowledge(ObjectMapper mapper) throws Exception {
            TarotDeck deck;
            try (var stream = new ClassPathResource("tarot/star-archive-1.json").getInputStream()) {
                deck = mapper.readValue(stream, TarotDeck.class);
            }
            var source = new Source(DEMO_SOURCE, "The Star Archive 개발 하네스", "1장 리딩 데모 합성 지식",
                    "Harness demo 1", URI.create("https://example.invalid/reading-demo"));
            var citations = List.of(new Citation(DEMO_SOURCE, "단일 카드 데모용 합성 문장"));
            var tarot = deck.cardIds().stream()
                    .flatMap(id -> Arrays.stream(TarotOrientation.values()).map(orientation -> meaning(id, orientation, citations)))
                    .toList();
            var astrology = new AstrologyRule("demo-trine", "ASPECT.TRINE",
                    "함께 활용할 수 있는 여건 두 가지를 떠올려 보세요.", List.of("강점"), citations);
            var content = new KnowledgeContent(List.of(source), tarot, List.of(astrology));
            var bytes = mapper.writer().with(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).writeValueAsBytes(content);
            var checksum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            var release = new PublishedRelease(DEMO_VERSION, checksum, content);
            return () -> Optional.of(release);
        }

        private static TarotMeaning meaning(String card, TarotOrientation orientation, List<Citation> citations) {
            var context = new EnumMap<Situation, SituationMeaning>(Situation.class);
            for (var situation : Situation.values()) {
                context.put(situation, new SituationMeaning(SituationPolicy.UNSUPPORTED, null));
            }
            var text = orientation == TarotOrientation.UPRIGHT ? UPRIGHT_TEXT : REVERSED_TEXT;
            context.put(Situation.CAREER, new SituationMeaning(SituationPolicy.SPECIFIC, text));
            return new TarotMeaning(card, orientation, text, List.of("선택"), citations, context);
        }
    }
}

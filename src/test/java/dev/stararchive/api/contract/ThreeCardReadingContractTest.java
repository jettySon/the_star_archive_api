package dev.stararchive.api.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import dev.stararchive.api.application.port.KnowledgeReleasePort;
import dev.stararchive.api.application.port.KnowledgeReleasePort.PublishedRelease;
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
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("harness")
class ThreeCardReadingContractTest {
    private static final String DRAW = "/api/v1/three-card-draw-sessions";
    private static final String READ = "/api/v1/three-card-readings";
    private static final List<Integer> PICK = List.of(42, 5, 17);
    private static final String QUESTION = "이직 전 어떤 기준을 볼까요? 합성질문표지";

    @Autowired
    private TestRestTemplate http;

    @Test
    void confirmsUniqueCardsInRequestOrderAndKeepsTheFirstSelection() {
        var openedResponse = http.postForEntity(DRAW, null, JsonNode.class);
        assertThat(openedResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        var opened = openedResponse.getBody();
        String path = DRAW + "/" + opened.path("sessionId").asText();
        assertThat(openedResponse.getHeaders().getLocation().toString()).isEqualTo(path);
        assertThat(opened.path("spread").asText()).isEqualTo("PAST_PRESENT_NEXT_STEP");
        assertThat(opened.path("state").asText()).isEqualTo("OPEN");
        assertThat(opened.path("positionCount").asInt()).isEqualTo(78);
        assertThat(opened.path("selections")).isEmpty();
        assertThat(opened.has("layout")).isFalse();

        var selection = ok(choose(path, Map.of("positions", PICK)));
        assertThat(selection.path("state").asText()).isEqualTo("SELECTED");
        var cards = selection.path("selections");
        assertThat(cards).extracting(item -> item.path("spreadPosition").asText())
                .containsExactly("PAST", "PRESENT", "NEXT_STEP");
        assertThat(cards).extracting(item -> item.path("card").path("position").asInt())
                .containsExactlyElementsOf(PICK);
        assertThat(cards).extracting(item -> item.path("card").path("cardId").asText()).doesNotHaveDuplicates();
        assertThat(ok(choose(path, Map.of("positions", PICK)))).isEqualTo(selection);
        assertThat(ok(http.getForEntity(path, JsonNode.class))).isEqualTo(selection);
        problem(choose(path, Map.of("positions", List.of(5, 42, 17))), HttpStatus.CONFLICT, "DRAW_ALREADY_SELECTED");
        problem(choose(path, Map.of("positions", List.of(42, 5, 18))), HttpStatus.CONFLICT, "DRAW_ALREADY_SELECTED");
        problem(http.getForEntity("/api/v1/draw-sessions/" + opened.path("sessionId").asText(), JsonNode.class),
                HttpStatus.NOT_FOUND, "DRAW_SESSION_NOT_FOUND");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"positions\":[1,1,2]}", "{\"positions\":[1,2]}", "{\"positions\":[1,2,3,4]}",
            "{\"positions\":[0,2,3]}", "{\"positions\":[1,2,79]}", "{\"positions\":[1,2,3.0]}",
            "{\"positions\":[1,2,null]}", "{\"positions\":[1,2,\"3\"]}", "{\"position\":1}",
            "{\"positions\":[1,2,3],\"extra\":true}"})
    void invalidSelectionsLeaveTheSessionOpen(String json) {
        String id = open();
        String path = DRAW + "/" + id;
        var headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        problem(http.exchange(path + "/selection", HttpMethod.PUT, new HttpEntity<>(json, headers), JsonNode.class),
                HttpStatus.BAD_REQUEST, "INVALID_SPREAD_POSITIONS");
        assertThat(ok(http.getForEntity(path, JsonNode.class)).path("state").asText()).isEqualTo("OPEN");
    }

    @Test
    void readsEachSpreadPositionWithThePublishedDirectionAndReplaysTheSameSnapshot() {
        String drawId = open();
        var requestId = UUID.randomUUID();
        var request = request(drawId, requestId, QUESTION);
        problem(http.postForEntity(READ, request, JsonNode.class), HttpStatus.CONFLICT, "DRAW_SELECTION_REQUIRED");
        var selected = ok(choose(DRAW + "/" + drawId, Map.of("positions", PICK)));
        var reading = ok(http.postForEntity(READ, request, JsonNode.class));
        assertThat(reading.path("readingId").asText()).isEqualTo(requestId.toString());
        assertThat(reading.path("topic").asText()).isEqualTo("CAREER");
        assertThat(reading.path("topicOrigin").asText()).isEqualTo("QUESTION");
        assertThat(reading.path("spread").asText()).isEqualTo(selected.path("spread").asText());
        assertThat(reading.path("expiresAt")).isEqualTo(selected.path("expiresAt"));
        assertThat(reading.path("versions").path("inference").asText()).isEqualTo("three-card-transit-v1");
        assertThat(reading.path("versions").path("knowledge").asText()).isEqualTo("synthetic-three-card-v1");
        assertThat(reading.path("moon").path("phase").asText()).isEqualTo("NEW_MOON");
        assertThat(reading.path("astrology")).extracting(rule -> rule.path("id").asText())
                .containsExactly("ASTROLOGY:spread-moon");
        assertThat(reading.path("sources")).extracting(source -> source.path("id").asText()).containsExactly("spread-fixture");
        assertThat(reading.path("cards")).hasSize(3);
        assertThat(reading.path("cards")).extracting(card -> card.path("reflection").asText())
                .allSatisfy(reflection -> assertThat(reflection).isNotBlank())
                .doesNotHaveDuplicates();
        for (int i = 0; i < PICK.size(); i++) {
            var actual = reading.path("cards").get(i);
            var expected = selected.path("selections").get(i);
            assertThat(actual.path("spreadPosition")).isEqualTo(expected.path("spreadPosition"));
            assertThat(actual.path("card")).isEqualTo(expected.path("card"));
            String card = actual.path("card").path("cardId").asText();
            String orientation = actual.path("card").path("orientation").asText();
            var interpretation = actual.path("interpretation");
            assertThat(interpretation.path("id").asText()).isEqualTo("TAROT:" + card + ":" + orientation);
            assertThat(interpretation.path("text").asText()).isEqualTo("직장 합성 해석 " + card + " " + orientation);
            assertThat(actual.path("limitations")).isEmpty();
        }
        var references = StreamSupport.stream(reading.path("reflection").path("evidenceIds").spliterator(), false)
                .map(JsonNode::asText).toList();
        assertThat(references).hasSize(4).doesNotHaveDuplicates();
        assertThat(reading.toString()).doesNotContain(QUESTION, "합성질문표지");
        assertThat(ok(http.getForEntity(READ + "/" + requestId, JsonNode.class))).isEqualTo(reading);
        assertThat(ok(http.postForEntity(READ, request, JsonNode.class))).isEqualTo(reading);
        problem(http.postForEntity(READ, request(drawId, requestId, "달라진 질문"), JsonNode.class),
                HttpStatus.CONFLICT, "READING_REQUEST_CONFLICT");
        problem(http.getForEntity("/api/v1/readings/" + requestId, JsonNode.class),
                HttpStatus.NOT_FOUND, "READING_NOT_FOUND");
    }

    @Test
    void appliesFallbackAndUnsupportedPolicyPerCard() {
        String id = open();
        ok(choose(DRAW + "/" + id, Map.of("positions", PICK)));
        var fallback = ok(http.postForEntity(READ, request(id, UUID.randomUUID(), "예산을 정리하려고 해요."), JsonNode.class));
        assertThat(fallback.path("cards")).hasSize(3).allSatisfy(card -> {
            assertThat(card.path("interpretation").path("text").asText()).startsWith("기본 합성 해석");
            assertThat(card.path("limitations")).extracting(JsonNode::asText).containsExactly("TAROT_GENERAL_FALLBACK");
        });
        var unsupported = ok(http.postForEntity(READ, request(id, UUID.randomUUID(), "재회가 고민돼요."), JsonNode.class));
        assertThat(unsupported.path("cards")).hasSize(3).allSatisfy(card -> {
            assertThat(card.hasNonNull("interpretation")).isFalse();
            assertThat(card.path("limitations")).extracting(JsonNode::asText).containsExactly("TAROT_SITUATION_UNSUPPORTED");
        });
        assertThat(unsupported.path("reflection").path("evidenceIds")).extracting(JsonNode::asText)
                .containsExactly("ASTROLOGY:spread-moon");
    }

    private String open() {
        return http.postForObject(DRAW, null, JsonNode.class).path("sessionId").asText();
    }

    private ResponseEntity<JsonNode> choose(String path, Map<String, ?> payload) {
        return http.exchange(path + "/selection", HttpMethod.PUT, new HttpEntity<>(payload), JsonNode.class);
    }

    private static Map<String, String> request(String drawId, UUID requestId, String question) {
        return Map.of("drawSessionId", drawId, "requestId", requestId.toString(),
                "at", "2024-04-08T18:21:00Z", "question", question);
    }

    private static JsonNode ok(ResponseEntity<JsonNode> response) {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        return response.getBody();
    }

    private static void problem(ResponseEntity<JsonNode> response, HttpStatus status, String code) {
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getBody().path("code").asText()).isEqualTo(code);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class SpreadFixture {
        @Bean
        @Primary
        KnowledgeReleasePort threeCardTestKnowledge(TarotDeck deck) {
            var source = new Source("spread-fixture", "Synthetic", "Three-card contract", "Fixture 1",
                    URI.create("https://example.invalid/spread-fixture"));
            var citations = List.of(new Citation(source.id(), "Synthetic card or moon"));
            var tarot = deck.cardIds().stream().flatMap(card -> Arrays.stream(TarotOrientation.values())
                    .map(direction -> meaning(card, direction, citations))).toList();
            var moon = new AstrologyRule("spread-moon", "LUNAR_PHASE.NEW_MOON", "합성 달 해석", List.of("준비"), citations);
            var release = new PublishedRelease("synthetic-three-card-v1", "c".repeat(64),
                    new KnowledgeContent(List.of(source), tarot, List.of(moon)));
            return () -> Optional.of(release);
        }

        private static TarotMeaning meaning(String id, TarotOrientation direction, List<Citation> citations) {
            var contexts = new EnumMap<Situation, SituationMeaning>(Situation.class);
            for (var situation : Situation.values()) {
                contexts.put(situation, new SituationMeaning(SituationPolicy.GENERAL_FALLBACK, null));
            }
            contexts.put(Situation.CAREER, new SituationMeaning(SituationPolicy.SPECIFIC, "직장 합성 해석 " + id + " " + direction));
            contexts.put(Situation.RECONNECTION, new SituationMeaning(SituationPolicy.UNSUPPORTED, null));
            return new TarotMeaning(id, direction, "기본 합성 해석 " + id + " " + direction,
                    List.of("준비"), citations, contexts);
        }
    }
}

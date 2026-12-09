package dev.stararchive.api.adapter.knowledge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.stararchive.api.application.port.FortuneDrawStore;
import dev.stararchive.api.application.port.KnowledgeReleasePort;
import dev.stararchive.api.application.port.KnowledgeReleasePort.PublishedRelease;
import dev.stararchive.api.application.port.KnowledgeReleasePort.ReleaseUnavailable;
import dev.stararchive.api.application.reading.ReadingTopic;
import dev.stararchive.api.domain.FortuneDrawSession;
import dev.stararchive.api.domain.FortuneType;
import dev.stararchive.api.domain.KnowledgeContent;
import dev.stararchive.api.domain.KnowledgeContent.Situation;
import dev.stararchive.api.domain.KnowledgeContent.SituationPolicy;
import dev.stararchive.api.domain.KnowledgeContent.TarotMeaning;
import dev.stararchive.api.domain.TarotDeck;
import dev.stararchive.api.domain.TarotDrawSession.Card;
import dev.stararchive.api.domain.TarotOrientation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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
class FortuneKnowledgeCandidateCheck {
    private static final String DRAW = "/api/v1/fortune-draw-sessions/";
    private static final String READ = "/api/v1/fortune-readings";
    private static final String REFERENCE_AT = "2024-04-08T18:21:00Z";

    @Autowired private Candidate candidate;
    @Autowired private TestRestTemplate http;
    @Autowired private FortuneDrawStore sessions;
    @Autowired private TarotDeck deck;
    @Autowired private ObjectMapper json;

    @Test
    void coversTheCurrentDeckAndAllDeclaredSituationPolicies() throws Exception {
        var content = candidate.release().content();
        var sourceIds = content.sources().stream().map(KnowledgeContent.Source::id).collect(Collectors.toSet());
        assertThat(sourceIds).hasSize(content.sources().size());
        assertThat(content.sources()).isNotEmpty().allSatisfy(source -> {
            assertThat(source.id()).isNotBlank();
            assertThat(source.author()).isNotBlank();
            assertThat(source.title()).isNotBlank();
            assertThat(source.edition()).isNotBlank();
            assertThat(source.url().getScheme()).isEqualToIgnoringCase("https");
            assertThat(source.url().getHost()).isNotBlank();
            assertThat(source.url().getUserInfo()).isNull();
        });
        assertThat(content.astrology()).extracting(KnowledgeContent.AstrologyRule::id).doesNotHaveDuplicates();
        assertThat(content.astrology()).allSatisfy(rule -> {
            assertThat(rule.trigger()).isNotBlank();
            assertThat(rule.summary()).isNotBlank();
            assertThat(rule.citations()).isNotEmpty().allSatisfy(citation -> {
                assertThat(sourceIds).contains(citation.sourceId());
                assertThat(citation.locator()).isNotBlank();
            });
        });
        var directions = content.tarot().stream().collect(Collectors.groupingBy(TarotMeaning::cardId));
        assertThat(directions.keySet()).containsExactlyInAnyOrderElementsOf(deck.cardIds());
        directions.values().forEach(meanings -> assertThat(meanings).extracting(TarotMeaning::orientation)
                .containsExactlyInAnyOrder(TarotOrientation.values()));

        for (var meaning : content.tarot()) {
            assertThat(meaning.summary()).isNotBlank();
            assertThat(meaning.tags()).isNotEmpty().allSatisfy(tag -> assertThat(tag).isNotBlank());
            assertThat(meaning.citations()).isNotEmpty().allSatisfy(citation -> {
                assertThat(sourceIds).contains(citation.sourceId());
                assertThat(citation.locator()).isNotBlank();
            });
            assertThat(meaning.situations().keySet()).containsExactlyInAnyOrder(Situation.values());
            meaning.situations().values().forEach(situation -> {
                assertThat(situation.policy()).isNotNull();
                if (situation.policy() == SituationPolicy.SPECIFIC) {
                    assertThat(situation.text()).isNotBlank();
                } else {
                    assertThat(situation.text()).isNull();
                }
            });
        }
        var policies = content.tarot().stream().flatMap(meaning -> meaning.situations().values().stream())
                .collect(Collectors.groupingBy(KnowledgeContent.SituationMeaning::policy, Collectors.counting()));
        writeReport("candidate.json", Map.of(
                "knowledge", candidate.release().version(), "sha256", candidate.release().contentSha256(),
                "publicationGate", candidate.gate(), "approvalStatus", candidate.decisions(),
                "cards", directions.size(), "orientations", content.tarot().size(), "situationPolicies", policies,
                "sources", sourceIds.size(), "astrologyRules", content.astrology().size()));
    }

    @ParameterizedTest
    @EnumSource(FortuneType.class)
    void generatesAndReadsAll78CardsInBothDirectionsForEachFortune(FortuneType type) throws Exception {
        var meanings = Arrays.stream(TarotOrientation.values())
                .flatMap(direction -> deck.cardIds().stream().map(id -> findMeaning(id, direction))).toList();
        var covered = new HashSet<String>();
        int size = type.roles().size();
        int count = 0;
        JsonNode generalExample = null;
        for (int start = 0; start < meanings.size(); start += size) {
            var group = new ArrayList<>(meanings.subList(start, Math.min(start + size, meanings.size())));
            fillSpread(group, meanings, size);
            var result = generate(type, group, ReadingTopic.GENERAL);
            if (start == 0) {
                generalExample = result;
            }
            for (var detail : result.path("cards")) {
                covered.add(key(detail.path("card").path("cardId").asText(), detail.path("card").path("orientation").asText()));
            }
            count++;
        }
        assertThat(covered).hasSize(meanings.size());

        var topic = switch (type) {
            case DAILY -> ReadingTopic.CAREER;
            case NEW_YEAR_2027 -> ReadingTopic.MONEY;
            case LIFE_OVERVIEW -> ReadingTopic.RECONNECTION;
        };
        var expectedPolicy = switch (type) {
            case DAILY -> SituationPolicy.SPECIFIC;
            case NEW_YEAR_2027 -> SituationPolicy.GENERAL_FALLBACK;
            case LIFE_OVERVIEW -> SituationPolicy.UNSUPPORTED;
        };
        var situation = Situation.valueOf(topic.name());
        var sample = new ArrayList<TarotMeaning>();
        meanings.stream().filter(meaning -> meaning.situations().get(situation).policy() == expectedPolicy)
                .findFirst().ifPresent(sample::add);
        fillSpread(sample, meanings, size);
        var example = generate(type, sample, topic);
        writeReport(type.name() + ".json", Map.of("publicationGate", candidate.gate(),
                "generalReadings", count, "testedCardDirections", covered.size(),
                "generalExample", generalExample, "topicExample", example));
        System.out.printf("Fortune knowledge %s: %d complete general readings, %d card directions, 1 topical example%n",
                type, count, covered.size());
    }

    private JsonNode generate(FortuneType type, List<TarotMeaning> group, ReadingTopic topic) {
        var now = Instant.now();
        UUID sessionId = UUID.randomUUID();
        var directions = group.stream().collect(Collectors.toMap(TarotMeaning::cardId, TarotMeaning::orientation));
        var layout = deck.cardIds().stream().map(id -> new Card(id, directions.getOrDefault(id, TarotOrientation.UPRIGHT)))
                .toList();
        sessions.create(new FortuneDrawSession(sessionId, type, deck.version(), now.plusSeconds(1800), layout, List.of()), now);
        var positions = group.stream().map(meaning -> deck.cardIds().indexOf(meaning.cardId()) + 1).toList();
        var selection = ok(http.exchange(DRAW + "{sessionId}/selection", HttpMethod.PUT,
                new HttpEntity<>(Map.of("positions", positions)), JsonNode.class, sessionId));
        var roles = type.roles().stream().map(Enum::name).toList();
        assertThat(selection.path("selections")).extracting(slot -> slot.path("role").asText())
                .containsExactlyElementsOf(roles);

        var natal = type == FortuneType.DAILY ? Map.of("sunSign", "VIRGO", "moonLongitudeDeg", 79.4)
                : Map.of("sunSign", "VIRGO", "moonSign", "CANCER");
        var requestId = UUID.randomUUID();
        var result = ok(http.postForEntity(READ, Map.of("requestId", requestId, "drawSessionId", sessionId,
                "at", REFERENCE_AT, "natal", natal, "topic", topic), JsonNode.class));
        assertThat(result.path("versions").path("knowledge").asText()).isEqualTo(candidate.release().version());
        assertThat(result.path("versions").path("knowledgeSha256").asText()).isEqualTo(candidate.release().contentSha256());
        assertThat(result.path("cards")).extracting(card -> card.path("role").asText()).containsExactlyElementsOf(roles);
        assertThat(result.path("summary").path("text").asText()).isNotBlank();
        assertThat(result.path("synthesis").path("text").asText()).isNotBlank();
        assertThat(result.path("reflections")).hasSize(group.size());
        assertThat(result.path("limitations")).extracting(JsonNode::asText).doesNotContain("CARD_NOT_IN_RELEASE");
        var evidenceById = nodeIndex(result.path("evidence"));
        var sources = nodeIndex(result.path("sources"));
        for (int index = 0; index < group.size(); index++) {
            var actual = result.path("cards").get(index);
            assertThat(actual.path("card")).isEqualTo(selection.path("selections").get(index).path("card"));
            checkCard(result, actual, group.get(index), topic, evidenceById, sources);
        }
        for (String section : List.of("summary", "synthesis")) {
            assertThat(result.path(section).path("evidenceIds")).extracting(JsonNode::asText)
                    .isSubsetOf(evidenceById.keySet());
        }
        checkPeriod(type, result);
        assertThat(ok(http.getForEntity(READ + "/{readingId}", JsonNode.class, requestId))).isEqualTo(result);
        return result;
    }

    private void checkCard(JsonNode result, JsonNode actual, TarotMeaning meaning, ReadingTopic topic,
                           Map<String, JsonNode> evidence, Map<String, JsonNode> sources) {
        assertThat(actual.path("card").path("cardId").asText()).isEqualTo(meaning.cardId());
        assertThat(actual.path("card").path("orientation").asText()).isEqualTo(meaning.orientation().name());
        assertThat(actual.path("roleMeaning").asText()).isNotBlank();
        var situation = topic == ReadingTopic.GENERAL ? null : meaning.situations().get(Situation.valueOf(topic.name()));
        var id = "TAROT:" + key(meaning.cardId(), meaning.orientation().name());
        if (situation != null && situation.policy() == SituationPolicy.UNSUPPORTED) {
            assertThat(actual.path("evidenceIds")).isEmpty();
            assertThat(evidence).doesNotContainKey(id);
            assertThat(result.path("limitations")).extracting(JsonNode::asText).contains("TAROT_SITUATION_UNSUPPORTED");
            return;
        }
        var expectedText = situation != null && situation.policy() == SituationPolicy.SPECIFIC
                ? situation.text() : meaning.summary();
        assertThat(actual.path("symbolism").asText()).isEqualTo(meaning.summary());
        assertThat(actual.path("evidenceIds")).extracting(JsonNode::asText).containsExactly(id);
        assertThat(evidence).containsKey(id);
        assertThat(evidence.get(id).path("text").asText()).isEqualTo(expectedText);
        assertThat(evidence.get(id).path("citations")).isEqualTo(json.<JsonNode>valueToTree(meaning.citations()));
        meaning.citations().forEach(citation -> assertThat(sources).containsKey(citation.sourceId()));
        if (situation != null && situation.policy() == SituationPolicy.GENERAL_FALLBACK) {
            assertThat(result.path("limitations")).extracting(JsonNode::asText).contains("TAROT_GENERAL_FALLBACK");
        }
    }

    private void checkPeriod(FortuneType type, JsonNode snapshot) {
        var period = snapshot.path("period");
        var sky = snapshot.path("celestial");
        if (type == FortuneType.DAILY) {
            assertThat(period.path("startDate").asText()).isEqualTo("2024-04-09");
            assertThat(sky.path("dailyMoon").path("phase").asText()).isEqualTo("NEW_MOON");
            assertThat(sky.path("dailyNatalMoonAspect").path("aspect").asText()).isEqualTo("SEXTILE");
            var expectedRules = candidate.release().content().astrology().stream()
                    .filter(rule -> rule.trigger().equals("ASPECT.SEXTILE")).map(rule -> "ASTROLOGY:" + rule.id()).toList();
            if (!expectedRules.isEmpty()) {
                assertThat(nodeIndex(snapshot.path("evidence")).keySet()).containsAnyElementsOf(expectedRules);
            }
        } else {
            assertThat(sky.path("dailyMoon").isNull()).isTrue();
            assertThat(sky.path("dailyNatalMoonAspect").isNull()).isTrue();
            if (type == FortuneType.NEW_YEAR_2027) {
                assertThat(period.path("startDate").asText()).isEqualTo("2027-01-01");
                assertThat(period.path("endDate").asText()).isEqualTo("2027-12-31");
            }
        }
    }

    private TarotMeaning findMeaning(String cardId, TarotOrientation direction) {
        return candidate.release().content().tarot().stream()
                .filter(meaning -> meaning.cardId().equals(cardId) && meaning.orientation() == direction)
                .findFirst().orElseThrow();
    }

    private static void fillSpread(List<TarotMeaning> spread, List<TarotMeaning> available, int size) {
        var selectedIds = spread.stream().map(TarotMeaning::cardId).collect(Collectors.toCollection(HashSet::new));
        available.stream().filter(meaning -> selectedIds.add(meaning.cardId()))
                .limit(size - spread.size()).forEach(spread::add);
    }

    private static Map<String, JsonNode> nodeIndex(JsonNode items) {
        return StreamSupport.stream(items.spliterator(), false)
                .collect(Collectors.toMap(item -> item.path("id").asText(), Function.identity()));
    }

    private static String key(String cardId, String orientation) {
        return cardId + ":" + orientation;
    }

    private void writeReport(String filename, Map<String, ?> data) throws Exception {
        var path = Files.createDirectories(Path.of("harness/reports/fortune-knowledge")).resolve(filename);
        json.writerWithDefaultPrettyPrinter().writeValue(path.toFile(), data);
    }

    private static JsonNode ok(ResponseEntity<JsonNode> response) {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        return response.getBody();
    }

    private record Candidate(PublishedRelease release, String gate, Map<String, String> decisions) {}

    @TestConfiguration(proxyBeanMethods = false)
    static class CandidateConfiguration {
        @Bean
        Candidate fortuneCandidate(ObjectMapper mapper) throws Exception {
            var path = Path.of(System.getProperty("stararchive.knowledge.candidate")).toAbsolutePath();
            var raw = Files.readAllBytes(path);
            var sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw));
            var expectedHash = System.getProperty("stararchive.knowledge.expected-sha256");
            if (expectedHash != null) {
                assertThat(sha).isEqualTo(expectedHash);
            }
            var root = mapper.reader().with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(raw);
            String version = root.required("version").asText();
            assertThat(path.getFileName().toString()).isEqualTo(version + ".json");
            var review = root.required("review");
            var decisions = List.of("editorialDecision", "rightsDecision", "caseEvaluation").stream()
                    .collect(Collectors.toMap(Function.identity(), field -> review.path(field).asText()));
            var reader = new ReviewedKnowledgeArtifact(path.getParent(), mapper);
            String expected = System.getProperty("stararchive.knowledge.expected-gate", "pending");
            return switch (expected) {
                case "approved" -> new Candidate(reader.read(version, sha), "APPROVED_BY_ARTIFACT_VALIDATOR", decisions);
                case "pending" -> {
                    assertThatThrownBy(() -> reader.read(version, sha)).isInstanceOf(ReleaseUnavailable.class)
                            .hasMessageContaining("requires independent review, rights and case approval");
                    var content = mapper.readerFor(KnowledgeContent.class)
                            .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                                    DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
                            .<KnowledgeContent>readValue(root.required("content"));
                    // Only the test classpath can supply rejected content to this loopback server.
                    yield new Candidate(new PublishedRelease(version, sha, content), "REJECTED_PENDING_REVIEW", decisions);
                }
                default -> throw new IllegalArgumentException("Expected publication gate must be pending or approved.");
            };
        }

        @Bean
        @Primary
        KnowledgeReleasePort fortuneCandidateTestPort(Candidate candidate) {
            return () -> Optional.of(candidate.release());
        }
    }
}

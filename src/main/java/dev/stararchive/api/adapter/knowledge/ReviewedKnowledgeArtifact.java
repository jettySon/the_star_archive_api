package dev.stararchive.api.adapter.knowledge;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import dev.stararchive.api.application.port.KnowledgeReleasePort.PublishedRelease;
import dev.stararchive.api.application.port.KnowledgeReleasePort.ReleaseUnavailable;
import dev.stararchive.api.domain.KnowledgeContent;
import dev.stararchive.api.domain.KnowledgeContent.Citation;
import dev.stararchive.api.domain.KnowledgeContent.Orientation;
import dev.stararchive.api.domain.KnowledgeContent.Situation;
import dev.stararchive.api.domain.KnowledgeContent.SituationPolicy;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

final class ReviewedKnowledgeArtifact {
    private static final Pattern VERSION = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,63}");
    private static final Pattern CARD_ID =
            Pattern.compile("MA(?:0[0-9]|1[0-9]|2[01])|(?:WA|CU|SW|PE)(?:0[1-9]|10|PA|KN|QU|KI)");
    private static final Set<Situation> SITUATIONS = EnumSet.allOf(Situation.class);

    private final Path directory;
    private final ObjectReader reader;
    private final ObjectReader treeReader;

    ReviewedKnowledgeArtifact(Path directory, ObjectMapper mapper) {
        this.directory = directory;
        this.reader = mapper.readerFor(Artifact.class)
                .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS);
        this.treeReader = mapper.reader()
                .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY, DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    PublishedRelease read(String version, String expectedSha256) {
        if (directory == null || !validVersion(version) || expectedSha256 == null) {
            throw new ReleaseUnavailable("Published release is missing an artifact location or identity.");
        }
        try {
            byte[] raw = Files.readAllBytes(directory.resolve(version + ".json"));
            if (!sha256(raw).equals(expectedSha256)) {
                throw new ReleaseUnavailable("Published release checksum mismatch.");
            }

            // Read a tree first so duplicate keys fail before binding the release records.
            Artifact artifact = reader.readValue(treeReader.readTree(raw));
            if (artifact == null || artifact.schemaVersion() != 1 || !version.equals(artifact.version())) {
                throw new ReleaseUnavailable("Published release version mismatch.");
            }
            if (!approved(artifact.review())) {
                throw new ReleaseUnavailable("Published release requires independent review, rights and case approval.");
            }
            if (!validContent(artifact.content())) {
                throw new ReleaseUnavailable("Published release has incomplete or inconsistent content.");
            }
            return new PublishedRelease(version, expectedSha256, artifact.content());
        } catch (IOException exception) {
            throw new ReleaseUnavailable("Published release artifact cannot be read.", exception);
        }
    }

    static boolean validVersion(String version) {
        return VERSION.matcher(version).matches();
    }

    private static boolean approved(Review review) {
        return review != null && present(review.authorId()) && present(review.reviewerId())
                && !review.authorId().strip().equalsIgnoreCase(review.reviewerId().strip())
                && "APPROVED".equals(review.editorialDecision()) && present(review.reviewReference())
                && "VERIFIED".equals(review.rightsDecision()) && present(review.rightsReference())
                && "PASSED".equals(review.caseEvaluation()) && present(review.evaluationReference())
                && present(review.discrepanciesReference());
    }

    private static boolean validContent(KnowledgeContent content) {
        if (content == null || content.tarot().isEmpty() && content.astrology().isEmpty()) {
            return false;
        }

        var sourceIds = new HashSet<String>();
        for (var source : content.sources()) {
            if (!present(source.id()) || !sourceIds.add(source.id()) || !present(source.author())
                    || !present(source.title()) || !present(source.edition()) || source.url() == null
                    || !"https".equalsIgnoreCase(source.url().getScheme()) || source.url().getHost() == null
                    || source.url().getUserInfo() != null) {
                return false;
            }
        }

        var orientationsByCard = new HashMap<String, Set<Orientation>>();
        for (var meaning : content.tarot()) {
            if (!present(meaning.cardId()) || !CARD_ID.matcher(meaning.cardId()).matches()
                    || meaning.orientation() == null || !present(meaning.summary())
                    || !orientationsByCard.computeIfAbsent(meaning.cardId(), card -> EnumSet.noneOf(Orientation.class))
                            .add(meaning.orientation())
                    || !validEvidence(meaning.tags(), meaning.citations(), sourceIds)
                    || !meaning.situations().keySet().equals(SITUATIONS)) {
                return false;
            }
            for (var situation : meaning.situations().values()) {
                if (situation.policy() == null
                        || (situation.policy() == SituationPolicy.SPECIFIC && !present(situation.text()))
                        || (situation.policy() != SituationPolicy.SPECIFIC && situation.text() != null)) {
                    return false;
                }
            }
        }
        if (orientationsByCard.values().stream().anyMatch(orientations -> orientations.size() != Orientation.values().length)) {
            return false;
        }

        var ruleIds = new HashSet<String>();
        for (var rule : content.astrology()) {
            if (!present(rule.id()) || !ruleIds.add(rule.id()) || !present(rule.trigger()) || !present(rule.summary())
                    || !validEvidence(rule.tags(), rule.citations(), sourceIds)) {
                return false;
            }
        }
        return true;
    }

    private static boolean validEvidence(List<String> tags, List<Citation> citations, Set<String> sourceIds) {
        return !tags.isEmpty() && tags.stream().allMatch(ReviewedKnowledgeArtifact::present)
                && !citations.isEmpty() && citations.stream()
                        .allMatch(reference -> sourceIds.contains(reference.sourceId()) && present(reference.locator()));
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }

    private static String sha256(byte[] raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Java requires SHA-256.", exception);
        }
    }

    private record Artifact(int schemaVersion, String version, Review review, KnowledgeContent content) {}

    private record Review(String authorId, String reviewerId, String editorialDecision, String reviewReference,
                          String rightsDecision, String rightsReference, String caseEvaluation,
                          String evaluationReference, String discrepanciesReference) {}
}

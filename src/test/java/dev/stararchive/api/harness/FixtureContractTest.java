package dev.stararchive.api.harness;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import dev.stararchive.api.domain.CelestialPosition;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class FixtureContractTest {
    private final ObjectMapper mapper = JsonMapper.builder()
            .addModule(new JavaTimeModule()).build();

    @Test
    void fixtureCatalogDoesNotClaimAstronomicalValidation() throws Exception {
        var manifest = read("manifest.json");
        assertThat(manifest.path("schemaVersion").intValue()).isEqualTo(1);
        assertThat(manifest.path("fixtures").isArray()).isTrue();
        assertThat(manifest.path("fixtures").size()).isPositive();

        Set<String> ids = new HashSet<>();
        Set<String> paths = new HashSet<>();
        int references = 0;
        for (var entry : manifest.path("fixtures")) {
            var path = entry.path("path").asText();
            assertThat(path).isNotBlank().doesNotContain("..").doesNotStartWith("/");
            assertThat(ids.add(entry.path("id").asText())).isTrue();
            assertThat(paths.add(path)).isTrue();
            var fixture = read(path);
            assertThat(fixture.path("id")).isEqualTo(entry.path("id"));
            assertThat(fixture.path("kind")).isEqualTo(entry.path("kind"));
            assertThat(fixture.path("independentReference"))
                    .isEqualTo(entry.path("independentReference"));
            if (entry.path("independentReference").asBoolean()) {
                references++;
                assertThat(fixture.path("source").path("url").asText()).isNotBlank();
                assertThat(fixture.path("source").path("sha256").asText())
                        .matches("[0-9a-f]{64}");
                assertThat(entry.path("kind").asText()).isNotEqualTo("SYNTHETIC");
            }
            if (entry.path("kind").asText().equals("SYNTHETIC")) {
                assertThat(entry.path("independentReference").asBoolean()).isFalse();
                assertThat(fixture.path("purpose").asText()).isEqualTo("DATA_CONTRACT_ONLY");
                var sample = mapper.treeToValue(fixture.path("position"), CelestialPosition.class);
                assertThat(sample.provenance()).isEqualTo(CelestialPosition.Provenance.SYNTHETIC);
            }
        }
        assertThat(manifest.path("accuracyReferenceCount").intValue()).isEqualTo(references);
        assertThat(references).isZero();
        assertThat(manifest.path("publishedKnowledgeReleaseCount").intValue()).isZero();
    }

    @Test
    void invalidNonFiniteAndUnnormalizedCoordinatesAreRejected() throws Exception {
        var fixture = read("ephemeris/synthetic-position.json");
        var sample = mapper.treeToValue(fixture.path("position"), CelestialPosition.class);
        for (double longitude : new double[] {-0.01, 360, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThatThrownBy(() -> new CelestialPosition(sample.at(), sample.body(),
                    longitude, sample.latitudeDeg(), sample.provenance()))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> new CelestialPosition(sample.at(), sample.body(),
                0, -91, sample.provenance())).isInstanceOf(IllegalArgumentException.class);
    }

    private JsonNode read(String path) throws IOException {
        try (var stream = getClass().getResourceAsStream("/fixtures/" + path)) {
            if (stream == null) {
                throw new IOException("Missing fixture: " + path);
            }
            return mapper.readTree(stream);
        }
    }
}

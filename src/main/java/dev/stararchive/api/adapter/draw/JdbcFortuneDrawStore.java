package dev.stararchive.api.adapter.draw;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.ObjectWriter;
import dev.stararchive.api.application.port.FortuneDrawStore;
import dev.stararchive.api.domain.FortuneDrawSession;
import dev.stararchive.api.domain.FortuneType;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

final class JdbcFortuneDrawStore implements FortuneDrawStore {
    private final JdbcClient jdbc;
    private final TarotLayoutJson layoutJson;
    private final ObjectReader positionsReader;
    private final ObjectWriter positionsWriter;

    JdbcFortuneDrawStore(JdbcClient jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        layoutJson = new TarotLayoutJson(mapper);
        positionsReader = mapper.readerFor(new TypeReference<List<Integer>>() {});
        positionsWriter = mapper.writerFor(new TypeReference<List<Integer>>() {});
    }

    @Override
    public void create(FortuneDrawSession session, Instant now) {
        jdbc.sql("DELETE FROM tarot_fortune_draw_session WHERE expires_at <= :now ORDER BY expires_at LIMIT 100")
                .param("now", utc(now))
                .update();
        jdbc.sql("""
                INSERT INTO tarot_fortune_draw_session(id, fortune_type, deck_version, expires_at, deck_layout)
                VALUES(:id, :fortuneType, :deckVersion, :expiresAt, :layout)
                """)
                .param("id", session.id().toString())
                .param("fortuneType", session.fortuneType().name())
                .param("deckVersion", session.deckVersion())
                .param("expiresAt", utc(session.expiresAt()))
                .param("layout", layoutJson.write(session.layout()))
                .update();
    }

    @Override
    public Optional<FortuneDrawSession> findActive(UUID id, Instant now) {
        return jdbc.sql("""
                SELECT fortune_type, deck_version, expires_at, deck_layout, selected_positions
                FROM tarot_fortune_draw_session
                WHERE id = :id AND expires_at > :now
                """)
                .param("id", id.toString())
                .param("now", utc(now))
                .query((row, index) -> new FortuneDrawSession(id, FortuneType.valueOf(row.getString("fortune_type")),
                        row.getString("deck_version"),
                        row.getObject("expires_at", LocalDateTime.class).toInstant(ZoneOffset.UTC),
                        layoutJson.read(row.getString("deck_layout")), readPositions(row.getString("selected_positions"))))
                .optional();
    }

    @Override
    public Optional<FortuneDrawSession> selectFirst(UUID id, List<Integer> positions, Instant now) {
        String json;
        try {
            json = positionsWriter.writeValueAsString(positions);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Fortune positions cannot be written.", exception);
        }
        jdbc.sql("""
                UPDATE tarot_fortune_draw_session
                SET selected_positions = :positions
                WHERE id = :id AND selected_positions IS NULL AND expires_at > :now
                """)
                .param("id", id.toString())
                .param("positions", json)
                .param("now", utc(now))
                .update();
        return findActive(id, now);
    }

    private List<Integer> readPositions(String json) {
        if (json == null) {
            return List.of();
        }
        try {
            return positionsReader.readValue(json);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Stored fortune positions cannot be read.", exception);
        }
    }

    private static LocalDateTime utc(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}

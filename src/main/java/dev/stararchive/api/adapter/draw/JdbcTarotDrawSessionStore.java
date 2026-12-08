package dev.stararchive.api.adapter.draw;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.ObjectWriter;
import dev.stararchive.api.application.port.TarotDrawSessionStore;
import dev.stararchive.api.domain.TarotDrawSession;
import dev.stararchive.api.domain.TarotDrawSession.Card;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

final class JdbcTarotDrawSessionStore implements TarotDrawSessionStore {
    private final JdbcClient jdbc;
    private final ObjectReader layoutReader;
    private final ObjectWriter layoutWriter;

    JdbcTarotDrawSessionStore(JdbcClient jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.layoutReader = mapper.readerFor(new TypeReference<List<Card>>() {});
        this.layoutWriter = mapper.writerFor(new TypeReference<List<Card>>() {});
    }

    @Override
    public void create(TarotDrawSession session, Instant now) {
        String layout;
        try {
            layout = layoutWriter.writeValueAsString(session.layout());
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Tarot layout cannot be written.", exception);
        }

        jdbc.sql("DELETE FROM tarot_draw_session WHERE expires_at <= :now ORDER BY expires_at LIMIT 100")
                .param("now", utc(now))
                .update();
        jdbc.sql("""
                INSERT INTO tarot_draw_session(id, deck_version, expires_at, deck_layout)
                VALUES(:id, :deckVersion, :expiresAt, :layout)
                """)
                .param("id", session.id().toString())
                .param("deckVersion", session.deckVersion())
                .param("expiresAt", utc(session.expiresAt()))
                .param("layout", layout)
                .update();
    }

    @Override
    public Optional<TarotDrawSession> findActive(UUID sessionId, Instant now) {
        return jdbc.sql("""
                SELECT deck_version, expires_at, deck_layout, selected_position
                FROM tarot_draw_session
                WHERE id = :id AND expires_at > :now
                """)
                .param("id", sessionId.toString())
                .param("now", utc(now))
                .query((row, index) -> new TarotDrawSession(sessionId, row.getString("deck_version"),
                        row.getObject("expires_at", LocalDateTime.class).toInstant(ZoneOffset.UTC),
                        readLayout(row.getString("deck_layout")), row.getObject("selected_position", Integer.class)))
                .optional();
    }

    @Override
    public Optional<TarotDrawSession> selectFirst(UUID sessionId, int position, Instant now) {
        jdbc.sql("""
                UPDATE tarot_draw_session
                SET selected_position = :position
                WHERE id = :id AND selected_position IS NULL AND expires_at > :now
                """)
                .param("id", sessionId.toString())
                .param("position", position)
                .param("now", utc(now))
                .update();
        return findActive(sessionId, now);
    }

    private List<Card> readLayout(String json) {
        try {
            return layoutReader.readValue(json);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Stored tarot layout cannot be read.", exception);
        }
    }

    private static LocalDateTime utc(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}

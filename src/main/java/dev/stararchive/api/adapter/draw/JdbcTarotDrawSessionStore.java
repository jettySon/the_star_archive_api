package dev.stararchive.api.adapter.draw;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.stararchive.api.application.port.TarotDrawSessionStore;
import dev.stararchive.api.domain.TarotDrawSession;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

final class JdbcTarotDrawSessionStore implements TarotDrawSessionStore {
    private final JdbcClient jdbc;
    private final TarotLayoutJson layoutJson;

    JdbcTarotDrawSessionStore(JdbcClient jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.layoutJson = new TarotLayoutJson(mapper);
    }

    @Override
    public void create(TarotDrawSession session, Instant now) {
        String layout = layoutJson.write(session.layout());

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
                        layoutJson.read(row.getString("deck_layout")), row.getObject("selected_position", Integer.class)))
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

    private static LocalDateTime utc(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}

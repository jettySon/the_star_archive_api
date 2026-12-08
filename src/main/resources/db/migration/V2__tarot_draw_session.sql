CREATE TABLE tarot_draw_session (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    deck_version VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    expires_at DATETIME(3) NOT NULL,
    deck_layout JSON NOT NULL,
    selected_position TINYINT UNSIGNED NULL,
    PRIMARY KEY (id),
    INDEX ix_tarot_draw_expiry (expires_at),
    CONSTRAINT ck_tarot_draw_layout CHECK (JSON_TYPE(deck_layout) = 'ARRAY' AND JSON_LENGTH(deck_layout) = 78),
    CONSTRAINT ck_tarot_draw_position CHECK (selected_position IS NULL OR selected_position BETWEEN 1 AND 78)
) ENGINE=InnoDB;

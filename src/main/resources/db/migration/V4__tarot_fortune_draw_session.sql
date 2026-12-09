CREATE TABLE tarot_fortune_draw_session (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    fortune_type VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    deck_version VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    expires_at DATETIME(3) NOT NULL,
    deck_layout JSON NOT NULL,
    selected_positions JSON NULL,
    PRIMARY KEY (id),
    INDEX ix_tarot_fortune_draw_expiry (expires_at),
    CONSTRAINT ck_tarot_fortune_type CHECK (fortune_type IN ('DAILY', 'NEW_YEAR_2027', 'LIFE_OVERVIEW')),
    CONSTRAINT ck_tarot_fortune_layout CHECK (JSON_TYPE(deck_layout) = 'ARRAY' AND JSON_LENGTH(deck_layout) = 78),
    CONSTRAINT ck_tarot_fortune_positions CHECK (selected_positions IS NULL OR
        (JSON_TYPE(selected_positions) = 'ARRAY' AND JSON_LENGTH(selected_positions) =
            CASE fortune_type WHEN 'DAILY' THEN 1 WHEN 'NEW_YEAR_2027' THEN 3 WHEN 'LIFE_OVERVIEW' THEN 5 END))
) ENGINE=InnoDB;

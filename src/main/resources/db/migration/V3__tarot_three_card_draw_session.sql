CREATE TABLE tarot_three_card_draw_session (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    deck_version VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    expires_at DATETIME(3) NOT NULL,
    deck_layout JSON NOT NULL,
    selected_positions JSON NULL,
    PRIMARY KEY (id),
    INDEX ix_tarot_three_card_draw_expiry (expires_at),
    CONSTRAINT ck_tarot_three_card_layout CHECK (JSON_TYPE(deck_layout) = 'ARRAY' AND JSON_LENGTH(deck_layout) = 78),
    CONSTRAINT ck_tarot_three_card_positions CHECK (selected_positions IS NULL OR
        (JSON_TYPE(selected_positions) = 'ARRAY' AND JSON_LENGTH(selected_positions) = 3))
) ENGINE=InnoDB;

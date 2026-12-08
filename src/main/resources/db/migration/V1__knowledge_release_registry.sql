-- Registry only. No tarot meanings, personal data, or published releases are seeded.
CREATE TABLE knowledge_release (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    version VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    title VARCHAR(255) NOT NULL,
    state VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'DRAFT',
    content_sha256 CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_knowledge_release_version UNIQUE (version),
    CONSTRAINT ck_knowledge_release_state CHECK (state IN ('DRAFT', 'REVIEWED', 'PUBLISHED', 'RETIRED')),
    CONSTRAINT ck_knowledge_release_hash CHECK (
        content_sha256 IS NULL OR content_sha256 REGEXP '^[0-9a-f]{64}$'
    ),
    CONSTRAINT ck_published_release_hash CHECK (
        state <> 'PUBLISHED' OR content_sha256 IS NOT NULL
    )
) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

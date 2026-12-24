ALTER TABLE sources
    ADD COLUMN content_hash VARCHAR(64),
    ADD COLUMN ingested_at  TIMESTAMPTZ;

CREATE TABLE chunks (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    source_id       BIGINT NOT NULL REFERENCES sources (id) ON DELETE CASCADE,
    chunk_no        INT NOT NULL,
    section         VARCHAR(300),
    page            INT,
    text            TEXT NOT NULL,
    token_estimate  INT NOT NULL,
    tsv             TSVECTOR GENERATED ALWAYS AS (
                        to_tsvector('english', coalesce(section, '') || ' ' || text)
                    ) STORED,
    UNIQUE (source_id, chunk_no)
);

CREATE INDEX idx_chunks_tsv ON chunks USING GIN (tsv);
CREATE INDEX idx_chunks_source ON chunks (source_id);

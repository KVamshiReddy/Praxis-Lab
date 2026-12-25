-- Heading words (current note, table title or nearest heading line) for each chunk, filled by ingestion.
ALTER TABLE chunks ADD COLUMN heading TEXT;

-- Weighted search column: section and heading words rank above body text (A vs D).
-- The V3 column `tsv` is left in place (not dropped); the retriever now uses tsv_weighted.
ALTER TABLE chunks ADD COLUMN tsv_weighted TSVECTOR GENERATED ALWAYS AS (
    setweight(to_tsvector('english', coalesce(section, '') || ' ' || coalesce(heading, '')), 'A')
    || setweight(to_tsvector('english', text), 'D')
) STORED;

CREATE INDEX idx_chunks_tsv_weighted ON chunks USING GIN (tsv_weighted);

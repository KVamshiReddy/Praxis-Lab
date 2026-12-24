-- Provenance line shown above a passage in prompts, e.g.
-- "Apple Inc. | 10-K | FY ended 2026-09-26 | Item 8 Financial Statements | in millions".
-- Deliberately not part of the generated tsv search column.
ALTER TABLE chunks ADD COLUMN context_header TEXT;

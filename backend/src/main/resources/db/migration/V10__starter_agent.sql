-- Seeded starter agent for the demo student (CLAUDE.md rule 5: seeded = true, and the name says so).
INSERT INTO agent (student_id, name, purpose, source_rationale, seeded)
SELECT id, 'Starter agent (seeded)',
       'Answers questions about the five demo companies from their annual and quarterly reports.',
       'All five companies and both report types, so the agent can answer about any of them.',
       TRUE
FROM students WHERE email = 'demo-student@example.com' AND seeded;

INSERT INTO agent_version (agent_id, version_number, instructions, allowed_companies, allowed_forms, max_passages,
                           answer_style)
SELECT a.id, 1,
       'Answer questions about the demo companies from their filings. Keep answers short and cite every figure.',
       ARRAY['Apple', 'Microsoft', 'JPMorgan Chase', 'Walmart', 'Procter & Gamble']::TEXT[],
       ARRAY['10-K', '10-Q']::TEXT[], 6, 'SHORT'
FROM agent a WHERE a.name = 'Starter agent (seeded)' AND a.seeded;

INSERT INTO agent_reflection (agent_id)
SELECT a.id FROM agent a WHERE a.name = 'Starter agent (seeded)' AND a.seeded;

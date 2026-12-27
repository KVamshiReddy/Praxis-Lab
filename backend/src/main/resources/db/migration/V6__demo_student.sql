-- Seeded demo student for the tutor until real accounts exist (CLAUDE.md rule 5: seeded = true).
INSERT INTO students (email, display_name, cost_cap_usd, seeded)
VALUES ('demo-student@example.com', 'Demo Student (seeded)', 1.000000, TRUE)
ON CONFLICT (email) DO NOTHING;

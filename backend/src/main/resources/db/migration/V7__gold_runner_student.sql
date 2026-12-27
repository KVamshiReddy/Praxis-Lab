-- Seeded student for the gold question runner (GoldRunner), so its usage is logged and capped apart from demo use.
INSERT INTO students (email, display_name, cost_cap_usd, seeded)
VALUES ('gold-runner@example.com', 'Gold Runner (seeded)', 5.000000, TRUE)
ON CONFLICT (email) DO NOTHING;

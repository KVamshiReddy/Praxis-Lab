# Praxis Lab

Monorepo:
- `backend/` — Spring Boot (Java 21, Maven). Run with `./mvnw spring-boot:run` from `backend/`.
- `frontend/` — React + Vite + TypeScript. Run with `npm run dev` from `frontend/`.
- `docker-compose.yml` — local Postgres 16. Settings come from `.env` (copy `.env.example`).
- Database schema is managed only by Flyway migrations in `backend/src/main/resources/db/migration`. Never edit an applied migration; add a new `V<n>__*.sql`.

## Rules

1. **Never commit secrets or AWS keys.** No credentials in code, config, tests, or docs. `.env` stays local; `.env.example` holds variable names only.
2. **All Bedrock calls happen in the backend only.** The frontend never calls AWS or holds AWS credentials; it talks to the backend API.
3. **Every model call is logged with tokens and cost and respects a per-student cap.** Each call writes a `usage_logs` row (student, action, tokens, cost, timestamp). Check the student's cap before the call and refuse when it would be exceeded.
4. **Retrieval sits behind one interface** so the store can be swapped later. No caller depends on a specific vector store or search implementation.
5. **Demo data is labeled as seeded.** Seeded rows set `seeded = true`, and the UI shows them as demo data.
6. **No investment advice from the tutor or agents.** Prompts and outputs must not recommend buying, selling, or holding specific securities or give personalised financial advice; explain concepts instead.

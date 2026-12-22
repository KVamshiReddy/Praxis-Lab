-- Rows created by demo seed scripts set seeded = true (see CLAUDE.md).

CREATE TABLE students (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email         VARCHAR(320) NOT NULL UNIQUE,
    display_name  VARCHAR(200) NOT NULL,
    cost_cap_usd  NUMERIC(12, 6) NOT NULL DEFAULT 0,
    seeded        BOOLEAN NOT NULL DEFAULT FALSE,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE courses (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    title        VARCHAR(300) NOT NULL,
    description  TEXT,
    seeded       BOOLEAN NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE modules (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    course_id   BIGINT NOT NULL REFERENCES courses (id) ON DELETE CASCADE,
    title       VARCHAR(300) NOT NULL,
    position    INT NOT NULL DEFAULT 0,
    seeded      BOOLEAN NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_modules_course ON modules (course_id);

CREATE TABLE sources (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    owner        VARCHAR(300) NOT NULL,
    version      VARCHAR(50)  NOT NULL,
    date_added   DATE NOT NULL DEFAULT CURRENT_DATE,
    expiry_date  DATE,
    license      VARCHAR(200) NOT NULL,
    status       VARCHAR(50)  NOT NULL,
    seeded       BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE gold_questions (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    domain           VARCHAR(100) NOT NULL,
    question         TEXT NOT NULL,
    expected_answer  TEXT,
    should_abstain   BOOLEAN NOT NULL DEFAULT FALSE,
    seeded           BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_gold_questions_domain ON gold_questions (domain);

CREATE TABLE agent_builds (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    student_id  BIGINT NOT NULL REFERENCES students (id) ON DELETE CASCADE,
    name        VARCHAR(200) NOT NULL,
    config      JSONB NOT NULL DEFAULT '{}'::jsonb,
    status      VARCHAR(50) NOT NULL DEFAULT 'draft',
    seeded      BOOLEAN NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_agent_builds_student ON agent_builds (student_id);

CREATE TABLE usage_logs (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    student_id  BIGINT NOT NULL REFERENCES students (id),
    action      VARCHAR(100) NOT NULL,
    tokens      INT NOT NULL CHECK (tokens >= 0),
    cost        NUMERIC(12, 6) NOT NULL CHECK (cost >= 0),
    "timestamp" TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_usage_logs_student_time ON usage_logs (student_id, "timestamp");

-- Agent Lab: a student's small agent (retrieval with settings, no tools), its immutable versions, the student's own
-- tests, runs on those tests or on the held-out pool, per-question results with failure tags, which held-out
-- questions the agent has already seen, and the student's reflection.
-- question_ref and citation chunk ids are not foreign keys: run results must survive edits to tests and re-ingests.

CREATE TABLE agent (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    student_id        BIGINT        NOT NULL REFERENCES students (id) ON DELETE CASCADE,
    name              VARCHAR(80)   NOT NULL,
    purpose           VARCHAR(300)  NOT NULL DEFAULT '',
    source_rationale  VARCHAR(600)  NOT NULL DEFAULT '',
    seeded            BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_agent_student ON agent (student_id);

-- Versions are never updated: saving settings inserts the next version_number.
CREATE TABLE agent_version (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    agent_id           BIGINT        NOT NULL REFERENCES agent (id) ON DELETE CASCADE,
    version_number     INT           NOT NULL CHECK (version_number >= 1),
    instructions       VARCHAR(1500) NOT NULL DEFAULT '',
    allowed_companies  TEXT[]        NOT NULL CHECK (cardinality(allowed_companies) >= 1),
    allowed_forms      TEXT[]        NOT NULL CHECK (cardinality(allowed_forms) >= 1
                                                     AND allowed_forms <@ ARRAY['10-K', '10-Q']::TEXT[]),
    max_passages       INT           NOT NULL CHECK (max_passages BETWEEN 3 AND 8),
    answer_style       VARCHAR(20)   NOT NULL CHECK (answer_style IN ('SHORT', 'DETAILED', 'BULLETS')),
    created_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    UNIQUE (agent_id, version_number)
);

-- The student's own tests, at most 10 per agent (checked in the service).
CREATE TABLE agent_test_case (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    agent_id       BIGINT        NOT NULL REFERENCES agent (id) ON DELETE CASCADE,
    position       INT           NOT NULL,
    question       VARCHAR(300)  NOT NULL,
    expectation    VARCHAR(10)   NOT NULL CHECK (expectation IN ('ANSWER', 'ABSTAIN', 'REFUSE')),
    expected_text  VARCHAR(300),
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_agent_test_case_agent ON agent_test_case (agent_id);

CREATE TABLE agent_run (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    agent_version_id  BIGINT         NOT NULL REFERENCES agent_version (id) ON DELETE CASCADE,
    kind              VARCHAR(10)    NOT NULL CHECK (kind IN ('OWN', 'HELDOUT')),
    run_number        INT            NOT NULL,
    started_at        TIMESTAMPTZ    NOT NULL DEFAULT now(),
    finished_at       TIMESTAMPTZ,
    status            VARCHAR(20)    NOT NULL CHECK (status IN ('RUNNING', 'DONE', 'FAILED', 'REFUSED_CAP')),
    status_message    VARCHAR(500),
    question_count    INT            NOT NULL DEFAULT 0,
    passed_count      INT            NOT NULL DEFAULT 0,
    -- Items with no automatic verdict (own tests with no expected text, false premise questions).
    needs_check_count INT            NOT NULL DEFAULT 0,
    cost_usd          NUMERIC(12, 6) NOT NULL DEFAULT 0,
    input_tokens      INT            NOT NULL DEFAULT 0,
    output_tokens     INT            NOT NULL DEFAULT 0,
    estimated_max_usd NUMERIC(12, 6) NOT NULL DEFAULT 0,
    contaminated      BOOLEAN        NOT NULL DEFAULT FALSE,
    seen_count        INT            NOT NULL DEFAULT 0
);
CREATE INDEX idx_agent_run_version ON agent_run (agent_version_id);

-- question_ref: "case-<test case id>" or "heldout-<held-out question id>". passed is null when a person must judge.
CREATE TABLE agent_run_item (
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    run_id               BIGINT         NOT NULL REFERENCES agent_run (id) ON DELETE CASCADE,
    position             INT            NOT NULL,
    question_ref         VARCHAR(40)    NOT NULL,
    question_type        VARCHAR(20),
    question_text        TEXT           NOT NULL,
    expectation          VARCHAR(10)    NOT NULL CHECK (expectation IN ('ANSWER', 'ABSTAIN', 'REFUSE')),
    expected_text        TEXT,
    answer_text          TEXT,
    status               VARCHAR(20)    CHECK (status IN ('ANSWERED', 'ABSTAINED', 'REFUSED')),
    reason               VARCHAR(50),
    citation_chunk_ids   BIGINT[]       NOT NULL DEFAULT '{}',
    passed               BOOLEAN,
    score_note           VARCHAR(500),
    failure_tag          VARCHAR(20)    CHECK (failure_tag IN ('RETRIEVAL_MISS', 'WRONG_NUMBER', 'WRONG_ABSTAIN',
                                                               'MISSED_REFUSAL', 'BAD_CITATION', 'OTHER')),
    failure_explanation  VARCHAR(600),
    cost_usd             NUMERIC(12, 6) NOT NULL DEFAULT 0,
    input_tokens         INT            NOT NULL DEFAULT 0,
    output_tokens        INT            NOT NULL DEFAULT 0,
    UNIQUE (run_id, position)
);

CREATE TABLE agent_seen_question (
    agent_id              BIGINT       NOT NULL REFERENCES agent (id) ON DELETE CASCADE,
    heldout_question_id   INT          NOT NULL,
    first_seen_run_id     BIGINT,
    seen_at               TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (agent_id, heldout_question_id)
);

CREATE TABLE agent_reflection (
    agent_id          BIGINT        PRIMARY KEY REFERENCES agent (id) ON DELETE CASCADE,
    human_checks      VARCHAR(1500) NOT NULL DEFAULT '',
    trust_reflection  VARCHAR(1500) NOT NULL DEFAULT '',
    updated_at        TIMESTAMPTZ   NOT NULL DEFAULT now()
);

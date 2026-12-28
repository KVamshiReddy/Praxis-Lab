-- "Do the job with AI": a student's attempt at a job task (config/job-tasks.yml), its worksheet, the tutor questions
-- asked for it, and which cited passages the student opened.
-- chunk_id columns are not foreign keys: a forced re-ingest replaces chunks, and an attempt's record must survive it.
-- Each cited passage is stored as shown to the student, so the report does not depend on the current chunks.

CREATE TABLE task_attempts (
    id                    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    task_id               VARCHAR(20)   NOT NULL,
    student_id            BIGINT        NOT NULL REFERENCES students (id) ON DELETE CASCADE,
    answer                TEXT          NOT NULL DEFAULT '',
    reflection_ai_helped  VARCHAR(1500) NOT NULL DEFAULT '',
    reflection_checked    VARCHAR(1500) NOT NULL DEFAULT '',
    reflection_next_time  VARCHAR(1500) NOT NULL DEFAULT '',
    status                VARCHAR(20)   NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'SUBMITTED')),
    created_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    submitted_at          TIMESTAMPTZ
);
CREATE INDEX idx_task_attempts_student ON task_attempts (student_id);

-- The student's own check rows. check_id links a row to one of the task's checks (null for "Other").
CREATE TABLE task_attempt_checks (
    attempt_id  BIGINT        NOT NULL REFERENCES task_attempts (id) ON DELETE CASCADE,
    position    INT           NOT NULL,
    check_id    VARCHAR(20),
    label       VARCHAR(200)  NOT NULL DEFAULT '',
    value       VARCHAR(500)  NOT NULL DEFAULT '',
    status      VARCHAR(20)   NOT NULL CHECK (status IN ('VERIFIED', 'NOT_VERIFIED', 'MISTAKE_FOUND')),
    note        VARCHAR(1000) NOT NULL DEFAULT '',
    PRIMARY KEY (attempt_id, position)
);

CREATE TABLE task_attempt_questions (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    attempt_id     BIGINT        NOT NULL REFERENCES task_attempts (id) ON DELETE CASCADE,
    question       TEXT          NOT NULL,
    status         VARCHAR(20)   NOT NULL,
    reason         VARCHAR(50),
    answer         TEXT          NOT NULL,
    input_tokens   INT           NOT NULL DEFAULT 0,
    output_tokens  INT           NOT NULL DEFAULT 0,
    cost_usd       NUMERIC(12, 6) NOT NULL DEFAULT 0,
    asked_at       TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_task_attempt_questions_attempt ON task_attempt_questions (attempt_id);

CREATE TABLE task_attempt_citations (
    question_id     BIGINT  NOT NULL REFERENCES task_attempt_questions (id) ON DELETE CASCADE,
    n               INT     NOT NULL,
    chunk_id        BIGINT  NOT NULL,
    registry_no     INT,
    title           TEXT,
    section         TEXT,
    context_header  TEXT,
    snippet         TEXT    NOT NULL DEFAULT '',
    text            TEXT    NOT NULL DEFAULT '',
    PRIMARY KEY (question_id, n)
);

CREATE TABLE task_attempt_events (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    attempt_id   BIGINT       NOT NULL REFERENCES task_attempts (id) ON DELETE CASCADE,
    kind         VARCHAR(30)  NOT NULL DEFAULT 'citation_opened',
    chunk_id     BIGINT       NOT NULL,
    occurred_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_task_attempt_events_attempt ON task_attempt_events (attempt_id);

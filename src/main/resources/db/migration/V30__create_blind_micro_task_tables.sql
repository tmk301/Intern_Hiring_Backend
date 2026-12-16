-- Blind Micro-Task Assessment tables: job micro-task config, candidate submissions,
-- and periodic editor/telemetry snapshots for authenticity & defense flows.

CREATE TABLE IF NOT EXISTS job_micro_tasks (
    id BIGSERIAL PRIMARY KEY,
    job_id BIGINT NOT NULL UNIQUE REFERENCES jobs(id) ON DELETE CASCADE,
    title VARCHAR(200) NOT NULL,
    prompt TEXT NOT NULL,
    task_format VARCHAR(30) NOT NULL CHECK (task_format IN ('TEXT_MARKDOWN', 'CODE_EDITOR')),
    code_language VARCHAR(40),
    starter_code TEXT,
    duration_minutes INTEGER NOT NULL DEFAULT 20 CHECK (duration_minutes BETWEEN 10 AND 45),
    fallback_defense_question TEXT NOT NULL,
    evaluation_rubric TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP
);

CREATE TABLE IF NOT EXISTS micro_task_submissions (
    id BIGSERIAL PRIMARY KEY,
    application_id BIGINT NOT NULL UNIQUE REFERENCES job_applications(id) ON DELETE CASCADE,
    started_at TIMESTAMP NOT NULL,
    deadline_at TIMESTAMP NOT NULL,
    submitted_at TIMESTAMP,
    content TEXT,
    total_paste_events INTEGER NOT NULL DEFAULT 0,
    max_paste_chars INTEGER NOT NULL DEFAULT 0,
    total_tab_switches INTEGER NOT NULL DEFAULT 0,
    authenticity_level VARCHAR(20) CHECK (authenticity_level IS NULL OR authenticity_level IN ('HIGH', 'MEDIUM', 'LOW')),
    authenticity_flags TEXT,
    defense_question TEXT,
    defense_source VARCHAR(30) CHECK (defense_source IS NULL OR defense_source IN ('LLM_GEMINI', 'RECRUITER_FALLBACK')),
    defense_started_at TIMESTAMP,
    defense_deadline_at TIMESTAMP,
    defense_submitted_at TIMESTAMP,
    defense_answer TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_mt_submissions_deadline ON micro_task_submissions (deadline_at);
CREATE INDEX IF NOT EXISTS idx_mt_submissions_defense_deadline ON micro_task_submissions (defense_deadline_at);

CREATE TABLE IF NOT EXISTS micro_task_snapshots (
    id BIGSERIAL PRIMARY KEY,
    submission_id BIGINT NOT NULL REFERENCES micro_task_submissions(id) ON DELETE CASCADE,
    seq_no INTEGER NOT NULL,
    captured_at TIMESTAMP NOT NULL,
    content_length INTEGER NOT NULL,
    delta_chars INTEGER NOT NULL,
    paste_events_delta INTEGER NOT NULL DEFAULT 0,
    max_paste_chars_delta INTEGER NOT NULL DEFAULT 0,
    tab_switches_delta INTEGER NOT NULL DEFAULT 0,
    content_snapshot TEXT,
    CONSTRAINT uq_micro_task_snapshots_submission_seq UNIQUE (submission_id, seq_no)
);

CREATE INDEX IF NOT EXISTS idx_mt_snapshots_submission_seq ON micro_task_snapshots (submission_id, seq_no);

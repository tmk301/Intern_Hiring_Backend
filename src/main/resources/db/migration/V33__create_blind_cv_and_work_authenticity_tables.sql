-- Automated Blind CV (Topic 1), 3-Minute AI Authenticity Check (Topic 2),
-- Hiring Studio screening modes & evaluation focus tags, and recruiter rubric scores.

-- 1. Extend jobs table for 4 blind screening modes and evaluation focus tags
ALTER TABLE jobs
    ADD COLUMN IF NOT EXISTS blind_screening_mode VARCHAR(32) NOT NULL DEFAULT 'STANDARD_CV',
    ADD COLUMN IF NOT EXISTS evaluation_focus_tags TEXT;

UPDATE jobs
SET blind_screening_mode = 'MICRO_TASK'
WHERE blind_mode_enabled = TRUE
  AND blind_screening_mode = 'STANDARD_CV';

ALTER TABLE jobs DROP CONSTRAINT IF EXISTS chk_jobs_blind_screening_mode;
ALTER TABLE jobs
    ADD CONSTRAINT chk_jobs_blind_screening_mode
        CHECK (blind_screening_mode IN ('STANDARD_CV', 'BLIND_CV_ONLY', 'BLIND_CV_WITH_VIVA', 'MICRO_TASK'));

-- 2. Candidate Blind CV table (Topic 1)
CREATE TABLE IF NOT EXISTS candidate_blind_cvs (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    source_cv_id VARCHAR(100),
    source_cv_url TEXT,
    source_file_name VARCHAR(255),
    headline_role VARCHAR(200),
    summary_blind TEXT,
    skills_json TEXT,
    projects_json TEXT,
    experience_json TEXT,
    achievements_json TEXT,
    spoken_languages_json TEXT,
    redacted_items_json TEXT,
    redacted_count INTEGER NOT NULL DEFAULT 0,
    extraction_source VARCHAR(30) NOT NULL DEFAULT 'DETERMINISTIC_PARSER',
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_candidate_blind_cvs_user_active
    ON candidate_blind_cvs (user_id, is_active);

-- 3. Work Authenticity Proofs table (Topic 2 - 3-Minute AI Viva)
CREATE TABLE IF NOT EXISTS work_authenticity_proofs (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    artifact_type VARCHAR(30) NOT NULL,
    original_url TEXT,
    original_title VARCHAR(255),
    blind_title VARCHAR(255) NOT NULL,
    tech_stack_json TEXT,
    anonymous_architecture_digest TEXT,
    analyzed_context_internal TEXT,
    status VARCHAR(30) NOT NULL DEFAULT 'IN_VIVA',
    current_turn INTEGER NOT NULL DEFAULT 1,
    turn_deadline_at TIMESTAMP,
    total_paste_events INTEGER NOT NULL DEFAULT 0,
    max_paste_chars INTEGER NOT NULL DEFAULT 0,
    total_tab_switches INTEGER NOT NULL DEFAULT 0,
    fullscreen_exit_count INTEGER NOT NULL DEFAULT 0,
    avg_first_key_latency_ms BIGINT,
    authenticity_score INTEGER,
    verdict VARCHAR(30),
    score_breakdown_json TEXT,
    authenticity_flags_json TEXT,
    started_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_work_auth_artifact_type CHECK (artifact_type IN ('GITHUB_REPO', 'CODE_SNIPPET', 'CASE_STUDY_DOC')),
    CONSTRAINT chk_work_auth_status CHECK (status IN ('IN_VIVA', 'COMPLETED', 'EXPIRED'))
);

CREATE INDEX IF NOT EXISTS idx_work_auth_proofs_user_status
    ON work_authenticity_proofs (user_id, status);

-- 4. Work Viva Turns table (3 adaptive turns x 60s)
CREATE TABLE IF NOT EXISTS work_viva_turns (
    id BIGSERIAL PRIMARY KEY,
    proof_id BIGINT NOT NULL REFERENCES work_authenticity_proofs(id) ON DELETE CASCADE,
    turn_number INTEGER NOT NULL,
    focus_dimension VARCHAR(40) NOT NULL,
    question_text TEXT NOT NULL,
    question_source VARCHAR(30) NOT NULL DEFAULT 'STRUCTURAL_FALLBACK',
    answer_text TEXT,
    started_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deadline_at TIMESTAMP NOT NULL,
    answered_at TIMESTAMP,
    first_key_latency_ms BIGINT,
    paste_chars INTEGER NOT NULL DEFAULT 0,
    tab_switches INTEGER NOT NULL DEFAULT 0,
    fullscreen_exits INTEGER NOT NULL DEFAULT 0,
    monotonic_typing_ratio DOUBLE PRECISION,
    turn_score INTEGER,
    ai_observation VARCHAR(500),
    CONSTRAINT uq_work_viva_turns_proof_turn UNIQUE (proof_id, turn_number),
    CONSTRAINT chk_work_viva_turn_number CHECK (turn_number BETWEEN 1 AND 3)
);

-- 5. Link Blind CV, Authenticity Proof, and Recruiter Rubric Scores to job_applications
ALTER TABLE job_applications
    ADD COLUMN IF NOT EXISTS blind_cv_id BIGINT REFERENCES candidate_blind_cvs(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS authenticity_proof_id BIGINT REFERENCES work_authenticity_proofs(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS recruiter_rubric_scores_json TEXT;

CREATE INDEX IF NOT EXISTS idx_job_apps_blind_cv_id ON job_applications (blind_cv_id);
CREATE INDEX IF NOT EXISTS idx_job_apps_auth_proof_id ON job_applications (authenticity_proof_id);

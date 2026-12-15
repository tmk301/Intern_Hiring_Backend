-- Anti-ghosting SLA, blind review foundation, company SLA reputation metrics,
-- and standardized rejection reason tags.

-- 1. Jobs: SLA commitment window (3..14 days) and blind mode flag
ALTER TABLE jobs ADD COLUMN IF NOT EXISTS sla_days INTEGER NOT NULL DEFAULT 7;
ALTER TABLE jobs ADD COLUMN IF NOT EXISTS blind_mode_enabled BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE jobs DROP CONSTRAINT IF EXISTS chk_jobs_sla_days;
ALTER TABLE jobs ADD CONSTRAINT chk_jobs_sla_days CHECK (sla_days BETWEEN 3 AND 14);

-- 2. Job applications: nullable CV URL (for future blind/micro-task flows),
--    blind review metadata, SLA tracking timestamps/flags, rejection feedback,
--    expanded status constraint, and scheduler/dashboard indexes.
--    NOTE: Intentionally do NOT backfill sla_deadline_at for historical rows.
ALTER TABLE job_applications ALTER COLUMN applied_cv_url DROP NOT NULL;
ALTER TABLE job_applications ADD COLUMN IF NOT EXISTS anonymous_code VARCHAR(24);
ALTER TABLE job_applications ADD COLUMN IF NOT EXISTS is_blind BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE job_applications ADD COLUMN IF NOT EXISTS unmasked_at TIMESTAMP;
ALTER TABLE job_applications ADD COLUMN IF NOT EXISTS sla_deadline_at TIMESTAMP;
ALTER TABLE job_applications ADD COLUMN IF NOT EXISTS sla_overdue_at TIMESTAMP;
ALTER TABLE job_applications ADD COLUMN IF NOT EXISTS first_responded_at TIMESTAMP;
ALTER TABLE job_applications ADD COLUMN IF NOT EXISTS sla_met BOOLEAN;
ALTER TABLE job_applications ADD COLUMN IF NOT EXISTS sla_reminder_sent BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE job_applications ADD COLUMN IF NOT EXISTS rejection_tags TEXT;
ALTER TABLE job_applications ADD COLUMN IF NOT EXISTS rejection_note TEXT;

DO $$
DECLARE
    constraint_record RECORD;
BEGIN
    FOR constraint_record IN
        SELECT con.conname
        FROM pg_constraint con
        JOIN pg_class rel ON rel.oid = con.conrelid
        JOIN pg_namespace nsp ON nsp.oid = rel.relnamespace
        WHERE nsp.nspname = current_schema()
          AND rel.relname = 'job_applications'
          AND con.contype = 'c'
          AND pg_get_constraintdef(con.oid) ILIKE '%status%'
    LOOP
        EXECUTE format(
            'ALTER TABLE %I.%I DROP CONSTRAINT IF EXISTS %I',
            current_schema(),
            'job_applications',
            constraint_record.conname
        );
    END LOOP;
END $$;

ALTER TABLE job_applications
    ALTER COLUMN status TYPE VARCHAR(30);

ALTER TABLE job_applications
    ADD CONSTRAINT chk_job_applications_status
    CHECK (status IN (
        'IN_PROGRESS',
        'AWAITING_DEFENSE',
        'BLIND_REVIEW',
        'PENDING',
        'OVERDUE',
        'SHORTLISTED',
        'ACCEPTED',
        'REJECTED',
        'EXPIRED_NO_RESPONSE'
    ));

CREATE INDEX IF NOT EXISTS idx_job_apps_sla_scan ON job_applications (status, sla_deadline_at);
CREATE INDEX IF NOT EXISTS idx_job_apps_overdue_scan ON job_applications (status, sla_overdue_at);
CREATE INDEX IF NOT EXISTS idx_job_apps_job_status ON job_applications (job_id, status);

-- 3. Companies: SLA reputation aggregates and posting block state
ALTER TABLE companies ADD COLUMN IF NOT EXISTS sla_total_evaluated INTEGER NOT NULL DEFAULT 0;
ALTER TABLE companies ADD COLUMN IF NOT EXISTS sla_on_time_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE companies ADD COLUMN IF NOT EXISTS sla_overdue_active_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE companies ADD COLUMN IF NOT EXISTS sla_responded_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE companies ADD COLUMN IF NOT EXISTS avg_response_hours DOUBLE PRECISION;
ALTER TABLE companies ADD COLUMN IF NOT EXISTS posting_blocked_by_sla BOOLEAN NOT NULL DEFAULT FALSE;

-- 4. Category options: update check constraint on category_key if present,
--    then seed the 6 standardized rejection reason tags.
DO $$
DECLARE
    constraint_record RECORD;
    had_check BOOLEAN := FALSE;
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM information_schema.tables
        WHERE table_schema = current_schema()
          AND table_name = 'category_options'
    ) THEN
        RETURN;
    END IF;

    FOR constraint_record IN
        SELECT con.conname
        FROM pg_constraint con
        JOIN pg_class rel ON rel.oid = con.conrelid
        JOIN pg_namespace nsp ON nsp.oid = rel.relnamespace
        WHERE nsp.nspname = current_schema()
          AND rel.relname = 'category_options'
          AND con.contype = 'c'
          AND pg_get_constraintdef(con.oid) ILIKE '%category_key%'
    LOOP
        had_check := TRUE;
        EXECUTE format(
            'ALTER TABLE %I.%I DROP CONSTRAINT IF EXISTS %I',
            current_schema(),
            'category_options',
            constraint_record.conname
        );
    END LOOP;

    IF had_check THEN
        ALTER TABLE category_options
            ADD CONSTRAINT chk_category_options_category_key
            CHECK (category_key IN (
                'CITIES',
                'WORK_MODES',
                'JOB_TYPES',
                'DISTRICTS',
                'WARDS',
                'COMPANIES',
                'CURRENCIES',
                'REJECTION_REASONS'
            ));
    END IF;
END $$;

INSERT INTO category_options (category_key, value, label, sort_order, active, created_at, updated_at)
VALUES
    ('REJECTION_REASONS', 'SKILL_GAP_TECHNICAL', 'Chưa đáp ứng kỹ năng chuyên môn', 1, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('REJECTION_REASONS', 'LACK_OF_PROBLEM_SOLVING', 'Tư duy giải quyết vấn đề chưa phù hợp', 2, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('REJECTION_REASONS', 'COMMUNICATION_CLARITY', 'Trình bày / giao tiếp chưa rõ ràng', 3, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('REJECTION_REASONS', 'POSITION_FILLED', 'Vị trí đã đủ ứng viên', 4, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('REJECTION_REASONS', 'REQUIREMENT_MISMATCH', 'Chưa phù hợp yêu cầu công việc', 5, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('REJECTION_REASONS', 'INCOMPLETE_MICRO_TASK', 'Bài làm chưa hoàn thiện', 6, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT (category_key, value) DO NOTHING;

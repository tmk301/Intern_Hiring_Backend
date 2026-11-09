-- ============================================================================
-- V22: Indexing & Concurrency Control Optimization for PostgreSQL
-- Topics covered:
--   ii.  Indexing (Composite B-Tree, Partial Index, GIN Index on JSONB)
--   iii. Query processing (Index-Only / Covering scan support for JOIN & ORDER BY)
--   v.   Concurrency control (Unique composite constraint against duplicate apply)
-- ============================================================================

-- 1. Partial Composite Index for public job listing & moderation queries
CREATE INDEX IF NOT EXISTS idx_jobs_public_status_hidden_created_at
    ON jobs (status, hidden, created_at DESC)
    WHERE deleted_at IS NULL;

-- 2. Partial Composite Index for Featured Jobs ranking (ORDER BY favorite_count DESC, view_count DESC, created_at DESC)
CREATE INDEX IF NOT EXISTS idx_jobs_featured_ranking
    ON jobs (status, favorite_count DESC, view_count DESC, created_at DESC)
    WHERE deleted_at IS NULL AND hidden = false;

-- 3. Composite Index for Recruiter Dashboard job listing & trusted partner count
CREATE INDEX IF NOT EXISTS idx_jobs_recruiter_status_created_at
    ON jobs (recruiter_id, status, created_at DESC)
    WHERE deleted_at IS NULL;

-- 4. Partial Index for expired job auto-hiding check
CREATE INDEX IF NOT EXISTS idx_jobs_active_deadline
    ON jobs (application_deadline)
    WHERE deleted_at IS NULL AND hidden = false;

-- 5. Composite Indexes & Unique Concurrency Constraint on job_applications
CREATE INDEX IF NOT EXISTS idx_job_applications_job_applied_at
    ON job_applications (job_id, applied_at DESC);

CREATE INDEX IF NOT EXISTS idx_job_applications_applicant_status_applied_at
    ON job_applications (applicant_id, status, applied_at DESC);

-- Prevent duplicate job application under concurrent requests (if no duplicates exist)
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conname = 'uk_job_applications_job_applicant'
    ) AND NOT EXISTS (
        SELECT job_id, applicant_id
        FROM job_applications
        GROUP BY job_id, applicant_id
        HAVING COUNT(*) > 1
    ) THEN
        ALTER TABLE job_applications
            ADD CONSTRAINT uk_job_applications_job_applicant
            UNIQUE (job_id, applicant_id);
    END IF;
END $$;

-- 6. Composite Indexes on notifications, audit_logs, recruiter_applications, and job_change_logs
CREATE INDEX IF NOT EXISTS idx_notifications_user_unread_created_at
    ON notifications (user_id, is_read, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_audit_logs_filter_created_at
    ON audit_logs (action, target_type, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_recruiter_applications_status_created_at
    ON recruiter_applications (status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_job_change_logs_job_created_at
    ON job_change_logs (job_id, created_at DESC);

-- 7. GIN Index on users.cv_list (when stored as JSONB) for fast JSONB containment queries
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = current_schema()
          AND table_name = 'users'
          AND column_name = 'cv_list'
          AND udt_name = 'jsonb'
    ) THEN
        EXECUTE 'CREATE INDEX IF NOT EXISTS idx_users_cv_list_gin ON users USING GIN (cv_list)';
    END IF;
END $$;

ALTER TABLE jobs
ADD COLUMN IF NOT EXISTS favorite_count BIGINT NOT NULL DEFAULT 0;

CREATE TABLE IF NOT EXISTS job_favorites (
    id BIGSERIAL PRIMARY KEY,
    job_id BIGINT NOT NULL REFERENCES jobs(id) ON DELETE CASCADE,
    candidate_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_job_favorites_job_candidate UNIQUE (job_id, candidate_id)
);

CREATE INDEX IF NOT EXISTS idx_job_favorites_candidate_created_at
ON job_favorites(candidate_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_job_favorites_job_id
ON job_favorites(job_id);

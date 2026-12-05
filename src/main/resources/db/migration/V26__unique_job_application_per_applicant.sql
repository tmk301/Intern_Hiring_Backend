-- Keep the earliest application per (job, applicant), then forbid duplicates from concurrent applies.
DELETE FROM job_applications a
USING job_applications b
WHERE a.job_id = b.job_id
  AND a.applicant_id = b.applicant_id
  AND a.id > b.id;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'uq_job_applications_job_applicant'
    ) THEN
        ALTER TABLE job_applications
            ADD CONSTRAINT uq_job_applications_job_applicant UNIQUE (job_id, applicant_id);
    END IF;
END $$;

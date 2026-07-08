DO $$
DECLARE
    constraint_record RECORD;
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_name = 'notifications'
          AND column_name = 'job_id'
    ) THEN
        FOR constraint_record IN
            SELECT c.conname
            FROM pg_constraint c
            JOIN pg_class t ON t.oid = c.conrelid
            JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum = ANY(c.conkey)
            WHERE t.relname = 'notifications'
              AND a.attname = 'job_id'
              AND c.contype = 'f'
        LOOP
            EXECUTE format('ALTER TABLE notifications DROP CONSTRAINT %I', constraint_record.conname);
        END LOOP;

        ALTER TABLE notifications
            ADD CONSTRAINT fk_notifications_job
            FOREIGN KEY (job_id) REFERENCES jobs (id)
            ON DELETE SET NULL;
    END IF;
END $$;

DO $$
DECLARE
    constraint_record RECORD;
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_name = 'notifications'
          AND column_name = 'job_application_id'
    ) THEN
        FOR constraint_record IN
            SELECT c.conname
            FROM pg_constraint c
            JOIN pg_class t ON t.oid = c.conrelid
            JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum = ANY(c.conkey)
            WHERE t.relname = 'notifications'
              AND a.attname = 'job_application_id'
              AND c.contype = 'f'
        LOOP
            EXECUTE format('ALTER TABLE notifications DROP CONSTRAINT %I', constraint_record.conname);
        END LOOP;

        ALTER TABLE notifications
            ADD CONSTRAINT fk_notifications_job_application
            FOREIGN KEY (job_application_id) REFERENCES job_applications (id)
            ON DELETE SET NULL;
    END IF;
END $$;

DO $$
DECLARE
    constraint_record RECORD;
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_name = 'job_applications'
          AND column_name = 'job_id'
    ) THEN
        FOR constraint_record IN
            SELECT c.conname
            FROM pg_constraint c
            JOIN pg_class t ON t.oid = c.conrelid
            JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum = ANY(c.conkey)
            WHERE t.relname = 'job_applications'
              AND a.attname = 'job_id'
              AND c.contype = 'f'
        LOOP
            EXECUTE format('ALTER TABLE job_applications DROP CONSTRAINT %I', constraint_record.conname);
        END LOOP;

        ALTER TABLE job_applications
            ADD CONSTRAINT fk_job_applications_job
            FOREIGN KEY (job_id) REFERENCES jobs (id)
            ON DELETE CASCADE;
    END IF;
END $$;

DO $$
DECLARE
    constraint_record RECORD;
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_name = 'job_change_logs'
          AND column_name = 'job_id'
    ) THEN
        FOR constraint_record IN
            SELECT c.conname
            FROM pg_constraint c
            JOIN pg_class t ON t.oid = c.conrelid
            JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum = ANY(c.conkey)
            WHERE t.relname = 'job_change_logs'
              AND a.attname = 'job_id'
              AND c.contype = 'f'
        LOOP
            EXECUTE format('ALTER TABLE job_change_logs DROP CONSTRAINT %I', constraint_record.conname);
        END LOOP;

        ALTER TABLE job_change_logs
            ADD CONSTRAINT fk_job_change_logs_job
            FOREIGN KEY (job_id) REFERENCES jobs (id)
            ON DELETE CASCADE;
    END IF;
END $$;

DO $$
DECLARE
    constraint_record RECORD;
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_name = 'job_favorites'
          AND column_name = 'job_id'
    ) THEN
        FOR constraint_record IN
            SELECT c.conname
            FROM pg_constraint c
            JOIN pg_class t ON t.oid = c.conrelid
            JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum = ANY(c.conkey)
            WHERE t.relname = 'job_favorites'
              AND a.attname = 'job_id'
              AND c.contype = 'f'
        LOOP
            EXECUTE format('ALTER TABLE job_favorites DROP CONSTRAINT %I', constraint_record.conname);
        END LOOP;

        ALTER TABLE job_favorites
            ADD CONSTRAINT fk_job_favorites_job
            FOREIGN KEY (job_id) REFERENCES jobs (id)
            ON DELETE CASCADE;
    END IF;
END $$;

DO $$
DECLARE
    status_data_type TEXT;
    constraint_record RECORD;
BEGIN
    SELECT data_type
    INTO status_data_type
    FROM information_schema.columns
    WHERE table_schema = current_schema()
      AND table_name = 'job_applications'
      AND column_name = 'status';

    IF status_data_type IS NULL THEN
        RETURN;
    END IF;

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

    ALTER TABLE job_applications
    ALTER COLUMN status DROP DEFAULT;

    ALTER TABLE job_applications
    ALTER COLUMN status TYPE VARCHAR(20)
    USING CASE UPPER(status::TEXT)
        WHEN '0' THEN 'PENDING'
        WHEN '1' THEN 'ACCEPTED'
        WHEN '2' THEN 'REJECTED'
        WHEN 'PENDING' THEN 'PENDING'
        WHEN 'ACCEPTED' THEN 'ACCEPTED'
        WHEN 'REJECTED' THEN 'REJECTED'
        ELSE 'PENDING'
    END;

    UPDATE job_applications
    SET status = 'PENDING'
    WHERE status IS NULL
       OR status NOT IN ('PENDING', 'ACCEPTED', 'REJECTED');

    ALTER TABLE job_applications
    ALTER COLUMN status SET DEFAULT 'PENDING';

    ALTER TABLE job_applications
    ALTER COLUMN status SET NOT NULL;

    ALTER TABLE job_applications
    ADD CONSTRAINT chk_job_applications_status
    CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED'));
END $$;

-- Store the exact anonymized code/document excerpt shown to the candidate for each Viva turn
-- so questions test open-book reasoning rather than rote memorization.

ALTER TABLE work_viva_turns
    ADD COLUMN IF NOT EXISTS reference_path VARCHAR(255),
    ADD COLUMN IF NOT EXISTS reference_excerpt TEXT;

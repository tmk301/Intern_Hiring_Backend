-- Tracks moderator-imposed hiding separately so recruiters cannot unhide moderated jobs.
ALTER TABLE jobs ADD COLUMN IF NOT EXISTS hidden_by_moderator BOOLEAN NOT NULL DEFAULT FALSE;

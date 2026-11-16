-- Apply before deploying the reading image mapping when automatic schema updates are disabled.
-- This repository does not currently configure a migration runner.
ALTER TABLE reading_question_groups ADD COLUMN IF NOT EXISTS image_url TEXT;

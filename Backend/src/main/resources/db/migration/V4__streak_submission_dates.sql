ALTER TABLE submissions ADD COLUMN streak_received_at timestamptz;
ALTER TABLE submissions ALTER COLUMN streak_received_at SET DEFAULT clock_timestamp();

CREATE INDEX submissions_streak_user_idx ON submissions (user_id)
    INCLUDE (created_at, streak_received_at)
    WHERE skill_type IN ('reading', 'listening', 'writing');

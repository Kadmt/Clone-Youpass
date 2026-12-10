CREATE INDEX submissions_history_user_idx ON submissions
    (user_id, coalesce(created_at,'-infinity'::timestamp) DESC, id DESC);
CREATE INDEX submissions_history_skill_idx ON submissions
    (user_id, skill_type, coalesce(created_at,'-infinity'::timestamp) DESC, id DESC);

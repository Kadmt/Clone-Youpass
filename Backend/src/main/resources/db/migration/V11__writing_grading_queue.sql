CREATE TABLE writing_submit_requests (
    user_id bigint NOT NULL REFERENCES users(id),
    request_id uuid NOT NULL,
    submission_id bigint NOT NULL UNIQUE REFERENCES submissions(id),
    PRIMARY KEY (user_id,request_id)
);
CREATE TABLE writing_grading_jobs (
    submission_id bigint PRIMARY KEY REFERENCES submissions(id),
    available_at timestamptz NOT NULL DEFAULT now(),
    claim_token uuid
);
CREATE INDEX writing_jobs_available_idx ON writing_grading_jobs(available_at,submission_id);
CREATE TABLE writing_retry_requests (
    submission_id bigint NOT NULL REFERENCES submissions(id),
    request_id uuid NOT NULL,
    PRIMARY KEY (submission_id,request_id)
);
INSERT INTO writing_grading_jobs(submission_id)
SELECT id FROM submissions WHERE skill_type='writing' AND status='PROCESSING';

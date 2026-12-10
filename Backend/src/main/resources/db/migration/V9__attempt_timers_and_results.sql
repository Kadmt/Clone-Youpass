ALTER TABLE exam_group_versions ADD COLUMN mock_time_limit_seconds integer CHECK (mock_time_limit_seconds > 0);
ALTER TABLE exam_attempts
    ADD COLUMN attempt_mode text NOT NULL DEFAULT 'PRACTICE' CHECK (attempt_mode IN ('PRACTICE','MOCK_EXAM')),
    ADD COLUMN time_limit_seconds integer CHECK (time_limit_seconds > 0),
    ADD COLUMN deadline_at timestamptz,
    ADD CHECK ((time_limit_seconds IS NULL) = (deadline_at IS NULL)),
    ADD CHECK (attempt_mode <> 'MOCK_EXAM' OR (scope='FULL' AND deadline_at IS NOT NULL));
CREATE INDEX exam_attempts_due_idx ON exam_attempts(deadline_at,id) WHERE status='IN_PROGRESS' AND deadline_at IS NOT NULL;
ALTER TABLE submissions ADD COLUMN reference_band numeric(2,1), ADD COLUMN question_results jsonb,
    ADD COLUMN attempt_submitted_at timestamptz;

CREATE TABLE exam_reference_bands (
    skill text NOT NULL CHECK (skill IN ('reading','listening')),
    minimum_correct integer NOT NULL CHECK (minimum_correct BETWEEN 0 AND 40),
    band numeric(2,1) NOT NULL CHECK (band BETWEEN 0 AND 9),
    PRIMARY KEY (skill,minimum_correct)
);
INSERT INTO exam_reference_bands(skill,minimum_correct,band)
SELECT skill,minimum_correct,band FROM (VALUES ('reading'),('listening')) skills(skill)
CROSS JOIN (VALUES (0,0.0),(1,1.0),(2,2.0),(3,2.5),(5,3.0),(7,3.5),(10,4.0),
                   (13,4.5),(16,5.0),(20,5.5),(23,6.0),(27,6.5),(30,7.0),
                   (33,7.5),(35,8.0),(37,8.5),(39,9.0)) bounds(minimum_correct,band);

-- Use the stored raw score for old full tests with 40 questions in the actual attempt snapshot.
UPDATE submissions s SET reference_band=(
    SELECT b.band FROM exam_reference_bands b WHERE b.skill=a.skill AND b.minimum_correct<=s.score
    ORDER BY b.minimum_correct DESC LIMIT 1
)
FROM exam_attempts a WHERE a.id=s.attempt_id AND a.scope='FULL' AND s.score BETWEEN 0 AND 40
AND 40=(SELECT sum(jsonb_array_length(g->'questions')) FROM exam_attempt_items m
        JOIN exam_item_versions v ON v.id=m.item_version_id
        CROSS JOIN LATERAL jsonb_array_elements(v.content->'questionGroups') g WHERE m.attempt_id=a.id);

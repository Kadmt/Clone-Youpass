ALTER TABLE exam_group_versions DROP CONSTRAINT exam_group_versions_status_check;
ALTER TABLE exam_group_versions ADD CHECK (status IN ('DRAFT','PUBLISHED','SUPERSEDED','WITHDRAWN'));
ALTER TABLE exam_item_versions ADD COLUMN status text NOT NULL DEFAULT 'DRAFT'
    CHECK (status IN ('DRAFT','PUBLISHED','SUPERSEDED','WITHDRAWN'));
UPDATE exam_item_versions v SET status='PUBLISHED'
WHERE v.revision=(SELECT max(i.revision) FROM exam_item_versions i WHERE i.skill=v.skill AND i.resource_id=v.resource_id)
AND ((v.skill='reading' AND EXISTS (SELECT FROM reading_passages p WHERE p.id=v.resource_id AND p.editor_status='PUBLISHED'))
 OR (v.skill='listening' AND EXISTS (SELECT FROM listening_tracks t WHERE t.id=v.resource_id AND t.editor_status='PUBLISHED')));
CREATE UNIQUE INDEX exam_item_one_published_idx ON exam_item_versions(skill,resource_id) WHERE status='PUBLISHED';
CREATE UNIQUE INDEX exam_group_one_published_idx ON exam_group_versions(group_id) WHERE status='PUBLISHED';

CREATE TABLE exam_attempts (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id bigint NOT NULL REFERENCES users(id),
    skill text NOT NULL CHECK (skill IN ('reading','listening')),
    scope text NOT NULL CHECK (scope IN ('SINGLE','FULL')),
    group_id bigint REFERENCES test_groups(id),
    group_version_id bigint REFERENCES exam_group_versions(id),
    resource_id bigint NOT NULL,
    title text,
    status text NOT NULL DEFAULT 'IN_PROGRESS' CHECK (status IN ('IN_PROGRESS','SUBMITTED','CANCELLED_BY_CORRECTION')),
    started_at timestamptz NOT NULL DEFAULT now(),
    draft_revision bigint NOT NULL DEFAULT 0,
    answers jsonb NOT NULL DEFAULT '{}'::jsonb,
    CHECK ((scope='FULL') = (group_version_id IS NOT NULL))
);
CREATE TABLE exam_attempt_items (
    attempt_id bigint NOT NULL REFERENCES exam_attempts(id),
    item_version_id bigint NOT NULL REFERENCES exam_item_versions(id),
    position integer NOT NULL,
    PRIMARY KEY (attempt_id,position),
    UNIQUE (attempt_id,item_version_id)
);
CREATE INDEX exam_attempt_items_version_idx ON exam_attempt_items(item_version_id,attempt_id);
CREATE INDEX exam_attempts_group_version_idx ON exam_attempts(group_version_id) WHERE status='IN_PROGRESS';
CREATE TABLE exam_attempt_notifications (
    attempt_id bigint PRIMARY KEY REFERENCES exam_attempts(id),
    reason text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
ALTER TABLE submissions ADD COLUMN IF NOT EXISTS attempt_id bigint;
ALTER TABLE submissions ADD CONSTRAINT submissions_attempt_unique UNIQUE (attempt_id);
ALTER TABLE submissions ADD CONSTRAINT submissions_attempt_fk FOREIGN KEY (attempt_id) REFERENCES exam_attempts(id);

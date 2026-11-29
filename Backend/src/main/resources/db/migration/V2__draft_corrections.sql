ALTER TABLE reading_passages ADD COLUMN editor_status text NOT NULL DEFAULT 'PUBLISHED'
    CHECK (editor_status IN ('PUBLISHED','DRAFT','RETIRED'));
ALTER TABLE reading_passages ALTER COLUMN editor_status SET DEFAULT 'DRAFT';
ALTER TABLE listening_tracks ADD COLUMN editor_status text NOT NULL DEFAULT 'PUBLISHED'
    CHECK (editor_status IN ('PUBLISHED','DRAFT','RETIRED'));
ALTER TABLE listening_tracks ALTER COLUMN editor_status SET DEFAULT 'DRAFT';
CREATE TABLE exam_corrections (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    skill text NOT NULL,
    scope text NOT NULL,
    resource_id bigint NOT NULL,
    revision bigint NOT NULL,
    corrected_by text NOT NULL,
    reason text NOT NULL,
    corrected_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (skill,scope,resource_id,revision)
);

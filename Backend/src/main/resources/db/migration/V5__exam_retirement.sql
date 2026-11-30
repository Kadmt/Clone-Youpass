ALTER TABLE exam_group_versions DROP CONSTRAINT exam_group_versions_status_check;
ALTER TABLE exam_group_versions ADD CHECK (status IN ('DRAFT','PUBLISHED','SUPERSEDED','WITHDRAWN','RETIRED'));
ALTER TABLE exam_item_versions DROP CONSTRAINT exam_item_versions_status_check;
ALTER TABLE exam_item_versions ADD CHECK (status IN ('DRAFT','PUBLISHED','SUPERSEDED','WITHDRAWN','RETIRED'));

ALTER TABLE exam_corrections ADD COLUMN action text NOT NULL DEFAULT 'CORRECTION'
    CHECK (action IN ('CORRECTION','RETIRE'));

ALTER TABLE writing_prompts ADD COLUMN retired_at timestamptz,
    ADD COLUMN retired_by text,
    ADD COLUMN retirement_reason text;

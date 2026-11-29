ALTER TABLE reading_passages ALTER COLUMN test_group_id DROP NOT NULL;

ALTER TABLE reading_answers ADD COLUMN IF NOT EXISTS transcript_reference text;

CREATE TABLE exam_item_versions (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    skill text NOT NULL CHECK (skill IN ('reading','listening')),
    resource_id bigint NOT NULL,
    revision bigint NOT NULL CHECK (revision > 0),
    exam_group_id bigint REFERENCES test_groups(id),
    content jsonb NOT NULL,
    UNIQUE (skill, resource_id, revision)
);
CREATE INDEX exam_item_group_idx ON exam_item_versions (exam_group_id, resource_id, revision DESC);

CREATE TABLE exam_group_versions (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    group_id bigint NOT NULL REFERENCES test_groups(id),
    revision bigint NOT NULL CHECK (revision > 0),
    title text,
    status text NOT NULL CHECK (status IN ('DRAFT','PUBLISHED')),
    UNIQUE (group_id, revision)
);
CREATE TABLE exam_group_version_items (
    version_id bigint REFERENCES exam_group_versions(id),
    position integer NOT NULL,
    item_version_id bigint NOT NULL REFERENCES exam_item_versions(id),
    PRIMARY KEY (version_id, position),
    UNIQUE (version_id, item_version_id)
);
-- Listening group and answer nodes are stored inside immutable JSON snapshots.
CREATE SEQUENCE listening_editor_node_id;

CREATE VIEW reading_editor_questions AS
SELECT q.id, q.passage_id, q.question_group_id, q.order_index,
       jsonb_build_object('id',q.id, 'questionNumber',q.order_index,
           'questionType',q.question_type, 'questionText',q.question_text, 'optionsJson',q.options_json,
           'answer',coalesce(a.answers->0, jsonb_build_object('id',null,'answerKey',q.correct_answer)),
           'alternativeAnswers',coalesce(a.answers - 0,'[]'::jsonb)) AS content
FROM reading_questions q
LEFT JOIN LATERAL (
    SELECT jsonb_agg(jsonb_build_object('id',id,'answerKey',answer_key,'normalizedAnswer',normalized_answer,
        'explanation',explanation,'quoteInPassage',quote_in_passage,'paragraphReference',paragraph_reference,'transcriptReference',transcript_reference)
        ORDER BY is_primary DESC NULLS LAST,id) AS answers
    FROM reading_answers WHERE question_id=q.id
) a ON true;

CREATE VIEW reading_editor_items AS
SELECT p.id, p.test_group_id, jsonb_build_object('id',p.id,'orderIndex',p.order_index,'title',p.title,
    'content',p.content,'questionGroups',coalesce((
        SELECT jsonb_agg(g.content ORDER BY g.order_index NULLS LAST,g.id NULLS LAST)
        FROM (
            SELECT rg.id, rg.order_index, jsonb_build_object('id',rg.id,'orderIndex',rg.order_index,
                'instruction',rg.instruction,'groupType',rg.group_type,'imageUrl',rg.image_url,'sharedContent',rg.shared_content,
                'questions',coalesce((SELECT jsonb_agg(q.content ORDER BY q.order_index NULLS LAST,q.id)
                    FROM reading_editor_questions q WHERE q.question_group_id=rg.id AND q.passage_id=p.id),'[]'::jsonb)) AS content
            FROM reading_question_groups rg WHERE rg.passage_id=p.id
            UNION ALL
            SELECT null::bigint,null::integer,jsonb_build_object('id',null,'groupType',null,'questions',
                jsonb_agg(q.content ORDER BY q.order_index NULLS LAST,q.id))
            FROM reading_editor_questions q WHERE q.passage_id=p.id AND NOT EXISTS (
                SELECT 1 FROM reading_question_groups rg WHERE rg.id=q.question_group_id AND rg.passage_id=p.id)
            HAVING count(*)>0
        ) g
    ),'[]'::jsonb)) AS content
FROM reading_passages p;

INSERT INTO exam_item_versions(skill,resource_id,revision,exam_group_id,content)
SELECT 'reading',id,1,test_group_id,content FROM reading_editor_items;

-- Legacy Listening rows have neither a recorded group nor an exam question number.
INSERT INTO exam_item_versions(skill,resource_id,revision,exam_group_id,content)
SELECT 'listening',t.id,1,t.test_group_id,jsonb_build_object('id',t.id,'orderIndex',t.order_index,
    'title',t.title,'audioUrl',t.audio_url,'transcript',t.transcript,'questionGroups',
    CASE WHEN count(q.id)=0 THEN '[]'::jsonb ELSE jsonb_build_array(jsonb_build_object('id',null,
        'groupType',null,'questions',jsonb_agg(jsonb_build_object('id',q.id,'questionNumber',null,
        'questionType',q.question_type,'questionText',q.question_text,'optionsJson',q.options_json,
        'answer',jsonb_build_object('id',null,'answerKey',q.correct_answer,'explanation',null,'quoteInTranscript',null))
        ORDER BY q.id))) END)
FROM listening_tracks t LEFT JOIN listening_questions q ON q.track_id=t.id GROUP BY t.id;

CREATE VIEW current_published_exam_groups AS
SELECT group_id FROM (
    SELECT DISTINCT ON (group_id) group_id,status FROM exam_group_versions ORDER BY group_id,revision DESC
) current_versions WHERE status='PUBLISHED';

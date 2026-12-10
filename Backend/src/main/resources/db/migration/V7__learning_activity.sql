CREATE TABLE reading_vocabulary_lookups (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    version_id bigint NOT NULL REFERENCES exam_item_versions,
    field_path text NOT NULL,
    word_offset integer NOT NULL,
    sentence text NOT NULL,
    word text NOT NULL,
    word_start integer NOT NULL,
    word_meaning text NOT NULL,
    phrase text,
    phrase_start integer,
    phrase_meaning text,
    UNIQUE (version_id, field_path, word_offset)
);

CREATE TABLE vocabulary_cards (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id bigint NOT NULL REFERENCES users,
    lookup_id bigint REFERENCES reading_vocabulary_lookups,
    kind text NOT NULL CHECK (kind IN ('WORD','PHRASE')),
    term text NOT NULL,
    meaning text,
    sentence text,
    highlight_start integer,
    source_title text,
    UNIQUE (user_id,lookup_id,kind)
);
INSERT INTO vocabulary_cards(user_id,kind,term,meaning,sentence,highlight_start,source_title)
SELECT e.user_id,'WORD',e.word,e.meaning,e.context_sentence,
       NULL,p.title
FROM vocabulary_entries e LEFT JOIN reading_passages p ON p.id=e.source_passage_id
WHERE length(trim(e.word))>0;
CREATE INDEX vocabulary_cards_user_idx ON vocabulary_cards(user_id,id);

CREATE TABLE vocabulary_review_sessions (
    id uuid PRIMARY KEY,
    user_id bigint NOT NULL REFERENCES users,
    card_ids bigint[] NOT NULL CHECK (cardinality(card_ids)>0),
    saved_ids bigint[],
    completed_at timestamptz
);
CREATE INDEX vocabulary_reviews_completed_idx ON vocabulary_review_sessions(user_id,completed_at)
    WHERE completed_at IS NOT NULL;

CREATE VIEW admin_catalog_resources AS
WITH latest_items AS (
    SELECT DISTINCT ON (skill,resource_id) skill,resource_id,revision,content
    FROM exam_item_versions ORDER BY skill,resource_id,revision DESC
), latest_groups AS (
    SELECT DISTINCT ON (group_id) * FROM exam_group_versions ORDER BY group_id,revision DESC
), parts AS (
    SELECT 'reading' AS skill,id,test_group_id,editor_status,order_index FROM reading_passages
    UNION ALL
    SELECT 'listening',id,test_group_id,editor_status,order_index FROM listening_tracks
)
SELECT lower(g.skill_type) AS skill,'GROUP' AS scope,g.id AS resource_id,NULL::bigint AS parent_id,
       v.title,v.status,v.revision,0 AS position
FROM latest_groups v JOIN test_groups g ON g.id=v.group_id
UNION ALL
SELECT p.skill,'SINGLE',p.id,p.test_group_id,v.content->>'title',p.editor_status,v.revision,
       coalesce(m.position,p.order_index)
FROM parts p JOIN latest_items v ON v.skill=p.skill AND v.resource_id=p.id
LEFT JOIN latest_groups g ON g.group_id=p.test_group_id
LEFT JOIN (SELECT i.version_id,i.position,e.resource_id,e.skill FROM exam_group_version_items i
           JOIN exam_item_versions e ON e.id=i.item_version_id) m
       ON m.version_id=g.id AND m.resource_id=p.id AND m.skill=p.skill;

CREATE VIEW learning_events AS
SELECT s.user_id,'SUBMISSION' AS event_type,s.id::text AS event_id,s.skill_type AS skill,
       coalesce(a.title,p.title,t.title,w.title) AS title,NULL::integer AS card_count,
       s.streak_received_at AS received_at,s.created_at AS legacy_created_at
FROM submissions s LEFT JOIN exam_attempts a ON a.id=s.attempt_id
LEFT JOIN reading_passages p ON s.skill_type='reading' AND p.id=s.reference_id
LEFT JOIN listening_tracks t ON s.skill_type='listening' AND t.id=s.reference_id
LEFT JOIN writing_prompts w ON s.skill_type='writing' AND w.id=s.reference_id
WHERE s.skill_type IN ('reading','listening','writing')
UNION ALL
SELECT user_id,'VOCABULARY_REVIEW',id::text,NULL,NULL,cardinality(card_ids),completed_at,NULL
FROM vocabulary_review_sessions WHERE completed_at IS NOT NULL;

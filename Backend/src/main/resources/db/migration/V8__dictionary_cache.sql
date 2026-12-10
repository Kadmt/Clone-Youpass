CREATE TABLE vocabulary_dictionary_cache (
    term text PRIMARY KEY,
    payload jsonb NOT NULL,
    expires_at timestamptz NOT NULL
);

ALTER TABLE reading_vocabulary_lookups ADD COLUMN word_part_of_speech text;

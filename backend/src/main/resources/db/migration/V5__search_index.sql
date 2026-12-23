CREATE EXTENSION IF NOT EXISTS vector;

-- A few transcript lines that are searched together. The text itself stays in transcript_segments.
-- There is no index on the vectors: a search only compares the chunks of the user's own meetings, which is exact and
-- fast enough. An approximate index would skip results when most rows belong to other users.
CREATE TABLE transcript_chunks (
    id              uuid PRIMARY KEY,
    version_id      uuid         NOT NULL REFERENCES transcript_versions (id) ON DELETE CASCADE,
    position        int          NOT NULL,
    first_line      int          NOT NULL,
    last_line       int          NOT NULL,
    embedding_model varchar(100) NOT NULL, -- vectors of different models cannot be compared
    embedding       vector(1024) NOT NULL,
    words           tsvector     NOT NULL,
    created_at      timestamptz  NOT NULL,
    UNIQUE (version_id, position)
);

-- Prepare the transcripts that already exist.
INSERT INTO processing_jobs (id, meeting_id, type, status, next_run_at, created_at, updated_at)
SELECT gen_random_uuid(), meeting_id, 'SEARCH_INDEX', 'QUEUED', now(), now(), now()
FROM (SELECT DISTINCT meeting_id FROM transcript_versions) t;

-- An archived meeting is hidden from the list and from questions about all meetings. Nothing is deleted.
ALTER TABLE meetings ADD COLUMN archived_at timestamptz;

-- RESTORE: a user made an earlier version the current one again. That creates a new version, too.
ALTER TABLE transcript_versions DROP CONSTRAINT transcript_versions_origin_check;
ALTER TABLE transcript_versions ADD CONSTRAINT transcript_versions_origin_check
    CHECK (origin IN ('IMPORT', 'SPEECH', 'EDIT', 'RESTORE'));
ALTER TABLE transcript_versions ADD COLUMN restored_version int;

-- Shows whether a vector can be used again. Empty for vectors from before this change.
ALTER TABLE transcript_chunks ADD COLUMN text_hash char(64);

-- Answers of the language model for the parts of the current transcript. A part that did not change is not sent again.
CREATE TABLE meeting_notes_cache (
    meeting_id   uuid         NOT NULL REFERENCES meetings (id) ON DELETE CASCADE,
    request_hash char(64)     NOT NULL,
    answer       text         NOT NULL,
    model        varchar(100) NOT NULL,
    created_at   timestamptz  NOT NULL,
    PRIMARY KEY (meeting_id, request_hash)
);

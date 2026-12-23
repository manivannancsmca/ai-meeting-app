CREATE TABLE meetings (
    id           uuid PRIMARY KEY,
    workspace_id uuid         NOT NULL REFERENCES workspaces (id),
    owner_id     uuid         NOT NULL REFERENCES users (id),
    title        varchar(200) NOT NULL,
    description  varchar(2000),
    meeting_date date         NOT NULL,
    created_at   timestamptz  NOT NULL,
    updated_at   timestamptz  NOT NULL
);
CREATE INDEX idx_meetings_owner_date ON meetings (owner_id, meeting_date DESC);
CREATE INDEX idx_meetings_workspace ON meetings (workspace_id);

-- A participant may be a person without an account. Only a linked account can receive access.
CREATE TABLE meeting_participants (
    id           uuid PRIMARY KEY,
    meeting_id   uuid         NOT NULL REFERENCES meetings (id) ON DELETE CASCADE,
    user_id      uuid REFERENCES users (id) ON DELETE CASCADE,
    display_name varchar(100) NOT NULL,
    access       varchar(10)  NOT NULL CHECK (access IN ('NONE', 'VIEWER', 'EDITOR')),
    created_at   timestamptz  NOT NULL,
    CHECK (access = 'NONE' OR user_id IS NOT NULL),
    UNIQUE (meeting_id, user_id)
);
CREATE INDEX idx_participants_user ON meeting_participants (user_id);

CREATE TABLE meeting_files (
    id            uuid PRIMARY KEY,
    meeting_id    uuid         NOT NULL REFERENCES meetings (id) ON DELETE CASCADE,
    uploaded_by   uuid         NOT NULL REFERENCES users (id),
    file_type     varchar(10)  NOT NULL,
    original_name varchar(255) NOT NULL,
    size_bytes    bigint       NOT NULL,
    sha256        char(64)     NOT NULL,
    storage_key   varchar(100) NOT NULL,
    created_at    timestamptz  NOT NULL,
    UNIQUE (meeting_id, sha256)
);

CREATE TABLE processing_jobs (
    id            uuid PRIMARY KEY,
    meeting_id    uuid        NOT NULL REFERENCES meetings (id) ON DELETE CASCADE,
    file_id       uuid REFERENCES meeting_files (id) ON DELETE CASCADE,
    type          varchar(30) NOT NULL,
    status        varchar(10) NOT NULL CHECK (status IN ('QUEUED', 'RUNNING', 'COMPLETED', 'FAILED')),
    attempts      int         NOT NULL DEFAULT 0,
    next_run_at   timestamptz NOT NULL,
    claim_id      uuid,
    claimed_at    timestamptz,
    error_message varchar(500),
    created_at    timestamptz NOT NULL,
    updated_at    timestamptz NOT NULL
);
CREATE INDEX idx_jobs_open ON processing_jobs (next_run_at) WHERE status IN ('QUEUED', 'RUNNING');
CREATE INDEX idx_jobs_meeting ON processing_jobs (meeting_id, created_at DESC);
CREATE INDEX idx_jobs_file ON processing_jobs (file_id);

-- The highest version_number is the current transcript.
CREATE TABLE transcript_versions (
    id             uuid PRIMARY KEY,
    meeting_id     uuid        NOT NULL REFERENCES meetings (id) ON DELETE CASCADE,
    source_file_id uuid REFERENCES meeting_files (id) ON DELETE SET NULL,
    version_number int         NOT NULL,
    created_at     timestamptz NOT NULL,
    UNIQUE (meeting_id, version_number)
);

CREATE TABLE meeting_speakers (
    id         uuid PRIMARY KEY,
    meeting_id uuid         NOT NULL REFERENCES meetings (id) ON DELETE CASCADE,
    label      varchar(100) NOT NULL,
    created_at timestamptz  NOT NULL,
    UNIQUE (meeting_id, label)
);

-- Times are milliseconds from the start of the recording. They are empty when the source has none.
CREATE TABLE transcript_segments (
    id         uuid PRIMARY KEY,
    version_id uuid        NOT NULL REFERENCES transcript_versions (id) ON DELETE CASCADE,
    speaker_id uuid REFERENCES meeting_speakers (id),
    position   int         NOT NULL,
    start_ms   bigint CHECK (start_ms >= 0),
    end_ms     bigint,
    text       text        NOT NULL,
    created_at timestamptz NOT NULL,
    UNIQUE (version_id, position)
);
CREATE INDEX idx_segments_speaker ON transcript_segments (speaker_id);

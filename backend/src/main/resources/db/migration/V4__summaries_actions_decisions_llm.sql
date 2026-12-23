-- Every generation adds a version. The highest version_number is the current summary.
CREATE TABLE meeting_summaries (
    id                    uuid PRIMARY KEY,
    meeting_id            uuid         NOT NULL REFERENCES meetings (id) ON DELETE CASCADE,
    transcript_version_id uuid         NOT NULL REFERENCES transcript_versions (id) ON DELETE CASCADE,
    version_number        int          NOT NULL,
    objective             text,
    overview              text         NOT NULL,
    llm_model             varchar(100) NOT NULL,
    created_at            timestamptz  NOT NULL,
    UNIQUE (meeting_id, version_number)
);
CREATE INDEX idx_summaries_transcript ON meeting_summaries (transcript_version_id);

-- segment_id is the transcript line that proves the point.
CREATE TABLE summary_points (
    id         uuid PRIMARY KEY,
    summary_id uuid        NOT NULL REFERENCES meeting_summaries (id) ON DELETE CASCADE,
    segment_id uuid        NOT NULL REFERENCES transcript_segments (id),
    kind       varchar(20) NOT NULL CHECK (kind IN ('TOPIC', 'POINT', 'QUESTION', 'RISK', 'NEXT_STEP')),
    position   int         NOT NULL,
    text       text        NOT NULL,
    created_at timestamptz NOT NULL,
    UNIQUE (summary_id, position)
);
CREATE INDEX idx_summary_points_segment ON summary_points (segment_id);

-- original_title is what the AI wrote. It is empty for items created by a person. An AI item always has a segment.
-- edited and removed items are kept when the notes are generated again.
CREATE TABLE meeting_action_items (
    id                 uuid PRIMARY KEY,
    meeting_id         uuid         NOT NULL REFERENCES meetings (id) ON DELETE CASCADE,
    segment_id         uuid REFERENCES transcript_segments (id),
    title              varchar(300) NOT NULL,
    original_title     varchar(300),
    description        text,
    assignee           varchar(100),
    participant_id     uuid REFERENCES meeting_participants (id) ON DELETE SET NULL,
    needs_confirmation boolean      NOT NULL,
    due_date           date,
    due_text           varchar(200),
    priority           varchar(10)  NOT NULL CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH')),
    status             varchar(20)  NOT NULL CHECK (status IN ('PENDING', 'IN_PROGRESS', 'COMPLETED', 'BLOCKED', 'CANCELLED')),
    edited             boolean      NOT NULL,
    removed            boolean      NOT NULL,
    created_at         timestamptz  NOT NULL,
    updated_at         timestamptz  NOT NULL,
    CHECK (original_title IS NULL OR segment_id IS NOT NULL)
);
CREATE INDEX idx_action_items_meeting ON meeting_action_items (meeting_id);
CREATE INDEX idx_action_items_segment ON meeting_action_items (segment_id);
CREATE INDEX idx_action_items_participant ON meeting_action_items (participant_id);

CREATE TABLE meeting_action_item_history (
    id             uuid PRIMARY KEY,
    action_item_id uuid        NOT NULL REFERENCES meeting_action_items (id) ON DELETE CASCADE,
    changed_by     uuid REFERENCES users (id) ON DELETE SET NULL,
    field          varchar(30) NOT NULL,
    old_value      text,
    new_value      text,
    created_at     timestamptz NOT NULL
);
CREATE INDEX idx_action_item_history ON meeting_action_item_history (action_item_id, created_at);

CREATE TABLE meeting_decisions (
    id             uuid PRIMARY KEY,
    meeting_id     uuid         NOT NULL REFERENCES meetings (id) ON DELETE CASCADE,
    segment_id     uuid REFERENCES transcript_segments (id),
    title          varchar(300) NOT NULL,
    original_title varchar(300),
    description    text,
    owner          varchar(100),
    category       varchar(20)  NOT NULL CHECK (category IN ('PRODUCT', 'TECHNICAL', 'BUDGET', 'PLANNING', 'PEOPLE', 'OTHER')),
    type           varchar(20)  NOT NULL CHECK (type IN ('CONFIRMED', 'PROPOSED', 'OPEN', 'REJECTED')),
    edited         boolean      NOT NULL,
    removed        boolean      NOT NULL,
    created_at     timestamptz  NOT NULL,
    updated_at     timestamptz  NOT NULL,
    CHECK (original_title IS NULL OR segment_id IS NOT NULL)
);
CREATE INDEX idx_decisions_meeting ON meeting_decisions (meeting_id);
CREATE INDEX idx_decisions_segment ON meeting_decisions (segment_id);

-- One row per call of a language model. Never contains prompts or answers.
CREATE TABLE llm_usage_logs (
    id            uuid PRIMARY KEY,
    meeting_id    uuid REFERENCES meetings (id) ON DELETE SET NULL,
    task          varchar(30)  NOT NULL,
    provider      varchar(20)  NOT NULL,
    model         varchar(100) NOT NULL,
    outcome       varchar(20)  NOT NULL CHECK (outcome IN ('OK', 'INVALID_ANSWER', 'ERROR')),
    input_tokens  int          NOT NULL,
    output_tokens int          NOT NULL,
    cost_usd      numeric(12, 6) NOT NULL,
    duration_ms   bigint       NOT NULL,
    created_at    timestamptz  NOT NULL
);
CREATE INDEX idx_llm_usage_time ON llm_usage_logs (created_at);
CREATE INDEX idx_llm_usage_meeting ON llm_usage_logs (meeting_id);

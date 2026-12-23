CREATE TABLE users (
    id            uuid PRIMARY KEY,
    email         varchar(254) NOT NULL UNIQUE CHECK (email = lower(email)),
    display_name  varchar(100) NOT NULL,
    password_hash varchar(100) NOT NULL,
    enabled       boolean      NOT NULL DEFAULT true,
    created_at    timestamptz  NOT NULL,
    updated_at    timestamptz  NOT NULL
);

CREATE TABLE roles (
    id   smallint PRIMARY KEY,
    name varchar(30) NOT NULL UNIQUE
);
INSERT INTO roles (id, name) VALUES (1, 'USER'), (2, 'ADMIN');

CREATE TABLE user_roles (
    user_id uuid     NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role_id smallint NOT NULL REFERENCES roles (id),
    PRIMARY KEY (user_id, role_id)
);

-- Only a hash is stored, so a database leak does not expose usable tokens.
CREATE TABLE refresh_tokens (
    id         uuid PRIMARY KEY,
    user_id    uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash char(64)    NOT NULL UNIQUE,
    expires_at timestamptz NOT NULL,
    revoked_at timestamptz,
    created_at timestamptz NOT NULL
);
CREATE INDEX idx_refresh_tokens_user ON refresh_tokens (user_id);

CREATE TABLE workspaces (
    id         uuid PRIMARY KEY,
    name       varchar(120) NOT NULL,
    created_at timestamptz  NOT NULL,
    updated_at timestamptz  NOT NULL
);

CREATE TABLE workspace_members (
    workspace_id uuid        NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    user_id      uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    PRIMARY KEY (workspace_id, user_id)
);
CREATE INDEX idx_workspace_members_user ON workspace_members (user_id);

-- No foreign key on user_id: audit history must survive user deletion.
CREATE TABLE audit_logs (
    id         uuid PRIMARY KEY,
    user_id    uuid,
    action     varchar(60) NOT NULL,
    target_id  uuid,
    created_at timestamptz NOT NULL
);
CREATE INDEX idx_audit_logs_user_time ON audit_logs (user_id, created_at DESC);

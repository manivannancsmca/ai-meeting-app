-- Counts sign-in attempts to slow down password guessing. It is in the database so that all backend copies share it.
-- The key is a hash, because it is made from an email address or a network address.
CREATE TABLE login_attempts (
    key_hash   char(64) PRIMARY KEY,
    attempts   integer     NOT NULL,
    expires_at timestamptz NOT NULL
);

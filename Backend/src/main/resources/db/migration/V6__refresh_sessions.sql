CREATE TABLE auth_refresh_sessions (
    id uuid PRIMARY KEY,
    user_id bigint NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    expires_at timestamptz NOT NULL,
    revoked_at timestamptz
);

CREATE INDEX auth_refresh_sessions_expires_idx ON auth_refresh_sessions(expires_at);

CREATE TABLE auth_refresh_tokens (
    token_hash bytea PRIMARY KEY,
    session_id uuid NOT NULL REFERENCES auth_refresh_sessions(id) ON DELETE CASCADE,
    used_at timestamptz
);

CREATE INDEX auth_refresh_tokens_session_idx ON auth_refresh_tokens(session_id);

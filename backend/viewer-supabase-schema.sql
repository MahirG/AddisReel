-- Apply after viewer-account-schema.sql. Stable Supabase UUID, never email-derived identity.
CREATE TABLE IF NOT EXISTS viewer_supabase_identities (
 supabase_user_id TEXT PRIMARY KEY NOT NULL CHECK(length(supabase_user_id)=36),
 viewer_id TEXT NOT NULL UNIQUE REFERENCES viewer_accounts(viewer_id),
 created_at INTEGER NOT NULL DEFAULT (unixepoch())
);

-- Per-device short sessions. A second device does not revoke the first.
CREATE TABLE IF NOT EXISTS viewer_supabase_sessions (
 session_hash TEXT PRIMARY KEY CHECK(length(session_hash)=64),
 viewer_id TEXT NOT NULL REFERENCES viewer_accounts(viewer_id),
 expires_at INTEGER NOT NULL,
 created_at INTEGER NOT NULL DEFAULT (unixepoch())
);
CREATE INDEX IF NOT EXISTS viewer_supabase_sessions_expiry ON viewer_supabase_sessions(expires_at);
CREATE INDEX IF NOT EXISTS viewer_supabase_sessions_viewer ON viewer_supabase_sessions(viewer_id);

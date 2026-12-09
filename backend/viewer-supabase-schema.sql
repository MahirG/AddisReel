-- Apply after viewer-account-schema.sql. Stable Supabase UUID, never email-derived identity.
CREATE TABLE IF NOT EXISTS viewer_supabase_identities (
 supabase_user_id TEXT PRIMARY KEY NOT NULL CHECK(length(supabase_user_id)=36),
 viewer_id TEXT NOT NULL UNIQUE REFERENCES viewer_accounts(viewer_id),
 created_at INTEGER NOT NULL DEFAULT (unixepoch())
);

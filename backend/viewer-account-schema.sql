-- Stable viewer ID remains the original installation hash; credentials are replaceable.
-- All credentials are independent random 256-bit values, stored as domain-separated hashes.
CREATE TABLE IF NOT EXISTS viewer_accounts (
 viewer_id TEXT PRIMARY KEY CHECK(length(viewer_id)=64),
 recovery_hash TEXT NOT NULL UNIQUE CHECK(length(recovery_hash)=64),
 session_hash TEXT NOT NULL UNIQUE CHECK(length(session_hash)=64),
 session_expires_at INTEGER NOT NULL,
 created_at INTEGER NOT NULL DEFAULT (unixepoch()),
 updated_at INTEGER NOT NULL DEFAULT (unixepoch())
);

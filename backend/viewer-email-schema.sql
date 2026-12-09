-- Additive only. Apply after viewer-account-schema.sql.
-- Email is an authentication identity, never an administrative role.
CREATE TABLE IF NOT EXISTS viewer_email_identities (
 email TEXT PRIMARY KEY CHECK(length(email) BETWEEN 3 AND 254),
 viewer_id TEXT NOT NULL UNIQUE REFERENCES viewer_accounts(viewer_id),
 verified_at INTEGER NOT NULL DEFAULT (unixepoch())
);
CREATE TABLE IF NOT EXISTS viewer_email_challenges (
 id TEXT PRIMARY KEY CHECK(length(id)=36),
 email TEXT NOT NULL CHECK(length(email) BETWEEN 3 AND 254),
 code_hash TEXT NOT NULL CHECK(length(code_hash)=64),
 expires_at INTEGER NOT NULL,
 attempts INTEGER NOT NULL DEFAULT 0 CHECK(attempts BETWEEN 0 AND 5),
 consumed_at INTEGER,
 created_at INTEGER NOT NULL DEFAULT (unixepoch())
);
CREATE INDEX IF NOT EXISTS idx_email_challenge_expiry ON viewer_email_challenges(expires_at);
CREATE TABLE IF NOT EXISTS viewer_email_rate (
 bucket TEXT PRIMARY KEY,
 window INTEGER NOT NULL,
 count INTEGER NOT NULL CHECK(count>=1)
);

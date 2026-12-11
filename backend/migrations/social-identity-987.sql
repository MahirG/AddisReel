-- Apply before deploying the Social Identity Signature worker.
CREATE TABLE IF NOT EXISTS viewer_public_profiles (
 viewer_id TEXT PRIMARY KEY NOT NULL,
 display_name TEXT NOT NULL CHECK(length(display_name) BETWEEN 1 AND 60),
 avatar_id TEXT NOT NULL DEFAULT '',
 photo_token TEXT UNIQUE,
 photo_base64 TEXT,
 updated_at INTEGER NOT NULL DEFAULT (unixepoch()),
 CHECK((photo_token IS NULL) = (photo_base64 IS NULL))
);

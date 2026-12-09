-- Apply before enabling ACCESS_GATE_ENABLED. Existing titles remain free until explicitly configured.
PRAGMA foreign_keys = ON;
CREATE TABLE IF NOT EXISTS series_access_policy (
 series_id TEXT PRIMARY KEY REFERENCES series(id) ON DELETE CASCADE,
 free_episodes_count INTEGER NOT NULL CHECK(free_episodes_count BETWEEN 0 AND 10000)
);
CREATE TABLE IF NOT EXISTS episode_access_override (
 series_id TEXT NOT NULL, episode_number INTEGER NOT NULL,
 is_locked INTEGER NOT NULL CHECK(is_locked IN (0,1)),
 PRIMARY KEY(series_id,episode_number),
 FOREIGN KEY(series_id,episode_number) REFERENCES episodes(series_id,number) ON DELETE CASCADE
);
-- Only trusted server-side settlement processes may insert grants. No public grant API.
CREATE TABLE IF NOT EXISTS viewer_access_grants (
 grant_id TEXT PRIMARY KEY NOT NULL,
 viewer_id TEXT NOT NULL CHECK(length(viewer_id)=64),
 series_id TEXT NOT NULL REFERENCES series(id) ON DELETE CASCADE,
 episode_number INTEGER,
 kind TEXT NOT NULL CHECK(kind IN ('pass','coin','ad')),
 source_event TEXT NOT NULL UNIQUE,
 starts_at INTEGER NOT NULL DEFAULT (unixepoch()),
 expires_at INTEGER,
 revoked_at INTEGER,
 CHECK((kind='pass' AND episode_number IS NULL AND expires_at IS NOT NULL) OR (episode_number IS NOT NULL AND episode_number>0)),
 CHECK(expires_at IS NULL OR expires_at>starts_at),
 FOREIGN KEY(series_id,episode_number) REFERENCES episodes(series_id,number) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_access_grant_lookup ON viewer_access_grants(viewer_id,series_id,episode_number,expires_at);

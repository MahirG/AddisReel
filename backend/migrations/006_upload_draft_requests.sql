-- Idempotent draft allocation: retrying the same request never assigns another episode.
CREATE TABLE IF NOT EXISTS upload_draft_requests (
 request_id TEXT PRIMARY KEY NOT NULL,
 series_id TEXT NOT NULL REFERENCES series(id) ON DELETE CASCADE,
 episode_number INTEGER NOT NULL CHECK(episode_number BETWEEN 1 AND 10000),
 title TEXT NOT NULL,
 UNIQUE(series_id,episode_number)
);

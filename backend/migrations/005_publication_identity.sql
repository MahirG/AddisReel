-- Additive publication identity registry. No existing movie is removed.
CREATE TABLE IF NOT EXISTS publication_series_keys (
  title_key TEXT PRIMARY KEY NOT NULL,
  series_id TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS publication_video_keys (
  digest TEXT PRIMARY KEY NOT NULL CHECK(length(digest)=64),
  series_id TEXT NOT NULL,
  episode_number INTEGER NOT NULL CHECK(episode_number>0)
);
CREATE INDEX IF NOT EXISTS idx_publication_video_episode ON publication_video_keys(series_id,episode_number);
-- Historical keys deliberately survive unpublishing and deletion: no silent reuse.

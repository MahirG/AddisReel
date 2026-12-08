-- AddisReel Phase 3: only licensed and published titles can become public.
PRAGMA foreign_keys = ON;
CREATE TABLE IF NOT EXISTS series (
  id TEXT PRIMARY KEY NOT NULL,
  title TEXT NOT NULL,
  genre TEXT NOT NULL,
  description TEXT NOT NULL DEFAULT '',
  poster_key TEXT,
  status TEXT NOT NULL DEFAULT 'draft' CHECK (status IN ('draft','published')),
  licensed INTEGER NOT NULL DEFAULT 0 CHECK (licensed IN (0,1)),
  sort_order INTEGER NOT NULL DEFAULT 0,
  created_at TEXT NOT NULL DEFAULT (datetime('now')),
  updated_at TEXT NOT NULL DEFAULT (datetime('now'))
);
CREATE TABLE IF NOT EXISTS episodes (
  series_id TEXT NOT NULL REFERENCES series(id) ON DELETE CASCADE,
  number INTEGER NOT NULL CHECK (number > 0),
  title TEXT NOT NULL,
  media_prefix TEXT,
  duration_seconds INTEGER NOT NULL DEFAULT 0,
  status TEXT NOT NULL DEFAULT 'draft' CHECK (status IN ('draft','published')),
  licensed INTEGER NOT NULL DEFAULT 0 CHECK (licensed IN (0,1)),
  created_at TEXT NOT NULL DEFAULT (datetime('now')),
  updated_at TEXT NOT NULL DEFAULT (datetime('now')),
  PRIMARY KEY (series_id, number)
);
CREATE INDEX IF NOT EXISTS idx_series_visibility ON series(status, licensed, sort_order);
CREATE INDEX IF NOT EXISTS idx_episodes_visibility ON episodes(series_id, status, licensed, number);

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

-- Idempotent draft allocation: retrying the same request never assigns another episode.
CREATE TABLE IF NOT EXISTS upload_draft_requests (
 request_id TEXT PRIMARY KEY NOT NULL,
 series_id TEXT NOT NULL REFERENCES series(id) ON DELETE CASCADE,
 episode_number INTEGER NOT NULL CHECK(episode_number BETWEEN 1 AND 10000),
 title TEXT NOT NULL,
 UNIQUE(series_id,episode_number)
);

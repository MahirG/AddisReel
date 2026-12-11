-- One private multipart upload per episode. No public media access.
CREATE TABLE IF NOT EXISTS creator_upload_sessions (
 episode_id TEXT PRIMARY KEY REFERENCES creator_studio_episodes(id),
 object_key TEXT NOT NULL UNIQUE, upload_id TEXT NOT NULL,
 total_bytes INTEGER NOT NULL CHECK(total_bytes BETWEEN 12 AND 536870912),
 file_sha TEXT NOT NULL CHECK(length(file_sha)=64),
 state TEXT NOT NULL DEFAULT 'open' CHECK(state IN ('open','complete')),
 lock_token TEXT, lock_until INTEGER NOT NULL DEFAULT 0,
 created_at INTEGER NOT NULL DEFAULT (unixepoch())
);
CREATE TABLE IF NOT EXISTS creator_upload_parts (
 episode_id TEXT NOT NULL REFERENCES creator_upload_sessions(episode_id) ON DELETE CASCADE,
 part_number INTEGER NOT NULL CHECK(part_number BETWEEN 1 AND 64),
 size INTEGER NOT NULL, sha TEXT NOT NULL CHECK(length(sha)=64), etag TEXT NOT NULL,
 PRIMARY KEY(episode_id,part_number)
);
CREATE TABLE IF NOT EXISTS creator_processing_links (
 creator_episode_id TEXT PRIMARY KEY REFERENCES creator_studio_episodes(id),
 series_id TEXT NOT NULL, episode_number INTEGER NOT NULL,
 job_id TEXT NOT NULL UNIQUE REFERENCES video_processing_jobs(id),
 UNIQUE(series_id,episode_number)
);

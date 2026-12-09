-- Opt-in owner authorization for a specific conversion job. No existing title is changed.
CREATE TABLE IF NOT EXISTS auto_publication_intents (
 job_id TEXT PRIMARY KEY REFERENCES video_processing_jobs(id) ON DELETE CASCADE,
 series_id TEXT NOT NULL,
 episode_number INTEGER NOT NULL,
 state TEXT NOT NULL DEFAULT 'approved' CHECK(state IN ('approved','published','canceled')),
 created_at TEXT NOT NULL DEFAULT (datetime('now')),
 published_at TEXT,
 FOREIGN KEY(series_id,episode_number) REFERENCES episodes(series_id,number)
);
CREATE UNIQUE INDEX IF NOT EXISTS idx_auto_publication_active ON auto_publication_intents(series_id,episode_number) WHERE state='approved';

-- Serializes Worker-mediated episode mutations with publication validation.
-- No automatic expiry: a stranded lock fails closed until a verified operator recovery.
CREATE TABLE IF NOT EXISTS episode_mutation_locks (
 series_id TEXT NOT NULL,
 episode_number INTEGER NOT NULL CHECK(episode_number>0),
 owner TEXT NOT NULL UNIQUE,
 acquired_at TEXT NOT NULL DEFAULT (datetime('now')),
 PRIMARY KEY(series_id,episode_number)
);

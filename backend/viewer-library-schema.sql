-- Additive account library; no guest data import or payment mutations.
CREATE TABLE IF NOT EXISTS viewer_library_progress (
 viewer_id TEXT NOT NULL REFERENCES viewer_accounts(viewer_id),
 series_id TEXT NOT NULL REFERENCES series(id),
 episode_number INTEGER NOT NULL CHECK(episode_number BETWEEN 1 AND 10000),
 completed INTEGER NOT NULL DEFAULT 0 CHECK(completed IN (0,1)),
 viewed_at INTEGER NOT NULL DEFAULT (unixepoch()),
 PRIMARY KEY(viewer_id,series_id,episode_number)
);
CREATE INDEX IF NOT EXISTS viewer_library_recent ON viewer_library_progress(viewer_id,viewed_at DESC);
CREATE TABLE IF NOT EXISTS viewer_library_history (
 viewer_id TEXT NOT NULL REFERENCES viewer_accounts(viewer_id),
 series_id TEXT NOT NULL REFERENCES series(id),
 episode_number INTEGER NOT NULL CHECK(episode_number BETWEEN 1 AND 10000),
 viewed_at INTEGER NOT NULL DEFAULT (unixepoch()),
 PRIMARY KEY(viewer_id,series_id)
);
CREATE INDEX IF NOT EXISTS viewer_library_history_recent ON viewer_library_history(viewer_id,viewed_at DESC);
CREATE TABLE IF NOT EXISTS viewer_library_saves (
 viewer_id TEXT NOT NULL REFERENCES viewer_accounts(viewer_id),
 series_id TEXT NOT NULL REFERENCES series(id),
 saved_at INTEGER NOT NULL DEFAULT (unixepoch()),
 PRIMARY KEY(viewer_id,series_id)
);

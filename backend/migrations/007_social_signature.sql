-- Separate social identity, never grants Studio access. All mutations use an authenticated installation key.
CREATE TABLE IF NOT EXISTS viewer_identities (
 id TEXT PRIMARY KEY, created_at INTEGER NOT NULL DEFAULT (unixepoch())
);
CREATE TABLE IF NOT EXISTS episode_likes (
 viewer_id TEXT NOT NULL REFERENCES viewer_identities(id), series_id TEXT NOT NULL,
 episode_number INTEGER NOT NULL, created_at INTEGER NOT NULL DEFAULT (unixepoch()),
 PRIMARY KEY(viewer_id,series_id,episode_number),
 FOREIGN KEY(series_id,episode_number) REFERENCES episodes(series_id,number)
);
CREATE INDEX IF NOT EXISTS episode_likes_target ON episode_likes(series_id,episode_number);
CREATE TABLE IF NOT EXISTS viewer_saves (
 viewer_id TEXT NOT NULL REFERENCES viewer_identities(id), series_id TEXT NOT NULL REFERENCES series(id),
 created_at INTEGER NOT NULL DEFAULT (unixepoch()), PRIMARY KEY(viewer_id,series_id)
);
CREATE TABLE IF NOT EXISTS viewer_comments (
 id TEXT PRIMARY KEY, viewer_id TEXT NOT NULL REFERENCES viewer_identities(id),
 series_id TEXT NOT NULL, episode_number INTEGER NOT NULL, parent_id TEXT REFERENCES viewer_comments(id),
 body TEXT NOT NULL CHECK(length(body) BETWEEN 1 AND 500),
 status TEXT NOT NULL DEFAULT 'pending' CHECK(status IN ('pending','visible','removed')),
 created_at INTEGER NOT NULL DEFAULT (unixepoch()), edited_at INTEGER,
 FOREIGN KEY(series_id,episode_number) REFERENCES episodes(series_id,number)
);
CREATE INDEX IF NOT EXISTS viewer_comments_target ON viewer_comments(series_id,episode_number,status,created_at DESC,id);
CREATE TABLE IF NOT EXISTS viewer_comment_likes (
 viewer_id TEXT NOT NULL REFERENCES viewer_identities(id), comment_id TEXT NOT NULL REFERENCES viewer_comments(id),
 PRIMARY KEY(viewer_id,comment_id)
);
CREATE INDEX IF NOT EXISTS viewer_comment_likes_target ON viewer_comment_likes(comment_id);
CREATE TABLE IF NOT EXISTS viewer_comment_reports (
 viewer_id TEXT NOT NULL REFERENCES viewer_identities(id), comment_id TEXT NOT NULL REFERENCES viewer_comments(id),
 reason TEXT NOT NULL CHECK(length(reason) BETWEEN 1 AND 200), created_at INTEGER NOT NULL DEFAULT (unixepoch()),
 PRIMARY KEY(viewer_id,comment_id)
);
CREATE TABLE IF NOT EXISTS social_rate_limits (
 bucket TEXT NOT NULL, window INTEGER NOT NULL, hits INTEGER NOT NULL, PRIMARY KEY(bucket,window)
);

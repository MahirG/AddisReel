-- Deleted episode numbers are never reused while original R2 objects remain.
CREATE TABLE IF NOT EXISTS studio_removed_episodes (
 series_id TEXT NOT NULL,
 episode_number INTEGER NOT NULL,
 media_prefix TEXT,
 removed_at TEXT NOT NULL DEFAULT (datetime('now')),
 PRIMARY KEY(series_id,episode_number)
);
CREATE TRIGGER IF NOT EXISTS studio_prevent_episode_reuse
BEFORE INSERT ON episodes WHEN EXISTS(SELECT 1 FROM studio_removed_episodes WHERE series_id=NEW.series_id AND episode_number=NEW.number)
BEGIN SELECT RAISE(ABORT,'Removed episode number cannot be reused'); END;
CREATE TRIGGER IF NOT EXISTS studio_record_removed_episode
AFTER DELETE ON episodes
BEGIN
 INSERT INTO studio_removed_episodes(series_id,episode_number,media_prefix) VALUES(OLD.series_id,OLD.number,OLD.media_prefix);
 INSERT OR IGNORE INTO upload_draft_requests(request_id,series_id,episode_number,title)
 VALUES('removed-'||OLD.series_id||'-'||OLD.number,OLD.series_id,OLD.number,OLD.title);
END;

-- Apply only in staging first. Tombstones prevent old upload requests from
-- recreating deleted identifiers or accidentally attaching old media to new content.
CREATE TABLE IF NOT EXISTS studio_deleted_content (
 series_id TEXT NOT NULL,
 episode_number INTEGER NOT NULL CHECK(episode_number>=0),
 media_prefix TEXT,
 poster_key TEXT,
 deleted_at TEXT NOT NULL DEFAULT (datetime('now')),
 PRIMARY KEY(series_id,episode_number)
);
CREATE TRIGGER IF NOT EXISTS studio_block_deleted_series
BEFORE INSERT ON series WHEN EXISTS(SELECT 1 FROM studio_deleted_content WHERE series_id=NEW.id AND episode_number=0)
BEGIN SELECT RAISE(ABORT,'Deleted movie identifier cannot be reused'); END;
CREATE TRIGGER IF NOT EXISTS studio_block_deleted_episode
BEFORE INSERT ON episodes WHEN EXISTS(SELECT 1 FROM studio_deleted_content WHERE series_id=NEW.series_id AND episode_number IN (0,NEW.number))
BEGIN SELECT RAISE(ABORT,'Deleted episode identifier cannot be reused'); END;
CREATE TRIGGER IF NOT EXISTS studio_guard_episode_delete
BEFORE DELETE ON episodes
WHEN OLD.status='published' OR OLD.licensed=1
 OR EXISTS(SELECT 1 FROM publication_video_keys WHERE series_id=OLD.series_id AND episode_number=OLD.number)
 OR EXISTS(SELECT 1 FROM video_processing_jobs WHERE series_id=OLD.series_id AND episode_number=OLD.number AND status='processing')
BEGIN SELECT RAISE(ABORT,'Episode has publication history or active processing'); END;
CREATE TRIGGER IF NOT EXISTS studio_record_episode_delete
AFTER DELETE ON episodes
BEGIN
 INSERT INTO studio_deleted_content(series_id,episode_number,media_prefix)
 VALUES(OLD.series_id,OLD.number,OLD.media_prefix);
END;
CREATE TRIGGER IF NOT EXISTS studio_guard_series_delete
BEFORE DELETE ON series
WHEN OLD.status='published' OR OLD.licensed=1
 OR EXISTS(SELECT 1 FROM episodes WHERE series_id=OLD.id)
 OR EXISTS(SELECT 1 FROM publication_series_keys WHERE series_id=OLD.id)
 OR EXISTS(SELECT 1 FROM title_rights WHERE series_id=OLD.id)
 OR EXISTS(SELECT 1 FROM grandfathered_rights WHERE series_id=OLD.id)
BEGIN SELECT RAISE(ABORT,'Movie has episodes or rights/publication history'); END;
CREATE TRIGGER IF NOT EXISTS studio_record_series_delete
AFTER DELETE ON series
BEGIN
 INSERT INTO studio_deleted_content(series_id,episode_number,poster_key)
 VALUES(OLD.id,0,OLD.poster_key);
END;

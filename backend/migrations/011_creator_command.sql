-- Append-only owner review; existing catalog and legacy films remain untouched.
CREATE TABLE IF NOT EXISTS creator_content_events (
 seq INTEGER PRIMARY KEY AUTOINCREMENT,
 episode_id TEXT NOT NULL REFERENCES creator_studio_episodes(id),
 actor TEXT NOT NULL CHECK(actor IN ('owner','creator')),
 state TEXT NOT NULL CHECK(state IN ('submitted','under_review','changes_required','approved','rejected')),
 note TEXT NOT NULL DEFAULT '',
 created_at TEXT NOT NULL DEFAULT (datetime('now'))
);
CREATE INDEX IF NOT EXISTS idx_creator_content_events ON creator_content_events(episode_id,seq DESC);
CREATE TABLE IF NOT EXISTS creator_premiere_requests (
 seq INTEGER PRIMARY KEY AUTOINCREMENT,
 episode_id TEXT NOT NULL REFERENCES creator_studio_episodes(id),
 release_at TEXT NOT NULL, created_at TEXT NOT NULL DEFAULT (datetime('now'))
);
CREATE INDEX IF NOT EXISTS idx_creator_premiere_requests ON creator_premiere_requests(episode_id,seq DESC);
-- Defense in depth: a linked creator episode may never be staged without
-- the approval of that exact submission, its own rights and a verified job.
CREATE TRIGGER IF NOT EXISTS creator_publication_guard
 BEFORE UPDATE OF status,licensed ON episodes
 WHEN NEW.status='published' AND NEW.licensed=1
 AND EXISTS(SELECT 1 FROM creator_processing_links l WHERE l.series_id=NEW.series_id AND l.episode_number=NEW.number)
 AND NOT EXISTS(
  SELECT 1 FROM creator_processing_links l JOIN creator_studio_episodes ce ON ce.id=l.creator_episode_id
   JOIN creator_studio_projects p ON p.id=ce.project_id JOIN creator_profiles c ON c.id=p.creator_id
   JOIN video_processing_jobs j ON j.id=l.job_id JOIN series s ON s.id=l.series_id
  WHERE l.series_id=NEW.series_id AND l.episode_number=NEW.number
   AND ce.status='submitted' AND c.status='verified' AND c.identity_confirmed=1 AND c.authority_confirmed=1
   AND j.status='ready' AND j.progress=100 AND s.poster_key IS NOT NULL AND length(trim(s.poster_key))>0
   AND (SELECT state FROM creator_content_events WHERE episode_id=ce.id ORDER BY seq DESC LIMIT 1)='approved'
   AND EXISTS(SELECT 1 FROM title_rights r WHERE r.series_id=l.series_id AND r.creator_id=c.id AND r.status='approved'
    AND r.checked_chain_of_title=1 AND r.checked_exclusivity=1 AND r.evidence_key IS NOT NULL
    AND r.start_date<=date('now') AND (r.end_date IS NULL OR r.end_date>=date('now')))
 )
 BEGIN SELECT RAISE(ABORT,'Creator publication requires approved review, verified encoding, poster and valid rights'); END;

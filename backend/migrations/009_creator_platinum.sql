-- Isolated creator submissions: never insert directly into the public catalog.
CREATE TABLE IF NOT EXISTS creator_studio_projects (
 id TEXT PRIMARY KEY NOT NULL, creator_id TEXT NOT NULL REFERENCES creator_profiles(id),
 title TEXT NOT NULL, genre TEXT NOT NULL, synopsis TEXT NOT NULL,
 created_at TEXT NOT NULL DEFAULT (datetime('now'))
);
CREATE INDEX IF NOT EXISTS idx_creator_studio_projects_owner ON creator_studio_projects(creator_id,created_at);
CREATE TABLE IF NOT EXISTS creator_studio_episodes (
 id TEXT PRIMARY KEY NOT NULL, project_id TEXT NOT NULL REFERENCES creator_studio_projects(id),
 number INTEGER NOT NULL CHECK(number BETWEEN 1 AND 10000), title TEXT NOT NULL,
 source_key TEXT, source_bytes INTEGER, status TEXT NOT NULL DEFAULT 'draft' CHECK(status IN ('draft','submitted')),
 submitted_at TEXT, created_at TEXT NOT NULL DEFAULT (datetime('now')),
 UNIQUE(project_id,number)
);
CREATE INDEX IF NOT EXISTS idx_creator_studio_episodes_project ON creator_studio_episodes(project_id,number);

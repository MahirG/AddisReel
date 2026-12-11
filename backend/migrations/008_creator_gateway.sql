-- Viewer applications are linked by stable authenticated viewer ID, not by email.
-- No passwords, full identity numbers, or document images are stored here.
CREATE TABLE IF NOT EXISTS creator_viewer_applications (
 viewer_id TEXT PRIMARY KEY NOT NULL REFERENCES viewer_accounts(viewer_id),
 creator_id TEXT NOT NULL UNIQUE REFERENCES creator_profiles(id),
 document_type TEXT NOT NULL CHECK(document_type IN ('national_id','passport','other_id')),
 document_last4 TEXT NOT NULL CHECK(length(document_last4)=4),
 adult_declared INTEGER NOT NULL CHECK(adult_declared=1),
 rights_declared INTEGER NOT NULL CHECK(rights_declared=1),
 consent_version TEXT NOT NULL,
 created_at TEXT NOT NULL DEFAULT (datetime('now'))
);

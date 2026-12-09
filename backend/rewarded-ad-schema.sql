-- Apply after viewer-account-schema.sql and access-schema.sql.
-- Server-issued challenges bind a verified ad reward to one account and one episode.
CREATE TABLE IF NOT EXISTS rewarded_ad_intents (
 id TEXT PRIMARY KEY NOT NULL CHECK(length(id)=64),
 viewer_id TEXT NOT NULL REFERENCES viewer_accounts(viewer_id),
 series_id TEXT NOT NULL,
 episode_number INTEGER NOT NULL CHECK(episode_number>0),
 provider TEXT NOT NULL CHECK(length(provider) BETWEEN 1 AND 40),
 placement TEXT NOT NULL CHECK(length(placement) BETWEEN 1 AND 128),
 created_at INTEGER NOT NULL DEFAULT (unixepoch()),
 expires_at INTEGER NOT NULL,
 CHECK(expires_at>created_at),
 FOREIGN KEY(series_id,episode_number) REFERENCES episodes(series_id,number)
);
CREATE TABLE IF NOT EXISTS verified_ad_rewards (
 intent_id TEXT PRIMARY KEY REFERENCES rewarded_ad_intents(id),
 provider TEXT NOT NULL,
 transaction_id TEXT NOT NULL CHECK(length(transaction_id) BETWEEN 1 AND 128),
 placement TEXT NOT NULL,
 completed_at INTEGER NOT NULL,
 recorded_at INTEGER NOT NULL DEFAULT (unixepoch()),
 UNIQUE(provider,transaction_id)
);
CREATE TRIGGER IF NOT EXISTS ad_reward_validate BEFORE INSERT ON verified_ad_rewards BEGIN
 SELECT CASE WHEN NOT EXISTS(
  SELECT 1 FROM rewarded_ad_intents i WHERE i.id=NEW.intent_id AND i.provider=NEW.provider
  AND i.placement=NEW.placement AND NEW.completed_at BETWEEN i.created_at AND i.expires_at
 ) THEN RAISE(ABORT,'Ad reward does not match challenge') END;
END;
-- A completed ad unlocks only the selected episode, never the entire catalog.
CREATE TRIGGER IF NOT EXISTS ad_reward_grant AFTER INSERT ON verified_ad_rewards BEGIN
 INSERT INTO viewer_access_grants(grant_id,viewer_id,series_id,episode_number,kind,source_event)
 SELECT 'ad:'||i.id,i.viewer_id,i.series_id,i.episode_number,'ad','ad:'||i.id
 FROM rewarded_ad_intents i WHERE i.id=NEW.intent_id;
END;
CREATE TRIGGER IF NOT EXISTS ad_intent_no_update BEFORE UPDATE ON rewarded_ad_intents BEGIN SELECT RAISE(ABORT,'Immutable ad challenge'); END;
CREATE TRIGGER IF NOT EXISTS ad_intent_no_delete BEFORE DELETE ON rewarded_ad_intents BEGIN SELECT RAISE(ABORT,'Immutable ad challenge'); END;
CREATE TRIGGER IF NOT EXISTS ad_reward_no_update BEFORE UPDATE ON verified_ad_rewards BEGIN SELECT RAISE(ABORT,'Immutable ad reward'); END;
CREATE TRIGGER IF NOT EXISTS ad_reward_no_delete BEFORE DELETE ON verified_ad_rewards BEGIN SELECT RAISE(ABORT,'Immutable ad reward'); END;

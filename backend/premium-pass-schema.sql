-- Additive pass ledger; pass issuance requires a verified settlement.
-- A single cross-product receipt registry prevents using a coin payment for a pass.
-- This migration is staged only; existing payment receipts are imported below.
CREATE TABLE IF NOT EXISTS revenue_receipt_keys (
 provider TEXT NOT NULL,
 transaction_id TEXT NOT NULL,
 product TEXT NOT NULL CHECK(product IN ('coins','pass')),
 order_id TEXT NOT NULL,
 PRIMARY KEY(provider,transaction_id)
);
INSERT INTO revenue_receipt_keys(provider,transaction_id,product,order_id)
 SELECT provider,provider_transaction_id,'coins',order_id FROM verified_coin_payments
 WHERE NOT EXISTS (SELECT 1 FROM revenue_receipt_keys k WHERE k.provider=verified_coin_payments.provider AND k.transaction_id=verified_coin_payments.provider_transaction_id);
CREATE TRIGGER IF NOT EXISTS coin_payment_reserve_receipt AFTER INSERT ON verified_coin_payments
BEGIN
 SELECT CASE WHEN EXISTS(SELECT 1 FROM revenue_receipt_keys WHERE provider=NEW.provider AND transaction_id=NEW.provider_transaction_id) THEN RAISE(ABORT,'Receipt already settled') END;
 INSERT INTO revenue_receipt_keys(provider,transaction_id,product,order_id)
 VALUES(NEW.provider,NEW.provider_transaction_id,'coins',NEW.order_id);
END;
CREATE TABLE IF NOT EXISTS series_pass_offers (
 series_id TEXT PRIMARY KEY REFERENCES series(id),
 amount_minor INTEGER NOT NULL CHECK(amount_minor BETWEEN 1 AND 100000000),
 duration_seconds INTEGER NOT NULL CHECK(duration_seconds BETWEEN 3600 AND 31536000),
 enabled INTEGER NOT NULL DEFAULT 0 CHECK(enabled IN (0,1))
);
CREATE TABLE IF NOT EXISTS series_pass_orders (
 id TEXT PRIMARY KEY NOT NULL,
 viewer_id TEXT NOT NULL REFERENCES viewer_accounts(viewer_id),
 series_id TEXT NOT NULL REFERENCES series(id),
 provider TEXT NOT NULL CHECK(length(provider) BETWEEN 1 AND 40),
 amount_minor INTEGER NOT NULL CHECK(amount_minor BETWEEN 1 AND 100000000),
 currency TEXT NOT NULL CHECK(currency='ETB'),
 duration_seconds INTEGER NOT NULL CHECK(duration_seconds BETWEEN 3600 AND 31536000),
 created_at INTEGER NOT NULL DEFAULT (unixepoch()),
 expires_at INTEGER NOT NULL,
 CHECK(expires_at>created_at)
);
CREATE TABLE IF NOT EXISTS verified_pass_payments (
 order_id TEXT PRIMARY KEY REFERENCES series_pass_orders(id),
 provider TEXT NOT NULL,
 provider_transaction_id TEXT NOT NULL CHECK(length(provider_transaction_id) BETWEEN 1 AND 128),
 amount_minor INTEGER NOT NULL,
 currency TEXT NOT NULL,
 paid_at INTEGER NOT NULL,
 recorded_at INTEGER NOT NULL DEFAULT (unixepoch()),
 UNIQUE(provider,provider_transaction_id)
);
CREATE TRIGGER IF NOT EXISTS pass_payment_validate BEFORE INSERT ON verified_pass_payments BEGIN
 SELECT CASE WHEN NOT EXISTS(SELECT 1 FROM series_pass_orders o WHERE o.id=NEW.order_id AND o.provider=NEW.provider AND o.amount_minor=NEW.amount_minor AND o.currency=NEW.currency AND NEW.paid_at BETWEEN o.created_at AND o.expires_at) THEN RAISE(ABORT,'Payment does not match pass order') END;
END;
CREATE TRIGGER IF NOT EXISTS pass_payment_grant AFTER INSERT ON verified_pass_payments BEGIN
 SELECT CASE WHEN EXISTS(SELECT 1 FROM revenue_receipt_keys WHERE provider=NEW.provider AND transaction_id=NEW.provider_transaction_id) THEN RAISE(ABORT,'Receipt already settled') END;
 INSERT INTO revenue_receipt_keys(provider,transaction_id,product,order_id) VALUES(NEW.provider,NEW.provider_transaction_id,'pass',NEW.order_id);
 INSERT INTO viewer_access_grants(grant_id,viewer_id,series_id,episode_number,kind,source_event,starts_at,expires_at)
 SELECT 'pass:'||o.id,o.viewer_id,o.series_id,NULL,'pass','pass:'||o.id,NEW.recorded_at,NEW.recorded_at+o.duration_seconds FROM series_pass_orders o WHERE o.id=NEW.order_id;
END;
CREATE TRIGGER IF NOT EXISTS pass_order_no_update BEFORE UPDATE ON series_pass_orders BEGIN SELECT RAISE(ABORT,'Immutable pass order'); END;
CREATE TRIGGER IF NOT EXISTS pass_order_no_delete BEFORE DELETE ON series_pass_orders BEGIN SELECT RAISE(ABORT,'Immutable pass order'); END;
CREATE TRIGGER IF NOT EXISTS pass_receipt_no_update BEFORE UPDATE ON verified_pass_payments BEGIN SELECT RAISE(ABORT,'Immutable pass receipt'); END;
CREATE TRIGGER IF NOT EXISTS pass_receipt_no_delete BEFORE DELETE ON verified_pass_payments BEGIN SELECT RAISE(ABORT,'Immutable pass receipt'); END;
CREATE TRIGGER IF NOT EXISTS receipt_key_no_update BEFORE UPDATE ON revenue_receipt_keys BEGIN SELECT RAISE(ABORT,'Immutable receipt key'); END;
CREATE TRIGGER IF NOT EXISTS receipt_key_no_delete BEFORE DELETE ON revenue_receipt_keys BEGIN SELECT RAISE(ABORT,'Immutable receipt key'); END;

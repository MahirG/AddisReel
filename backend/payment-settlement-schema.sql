-- Apply after access-schema.sql and viewer-account-schema.sql.
-- Server-created ETB purchase orders. Amounts are integer santim, never floats.
CREATE TABLE IF NOT EXISTS coin_purchase_orders (
 id TEXT PRIMARY KEY NOT NULL,
 viewer_id TEXT NOT NULL REFERENCES viewer_accounts(viewer_id),
 provider TEXT NOT NULL CHECK(length(provider) BETWEEN 1 AND 40),
 amount_minor INTEGER NOT NULL CHECK(amount_minor BETWEEN 1 AND 100000000),
 currency TEXT NOT NULL CHECK(currency='ETB'),
 coins INTEGER NOT NULL CHECK(coins BETWEEN 1 AND 1000000),
 created_at INTEGER NOT NULL DEFAULT (unixepoch()),
 expires_at INTEGER NOT NULL,
 CHECK(expires_at>created_at)
);
CREATE TABLE IF NOT EXISTS verified_coin_payments (
 order_id TEXT PRIMARY KEY REFERENCES coin_purchase_orders(id),
 provider TEXT NOT NULL,
 provider_transaction_id TEXT NOT NULL CHECK(length(provider_transaction_id) BETWEEN 1 AND 128),
 amount_minor INTEGER NOT NULL,
 currency TEXT NOT NULL,
 paid_at INTEGER NOT NULL,
 recorded_at INTEGER NOT NULL DEFAULT (unixepoch()),
 UNIQUE(provider,provider_transaction_id)
);
CREATE TRIGGER IF NOT EXISTS verified_coin_payment_validate BEFORE INSERT ON verified_coin_payments BEGIN
 SELECT CASE WHEN NOT EXISTS (
  SELECT 1 FROM coin_purchase_orders o WHERE o.id=NEW.order_id AND o.provider=NEW.provider
  AND o.amount_minor=NEW.amount_minor AND o.currency=NEW.currency
  AND NEW.paid_at BETWEEN o.created_at AND o.expires_at
 ) THEN RAISE(ABORT,'Payment does not match order') END;
END;
-- Receipt, account creation and coin credit either all commit or all roll back.
CREATE TRIGGER IF NOT EXISTS verified_coin_payment_credit AFTER INSERT ON verified_coin_payments BEGIN
 INSERT INTO viewer_coin_accounts(viewer_id) SELECT viewer_id FROM coin_purchase_orders WHERE id=NEW.order_id ON CONFLICT DO NOTHING;
 INSERT INTO viewer_coin_ledger(event_id,viewer_id,delta)
 SELECT 'payment:'||id,viewer_id,coins FROM coin_purchase_orders WHERE id=NEW.order_id;
END;
CREATE TRIGGER IF NOT EXISTS coin_purchase_order_no_update BEFORE UPDATE ON coin_purchase_orders BEGIN SELECT RAISE(ABORT,'Immutable order'); END;
CREATE TRIGGER IF NOT EXISTS coin_purchase_order_no_delete BEFORE DELETE ON coin_purchase_orders BEGIN SELECT RAISE(ABORT,'Immutable order'); END;
CREATE TRIGGER IF NOT EXISTS verified_coin_payment_no_update BEFORE UPDATE ON verified_coin_payments BEGIN SELECT RAISE(ABORT,'Immutable receipt'); END;
CREATE TRIGGER IF NOT EXISTS verified_coin_payment_no_delete BEFORE DELETE ON verified_coin_payments BEGIN SELECT RAISE(ABORT,'Immutable receipt'); END;

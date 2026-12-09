-- Server-authoritative coin package catalog. No public checkout or money movement.
CREATE TABLE IF NOT EXISTS coin_package_offers (
 id TEXT PRIMARY KEY CHECK(length(id) BETWEEN 1 AND 64),
 title TEXT NOT NULL CHECK(length(title) BETWEEN 1 AND 100),
 coins INTEGER NOT NULL CHECK(coins BETWEEN 1 AND 1000000),
 amount_minor INTEGER NOT NULL CHECK(amount_minor BETWEEN 1 AND 100000000),
 enabled INTEGER NOT NULL DEFAULT 0 CHECK(enabled IN (0,1)),
 updated_at INTEGER NOT NULL DEFAULT (unixepoch())
);

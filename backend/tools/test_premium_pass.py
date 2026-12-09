#!/usr/bin/env python3
"""SQLite tests for scoped pass issuance and cross-product payment replay."""
import sqlite3
import unittest
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
UID="a"*64
class PassTests(unittest.TestCase):
    def setUp(self):
        self.db=sqlite3.connect(":memory:")
        self.db.execute("PRAGMA foreign_keys=ON")
        for name in ("schema.sql","access-schema.sql","viewer-account-schema.sql","payment-settlement-schema.sql","premium-pass-schema.sql"):
            self.db.executescript((ROOT/name).read_text())
        self.db.execute("INSERT INTO viewer_accounts(viewer_id,recovery_hash,session_hash,session_expires_at) VALUES(?,?,?,2000000000)",(UID,"b"*64,"c"*64))
        self.db.execute("INSERT INTO series(id,title,genre) VALUES('show','Example','Drama')")
        self.db.execute("INSERT INTO series_pass_orders(id,viewer_id,series_id,provider,amount_minor,currency,duration_seconds,created_at,expires_at) VALUES('pass-order',?,'show','test',5000,'ETB',86400,100,200)",(UID,))
        self.db.execute("INSERT INTO coin_purchase_orders(id,viewer_id,provider,amount_minor,currency,coins,created_at,expires_at) VALUES('coin-order',?,'test',5000,'ETB',100,100,200)",(UID,))
    def tearDown(self): self.db.close()
    def pass_pay(self,tx="receipt",amount=5000,paid=150):
        self.db.execute("INSERT INTO verified_pass_payments(order_id,provider,provider_transaction_id,amount_minor,currency,paid_at,recorded_at) VALUES('pass-order','test',?,?,'ETB',?,1000) ON CONFLICT DO NOTHING",(tx,amount,paid))
    def coin_pay(self,tx="receipt"):
        self.db.execute("INSERT INTO verified_coin_payments(order_id,provider,provider_transaction_id,amount_minor,currency,paid_at) VALUES('coin-order','test',?,5000,'ETB',150) ON CONFLICT DO NOTHING",(tx,))
    def test_scoped_expiring_grant_and_idempotency(self):
        self.pass_pay()
        self.pass_pay()
        self.assertEqual(self.db.execute("SELECT viewer_id,series_id,episode_number,kind,starts_at,expires_at FROM viewer_access_grants").fetchall(),[(UID,"show",None,"pass",1000,87400)])
        self.assertEqual(self.db.execute("SELECT count(*) FROM revenue_receipt_keys").fetchone()[0],1)
    def test_coin_receipt_cannot_buy_pass(self):
        self.coin_pay()
        with self.assertRaises(sqlite3.IntegrityError): self.pass_pay()
        self.assertEqual(self.db.execute("SELECT count(*) FROM viewer_access_grants").fetchone()[0],0)
        self.assertEqual(self.db.execute("SELECT count(*) FROM verified_pass_payments").fetchone()[0],0)
    def test_pass_receipt_cannot_credit_coins(self):
        self.pass_pay()
        with self.assertRaises(sqlite3.IntegrityError): self.coin_pay()
        self.assertEqual(self.db.execute("SELECT count(*) FROM viewer_coin_ledger").fetchone()[0],0)
        self.assertEqual(self.db.execute("SELECT count(*) FROM verified_coin_payments").fetchone()[0],0)
    def test_wrong_amount_or_expired_order_rejected(self):
        for kwargs in ({"amount":4999},{"paid":201}):
            with self.assertRaises(sqlite3.IntegrityError): self.pass_pay(**kwargs)
        self.assertEqual(self.db.execute("SELECT count(*) FROM revenue_receipt_keys").fetchone()[0],0)
    def test_immutable_order_and_receipt(self):
        self.pass_pay()
        for sql in ("UPDATE series_pass_orders SET duration_seconds=172800","DELETE FROM verified_pass_payments","DELETE FROM revenue_receipt_keys"):
            with self.assertRaises(sqlite3.IntegrityError): self.db.execute(sql)
if __name__=="__main__": unittest.main()

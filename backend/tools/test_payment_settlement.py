#!/usr/bin/env python3
"""Real SQLite tests of payment matching and atomic credit; no real funds."""
import sqlite3
import unittest
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
UID="a"*64
class PaymentTest(unittest.TestCase):
    def setUp(self):
        self.db=sqlite3.connect(":memory:")
        self.db.execute("PRAGMA foreign_keys=ON")
        for name in ("schema.sql","access-schema.sql","viewer-account-schema.sql","payment-settlement-schema.sql"):
            self.db.executescript((ROOT/name).read_text())
        self.db.execute("INSERT INTO viewer_accounts(viewer_id,recovery_hash,session_hash,session_expires_at) VALUES(?,?,?,2000000000)",(UID,"b"*64,"c"*64))
        for order in ("order-a","order-b"):
            self.db.execute("INSERT INTO coin_purchase_orders(id,viewer_id,provider,amount_minor,currency,coins,created_at,expires_at) VALUES(?,?,'test',5000,'ETB',100,100,200)",(order,UID))
    def tearDown(self): self.db.close()
    def pay(self,order="order-a",tx="txn-a",amount=5000,currency="ETB",provider="test",paid=150):
        self.db.execute("INSERT INTO verified_coin_payments(order_id,provider,provider_transaction_id,amount_minor,currency,paid_at) VALUES(?,?,?,?,?,?)",(order,provider,tx,amount,currency,paid))
    def balance(self):
        row=self.db.execute("SELECT balance FROM viewer_coin_accounts WHERE viewer_id=?",(UID,)).fetchone()
        return row[0] if row else 0
    def test_receipt_credits_exact_order(self):
        self.pay()
        self.assertEqual(self.balance(),100)
        self.assertEqual(self.db.execute("SELECT event_id,delta FROM viewer_coin_ledger").fetchall(),[("payment:order-a",100)])
    def test_duplicate_order_and_transaction(self):
        self.pay()
        with self.assertRaises(sqlite3.IntegrityError): self.pay(tx="txn-b")
        with self.assertRaises(sqlite3.IntegrityError): self.pay(order="order-b")
        self.assertEqual(self.balance(),100)
        self.pay(order="order-b",tx="txn-b")
        self.assertEqual(self.balance(),200)
    def test_mismatches_never_credit(self):
        for args in ({"amount":4999},{"currency":"USD"},{"provider":"wrong"},{"paid":99},{"paid":201},{"order":"unknown"}):
            with self.subTest(args=args):
                with self.assertRaises(sqlite3.IntegrityError): self.pay(**args)
        self.assertEqual(self.balance(),0)
        self.assertEqual(self.db.execute("SELECT count(*) FROM verified_coin_payments").fetchone()[0],0)
    def test_receipt_and_credit_roll_back_together(self):
        self.db.execute("INSERT INTO viewer_coin_accounts(viewer_id) VALUES(?)",(UID,))
        self.db.execute("INSERT INTO viewer_coin_ledger(event_id,viewer_id,delta) VALUES('payment:order-a',?,1)",(UID,))
        with self.assertRaises(sqlite3.IntegrityError): self.pay()
        self.assertEqual(self.balance(),1)
        self.assertEqual(self.db.execute("SELECT count(*) FROM verified_coin_payments").fetchone()[0],0)
    def test_orders_and_receipts_immutable(self):
        self.pay()
        for sql in ("UPDATE coin_purchase_orders SET coins=1000","DELETE FROM coin_purchase_orders","UPDATE verified_coin_payments SET amount_minor=1","DELETE FROM verified_coin_payments"):
            with self.assertRaises(sqlite3.IntegrityError): self.db.execute(sql)
        self.assertEqual(self.balance(),100)
if __name__=="__main__": unittest.main()

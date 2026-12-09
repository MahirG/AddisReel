#!/usr/bin/env python3
"""Run actual SQLite schema and trigger regression checks, without production data."""
import sqlite3
import unittest
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
VIEWER="a"*64
OTHER="b"*64
class LedgerTest(unittest.TestCase):
    def setUp(self):
        self.db=sqlite3.connect(":memory:")
        self.db.executescript((ROOT/"schema.sql").read_text())
        self.db.executescript((ROOT/"access-schema.sql").read_text())
        self.db.execute("INSERT INTO series(id,title,genre) VALUES('show','Demo','Drama')")
        self.db.executemany("INSERT INTO episodes(series_id,number,title) VALUES('show',?,?)",[(1,'One'),(2,'Two')])
        self.db.executemany("INSERT INTO viewer_coin_accounts(viewer_id) VALUES(?)",[(VIEWER,),(OTHER,)])
        self.db.execute("INSERT INTO viewer_coin_ledger(event_id,viewer_id,delta) VALUES('credit',?,20)",(VIEWER,))
    def tearDown(self):
        self.db.close()
    def balance(self,viewer=VIEWER):
        return self.db.execute("SELECT balance FROM viewer_coin_accounts WHERE viewer_id=?",(viewer,)).fetchone()[0]
    def spend(self,event,viewer,amount,episode):
        self.db.execute("INSERT INTO viewer_coin_ledger(event_id,viewer_id,delta,series_id,episode_number) VALUES(?,?,?,'show',?)",(event,viewer,-amount,episode))
    def test_atomic_grant_and_charge(self):
        self.spend('purchase',VIEWER,10,1)
        self.assertEqual(self.balance(),10)
        self.assertEqual(self.balance(OTHER),0)
        self.assertEqual(self.db.execute("SELECT viewer_id,series_id,episode_number,kind FROM viewer_access_grants").fetchall(),[(VIEWER,'show',1,'coin')])
    def test_insufficient_balance_rolls_back(self):
        with self.assertRaises(sqlite3.IntegrityError): self.spend('overdraw',VIEWER,21,1)
        self.assertEqual(self.balance(),20)
        self.assertEqual(self.db.execute("SELECT COUNT(*) FROM viewer_access_grants").fetchone()[0],0)
        self.assertEqual(self.db.execute("SELECT COUNT(*) FROM viewer_coin_ledger WHERE event_id='overdraw'").fetchone()[0],0)
    def test_repeated_purchase_does_not_charge_again(self):
        self.spend('purchase',VIEWER,10,1)
        with self.assertRaises(sqlite3.IntegrityError): self.spend('retry',VIEWER,10,1)
        self.assertEqual(self.balance(),10)
        self.assertEqual(self.db.execute("SELECT COUNT(*) FROM viewer_access_grants").fetchone()[0],1)
    def test_replayed_credit_is_rejected(self):
        with self.assertRaises(sqlite3.IntegrityError):
            self.db.execute("INSERT INTO viewer_coin_ledger(event_id,viewer_id,delta) VALUES('credit',?,20)",(VIEWER,))
        self.assertEqual(self.balance(),20)
    def test_immutable_audit_log(self):
        for statement in ("DELETE FROM viewer_coin_ledger","UPDATE viewer_coin_ledger SET delta=100"):
            with self.assertRaises(sqlite3.IntegrityError): self.db.execute(statement)
        self.assertEqual(self.balance(),20)
    def test_missing_episode_cannot_charge(self):
        with self.assertRaises(sqlite3.IntegrityError): self.spend('unknown',VIEWER,10,999)
        self.assertEqual(self.balance(),20)

if __name__=="__main__":
    unittest.main()

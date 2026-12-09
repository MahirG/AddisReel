#!/usr/bin/env python3
"""Real SQLite tests of challenge-bound ad rewards."""
import sqlite3
import unittest
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
UID="a"*64
OTHER="d"*64
A="1"*64
B="2"*64
class RewardTests(unittest.TestCase):
    def setUp(self):
        self.db=sqlite3.connect(":memory:")
        self.db.execute("PRAGMA foreign_keys=ON")
        for name in ("schema.sql","access-schema.sql","viewer-account-schema.sql","rewarded-ad-schema.sql"):
            self.db.executescript((ROOT/name).read_text())
        for uid,recovery,session in [(UID,"b"*64,"c"*64),(OTHER,"e"*64,"f"*64)]:
            self.db.execute("INSERT INTO viewer_accounts(viewer_id,recovery_hash,session_hash,session_expires_at) VALUES(?,?,?,2000000000)",(uid,recovery,session))
        self.db.execute("INSERT INTO series(id,title,genre) VALUES('show','Example','Drama')")
        self.db.executemany("INSERT INTO episodes(series_id,number,title) VALUES('show',?,?)",[(1,'First'),(2,'Second')])
        for challenge,uid,ep in [(A,UID,1),(B,OTHER,2)]:
            self.db.execute("INSERT INTO rewarded_ad_intents(id,viewer_id,series_id,episode_number,provider,placement,created_at,expires_at) VALUES(?,?,'show',?,'test','rewarded',100,200)",(challenge,uid,ep))
    def tearDown(self): self.db.close()
    def reward(self,challenge=A,tx="ad-receipt",provider="test",placement="rewarded",completed=150):
        self.db.execute("INSERT INTO verified_ad_rewards(intent_id,provider,transaction_id,placement,completed_at) VALUES(?,?,?,?,?) ON CONFLICT DO NOTHING",(challenge,provider,tx,placement,completed))
    def grants(self):
        return self.db.execute("SELECT viewer_id,series_id,episode_number,kind FROM viewer_access_grants ORDER BY episode_number").fetchall()
    def test_episode_scope_and_idempotency(self):
        self.reward();self.reward()
        self.assertEqual(self.grants(),[(UID,"show",1,"ad")])
        self.assertEqual(self.db.execute("SELECT count(*) FROM verified_ad_rewards").fetchone()[0],1)
    def test_cross_account_replay_rejected(self):
        self.reward();self.reward(challenge=B)
        self.assertEqual(self.grants(),[(UID,"show",1,"ad")])
        self.reward(challenge=B,tx="other-receipt")
        self.assertEqual(self.grants(),[(UID,"show",1,"ad"),(OTHER,"show",2,"ad")])
    def test_invalid_challenges_never_grant(self):
        for kwargs in ({"challenge":"3"*64},{"provider":"other"},{"placement":"banner"},{"completed":99},{"completed":201}):
            with self.subTest(kwargs=kwargs):
                with self.assertRaises(sqlite3.IntegrityError): self.reward(**kwargs)
        self.assertEqual(self.grants(),[])
    def test_immutable_challenge_and_receipt(self):
        self.reward()
        for sql in ("UPDATE rewarded_ad_intents SET episode_number=2","DELETE FROM rewarded_ad_intents","UPDATE verified_ad_rewards SET completed_at=151","DELETE FROM verified_ad_rewards"):
            with self.assertRaises(sqlite3.IntegrityError): self.db.execute(sql)
    def test_no_coin_credit_or_series_pass(self):
        self.reward()
        self.assertEqual(self.db.execute("SELECT count(*) FROM viewer_coin_ledger").fetchone()[0],0)
        self.assertEqual(self.db.execute("SELECT count(*) FROM viewer_access_grants WHERE episode_number IS NULL").fetchone()[0],0)
if __name__=="__main__": unittest.main()

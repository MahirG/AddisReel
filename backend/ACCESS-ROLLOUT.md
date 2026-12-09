# Access Engine staged rollout

Do not activate ACCESS_GATE_ENABLED until all acceptance conditions pass. This branch does not process real money or ads.

1. Apply backend/access-schema.sql to a staging D1 copy. Verify ledger rollback, replay and concurrency, including a nonnegative balance and exactly one grant for each spend.
2. Keep R2 media private; remove alternate public media routes and purge previous public CDN entries. Verify free, paid, upcoming, expired and revoked requests through GET, HEAD, range and HLS subresources.
3. Test the new native viewer with the encrypted installation identity. Paid account recovery and cross-device access need a real account identity/migration before taking money. Test upgrade, device loss and revocation.
4. Studio > Episode access sets free count and optional coin quote. Existing unconfigured series remain free. Episodes inside the free range are always free. An explicit free override is supported by schema; per-episode editing is not yet in Studio.
5. Connect a licensed payment provider and a rewarded-ad provider. Verify signatures, settlement state, event uniqueness, exact amount/currency, viewer ownership, and refund/reversal semantics server-side. Never grant access on a client callback. Connect purchases only after settlement integration and end-to-end tests. The coin spend helper is not exposed publicly.
6. Activate on a staging Worker and verify Android UI, accessibility, localization, playback, and media cache isolation. Release the signed app and Worker only after device tests and release verification. Keep publication and screenplay logic intact.

## Remaining
- Provider-specific pass/coin settlement, reward verification, purchase/reward UI actions, account recovery, and catalog lock badges.
- Performance profile the enabled gate; private no-store is conservative until cache isolation is independently verified.
- Reliable signed automatic publication and HyperStream optimization remain separate release milestones.

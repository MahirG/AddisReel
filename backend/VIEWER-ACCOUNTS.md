# Recoverable viewer accounts — staged protocol
Guest browsing and social interactions retain the existing installation identity. Paid access, when both feature flags are enabled, requires a separate revocable account session. The viewer identifier remains the same across device recovery; grants and ledger rows do not move.

- POST /v1/viewer/enroll: authenticated guest installation; client generates independent 32-byte random recovery and session keys, sent as 64 lowercase hex characters. Persist candidates securely before requesting enrollment.
- GET /v1/viewer/account: Authorization: Bearer ar1.<sessionKey>; reports authentication only.
- POST /v1/viewer/recover: previousRecoveryKey plus independently generated recoveryKey and sessionKey. Atomically replaces both old credentials. Confirm new session before discarding previous local state.
- POST /v1/viewer/logout: revokes the current session. Sessions expire after 90 days; recovery key needed to regain access. One active session per account.
- Do not log credentials or put them in URLs; keep sessions in Android Keystore-encrypted storage. Recovery key is a high-entropy backup secret, not a six-digit PIN. Loss of the backup secret with no active session is not recoverable by this protocol. No email/phone verification or assisted recovery is implemented.
- Before enabling: Android enrollment/recovery UX, secure pending-credential persistence and backup confirmation, abuse rate limiting, live D1 integration tests and recovery race tests, supported session renewal and user-facing loss guidance. Review guest-to-account behavior and protected player credential propagation. No billing or feature activation until these checks pass.

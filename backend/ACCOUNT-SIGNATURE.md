# Account Signature rollout

- The sole Studio owner is yenedeen@gmail.com; existing owner record confirmed in D1.
- Native owner sign-in uses the existing password proof and HttpOnly cookie; every Studio API continues to require a valid owner session. Viewer email verification cannot create an administrator.
- Viewer email login is passwordless (eight-digit, ten-minute verification code), uses a hashed single-use challenge, bounded attempts and rate limits, and an encrypted device session.
- Deploy viewer-account-schema.sql, then viewer-email-schema.sql before enabling VIEWER_ACCOUNTS_ENABLED and VIEWER_EMAIL_ENABLED.
- Required secret: VIEWER_EMAIL_SECRET (random >=32 characters); required service binding: VIEWER_EMAIL_DELIVERY. Its internal POST /v1/send must authenticate its caller via the binding, deliver the code to the supplied verified sender infrastructure, return a 2xx only on accepted delivery, never log code contents, and reject other routes. No email provider has been configured. Do not enable without real delivery tests and abuse review.
- Accounts use the existing single active session per viewer ID. Email re-verification can recover access; other devices are signed out. Guest histories are not yet migrated or synchronized; existing backup-key accounts remain separate. Do not promise cross-device watch history or purchase functionality before those integrations are verified.
- No payment, entitlement, or automatic publication feature flag is changed.
- Before release: verify owner login/logout and direct activity/API denials, test actual D1 challenge replay, expiry, throttling, concurrent requests, delivery failures and session rotation, test device UI and check provider limits/costs. Do not deploy the account release while any of these are unverified.

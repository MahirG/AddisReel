# Identity Signature — release gate

The native implementation uses a dedicated Supabase Auth project with email OTP. It must not use Studio administrator credentials or another application's user database.

Before production:
- Allocate a dedicated AddisReel project after confirming plan and cost. No existing project was found in the connected primary account.
- Enable email confirmation, set OTP length to six digits, configure an appropriate expiration and send/verification limits. Configure custom SMTP for real public recipients; the built-in sender is not suitable for production.
- Use the token variable in both confirmation and magic-link email templates. Verify create_user=false cannot create a user.
- Configure ADDISREEL_VIEWER_AUTH_URL and ADDISREEL_VIEWER_PUBLISHABLE_KEY in the Android build environment. Only a public publishable key is allowed. Never expose service_role.
- Test with authorized addresses: new registration, existing sign-in, invalid/expired OTP, resend throttling, verified session restoration after process death, offline recovery, sign-out, and guest path. Check abuse prevention and RLS before adding any cloud data.
- Existing library/history remains installation-local, not account-synchronized. Do not advertise cross-device sync.
- Authentication UI is hidden when configuration is absent. Do not publish 6.3.0 until production setup and end-to-end verification are complete.
- Keep package identity, signing and update delivery unchanged. Friends and messaging excluded.

References: https://supabase.com/docs/guides/auth/auth-email-passwordless and https://supabase.com/docs/guides/auth/auth-smtp

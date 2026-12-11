# Cinema Diamond 9.8.0 — release checklist

Build 133. No new features or new external dependencies.

Automated checks: existing Android JVM and backend tests, signed APK build, and Diamond emulator smoke (fresh onboarding capture, three returning activity launch samples, accessibility-based navigation, compact large-font layout, crash log). The debug onboarding fixture is not a test of account verification. Captures require human visual inspection. Activity launch time is not time-to-interactive.

Required before production promotion: confirm 9.7.8 live manifest; green 9.8.0 standard and Diamond QA workflows; review captured layout; use an authorized dedicated test account for actual email OTP, required profile fields, password login/reset, signout, and restoration; test authorized free and paid playback using test entitlements, weak network recovery, subtitles, fullscreen, gesture boundaries, and episode selection; compare launch, dropped frames, memory and battery on a physical budget Android device. Verify signing certificate continuity and immutable R2 upload using existing release gates. No production publication marker until these gates are reviewed.

Known scope: no database username uniqueness migration; no claims of measured performance improvement until measurement; no new push delivery when app is closed.

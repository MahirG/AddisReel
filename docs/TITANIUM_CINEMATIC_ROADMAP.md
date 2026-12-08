# Titanium Cinematic Signature — implementation roadmap
Source reference: Sakinah release/5.3.0-salawat-journey, AppearanceStudio.kt (blob 7b0e2f16cc50f019882da8c928e7fbc68c25ef71), SignatureDesign.kt, CelestialDesign.kt and TitaniumMotion.kt.
## 1.9.0 / build 28 — Foundation
- Exact Lunar Titanium dark background #101318, surface #232933, accent #D6E2F4, ink #F6F2EA; light base #F2F4F7 and accent #44546C.
- Semantic elevated, navigation, outline and muted roles adapted for WCAG contrast. Black playback canvas preserved.
- Serif headings, sans body 17/26 and 15/23 sp, 12/18/26/32 dp rounded shape system, Ethiopic fallback. No new font binaries.
- Ambient gradient derived from Sakina, fixed accent tint for consistent cinematic surfaces. First-launch dark theme; existing explicit preference remains.
- Existing AddisReel brand mark, playback, catalog, subscriptions, updates, rights and premiere code retained.
## Remaining prompt milestones (not delivered by this commit)
- 1.9.1 Fluid Navigation: compact header, hamburger, floating dock, scroll behavior, accessible vector icons and keyboard/system insets.
- 1.9.2 Cinematic Motion: brand reveal, transitions, haptic and reduced-motion behavior, authentic activity feedback.
- 1.9.3 Immersive Experience: editorial homepage, discovery, details, playback, episode selection, history and all settings/auth/payment surfaces as available.
- 1.9.4 Studio Titanium: integrate independent Studio updater, file-first uploads, processor conversion and duplicate-publication safeguards with advanced backend; standalone package has independent version sequence.
- 2.0.0 Titanium Premiere: full cross-screen QA, native performance measurements, signing compatibility, verified Cloudflare publication.
## Release gates
Run existing Android regression/contrast and backend tests; measure real-device startup, scrolling and playback. No release marker until verification. No backend schema, paid service, logo, signing or production changes in foundation.

## Implemented in source: 1.9.1–1.9.2
- 1.9.1: five destination dock, three action header, real search/premiere/settings/Studio/update routes and localized Discover label. Premium retained until a real Profile exists. Bell opens premieres, not a notification inbox.
- 1.9.2: Android 12+ native mark animation, non-blocking header arrival (520ms first, 240ms repeat), Sakina cubic easing, single-tree non-video page reveal, reduced-motion loading indicators. No fake progress or added player instances. Full-screen extended intro, advanced haptics and per-screen motion polish remain for later visual QA.

## 1.9.3 — Immersive Experience source candidate
- Manual featured carousel, shared lazy recommendation and resume rails, dedicated premiere shortcut; no unsupported popularity ranking.
- Artwork-first movie detail sheet with genuine completion status, bookmark, share and direct episode selection. Compact Library rows and accurate player completion indicators.
- Preserve all original network, signed playback and rights gates. No fake free/premium entitlements or new payment paths.
- Device visual QA, extended intro/haptics, all-surface localization and playback performance benchmarks remain gates. Studio integration and final release still outstanding.

## 1.9.4 — Studio Titanium integration candidate
- Advanced Studio quick-upload and publication-identity source integrated; exact Lunar Titanium tokens, responsive dock, optional advanced fields and reduced-motion CSS. Short MP4 uploads use existing single-object endpoint; large MP4 uploads retain resumable multipart. Processing queue requested after storage confirmation.
- Independent native Studio 2.1.0 Build 5 candidate in feature/studio-v210-titanium, based on published 2.0.2 updater. Native shell restyled; native advanced-catalog protocol compatibility remains a release gate.
- No live D1 migration, publication identity backfill, Cloudflare catalog promotion or new APK publication in this milestone. Non-MP4 private ingestion and perceptual duplicate detection still require integration with the advanced HLS pipeline. Do not deploy before rights/premiere, concurrency, retry, processor and catalog-backfill validation.

## 2.0.0 — Titanium Premiere candidate / Build 33
- Advanced quick uploader accepts 17 common containers (512 MiB/file). Non-MP4 stored as private source.bin, with checksummed multipart and mandatory ready HLS job before publication. FFmpeg runner detects format by content; protocol access restricted to file/pipe. Requires an updated trusted processing host.
- Owner-only per-episode historical fingerprint backfill; new episode publication blocked until other published licensed episodes have registered identities. Exact SHA-256 is not perceptual matching. Large HLS-only legacy packages may need manual review.
- Published direct media uploads blocked; retain signing and existing rights/premiere checks. Concurrent draft allocation, processor leases and media replacement races require further validation.
- Do not deploy schema or Worker, or publish either APK before final CI, catalog inventory and backfill, native Studio protocol compatibility, actual conversion/device tests and compatible signing verification. No new paid services. Extended full-screen introduction, haptics, complete localization and device performance measurements remain incomplete.

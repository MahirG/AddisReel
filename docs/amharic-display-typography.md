# AddisReel Amharic display typography

Based on Liquid Cinema 8.2.0. Display typography only; existing layout, motion and Latin typography remain unchanged.

- Movie, series and catalog title surfaces use Hidase Regular when available.
- The first and every third featured carousel position prefer the uploaded Mulat face. Its filename is Mulat Abay 2 Bold.ttf, but internal metadata identifies Mulat Addis 2 Bold.
- Missing assets fall back to existing Ethiopic platform typography. No font files are included in this source-only change.
- For release, place the exact approved fonts at app/src/main/assets/fonts/hidase_regular.ttf and app/src/main/assets/fonts/mulat_addis_2_bold.ttf.
- Hidase has OS/2 fsType 0x0004; obtain commercial app embedding/distribution permission before packaging.
- Mulat has fsType 0x0000 and declares SIL OFL 1.1. Include its copyright and complete OFL notice in the app distribution.
- Uploaded SHA-256: Hidase 75afb1aa9483e8b81f1f7a5c85fdacc179c361dd482f9b10258e9adb9d58440e; Mulat 596c93cb3e7125f3bbe94e9d86fd03d59498eead4def92b894381e0782822559.
- Test Amharic and English titles, long text wrapping, featured carousel and offline startup before publishing. This branch is not a release.

## Compatibility acceptance criteria

- Native Android support starts at API 24 (Android 7.0), as set in app/build.gradle.kts; no promise for older devices.
- Load local APK assets without network access, cache failed/successful loads, and fall back when the Android font renderer cannot resolve title glyphs. Keep accessibility-scalable sp sizes and avoid synthetic bold/italic.
- Validate on API 24, 29, 34 and 35, including small phones (320 dp), typical phones, tablets, foldables, font scales 1.0, 1.3 and 2.0, and airplane mode. Check long and mixed-script titles and missing or invalid assets. Do not claim device coverage before testing.
- Browser/PWA typography requires a separate web implementation and licensed self-hosted WOFF2 files with @font-face and fallback stacks; test Safari, Chrome, Firefox and Edge. No viewer web font integration is included in this Android branch.

## Release candidate 8.2.1 (versionCode 100)

Production builds now require both exact uploaded fonts (SHA-256 checked) and their distribution notices. Obtain and review the Hidase permission and complete Mulat OFL notice before adding assets. Presence of a notice is only a mechanical gate, not proof of rights. No production marker or promotion is enabled on this design branch. Compile and test, verify the previous release signing certificate and the APK contents, then use the existing controlled Cloudflare publication workflow. Do not publish a fallback-only APK as a font update.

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

# Platinum Cinema batch — release candidate 8.8.0

- Gesture Pro: downward episode-axis swipe minimizes; upward advances; double-tap side zones seek 10 seconds, center retains like. Existing volume/brightness and clean cinema controls retained.
- Infinity Audio: opt-in, eligible unprotected episodes only. MediaSessionService exposes playback controls while the existing Activity-owned player survives screen lock. Closing player, account replacement or task removal ends playback. Requires physical-device tests for notification, screen lock, audio focus, and foreground-service restrictions. Not a process-independent playback service.
- HyperStream: conservative metered startup, earlier unmetered recovery from startup cap, longer recovery stabilization; no measured speed claims.
- Offline Cinema: deny by default. Current rights registry grants worldwide streaming, not offline copies. Explicit offline authorization, durable revocable grants, private encrypted downloads, quotas, expiry and deletion must precede any download endpoint or UI. No offline download feature enabled.
- Subtitle Signature: preferred language and caption size/background for actual text tracks; no invented subtitles or translation. Embedded positioning may override styling.
- Release: no production marker until compilation and on-device lifecycle verification. Existing 8.4.0 production remains live; 8.5.0 signed build succeeded but has not been promoted.

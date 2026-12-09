# AddisReel HyperEncode — Phase 1

A low-cost, single-PC encoder using the current Cloudflare D1 job queue and R2 storage. No new subscription, inbound port, public R2 bucket, or administrator password is required. The host and its network/power costs are not free.

## Architecture

Studio upload → durable job in D1 → authenticated claim by HyperEncode → download source → existing FFmpeg adaptive HLS encoder → verified segment uploads to R2 (master last) → ready status.

The host checks the queue every 12 seconds when idle and drains available work immediately. It backs off to a maximum of 120 seconds when the network is unavailable. This is polling, not actual event-driven dispatch. Future phase: authenticated upload-event wake-up with durable polling fallback, worker leases and attempt fencing, resumable output, and production health monitoring. Do not enable automatic stalled-job retries before fencing exists.

## Windows setup (when a PC is available)

1. Install Python 3 and FFmpeg (ffmpeg.exe and ffprobe.exe on PATH).
2. Obtain this branch's repository files from the trusted GitHub account. Keep the backend/tools directory in a permanent local folder.
3. Obtain the existing scoped PROCESSOR_TOKEN securely from the administrator. Do not use the Studio password, publish the secret, or create a broad Cloudflare API token.
4. In PowerShell, open backend/tools and run:
   ` .\Setup-HyperEncode.ps1 -StartNow `
   The script prompts for the token, encrypts it using Windows DPAPI under the current account, checks prerequisites, and registers a limited per-user logon task. If execution policy blocks scripts, inspect and use a locally approved policy; do not disable system protections globally.
5. Keep the computer awake, signed in, connected and with sufficient free disk. Logs: %LOCALAPPDATA%\AddisReel\HyperEncode\logs\encoder.log.
6. Confirm a real test upload progresses from queued to ready and verify HLS playback. Do not change publication permissions or mark conversions complete by hand.

To stop the task:
`Stop-ScheduledTask -TaskName 'AddisReel HyperEncode'`
Stop any active processing only after considering interruption; inspect stalled jobs before retry.

To remove the autostart task:
`Unregister-ScheduledTask -TaskName 'AddisReel HyperEncode' -Confirm`
Remove the local encrypted credential separately if no longer needed. Rotate the processor token if it may have been exposed.

## Operational limits

- One job at a time per agent. Start one local instance only. Existing server claim is atomic per job, but old API does not have attempt fencing or a cross-job episode lock. Before activating the PC, finish active cloud processing and pause the existing scheduled cloud trigger; avoid parallel processors or duplicate episode jobs until guards are upgraded.
- No automatic requeue of failed or ambiguous claims; interrupted work needs review. Original source retained.
- Keep the current GitHub conversion fallback while no PC is available; it is an interim, bounded workflow and not an unlimited production transcoding service.
- The current runner uses H.264/AAC adaptive HLS, 240–1080 short-edge pixels where source resolution permits, and 2-second segments. Output quality and time depend on CPU, source and connection.
- Publishing is controlled independently by the live server. HyperEncode does not bypass rights or verification.
- Phase 1 does not change live Worker, database, signing keys or APK. Windows task syntax and unit tests are not substitutes for end-to-end PC and production playback validation.

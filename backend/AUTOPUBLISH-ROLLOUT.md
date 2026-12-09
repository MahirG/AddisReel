# AutoPublish rollout (draft)
- Existing licensed, published series only. Explicit owner consent for each already queued conversion; no bulk or retroactive publication.
- Apply auto-publication-schema.sql in staging and set AUTO_PUBLICATION_ENABLED=1 only there. Production remains disabled.
- Owner approval: authenticated POST /v1/admin/processing-jobs/:job/auto-publication with {"confirm":"PUBLISH_WHEN_VERIFIED"}. DELETE cancels an approved intent.
- Processor ready callback attempts publication; authenticated processor POST /v1/processor/jobs/:job/reconcile-publication allows safe retries.
- Remaining before production: freeze mutable draft media while approved and verify concurrent upload/approval/rights-revocation races; add positive D1 transaction integration tests and Studio consent controls; configure reliable retry scheduling and verify runtime limits on long HLS packages. Review identity registry backfill and scheduled releases. No automatic release until these are complete.
- Do not alter screenplay, catalog rights, or current release signing. Android version intentionally unchanged until an approved verified release.

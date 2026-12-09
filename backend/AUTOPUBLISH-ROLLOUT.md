# AutoPublish rollout (draft)
- Existing licensed, published series only. Explicit owner consent for each already queued conversion; no bulk or retroactive publication.
- Apply auto-publication-schema.sql in staging and set AUTO_PUBLICATION_ENABLED=1 only there. Production remains disabled.
- Owner approval: authenticated POST /v1/admin/processing-jobs/:job/auto-publication with {"confirm":"PUBLISH_WHEN_VERIFIED"}. DELETE cancels an approved intent.
- Processor ready callback attempts publication; authenticated processor POST /v1/processor/jobs/:job/reconcile-publication allows safe retries.
- Owner consent dashboard is available in the staged Worker. Worker-mediated mutations and reconciliation share a per-episode D1 lock; queued/processing/ready conversions prevent owner media replacement. Approved jobs prevent requeue and metadata edits until canceled. Lock records deliberately do not expire: confirm all writers have stopped before manual recovery of a stranded lock.
- Remaining before production: verify real D1 transaction and concurrent R2-write/rights-revocation races, processor attempt fencing (old processors must not write after requeue), direct R2 write permissions, reliable retry scheduling, and runtime limits on long HLS packages. Review identity registry backfill and scheduled releases. No automatic release until these are complete.
- Do not alter screenplay, catalog rights, or current release signing. Android version intentionally unchanged until an approved verified release.

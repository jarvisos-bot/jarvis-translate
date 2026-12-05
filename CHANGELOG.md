# Changelog

## 0.8.0-local-development — isolated Claw acceptance passed

- Phone-only architecture; remove Translate-specific server, API-key/Google enrolment, polling and obsolete tests from active tree. Preserve complete legacy branch b15761d.
- Encrypted local archive, ordinary message revision/deletion state, exact duplicate protection, group scope and on-device owner briefing. Local models preserved.
- Explicit same-device pairing setup guidance; no working transport, code or live WhatsApp pairing yet.
- Source comparison and release gates in docs/direct-client.md.

Prior changelog: legacy-server-v0.7.3.

- Offline signed build and 17 unit tests passed. Actual Claw native encrypted archive/revision and selector acceptance passed. Direct linked-device transport, live notifications and connected Fold5 release remain outstanding.

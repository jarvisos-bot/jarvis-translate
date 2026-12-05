# Changelog

## 0.8.0-local-development — isolated Claw acceptance passed

- Phone-only architecture; remove Translate-specific server, API-key/Google enrolment, polling and obsolete tests from active tree. Preserve complete legacy branch b15761d.
- Encrypted local archive, ordinary message revision/deletion state, exact duplicate protection, group scope and on-device owner briefing. Local models preserved.
- Explicit same-device pairing setup guidance; no working transport, code or live WhatsApp pairing yet.
- Source comparison and release gates in docs/direct-client.md.

Prior changelog: legacy-server-v0.7.3.

- Offline signed build and 17 unit tests passed. Actual Claw native encrypted archive/revision and selector acceptance passed. Direct linked-device transport, live notifications and connected Fold5 release remain outstanding.

- Fold5 v0.8.0 archive and group-selector acceptance passed.
- Pinned dual-ABI native dependency probe built and verified. Actual account connection remains unimplemented.
- 0.8.1: remove all application screenshot restrictions per explicit owner correction. No screenshot block is enabled on any app screen. Native navigation regression passed on installed Fold5 v0.8.1. Native ARM64 dependency probe also passed. No genuine pairing code yet.

- 0.8.2: isolated, user-operated test-account link request, local code display, memory-only session and explicit consent. Three offline native tests, dual-ABI native library and 17 Android unit tests passed. No actual linking code generated or verified. Persistent session and live group receive transport remain outstanding.

- 0.8.3: accept the pinned library's documented four-plus-four hyphenated code response, distinguish safe error categories and test the actual temporary database schema offline. Six native host tests pass. Live pairing remains unverified.

- Pending source correction: distinguish intermediate PairSuccess from authenticated connection. Owner reported official WhatsApp link failure; end-to-end acceptance remains blocked. No account retry or session persistence.

- 0.8.4: compact pairing display with code and user-tapped Copy code at top. Local encrypted UK/Ecuador number presets with explicit two-line clipboard import, edit/save and manual test-account confirmation. No screenshot restrictions or automatic retries. Clipboard contains eight characters without the display separator and uses the Android sensitive-clip hint where available. No account credentials or real numbers committed. Live authentication remains unverified.

- Unreleased: isolate temporary pairing state from Android activity recreation. 33 unit tests and actual Claw recreation fixture passed. No live adapter included in fixture APK; no Fold5 update or authenticated connection claimed.

- Unreleased: bounded native pairing stage trace and sanitised Android lifecycle diagnostics; seven host tests and 35 Android unit tests passed. Not installed; live authentication remains unresolved.

- 0.8.5-local-diagnostic: deployed verified Fold5-specific ARM64 QA update with retained screen state and bounded credential-free diagnostics. Native accessor and local phone acceptance passed. Live authentication remains unresolved.

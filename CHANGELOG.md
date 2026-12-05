# Jarvis Translate changelog

## Unreleased
- Implemented isolated device-enrolment registry and Android Keystore proof-of-possession component. Seven cryptographic/lifecycle regression tests and native Claw Keystore proof acceptance pass. Live administrator adapter, HTTPS integration and app enrolment remain unimplemented.
- Group selector: exact descriptions, versioned original avatars, newest visible message first, owner-focused 24-hour source extracts beneath each group, missing-data labels. Distinct QA/Demo/production labels. Synthetic backend and native Claw selector tests passed; live metadata remains unverified.
- Prioritise queued text globally within the existing single inference lane, bound audio fairness to three attempted texts when audio is eligible, rotate sources and shorten backlog wait without busy-spinning. New mock-only scheduling tests pass; actual-model latency rerun remains pending.
- v0.7.2 development: adaptive foreground polling (3 s active, 10 s idle, 30 s power-limited/offline, exponential failure backoff up to 120 s), conservative battery/thermal guard, notification permission/channel handling, no redundant background requests during foreground polling, and skip unchanged notification-state writes. 27 unit tests passed; actual isolated Android notification posting and battery constraints passed on both Claw and Fold5. Live enrolment, connected arrival testing, idle energy profiling and screen-off push delivery remain outstanding.
- Initial automatic foreground local fallback for delayed or failed server inference, with opt-out and existing safety limits; five new policy tests, 23 Android unit tests total. Connected fallback and recovery are not accepted yet.
- Documented owner-required non-expiring, explicitly revocable credentials and device approval enrolment. Synthetic non-expiring key regression passed; no live credential issued.
- Installed a project-scoped Herdr control panel in Claw Android QA, with outstanding work, recommendation decisions, README, changelog and deterministic QA.
- Fixed Windows SQLite test-fixture connection cleanup; 17 tests discovered, one platform-specific skip per OS, remaining tests passed. POSIX private configuration continues to fail closed on unsupported platforms.
- Added conditional phone-local and mainland Ecuador timestamps for text and voice messages, preserving the UTC source instant.
- Fixed foreground arrival observation and initial revision refresh, respected notification opt-in, and bounded JSON response size. v0.7.1 development build: 18 Android unit tests passed, including six timestamp tests. Claw native text and voice timestamp views passed, along with actual Whisper Base and text inference. Fold5 v0.7.1 isolated native-view and actual model acceptance also passed (text 287 ms, Spanish audio 1635 ms, English audio 1282 ms). Live authentication and connected-app acceptance remain outstanding.

## 0.7.0-development - 2026-12-05
- Replaced mobile Whisper Tiny with multilingual Whisper Base INT8 (161 MB download).
- Added x86-64 alongside ARM64 to the isolated acceptance build.
- Claw emulator: actual model downloads, Spanish text (159 ms), Spanish audio (2184 ms), English audio (1355 ms); all three synthetic checks passed.
- Fixed acceptance-runner validated unmetered Wi-Fi readiness check. Preserved the mobile download guard.
- Claw project space, Herdr terminal and strict SSH route verified. Fold5 has not yet passed this build.

## 0.6.0-development - 2026-12-05
- Automatic local backend worker, scoped arrivals protocol, retry and deduplication; managed loopback service.
- Local OPUS-MT and Whisper Small backend benchmark: Spanish voice best 7.17 s versus original 119.73 s; actual synthetic managed-service tests passed.
- Fold5 v0.6 model download and text test passed (227 ms), Spanish speech failed accuracy (Tiny misheard eight). Do not treat v0.6 as accepted.

## Earlier development
- Read-only bilingual group UI, encrypted session storage, separate mock group, downloadable local models and manual local processing fallback.
- Public v0.2.0-preview is not a usable live release. Production gateway, credential, real group scope and notification acceptance remain outstanding.

## 0.7.4-server-signin-qa

- Restore Google sign-in entry and existing API-key entry with fail-closed endpoint configuration.
- Validate scoped access and update response before encrypted session persistence; ignore stale results and show categorised errors.
- 34 Android unit tests passed; signed isolated acceptance APK verified. Production gateway and live authentication remain outstanding.

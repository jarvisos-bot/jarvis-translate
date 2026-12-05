# Jarvis Translate — phone-only Android client

Read-only Spanish/English translations, voice transcription, owner briefings and local history for explicitly selected WhatsApp groups. The goal is to remove all dependence on a continuously running personal server. WhatsApp's own network is still required for receiving new messages.

Current development build: 0.8.0-local-development. Local encrypted archive, revision tracking, local models and group UI are implemented; direct WhatsApp transport and live phone-number pairing are not implemented. No real WhatsApp credentials or conversation data are bundled. The isolated QA app can open synthetic archive examples; production must not invent live groups or linking codes.

## Build

JDK 17+, Android SDK 36, Gradle 8.11.1. Fetch the pinned speech runtime using the existing documented fetch script. Use `gradle :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest -PacceptanceTest=true` for isolated development acceptance. The `.acceptance` app is separate from the future connected package. Old server and demo build flags are rejected. No API keys or JarvisAuth required by this architecture.

## Controls

- Receive-only app interface; no WhatsApp composer, reply, reaction, read receipt or membership controls.
- Real transport must be independently reviewed for protocol-side behaviour before linking; necessary protocol delivery acknowledgements are not the same as user-visible read receipts. Do not claim read-only compliance solely from UI controls.
- Explicit group selection, private encrypted content, observed revisions and optional retained ordinary-message history. Exclude view-once and disappearing messages. No recovery claims for content never received. No broad archive of unselected groups.
- Keep all injected messages within isolated synthetic fixtures; first live test on a dedicated test account, with user-performed WhatsApp linking.
- Local ML Kit and Whisper Base. Pause expensive inference at low battery, in battery saver, when thermally constrained or when not interactive. No idle server polling. Future transport background use must be measured, not assumed.

## Project control

See [direct client evaluation](docs/direct-client.md), [device acceptance](docs/device-acceptance.md), [release readiness](docs/deployment-readiness.md), [project board](docs/project-board.json), [changelog](CHANGELOG.md), and [Herdr project panel](tools/herdr-project-panel/README.md). The retired server code, tests and prior documents are preserved in verified Git branch `legacy-server-v0.7.3` at b15761d. No existing infrastructure bridge, server data or phone installations were deleted by the refactor.

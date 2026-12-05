# Jarvis Translate (Android)

Read-only bilingual group conversations: original text or voice transcription first, English immediately below, identifiable senders, timestamps and original audio playback. English originals are not duplicated. Every text and voice message uses the phone timezone; mainland Ecuador time is shown separately only when its date/time differs. No message composer, sending, reactions, read receipts or WhatsApp account operations.

This is an early client, not a live service. A separate private gateway, app-specific JarvisAuth registration, signed APK and end-to-end access tests are required. No live conversations, group names, member names, account allowlists, credentials or production configuration are in this repository.

## Build

JDK 17+, Android SDK 36, Gradle 8.11.1. Configure your own HTTPS endpoints:

```
gradle :app:assembleDebug -PauthBase=https://auth.example.org -PapiBase=https://translate.example.org
```

An unconfigured build fails closed at sign-in. It does not contain a demo authentication bypass. The Google account chooser uses Android Credential Manager and a server-issued nonce. Session storage uses Android Keystore AES-GCM; no chat cache is retained. See [private gateway contract](docs/gateway.md) and [notification design](docs/notifications.md).

For a separate synthetic preview build, see [demo documentation](docs/demo.md). API-key sign-in in the regular app validates a scoped key against the private gateway before storing it; it is not a substitute for server authorization.

## Project control and QA

- [Project board](docs/project-board.json): evidence-backed completed checks, outstanding release gates and prioritised recommendations.
- [Changelog](CHANGELOG.md): verified changes, versions and limitations.
- [Device acceptance](docs/device-acceptance.md): Claw emulator first, then Fold5. A successful build or model test is not full connected-app acceptance.
- [Deployment readiness](docs/deployment-readiness.md): separate approved production access and release workflow.
- [Project panel](tools/herdr-project-panel/README.md): project-scoped Herdr mod, saved recommendation decisions and deterministic audit.

The normal development policy is to discover concrete breakfixes, fix eligible defects, run regression tests and record evidence. Proposed changes needing an owner decision are kept separate from defects. A recommendation approval is not a credential grant, ACL modification, device pairing or production release approval. Do not bypass authentication or other controls. Routine QA should use deterministic checks rather than paid AI tokens.

- [Device enrolment design](docs/device-enrolment.md): server-issued non-expiring keys, preferred first-launch administrator approval, individual revocation and explicit read-only scopes. Includes a tested isolated registry and Android device proof component; not a deployed login endpoint.

### Build identity

The connected app package is `com.jarvis.translate` (Jarvis Translate). `com.jarvis.translate.acceptance` is the isolated Jarvis Translate QA package; its test runner is separate and not a second user app. `com.jarvis.translate.demo` is Jarvis Translate Demo, a fictional offline preview. Old installed previews may retain their previous labels until updated or explicitly removed. Only an authorised connected package can display genuine WhatsApp group metadata and messages.

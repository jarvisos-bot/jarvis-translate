# Jarvis Translate (Android)

Read-only bilingual group conversations: original text or voice transcription first, English immediately below, identifiable senders, timestamps and original audio playback. English originals are not duplicated. No message composer, sending, reactions, read receipts or WhatsApp account operations.

This is an early client, not a live service. A separate private gateway, app-specific JarvisAuth registration, signed APK and end-to-end access tests are required. No live conversations, group names, member names, account allowlists, credentials or production configuration are in this repository.

## Build

JDK 17+, Android SDK 36, Gradle 8.11.1. Configure your own HTTPS endpoints:

```
gradle :app:assembleDebug -PauthBase=https://auth.example.org -PapiBase=https://translate.example.org
```

An unconfigured build fails closed at sign-in. It does not contain a demo authentication bypass. The Google account chooser uses Android Credential Manager and a server-issued nonce. Session storage uses Android Keystore AES-GCM; no chat cache is retained. See [private gateway contract](docs/gateway.md) and [notification design](docs/notifications.md).

For a separate synthetic preview build, see [demo documentation](docs/demo.md). API-key sign-in in the regular app validates a scoped key against the private gateway before storing it; it is not a substitute for server authorization.

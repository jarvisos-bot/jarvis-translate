# Native dependency probe (not a WhatsApp client)

This offline-only probe verifies compilation/binding of the reviewed, pinned WhatsMeow module. It exposes build metadata and a public configuration contract, not an account connection, pairing code, message receiver, sender, history downloader or credential store. Never install a third-party client, copy a live session or generate a production code as a substitute for this test.

Build dependencies: Go 1.27.4, gomobile and gobind v0.0.0-20261202152028-1141fba19917, Android NDK 28.2.13676358, Android API 28 or later. Use the official Go checksum database and existing accepted Android SDK licenses. No global SDK licence changes.

Host test: `GOTOOLCHAIN=go1.27.4 GOMAXPROCS=2 go test -p=2 ./...`.

After the pinned NDK and tools are installed, an Android build can use `gomobile bind -target=android/arm64,android/amd64 -androidapi=28 -o build/transport-probe.aar .` with the pinned Go version and Android SDK/NDK environment. Verify both native ABI entries and the Java binding before any further transport integration. A probe build alone cannot issue a pairing code.

Use `ANDROID_HOME=/opt/android-sdk-scale ./build-android.sh` for the pinned dual-ABI build. `GOFLAGS=-buildvcs=false` avoids Go VCS stamping of gomobile temporary source directories; dependency versions remain locked by go.mod/go.sum. Optional isolated Android acceptance: add `-PnativeProbe=true` to the acceptance Gradle invocation, then run the instrumentation argument `native_probe_only=yes`. This flag is forbidden in non-acceptance builds. JNI checks are not evidence of a live pairing or a receive-only connection.

# Local architecture device acceptance

Legacy v0.7.3 tests and results remain on `legacy-server-v0.7.3`. The new local architecture must be tested independently. Build success and synthetic archive acceptance are not live WhatsApp connection acceptance. Claw emulator first; Fold5 only after an appropriate build and approved linking flow. Test ordinary synthetic message revisions, observed deletions, missing originals, replay, exclusion of unselected and ephemeral content, encrypted archive reopening, local briefing and native rendering. Real phone-number linking, audio downloads, actual notifications and background operation require a verified transport and a dedicated test account. No test activity in live groups.

## 0.8.0 isolated Claw acceptance (2026-12-05)

Offline Gradle build succeeded after pinning the previously cached AndroidX core/tracing/annotation versions. All 17 active unit tests passed (9 archive policy, 6 timestamp, 2 power). Signed APK hashes were verified against the Claw copies before installation. The app and instrumentation APK installed successfully. `archive_test=yes`, `group_selector_test=yes`, `group_selector_only=yes` returned instrumentation status PASS. Verified encrypted content persists across database close/reopen, original/edit versions and deletion timestamps, duplicate suppression, no recovery of content never received, unselected/ephemeral exclusions, and current owner briefing excludes deleted messages. Group order, inline brief, exact fixture description and bitmap rendering, missing image label, mock badges, narrow/wide layout and click passed. Encryption covers archive content and keyed identifiers, not all SQLite ordering metadata. This run did not retest live notification delivery, actual voice note acquisition, live pairing or transport. The Fold5 remains on the older isolated build (15% battery); its existing authorised debugging connection works and no new pairing was performed.

APK SHA-256: c06b6e8ca802beee7e685eac298861484ddb91a27d0546c54378bffed18a980c. Test APK SHA-256: 36f9c32a28b2470a12ef22aed1407c162fd91c76da1a0aac9c634502bc4ded83. Claw evidence: acceptance-v080-archive.log.

## Fold5 v0.8.0

Signed APKs installed through the existing authorised Fold5 connection. Native archive and group-selector instrumentation returned PASS with the same synthetic-only results as Claw. No live data, model downloads or account pairing.

## Screenshot handling — owner correction, 2026-12-05

The owner did not request screenshot restrictions and explicitly requires normal screenshot behaviour on every Jarvis Translate screen. Remove the application's FLAG_SECURE setting entirely, including group lists, conversations, model tools, and setup. Do not introduce or enable additional restrictive UX features without approval. Official WhatsApp and operating-system policies remain unchanged. The 0.8.1 source scan verifies no application screenshot restriction remains. Native window regression covers groups, disconnected setup and model navigation. Installation and device acceptance must be read back separately.

Fold5 v0.8.1 installed and read back. Instrumentation status PASS: screenshot capture allowed on groups, setup and model screens; unavailable-code label; actual JNI loaded pinned Android ARM64 library and verified its offline configuration contract. No application screenshot restrictions remain in active source. No real connection API is exported. Signed APK SHA-256 `461e762f7e0a94048f87804bccfbc9bc76364982ff5acfbf51136d71fc04b50e`; test APK SHA-256 `a96ce8efa2f5c3e1321dec3b75bf7a7b26a681a53dbba27c36e56e597a6f9197`. Native x86-64 runtime not yet tested.

## v0.8.3 code-format regression

Source review confirmed the pinned library returns XXXX-XXXX. The old validator rejected the documented hyphenated form. The exact format mismatch is fixed; six native host tests and 20 Android unit tests passed. The native library and signed acceptance APK compiled. Device acceptance now exercises the actual upstream temporary database schema offline. No live request or linked-device credential was obtained by automation. Device installation and test result must be read back separately.

## 0.8.3 pairing milestone

The signed v0.8.3 build was installed on Fold5 and offline native acceptance returned PASS, including the actual temporary database schema. The owner subsequently supplied a screenshot showing official WhatsApp processing a manually entered linking code. This supports an owner-reported real code request and submission, not confirmed successful authentication. Do not record the code, phone number or screenshot in project files. The current temporary experiment intentionally disconnects and discards local session data on completion; it does not provide a connected group reader. No account action, new request or device restart performed during the current linking attempt. The owner must confirm the terminal state locally and remove any experimental linked device.

## Final result of v0.8.3 manual linking attempt

Owner screenshot shows official WhatsApp reporting Could not link device while the experimental app reported Pairing test completed. This is a failed end-to-end acceptance. The pinned library QRChannelSuccess maps to PairSuccess, whereas Connected confirms an authenticated server connection. The experiment intentionally ends at the handshake and discards the memory-only session, so an authenticated connection was not established or verified by the app. Ending at that event may contribute to the failure, but the exact reason is not established. Source status now states that authentication is unverified rather than claiming success. No reconnect, repeated linking request, credential persistence, or account reads were attempted. The installed APK remains v0.8.3 until separately tested and updated; source changes are not installation evidence. Check official Linked devices and remove any experimental entry.

## 0.8.4 code and number shortcuts

Six native host tests and 26 Android unit tests passed; the signed acceptance build succeeded. The new layout puts the current code and Copy code above the saved number controls. Clipboard data contains exactly eight characters with no separator; invalid/absent codes cannot be copied. Saved-number validation and encrypted preference persistence use synthetic fixtures. The actual user numbers must be entered or pasted locally once; no real number is committed or configured remotely. Device acceptance will be recorded separately. No live linking request made.

Fold5 v0.8.4 installed and read back after transfer retry. Native offline acceptance PASS: code copy payload, code-first layout, encrypted synthetic saved-number fixture, temporary schema, consent, invalid input, screenshots enabled. Actual clipboard paste into WhatsApp and live authentication were not tested. The two real presets still require local save.

## Isolated lifecycle regression (Claw)

Second owner-reported live link failure on 0.8.4. `LinkAttemptSession` retains the bounded in-memory attempt through a retained ViewModel; activity destruction during configuration change detaches UI only. Actual activity recreation tested on the Claw emulator with a synthetic handle and no account adapter. Instrumentation status PASS: same session, one request, no duplicate or cancellation on recreation, simulated rejection is terminal and disables code copy. 33 Android unit tests passed. Both signed APKs matched their hashes; inspected the fixture APK and confirmed no native Go account adapter. App SHA-256 `6b2e3f5a4e01286e2ce0bda5b570c6034ca4dc8e5e8d3001fecdd0bf2e242ce9`; test APK SHA-256 `9ac5633d87b4537d1212520186e3bec0778efcb513c342f6f8405ea4c4ba1846`. Claw evidence `acceptance-lifecycle-fixture.log`. This is not live authentication acceptance or a Fold5 release. The existing experiment still terminates after the handshake; official rejection is unresolved. Fold5 remains on 0.8.4, no further live requests.

## Pairing diagnostic source

Added bounded in-memory native stage trace and fixed-category Android `JarvisLinkDiag` logging of observed state transitions and screen attach/detach/exit. Trace records local disconnect initiation and cleanup, not raw transport errors, phone numbers, pairing codes or message data. Seven native host tests and 35 Android unit tests passed. Android diagnostics APK integration and live trace collection remain unverified. A terminal event arriving after explicit cancellation or expiry may not be observed by the detached UI. Fold5 remains 0.8.4; current app process alive and sampled Android events included no app crash or ANR. This does not establish the cause of owner-reported live linking failure. No further live attempt initiated.

## 0.8.5 Fold5 diagnostic deployment

Owner explicitly requested an update. Built ARM64-only signed acceptance APK using `-PacceptanceTest=true -PnativeLinkTest=true -PqaAbi=arm64-v8a`; default dual-ABI support retained. 35 Android unit tests and seven native host tests passed. Installed in place and read back version 0.8.5-local-diagnostic. Actual phone instrumentation PASS: native diagnostic accessor idle trace empty, code layout and copy payload, encrypted saved-number fixture, temporary schema, explicit consent, invalid input, screenshots allowed. `JarvisLinkDiag` emitted a sanitized screen_attached event. APK SHA-256 `dccead255ca88c18626c22be2eca7235a97933fa67ad4534fd304c18d61716de`; test APK SHA-256 `9b6022aec84f0523d978d028a5e5e34bd33604d94a4fbf54671cc4c0c933d3b2`. No live linking request performed. The current temporary native experiment still ends at the handshake, so authenticated connection and actual group reception remain blocked. Diagnostic installation is not connected-release acceptance.

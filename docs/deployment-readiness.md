# Managed backend — deployment readiness

`server/service.py` is a runnable loopback-only service entrypoint accepting an existing approved private configuration. It does not provision users, issue access keys, register group ACLs, install system services or expose public ports. It uses the tested local Whisper and OPUS-MT providers. The synthetic acceptance harness starts it as a child process with an isolated temporary database and ephemeral test-only credential. Both sources share one inference lane and model instance; their source, cache, media roots, scopes and IDs remain separate. Requests have a concurrency limit and socket timeout. Keys support optional expiry and disable state; managed processing skips groups without an active configured credential. Configuration must be a private regular file and must not be a symlink. The current key configuration is read on startup: rotation/removal requires a controlled restart; do not claim dynamic revocation. In-flight inference can finish after expiry; access is checked on subsequent requests. No live configuration or credential is included in the repository.

## Evidence

- `python3 -m unittest -v test_gateway.py test_worker.py test_routing.py test_service.py`: 16 tests, including expired and disabled keys, unapproved worker scope, isolation and startup configuration checks.
- `test_service_real.py`: actual process startup, scoped HTTP access, rejection of invalid access and write operations, automatic processing of three new synthetic records in two independent sources, arrival-ID deduplication and clean process shutdown. Real Whisper Small and OPUS-MT inference in a network-disabled 1.5 GiB / 2 CPU test container. No live data or external inference calls.

## Required before live operation

1. An authorised administrator must provision the real application identity and explicit read-only group scope through the approved access-control workflow; do not substitute a test credential, expose the collector, or change its permissions to get around a blocked operation. Confirm delivery and rotation/revocation of the app credential through an approved channel. The runtime needs that separately provisioned policy and private configuration.
2. Review the collector read-only mount, separate writable cache, least-privilege service identity, resource and retention policies, concurrency/rate limits, TLS ingress and operational supervision. No ingress or system-service deployment has taken place. The development key configuration is static and not an integrated JarvisAuth policy backend. The exact production auth mechanism remains a release blocker.
3. Validate the actual live group scope and negative access checks through the deployed TLS endpoint before connecting the app. Recheck credential expiry, revocation and isolation after deployment. Do not ship a production APK with a blank API endpoint or a built-in credential.
4. Reconnect the Android device through authorised Wireless debugging, run the isolated model acceptance test, then test newly injected synthetic arrivals exclusively through the separate mock group in the installed connected app and actual notification delivery. Claw and Fold5 v0.7.1 isolated native-view and actual model acceptance have passed; connected-app acceptance has not. Real-time push, automatic route execution and contextual annotations remain incomplete.
5. Publish a signed connected release only after the acceptance gates pass. The existing public preview is not a functional connected release.

## Known limits

The HTTP server is intentionally loopback-only and has not been assessed as a production Internet-facing service. Polling still scans scoped history and needs scale/retention work. A single sequential inference lane limits resource usage but can delay text behind long audio; the burst test showed this. The runtime requires a supervisor to enforce a hard termination deadline if native inference hangs. The local language detector may reject short or ambiguous inputs; do not silently label these as translated. The three-record smoke test is not a comprehensive accuracy or load test.

## Application credential lifetime

Owner decision (2026-12-05): QA and production application keys must have no automatic expiry. Omit `expires_at` when an authorised administrator provisions these keys. Keep explicit disable/revoke and replacement, least-privilege scope, secure delivery, and rejection of invalid or previously expired credentials. This policy does not issue a credential, grant access, or change existing identities. The current static configuration requires a controlled restart for changes; production revocation must be verified.

Preferred enrolment design: [device approval](device-enrolment.md). This is not an implemented production auth path.

## Bridge diagnostic — 2026-12-05

The documented collector health endpoint returned HTTP 200 with status ok. WhatsApp watchdog and collector mount guard last runs returned success. The watchdog probes the bridge gateway health inside its container; that port is not a documented host listener. Direct container status and journal inspection are unavailable to the current execution identity. No evidence identifies the bridge as the cause of missing approval UI. The Translate gateway has no listener, and the installed acceptance build intentionally has no live API configuration. A bridge restart would not implement device enrolment. The actual first-launch device request, approved administrator interface and private TLS gateway are the critical path; do not display a synthetic pending-approval state as a genuine request.

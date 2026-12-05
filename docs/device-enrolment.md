# Device enrolment and approval — required connected release design

Owner requirements, 2026-12-05: either generate a key on the authorised server for manual sign-in, or let a newly installed phone request approval from the server or an already enrolled authorised administrator phone. Prefer device approval. QA and production application credentials have no automatic expiry; they are individually revocable and replaceable. This design does not issue credentials, change existing permissions or deploy a live authentication service.

## New device

1. The signed app creates a random installation UUID and a hardware-backed Android Keystore key pair where supported. The UUID and device description are identifiers, not authentication secrets.
2. Via the approved HTTPS enrolment service, submit a pending request tied to the device public key. A short-lived, single-use server challenge and device signature prove possession. Display the device name, UUID/fingerprint and a human-verifiable request code. The pending phone has no access to group data. Limit request rate and pending records.
3. An authenticated server administrator, or another enrolled phone explicitly granted device-approval permission, reviews the request, compares the displayed fingerprint/code, chooses the approved read-only scope and approves or rejects it. Normal read-only credentials must not grant approval privileges. The first administrator must be established through the existing authorised administrative workflow; there is no automatic first-device trust or self-approval.
4. After approval, the requesting phone proves possession again and obtains a unique server-issued high-entropy credential over TLS. Store the credential encrypted with Android Keystore; store only its verifier in the server credential store. Do not place a credential in public source, logs, screenshots, the project board or a built APK. One-time challenges and pending enrolment requests may expire; the issued application key does not expire automatically.
5. Display the approved device in an administrative device list with label, scope, approval record, last-seen status and explicit revoke/replace action. An ordinary phone can see its own connection state. Approval of additional phones requires separately authorised administrative permissions.

## Manual sign-in alternative

An authorised administrator can issue a unique key, reveal it once through an approved administrative interface, and securely transfer it to the intended phone. No automatic expiry; individual revocation and replacement are mandatory. Never use a test key or a bare UUID to authenticate a production user.

## Access and acceptance boundaries

Keep all group retrieval read-only. Real application access is limited to exactly three approved live staff groups and one separate mock group. QA-only scope is mock only. All injected arrivals, translation tests and notification tests use the isolated mock group. Neither device enrolment nor administrative approval may give the app any WhatsApp send, reaction, read receipt or membership functionality.

Before release, independently test pending/denied/approved/revoked states, incorrect device proof, replay, invalid or cross-app credentials, unauthorised approvers, concurrent claims, scope enforcement, lost/reinstalled devices, secure credential storage, explicit revocation, and server-primary/local-backup processing plus notification recovery. A successful request must not grant access until authorised approval and successful proof of possession. No credential or permission is issued by this document. The live enrolment/API gateway and its approved administrator interface remain deployment blockers.

Owner requested initial enrolment of the Fold5 and Claw emulator. Treat this as the requested device list and approval intent, not as a completed server-side approval. The emulator uses a mock-only QA scope; the Fold5 is intended to use the approved three live groups and mock group. No enrolment service or credentials have been deployed.

## Implemented components and remaining integration

`server/device_enrolment.py` is an isolated SQLite reference component, not a deployed authentication endpoint. It validates P-256 SPKI public keys and ECDSA/SHA-256 signatures, binds separate single-use register and claim challenges to request UUID, installation UUID and public-key fingerprint, and enforces explicit administrator decisions through a required injected authorizer. No default administrator exists. Issued credentials are stored only as SHA-256 verifiers with the explicitly approved group set; changing a named scope cannot silently widen an existing credential. Requests/claim challenges expire, credentials do not. Concurrent claim attempts are transactionally single-use. The registry must use a separate private database, never the collector. The implementation has no HTTP listener or live configuration. Production needs an approved administrator adapter, TLS endpoints, caller authentication, per-caller request limits, bounded registry maintenance, private database ownership, audit and integration with the existing scoped read-only projection. `DeviceIdentity.kt` implements persistent Android Keystore P-256 signing and installation identity. This is not yet wired into a live request screen or transport.

Proof encoding is US-ASCII, LF-separated fields with no trailing LF: `jarvis-translate-device-v1`, purpose (`register` or `claim`), request UUID, installation UUID, lowercase SHA-256 DER-public-key fingerprint, and base64url challenge without padding. The signature is DER ECDSA/SHA-256. Seven synthetic-only backend tests passed, including real signatures, invalid signer, replay, pending/denied states, time bounds, concurrent claim, revocation and persistence. No real credentials were issued.

The Claw emulator passed native Android Keystore signing, stable installation identity and proof-purpose binding. This validates the Android proof component locally, not the complete HTTPS request/approval/claim exchange. Hardware-backed storage was not independently attested.

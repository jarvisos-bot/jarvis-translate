# Phone-only release readiness

No continuously running personal server, JarvisAuth, API-key issuance, or Translate gateway is required by the new design. The separate existing estate WhatsApp bridge is not modified or removed.

The active application currently has a local encrypted archive and a truthful disconnected setup screen. A real linked-device protocol transport is absent. Never present mock linking codes, synthetic groups or a successful build as live acceptance.

Required: reproducible audited native binding, dependency and licence review, no user-visible outgoing actions or read receipts, explicit selection of groups and retention, persistent encrypted credential storage, private media lifecycle, real phone-number pairing using a dedicated test account, actual receive/edit/delete events, metadata, voice transcription, notifications and battery tests. Link confirmation must be performed by the account owner within official WhatsApp; do not remotely submit codes or copy existing sessions. See direct-client.md.

Legacy server implementation and evidence are preserved on `legacy-server-v0.7.3` (b15761d). No infrastructure changes or live account permissions are authorised by this source refactor.

## Authentication evidence gate

`python3 -m unittest discover -s tests -p test_auth_acceptance.py -v` tests the offline authentication evidence contract. `scripts/project_audit.py` checks the recorded sanitised Fold5 trace. It fails end-to-end acceptance because local disconnect begins at the intermediate handshake, before authentication. Synthetic successful sequences cannot pass live acceptance. This verifier does not authenticate, implement a live transport, grant permissions, or approve a release. The actual authenticated connection and verified data scope remain blocked.

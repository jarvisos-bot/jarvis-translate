# Private gateway contract (not deployed)

Register a separate native application `jarvis-translate` with JarvisAuth. Verify the Google ID token signature, audience, issuer, expiry, nonce and verified email. Authenticate each private API request server-side and enforce an application-specific verified identity and explicit group ACL. Deny by default; revoke sessions on ACL changes. Do not trust a caller-supplied email or identity header. Do not grant access to the entire collector. The gateway has no generic proxy and no outbound WhatsApp credentials, routes, send, read receipt, reaction or membership operations.

- `POST /api/native/google/challenge` on the auth server: `{app,device_key}` -> `{nonce,server_client_id}`.
- `POST /api/native/google/exchange` on the auth server: `{app,device_key,nonce,id_token}` -> `{session_token}`.
- `GET /v1/groups`: `{groups:[{id,name}]}`. Opaque IDs of explicitly authorised groups only.
- `GET /v1/groups/{id}/messages?before=...`: `{messages:[{sender,timestamp,kind,language,original,english,status,audio_id}],next_before}`. Oldest-to-newest within page. Original text or original-language transcript plus English translation; preserve sender metadata. Do not guess identities. Mark pending or failed transcription explicitly.
- `GET /v1/audio/{id}`: authorised original audio, no redirects, private no-store response. Recheck attachment group ACL.
- `GET /v1/updates`: `{revision,has_new_messages}`. Opaque revision of newly received or processed messages in the authorised scope only; no message content.

Use a read-only source connection to the collector, isolated service identity, local speech recognition with automatic language detection, then approved translation through the model gateway. Cache output by content hash and model version. Do not route private data to external inference providers without appropriate permission. Use synthetic fixtures until private access and data-handling controls are verified. Keep all production configuration, ACLs, audio and chats private.

Before release test missing/forged/expired credentials, wrong application audience, denied accounts/groups, cross-group audio access, revoked sessions, mixed-language messages and audio, duplicate/edit processing, TLS and no outbound WhatsApp operations. Check the Android chooser with the actual signed package and approved OAuth configuration.

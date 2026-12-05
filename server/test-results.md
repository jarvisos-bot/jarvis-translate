# Integration evidence — 2026-12-05 UTC

- Scoped gateway test: passed; denied invalid keys, excluded groups and cross-group media, rejected writes, verified read-only SQLite, saw newly inserted synthetic text and audio, and verified a disjoint mock source. The cache-translation unit test uses an explicit stub and is not a model test.
- Actual local speech-model test with newly inserted synthetic English recording: API receipt 0.003 s, final transcript retrieved from the gateway after 70.06 s. Correct transcript; latency failed the target of a few seconds.
- Real collector metadata smoke test: a temporary, in-process restricted projection returned exactly three selected groups and three existing group images. No persistent key, network service, or private content was published.
- Android client compiled successfully. No authenticated device end-to-end or push-delivery test: ADB TCP reachable but connection handshake failed. Live key issuance, TLS deployment, JarvisAI token provisioning, background push and production data integration are not complete.

# Integration evidence — 2026-12-05 UTC

- Scoped gateway test: passed; denied invalid keys, excluded groups and cross-group media, rejected writes, verified read-only SQLite, saw newly inserted synthetic text and audio, and verified a disjoint mock source. The cache-translation unit test uses an explicit stub and is not a model test.
- Actual local speech-model test with newly inserted synthetic English recording: API receipt 0.003 s, final transcript retrieved from the gateway after 70.06 s. Correct transcript; latency failed the target of a few seconds.
- Real collector metadata smoke test: a temporary, in-process restricted projection returned exactly three selected groups and three existing group images. No persistent key, network service, or private content was published.
- Android client compiled successfully. No authenticated device end-to-end or push-delivery test: ADB TCP reachable but connection handshake failed. Live key issuance, TLS deployment, JarvisAI token provisioning, background push and production data integration are not complete.
- Actual Spanish synthetic recording: API receipt 0.016 s, original transcript and English translation retrieved after 119.73 s. The initial assertion rejected digit formatting (8 rather than ocho); corrected the semantic assertion and replayed it against the captured actual result successfully. The full inference test was not rerun after this assertion-only change. Latency fails the requirement.

## Automatic real-model benchmark — Home1, isolated CPU container

Same cached multilingual faster-whisper-small snapshot `536b0662742c02347bc0e980a01041f333bce120`; INT8, two CPU threads, beam size 1, single worker, 1.5 GiB RAM limit, no swap allowance, network disabled. The existing speech service was not modified. Three synthetic audio records were injected after the automatic worker started; the authenticated loopback gateway returned the actual transcripts and translations. All three semantic assertions passed. Arrival IDs remained unchanged on inference completion.

| Trial | End-to-end seconds | Result |
|---|---:|---|
| 1 — en | 15.980 | Passed |
| 2 — es | 21.004 | Passed |
| 3 — es | 19.622 | Passed |

Cold model load: 2.050 s. Observed benchmark memory: approximately 526–699 MiB at two sampled points, not a measured peak. Previous HTTP-service measurements: 70.06 s English, 119.73 s Spanish. Different runtime options and resource limits were used; this does not isolate a single cause. The five-second target is still unmet. This validates the automatic synthetic backend speech path, not production text translation, Android inference, notification delivery or access provisioning.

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

## Local speech + text inference comparison

Both isolated runs used the same two CPU threads, 1.5 GiB RAM limit, offline network, and synthetic inputs, with a separate INT8 OPUS-MT Spanish-English translation route. Whisper Tiny snapshot `d90ca5fe260221311c53c58e660288d3deb8d356`; Whisper Small snapshot `536b0662742c02347bc0e980a01041f333bce120`; OPUS-MT conversion `Prukario/opus-mt-es-en-ct2-int8` snapshot `ad91ad1697ea1761111ff4c179400796d085b347`, derived from Helsinki-NLP/opus-mt-es-en, CC-BY 4.0. Pinned wheels and public model assets checked before use.

| Route | Input | End-to-end seconds | Quality gate |
|---|---|---:|---|
| tiny + OPUS-MT | voice en 1 | 2.041 | Passed |
| tiny + OPUS-MT | voice es 2 | 1.872 | Failed |
| tiny + OPUS-MT | voice es 3 | 1.477 | Failed |
| tiny + OPUS-MT | text es | 0.361 | Passed |
| tiny + OPUS-MT | text en | 0.065 | Passed |
| small + OPUS-MT | voice en 1 | 9.285 | Passed |
| small + OPUS-MT | voice es 2 | 8.278 | Passed |
| small + OPUS-MT | voice es 3 | 7.165 | Passed |
| small + OPUS-MT | text es | 0.286 | Passed |
| small + OPUS-MT | text en | 0.114 | Passed |

Tiny repeatedly misheard the opening time ("a la Sotcho" instead of "a las ocho"); it is not approved as a Spanish default. Small preserved the time and passed all five checks (three audio, two text). Spanish voice translation ran only one speech inference pass, followed by text translation. Best Spanish audio result was 7.165 s, approximately 16.7x faster than the original 119.73 s measurement, but the five-second target is still unmet. English text was left unchanged. These are narrow synthetic checks, not general accuracy evidence. No desktop, paid model API, production data or production deployment was used. Live gateway provisioning, phone tests and contextual annotation/summary generation remain outstanding.

## Managed service process acceptance

Started the actual `service.py` process inside a network-disabled isolated container with 2 CPU threads and 1.5 GiB limit. Both source databases were synthetic, with a temporary test-only credential and no access to WhatsApp. Startup, invalid-key and out-of-scope denial, rejected write route, two-source isolation, three actual model outputs, stable arrival IDs after processing and clean shutdown all passed. The burst was inserted together: Spanish text ready after 2.699 s, Spanish audio after 10.092 s, and unchanged English text after 12.094 s. These are elapsed arrival-to-visibility times for a single sequential processing lane, not individual model latencies; the final text waits behind the voice note. The next performance task is prioritising short text ahead of expensive speech while maintaining fairness. 16 backend regression tests passed. No production configuration, access key, gateway ingress, phone installation or production release was made.

## Text priority and bounded audio fairness - 2026-12-05

The managed single inference lane now selects queued text first and gives eligible audio a turn after three attempted texts, rotating sources within each kind. No extra model instance or concurrent inference is introduced. Backlogged work uses bounded 200 ms spacing rather than the full idle poll interval; already-running speech inference cannot be preempted. Four new regressions passed, including a synthetic managed-runtime test that inserts all new arrivals solely into the isolated mock database and verifies the primary source remains empty. Total: 24 discovered backend tests, 23 passed and one platform-specific skip. The actual-service benchmark now injects only into the mock source and asserts text readiness before older audio. Its actual-model rerun is pending because the current execution identity cannot access the container service. No live data, deployment or permission changes.

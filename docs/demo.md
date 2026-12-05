# Synthetic UI preview

A separate debug package (`com.jarvis.translate.demo`) can be built with `-PmockDemo=true`. Its fixture view contains only fictional Spanish and English messages and voice recordings made with local text-to-speech. It cannot call the private API. The fixture transcripts are manually authored reference text; they do not prove live speech recognition. The normal package retains fail-closed Google or scoped API-key sign-in.

Do not publish demo builds as production releases. The production app's API key must be issued and revocable server-side with narrow group read-only access. JarvisAI model credentials are a separate server-side concern, never embedded in either APK.

The 0.2 preview opens directly into a four-row conversation list: three explicitly synthetic business placeholders and the test group. Real group metadata is fetched only by the authenticated client and never bundled into a public or unauthenticated preview. Screenshot protection is disabled by default; the regular app offers a privacy setting to enable it. The mock briefing and context notes are illustrative, not AI-generated.

The next client revision removes the three fictional business placeholders. The offline preview has one test group only; the authenticated client lists only the groups returned by its scoped API. Removing the mock group records a persistent local preference (survives app updates and restarts; clearing app data or reinstalling resets it). No deletion request is sent to the collector.

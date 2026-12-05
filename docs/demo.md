# Synthetic UI preview

A separate debug package (`com.jarvis.translate.demo`) can be built with `-PmockDemo=true`. Its fixture view contains only fictional Spanish and English messages and voice recordings made with local text-to-speech. It cannot call the private API. The fixture transcripts are manually authored reference text; they do not prove live speech recognition. The normal package retains fail-closed Google or scoped API-key sign-in.

Do not publish demo builds as production releases. The production app's API key must be issued and revocable server-side with narrow group read-only access. JarvisAI model credentials are a separate server-side concern, never embedded in either APK.

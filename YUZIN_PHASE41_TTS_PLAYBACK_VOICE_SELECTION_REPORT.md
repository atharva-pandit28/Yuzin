# Yuzin Phase 41 — TTS Playback & Voice Selection Report

## Hardening Applied (`TextToSpeechService.kt`)
- Added truthful public `StateFlow`s: `lastPlaybackError: StateFlow<String?>`, `selectedVoiceId: StateFlow<String>`, and `selectedLanguageTag: StateFlow<String>`.
- Cleared `lastPlaybackError` on successful initialization, playback start (`onStart`), and completion (`onDone`); populated it on init timeout, init failure, init exception, `onError` callbacks, and speak exceptions.
- Delegated `cleanTextForSpeech` and `splitIntoNaturalSpeechChunks` to `NaturalSpeechPreparer` with natural `260`-character chunk pacing.
- Preserved existing `onStop`/`onDone`/`onError` contracts so Phase 28.7 and Phase 40 `SpeechAnnouncementCoordinator` delivery guarantees remain intact.
- Preserved zero paid voice expansion (no new cloud TTS features or API keys; existing optional `GOOGLE_CLOUD_TTS_API_KEY` fallback path untouched).

## Verification
- `YuzinPhase41VoiceIntelligenceTest.ttsService_tracksLastPlaybackErrorAndClearsOnCompletion` passed.
- `YuzinPhase40VoiceRemindersReliabilityTest` (9/9) and `YuzinPhase28_7ActionsTimerAnnouncementTest` (26/26) passed with zero regressions.

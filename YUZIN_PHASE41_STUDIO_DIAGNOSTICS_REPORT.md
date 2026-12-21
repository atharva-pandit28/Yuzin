# Yuzin Phase 41 — Studio Diagnostics Report

## Voice Intelligence Diagnostics Section
Added a dedicated **Voice Intelligence** diagnostic card (`VoiceIntelligenceDiagnosticsCard`, `testTag = "diagnostics_voice_intelligence_card"`) in `DiagnosticsScreen.kt` and a matching `[Voice Intelligence]` section in `SafeDiagnostics.kt` (`SafeDiagnosticsSnapshot.formatHumanReadableReport()`).

## Truthful Runtime Fields Reported (Zero Transcripts / Zero PII)
1. **Voice Pipeline Status:** Distinguishes `CONFIGURED`, `AVAILABLE`, `UNAVAILABLE`, and `FAILED`.
2. **SpeechRecognizer Availability:** Real `isRecognitionAvailable` / `isOnDeviceRecognitionAvailable` + provider package.
3. **Microphone Permission:** `GRANTED` / `DENIED`.
4. **Selected Language:** STT locale + TTS selected language tag.
5. **Available TTS Engine:** Default engine name + engine mode (`DEVICE_SYSTEM` / `NEURAL_CLOUD`).
6. **Selected Voice:** Voice ID + quality label.
7. **Speech Initialization Status:** Real `TtsInitState` (`INITIALIZING`, `READY`, `FAILED`).
8. **Audio Focus Status:** Observable audio focus state + active speaking flag.
9. **Last Recognition Error:** Redacted error label + safe human-readable error message.
10. **Last Speech Output Error:** Last TTS playback/init error (cleared on recovery).

Also includes **Spoken Response Behavior** (`CONCISE`, `BALANCED`, `DETAILED`).

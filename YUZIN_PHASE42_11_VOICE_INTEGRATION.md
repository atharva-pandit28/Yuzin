# Yuzin Phase 42: Voice Integration

## Voice & Text Parity
- Natural-language task and planning requests flow through the exact same `PersonalAssistantCoordinator.tryHandleNaturalTurn(...)` hook in `YuzinViewModel.sendMessage(...)` (which serves both typed and `SpeechRecognizer`-transcribed voice turns) and respond through `replyAndSpeak(...)`.
- Every `AssistantTurnOutcome` generates `spokenReplyText` via Phase 41's **`NaturalSpeechPreparer.cleanForSpeech(...)`** so visual formatting/bullets/markers are stripped cleanly for `TextToSpeechService`.
- Preserves existing `SpeechRecognizer`, `TextToSpeechService`, finalized Yuzin voice settings, interrupt/barge-in behavior, and Phase 40 voice reminders & smart alarms.
- **Strictly excluded:** No Gemini Live, no paid cloud voice APIs.

## Device Verification Limitation
Physical microphone STT recognition, Android TTS audio output, Bluetooth routing, and lock-screen alarm delivery could not be executed in the headless container (no Emulator/ADB).

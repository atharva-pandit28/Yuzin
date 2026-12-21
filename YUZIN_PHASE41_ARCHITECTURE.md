# Yuzin Phase 41 — Architecture

## Overview
Phase 41 upgrades Yuzin's voice conversation experience across the existing reliable pipeline without replacing core Android speech infrastructure, adding Gemini Live, or introducing paid voice services.

## Preserved Foundations
- Package ID: `com.aistudio.yuzin.kmzrt` (`namespace = "com.example"`)
- Room database version: `16` (`AppDatabase.kt`, zero schema changes)
- Android `SpeechRecognizer` and `TextToSpeechService`
- Phase 34 Emotional & Conversation Intelligence
- Phase 35 Agent Intelligence & Action Orchestration
- Phase 36 Unified Model Orchestration
- Phase 40 Voice Reminders & Smart Alarm Reliability
- Normal Gemini Firebase AI Logic (`Firebase.ai`) text chat routing and finalized Yuzin logo

## End-to-End Voice Pipeline
1. **Capture:** `SpeechRecognitionService` (permission check, watchdog timers, auto-reset to `Idle`, truthful telemetry).
2. **Normalization & Context:** `ConversationInputNormalizer`, `DialogueContextTracker`, `MultilingualConversationManager`.
3. **Reasoning & Routing:** `ConversationEngine` with preserved Phase 34–36 intelligence and normal text routing.
4. **Spoken Preparation:** Unified `NaturalSpeechPreparer` (single source of truth for `SpokenResponseFormatter`, `ConversationIntelligenceEngine.formatForSpokenOutput`, and `TextToSpeechService.cleanTextForSpeech` / `splitIntoNaturalSpeechChunks`).
5. **Expressive Prosody:** Conservative `SpeechProsodyProfile` mapped from Phase 34 emotion and tone analysis.
6. **Playback:** `TextToSpeechService` with natural chunking, `lastPlaybackError`, `selectedVoiceId`, `selectedLanguageTag`, and preserved Phase 40 announcement coordination.
7. **Persistence & Diagnostics:** Owner-scoped `SpokenResponseBehavior` in `ConversationPreferencesStore` (DataStore) and truthful `VoiceIntelligenceDiagnosticsCard` + `[Voice Intelligence]` safe report section.

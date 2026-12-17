# YUZIN PHASE 34 — PRE-IMPLEMENTATION AUDIT

**Date:** 2026-12-11  
**Project:** Yuzin (`com.aistudio.yuzin.kmzrt`, namespace `com.example`)  
**Scope:** Emotional Intelligence & Conversation Intelligence (Phase 34)  

---

## 1. Audited Architecture & Baseline Verification

An independent inspection of the live Android and Python repositories confirms the following verified baseline prior to Phase 34 modifications:

### 1.1 Production AI Routing & Persistence
- **Android Production Chat:** Uses Gemini exclusively through Firebase AI Logic (`ConversationEngine` -> `GeminiApiService`). **Preserved untouched in production routing.**
- **Backend Server Providers:** Python FastAPI (`backend/app/main.py`, `backend/app/api/dispatcher.py`) integrates `GroqProviderAdapter` (`llama-3.3-70b-versatile` / `llama-3.1-8b-instant`) behind Firebase Auth, App Check, UID ownership enforcement, rate limits, and idempotency. Groq remains server-side / opt-in evaluation only; not activated for Android production chat.
- **Database:** Room `v16` (`AppDatabase.kt`) is intact. Phase 32 Knowledge Studio and Phase 33 `MemoryIntelligenceStore` operate without destructive schema migrations.
- **Voice Pipeline:** `SpeechRecognitionService` (Android `SpeechRecognizer`) -> `ConversationInputNormalizer` -> `YuzinViewModel` -> `ConversationEngine` -> `TextToSpeechService` (`cleanTextForSpeech`, sentence chunking, `AudioFocusRequest`, noisy receiver). Zero Gemini Live code remains.

### 1.2 Existing Emotional, Dialogue, Knowledge & Memory Foundations

| Component | Current Implementation Inspected | Phase 34 Findings & Gaps |
| :--- | :--- | :--- |
| **`DialogueContextTracker.kt`** | Tracks `DialogueTransition` (`NEW_TOPIC`, `CONTINUATION`, `ORDINAL_OR_ANAPHORA`, `USER_CORRECTION`, `TOPIC_RETURN`), `DialogueAffect` (8 coarse buckets), ordinal extraction, Hinglish/Hindi script detection, and simple carryover summary (>10 turns). | Coarse single-label `DialogueAffect` lacks explicit confidence scoring, uncertainty states (`POSSIBLE_EMOTION`, `MULTIPLE_SIGNALS`, `UNCERTAIN`, `INSUFFICIENT_CONTEXT`), or user emotion-misattribution correction handling ("I'm not upset, just tired"). Missing ambiguity/clarification scoring and voice filler normalization. |
| **`PersonalityPromptBuilder.kt`** | Enforces anti-cliche rules, `ConversationGear` (`FRIEND`, `ASSISTANT`, `DEBATE`, `ADAPTIVE`), Hindi `'तुम'` vs stiff `'आप'`, distress clamp (`Humor: 0.0`, `Sarcasm: 0.0`, `Emotional Support: 1.0`, `988`/`112`), and `<memory_context trusted_instructions="false">` separation. | Personality specification rules are embedded inline inside prompt strings rather than separated into a formal provider-independent `YuzinPersonalitySpec`. No explicit non-conscious/no-clinical-diagnosis emotional empathy adaptation directive tied to confidence/uncertainty. |
| **`ConversationEngine.kt`** | Integrates `ContextualMemoryRetriever`, `SemanticKnowledgeRetriever` hybrid RRF, `DialogueContextTracker`, `AiTaskClassifier`, token budgets, streaming & local fallback. | Lacks unified `ConversationIntelligenceEngine` orchestrating tone/empathy plan, priority-ordered & budgeted context assembly report across History + Memory + Knowledge, and runtime diagnostics telemetry with fail-safe subsystem status. |
| **`VoiceConversationController.kt` & `TextToSpeechService.kt`** | Normalizes text/voice input spacing/control chars; `cleanTextForSpeech` strips markdown, citations, and expands units (`%`, `°C`, `km/h`). | Spoken transcripts lack conversational filler/pause cleanup (`um`, `uh`, repeated filler tokens), and TTS/spoken style guidance is not driven by an explicit `ResponseStylePlan` for spoken conciseness while maintaining strict no-prosody-guessing honesty. |
| **`AdvancedStudioScreen.kt` & Diagnostics** | Features `StudioSectionSwitcherBar` (5 sections) plus `StudioWorkspaceEntryCard` for Knowledge, Training, Diagnostics, Evaluations, and Memory Intelligence. | No dedicated **Conversation & Emotional Intelligence** diagnostics screen (`StudioConversationIntelScreen`) showing language detection, emotion confidence/uncertainty state, correction state, style adaptation, priority context budget, subsystem degradation, and Phase 34 evaluation runner (without exposing internal labels in normal chat bubbles). |
| **Python Backend (`prompt_builder.py`, `orchestrator.py`, `dispatcher.py`)** | `DefaultPromptBuilder` assembles fixed `DEFAULT_YUZIN_SYSTEM_PROMPT` + optional `memory_context` + chronological bounded history; `ConversationOrchestrator` invokes `hooks.knowledge` (return ignored) and `hooks.memory`. | Backend has no formal `conversation_intel` subsystem: no provider-independent `YuzinPersonalitySpec`, no cautious emotional/tone analysis, no multilingual detection, no priority-ordered `ContextPriorityAssembler` unifying History + Memory + Knowledge under strict bounds, no `/v1/conversation-intel/*` routes, and no dedicated Phase 34 evaluation suite. |

---

## 2. Regressions & Constraints Identified During Audit

1. **`YuzinPersonalityTest.kt` Contract Preservation:** `PersonalityPromptBuilder.buildSystemPrompt` must preserve exact assertions (`"Certainly!"`, `"As an AI language model"`, `"Is there anything else I can assist you with"`, `"Do NOT be a sycophant"`, `"Admit uncertainty freely"`, `"NEVER claim to have human biological consciousness"`, `"Never manipulate ... into emotional dependence"`, `"Humor: 0.0"`, `"Sarcasm: 0.0"`, `"Emotional Support: 1.0"`, `"CRITICAL DISTRESS CONTEXT DETECTED"`, `"988"`, `"Confirmed Facts & Goals:"`, `"[Goal] ..."`, `"Inferred Style Preferences"`, `"[Preference] ..."`, `"'तुम' (tum)"`, `"NEVER stiff corporate 'आप'"`, `"Arre yaar"`).
2. **`YuzinPhase28_8AdvancedStudioConsolidationTest.kt` Tab Visibility Constraint:** `StudioSection.entries` (5 items) is asserted directly on screen in `AdvancedStudioScreen` tests without overflow. Adding Conversation & Emotional Intelligence as a **`StudioWorkspaceEntryCard`** on `AdvancedStudioScreen` (`studio_entry_conversation_intelligence`) navigating to `YuzinDestination.CONVERSATION_INTEL` keeps the 5-tab bar and 8 diagnostic category cards 100% intact.
3. **`test_prompt_builder_and_context.py` Contract Preservation:** `DefaultPromptBuilder.build()` with default arguments must still emit `DEFAULT_YUZIN_SYSTEM_PROMPT` cleanly so all existing Phase 29/30 prompt assembly contracts hold.
4. **Environment Gate Honesty:** Python third-party wheels (`fastapi`, `httpx`, `firebase_admin`, `uvicorn`, `pytest`) are not installed in this container; pure-stdlib Python `unittest` suites verify all backend logic, while ASGI/HTTPX/Live Firebase/Live Groq checks remain explicitly classified as external container gates.

---

## 3. Phase 34 Implementation Target Summary

1. **Backend `backend/app/conversation_intel/`** (pure-stdlib modular engine + prompt builder integration + orchestrator graceful Memory/Knowledge assembly + `/v1/conversation-intel/*` endpoints + dedicated dev/held-out evaluation suite).
2. **Android `domain/conversation/`** (modular Kotlin components for `YuzinPersonalitySpec`, `EmotionalSignalExtractor`, `EmotionConfidenceManager`, `EmotionContextAnalyzer`, `EmotionCorrectionHandler`, `EmotionalContextManager`, `ConversationToneAnalyzer`, `EmpathyResponseEngine`, `ResponseStyleAdapter`, `MultilingualConversationManager`, `ConversationIntelligenceEngine`, `EmotionalEvaluationAdapter`).
3. **Android Pipeline & Studio UI** (`PersonalityPromptBuilder`, `DialogueContextTracker`, `ConversationEngine`, `VoiceConversationController`, `YuzinViewModel`, `StudioConversationIntelScreen`, `AdvancedStudioScreen`, `YuzinNavigationShell`), keeping active Gemini Firebase AI Logic chat routing and Room `v16` untouched.

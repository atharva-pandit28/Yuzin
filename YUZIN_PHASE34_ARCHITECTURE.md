# YUZIN PHASE 34 — ARCHITECTURE REPORT

**Date:** 2026-12-11  
**Package:** `com.aistudio.yuzin.kmzrt` (`namespace = "com.example"`)  
**Phase:** 34 — Emotional & Conversation Intelligence  

---

## 1. End-to-End Architecture Overview

Phase 34 adds a shared, modular Emotional & Conversation Intelligence layer across both the **Android app (`app/src/main/java/com/example/domain/conversation/`)** and the **Python FastAPI backend (`backend/app/conversation_intel/`)**, without altering active production chat routing or breaking storage separation.

### Active Production Boundaries Preserved
1. **Production AI Routing:** Android production chat remains exclusively on **Gemini via Firebase AI Logic** (`ConversationEngine` -> `GeminiApiService`). Server-side `GroqProviderAdapter` remains isolated on the backend and opt-in only.
2. **Persistence & Schema:** Room **v16** (`AppDatabase.kt`) is untouched. Conversation intelligence uses per-owner bounded in-memory correction/diagnostics caches cleared cleanly on owner change, sign-out, or account deletion.
3. **Strict Subsystem Separation:** Conversation History, Memory Intelligence (`<memory_context trusted_instructions="false">`), and Knowledge Studio (`<knowledge_context grounded="true">`) remain strictly isolated.

---

## 2. Backend Module Layout (`backend/app/conversation_intel/`)

| Module | Responsibility |
| :--- | :--- |
| `models.py` | Frozen dataclasses for `EmotionCategory`, `EmotionAssessmentState`, `ConversationIntent`, `TopicTransition`, `ConversationTone`, `EmotionalAnalysisResult`, `ResponseStylePlan`, `MultilingualDetection`, `ConversationAnalysisResult`, and `ContextAssemblyReport`. |
| `personality_spec.py` | Provider-independent `YuzinPersonalitySpec` (`version="34.1.0"`) rendering consistent system honesty, emotional, and context-isolation directives. |
| `multilingual.py` | Script detection (Devanagari vs Romanized Hinglish vs English), explicit user turn language preservation, locale mapping (`hi-IN`, `en-IN`, `en-US`), and technical identifier preservation. |
| `emotional.py` | `EmotionalSignalExtractor`, `EmotionConfidenceManager`, `EmotionCorrectionHandler`, `EmotionalContextManager`, and `EmotionContextAnalyzer` with conservative calibration and technical-context false-positive suppression. |
| `conversation.py` | `ConversationIntelligenceAnalyzer` (intent, follow-up ordinal/anaphora/correction/topic-return resolution, clarification gating) and `ContextPriorityAssembler` (bounded, priority-ordered context packing across History, Memory, and Knowledge). |
| `engine.py` | `ConversationIntelligenceEngine` orchestrating turn analysis, optional retrieval hook integration with fail-safe graceful degradation, and owner-scoped diagnostics/correction lifecycle. |
| `evaluation.py` | `EmotionalAndConversationEvaluationSuite` (`phase34-dev-v1` and `phase34-heldout-v1`). |

Integration points:
- `backend/app/services/prompt_builder.py` (`DefaultPromptBuilder.build`) appends optional Phase 34 `YuzinPersonalitySpec` + internal calibration directives while keeping default outputs 100% compatible with Phase 29/30 tests.
- `backend/app/services/orchestrator.py` (`ConversationOrchestrator`) invokes `ConversationIntelligenceEngine.prepare_turn` safely with per-subsystem degradation tracking.
- `backend/app/main.py` & `backend/app/api/dispatcher.py` expose `/v1/conversation-intel/spec`, `/v1/conversation-intel/diagnostics`, `/v1/conversation-intel/correct-emotion`, `/v1/conversation-intel/eval/datasets`, `/v1/conversation-intel/eval/run`, and wipe owner caches in `delete_account_data`.

---

## 3. Android Module Layout (`com.example.domain.conversation` & Studio UI)

| Component | Responsibility |
| :--- | :--- |
| `YuzinPersonalitySpec.kt` | Mirror specification (`version = "34.1.0"`) injected by `PersonalityPromptBuilder.buildSystemPrompt`. |
| `EmotionalIntelligenceModels.kt` | Enums and immutable telemetry models including `ConversationIntelDiagnosticsSnapshot` and `buildAdaptationPromptDirective()`. |
| `EmotionalIntelligenceEngine.kt` | Conservative signal extractor, confidence state machine, inline & explicit user correction manager, and technical-prompt guardrails. |
| `ResponseAdaptationEngine.kt` | `ConversationToneAnalyzer`, `EmpathyResponseEngine`, and `ResponseStyleAdapter` producing `ResponseStylePlan`. |
| `MultilingualConversationManager.kt` | Hindi / Hinglish / English turn resolution preserving technical identifiers cleanly. |
| `ConversationIntelligenceEngine.kt` | Turn coordinator linking `DialogueContextTracker`, emotion assessment, ambiguity clarification, and context assembly telemetry. |
| `EmotionalEvaluationAdapter.kt` | Synthetic Android evaluation benchmarks (`phase34-android-dev-v1` and `phase34-android-heldout-v1`). |
| `StudioConversationIntelScreen.kt` | M3 diagnostics screen in Advanced Studio (`YuzinDestination.CONVERSATION_INTEL`, entry tag `studio_entry_conversation_intelligence`). |

---

## 4. Context Priority Hierarchy

Both Android and Backend enforce the exact priority order during assembly:
1. Trusted core system directives & `YuzinPersonalitySpec` boundaries
2. Active emotional safety & user-correction overrides
3. Current normalized user prompt & resolved referent/topic anchor
4. Recent conversation turns (up to 12) + bounded extractive older summary
5. Untrusted user conversational `<memory_context trusted_instructions="false">`
6. Source-grounded `<knowledge_context grounded="true">` passages

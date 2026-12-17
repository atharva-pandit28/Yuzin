# YUZIN PHASE 36 — SOURCE-LEVEL ARCHITECTURE AUDIT

**Date:** 2026-12-13  
**Scope:** Backend (`backend/`) & Android (`app/`, `com.aistudio.yuzin.kmzrt`)  
**Method:** Direct source code inspection prior to Phase 36 implementation.

---

## 1. Existing AI Provider & Conversation Architecture

### 1.1 Android Production Conversation Route (Verified Intact)
- **`app/src/main/java/com/example/domain/ai/ConversationEngine.kt`**
  - Coordinates `DialogueContextTracker`, `AiTaskClassifier`, `ResearchPlanner`, `UniversalKnowledgeEngine`, `ContextualMemoryRetriever`, `SemanticKnowledgeRetriever` / `MultiDocumentReasoningEngine` / `KnowledgeGapAnalyzer` (Knowledge RAG), `PersonalityBehaviourFramework`, `ConversationIntelligenceEngine` (Phase 34), `AiCostAndCacheEngine`, and `ModelConfigRegistry`.
  - Calls **`GeminiApiService.generateContentWithProfile(...)`** and **`GeminiApiService.generateContentStreamWithProfile(...)`** exclusively for remote LLM generation (`Firebase.ai.generativeModel(...)` via Firebase AI Logic SDK).
  - Exact clock/date queries resolve locally via `OfflineKnowledgeBase` (`modelUsed = "LOCAL_CLOCK"`).
- **`app/src/main/java/com/example/domain/ai/GeminiApiService.kt`**
  - Uses Firebase AI Logic + Firebase App Check (`AppCheckStatusTracker`) without embedding any raw Gemini/Groq/OpenAI API key in APK sources.
  - Classifies exceptions into strongly typed `AiDiagnosticCode` values (`FIREBASE_NOT_INITIALIZED`, `APP_CHECK_FAILURE`, `CONFIG_OR_AUTH_FAILURE`, `NETWORK_FAILURE`, `MODEL_UNAVAILABLE`, `QUOTA_EXCEEDED`, `REQUEST_TIMEOUT`, `EMPTY_RESPONSE`, `SERVICE_UNAVAILABLE`, `UNKNOWN_AI_FAILURE`, `BUDGET_EXCEEDED`, `OFFLINE_LOCAL_MODE`, `LIVE_SUCCESS`).
  - Supports transient bounded retries (450 ms) and model fallback strictly *within* verified Firebase AI Logic Gemini models (`gemini-3.8-flash` <-> `gemini-3.5-flash-lite`, optional Blaze `gemini-4-argon`).
- **`app/src/main/java/com/example/domain/ai/ModelConfigRegistry.kt`**
  - Resolves Gemini `ModelGenerationProfile` across `FAST_LITE`, `BALANCED_FLASH`, and `DEEP_REASONING` under `AiBudgetMode` (`ECONOMY`, `BALANCED`, `HIGH`).
- **`app/src/main/java/com/example/domain/backend/YuzinBackendConfig.kt` & `YuzinBackendContracts.kt`**
  - Default backend `baseUrl = ""` (unconfigured unless explicitly supplied for staging); HTTPS enforced on remote endpoints. Zero server secrets exist in Android code.

### 1.2 Backend Provider Layer & Orchestrator
- **`backend/app/providers/base.py`**
  - Defines 6 `ProviderRuntimeState` values: `NOT_CONFIGURED`, `CONFIGURED`, `AVAILABLE`, `TEMPORARILY_UNAVAILABLE`, `RATE_LIMITED`, `AUTHENTICATION_FAILED`. **Gap:** Missing `UNSUPPORTED` state required in Phase 36.
  - Defines `NormalizedProviderRequest`, `NormalizedProviderResponse`, `ProviderCapabilities`, `ProviderStreamChunk`, and `AIProviderAdapter`. **Gap:** Missing unified request/response fields for system instructions, retrieved knowledge/memory continuity bundles, structured output schema requirements, tool-planning requirements, request deadlines (`deadline_epoch_ms`), response `structured_output`, `completion_status`, `error_category`, and deployment role (`PRODUCTION`, `STAGING`, `TEST`, `FUTURE_SLOT`).
- **`backend/app/providers/groq_adapter.py`**
  - Implements server-side `GroqProviderAdapter` using env var `GROQ_API_KEY` (never client-side), bounded timeouts/retries, error normalization, and incremental SSE chunking.
- **`backend/app/providers/registry.py`**
  - Registers `GroqProviderAdapter` and lists planned future slots (`gemini`, `openai`, `local`). **Gap:** Lacks unified live registration/inspection entries with deployment roles, verified per-model capability registry, rate-limit/usage/latency telemetry per provider, and OpenAI/Local future adapter contracts.
- **`backend/app/services/prompt_builder.py` & `orchestrator.py` & `usage_control.py`**
  - `DefaultPromptBuilder` enforces chronological message safety and whole-turn history pruning.
  - `ConversationOrchestrator` runs hooks, Phase 34 `ConversationIntelligenceEngine`, and `UsageAndQuotaController` (with daily/monthly request/token limits and verified-only cost pricing).
  - **Gap:** Lacks a dedicated provider-independent Context Continuity module explicitly integrating Phase 32 Knowledge provenance, Phase 33 Memory relevance, Phase 34 Emotional/Language tone, and Phase 35 Agent state with token-budgeting and cross-provider summary/redaction guarantees.

### 1.3 Phase 31 Evaluation & Phase 34/35 Modules
- **`backend/app/evaluation/datasets.py` & `models.py` & `engine.py`**
  - Currently covers 9 `BenchmarkCategory` families (`dev-v1`: 18 cases; `heldout-v1`: 9 cases) with 10 scoring dimensions and strict PII/secret checks + isolated `HELD_OUT` split.
  - Reports backend `gemini` comparison honestly as `NOT_AVAILABLE` because production Gemini executes on Android via Firebase AI Logic.
  - **Gap:** Missing unified orchestration evaluation extensions covering all 10 Phase 36 scenario categories (specifically explicit `knowledge_retrieval`, `structured_output`, `tool_planning`, and `error_handling` cases in both `dev` and isolated `held_out` splits).
- **Phase 34 & Phase 35 Android Integration (`AdvancedStudioScreen.kt`, `YuzinNavigationShell.kt`, `YuzinViewModel.kt`)**
  - Mounted cleanly in Advanced Studio via `StudioWorkspaceEntryCard` entries and `YuzinDestination` routes while keeping `StudioSection` at 5 top tabs (verified required by `YuzinPhase28_8AdvancedStudioConsolidationTest`).

---

## 2. Phase 36 Target Architecture Decisions

1. **Zero Disruption to Production Chat & Settings:** Keep Android active chat strictly on Gemini via Firebase AI Logic. No auto-switching, no silent fallback to Groq, no provider selector in ordinary Settings.
2. **Backend Stdlib Compatibility:** Keep all core Phase 36 backend orchestration, capability registry, routing policy, context continuity, and evaluation extensions pure-Python stdlib compatible (`unittest`) while wiring optional HTTP routes into `BackendDispatcher`.
3. **Truthful Provider Statuses & Unimplemented Slots:** Register `gemini` (`PRODUCTION` on Android Firebase AI Logic), `groq` (`STAGING` server-side adapter), `openai` (`FUTURE_SLOT` / `NOT_CONFIGURED`), and `local` (`FUTURE_SLOT` / `NOT_CONFIGURED` interface) with exact 7-state runtime enums (`UNSUPPORTED` added) and zero fabricated metrics.
4. **Room v16 Preserved:** No database schema version bump. All Android Phase 36 state runs cleanly via in-memory / DataStore / coordinator state cleared cleanly on sign-out and account deletion.

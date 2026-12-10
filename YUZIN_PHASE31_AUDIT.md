# YUZIN PHASE 31 — MANDATORY PRE-IMPLEMENTATION PROJECT AUDIT

**Generated:** 2026-12-08  
**Project:** Yuzin (`com.aistudio.yuzin.kmzrt`)  
**Scope Audited:** Complete Python/FastAPI backend (`backend/`) and Android Jetpack Compose / Domain / Room v16 codebase (`app/`), prior Phase 29, 29.1, and 30 implementations, and existing Advanced Studio navigation architecture.

---

## 1. Executive Audit Summary

Yuzin's existing backend and Android architecture cleanly supports Phase 31 without altering active production Gemini Firebase AI Logic chat, Room v16 schema, or existing security boundaries:

1. **Backend Architecture (`backend/app/`):** Already includes `ProviderCapabilityRegistry`, `GroqProviderAdapter` (supporting injected `httpx.BaseTransport`, `clock_fn`, `sleep_fn`, retries, timeouts, cancellation, and SSE parsing), `DefaultPromptBuilder`, `UsageAndQuotaController`, `RequestDispatcher`, FastAPI ASGI adapter (`create_fastapi_app`), `ReservedExtensionHooks` (with a pre-reserved `EvaluationHook`), and 3-tier pluggable persistence (`InMemory*`, `SqliteSharedSecurityStorage`, `FirestoreSecurityStorage`).
2. **Android Backend Client (`app/src/main/java/com/example/domain/backend/`):** Already defines fail-closed `YuzinBackendConfig` (unconfigured by default), Retrofit `YuzinBackendApiService`, OkHttp+Moshi `DefaultYuzinBackendClient`, and typed `YuzinBackendResult` error mapping.
3. **Android Advanced Studio Shell (`ui/navigation/YuzinNavigationShell.kt`, `ui/screens/settings/AdvancedStudioScreen.kt`, `ui/screens/studio/AdvancedStudioModels.kt`, `AdvancedStudioSharedComponents.kt`):** Already implements a cohesive horizontal `StudioSectionSwitcherBar`, tablet-adaptive `StudioAdaptiveBody`, and dedicated destinations separated completely from `ChatScreen`.
4. **Immutable Constraints Confirmed Preserved:**
   - `AppDatabase.kt` stays strictly on **Room v16** (zero schema changes or migrations).
   - `ConversationEngine.kt` and `GeminiApiService.kt` continue handling all production chat through **Firebase AI Logic** with zero Groq activation in production chat.
   - `firestore.rules` remains strict and minimal; backend Firestore admin storage operates strictly server-side using `_yuzin_backend_*` prefixed collections.
   - Voice, TTS, Timers, Reminders, Yuzin Orb, and finalized launcher logo remain untouched.

---

## 2. Detailed Component Inventory & Integration Findings

### 2.1 Backend Modules (`backend/app/`)

| Module | File Paths Inspected | Audit Finding & Phase 31 Reuse Plan |
|---|---|---|
| Config & Policy | `backend/app/core/config.py`, `backend/app/core/errors.py` | Reuse typed `YuzinBackendError` hierarchy (`ForbiddenError`, `BadRequestError`, `ServiceUnavailableError`, `QuotaExceededError`). Add Phase 31 evaluation limits & default opt-in-off `eval_allow_live_provider_calls = False`. |
| Providers & Registry | `backend/app/providers/base.py`, `groq_adapter.py`, `registry.py` | `GroqProviderAdapter` accepts `transport=`, `sleep_fn=`, `clock_fn=`—ideal for deterministic zero-cost fixture evaluation & controlled fault injection in `ProviderReliabilityEngine`. Planned `gemini` slot reports `NOT_CONFIGURED` / `NOT_AVAILABLE` on backend; no fake adapter will be added. |
| Orchestration & Prompting | `backend/app/services/orchestrator.py`, `prompt_builder.py`, `usage_control.py`, `extensions.py` | Reuse `DefaultPromptBuilder` and `UsageAndQuotaController` when running explicit opt-in live evaluations; wire `EvaluationHook` cleanly without changing `/v1/conversations/*`. |
| API & ASGI Transport | `backend/app/api/dispatcher.py`, `fastapi_app.py`, `http_server.py`, `main.py` | Extend `RequestDispatcher` with authenticated `/v1/evaluations/*` routes protected by Firebase Auth + App Check + rate limits. |
| Storage Layer | `backend/app/storage/interfaces.py`, `memory_store.py`, `sqlite_store.py`, `firestore_store.py` | Extend `SecurityStorageBundle` with an optional `EvaluationHistoryStore` + `EvaluationApprovalStore` following the exact 3-backend pattern (InMemory, WAL SQLite, Firestore `_yuzin_backend_eval_*`), integrating cleanly with `DELETE /v1/account/security-data` UID cleanup. |

### 2.2 Android Application (`app/src/main/java/com/example/`)

| Area | File Paths Inspected | Audit Finding & Phase 31 Integration Plan |
|---|---|---|
| Navigation & Shell | `ui/navigation/YuzinNavigationShell.kt`, `ui/screens/studio/AdvancedStudioModels.kt`, `AdvancedStudioSharedComponents.kt` | Add `YuzinDestination.EVALUATIONS("evaluations")` and `StudioSection.EVALUATION("evaluation", "Evaluations", "studio_nav_evaluation")` to switcher bar, `studioSubRoutes`, and `YuzinAdaptiveNavigationRail` Settings highlight condition. All existing tests (`YuzinPhase28_8AdvancedStudioConsolidationTest`) verify `StudioSection.entries.forEach { ... }` cleanly inside horizontal `StudioSectionSwitcherBar`. |
| Studio Overview | `ui/screens/settings/AdvancedStudioScreen.kt` | Add clickable card entry `studio_entry_evaluations` cleanly alongside Knowledge Studio, Training Lab, and Diagnostics while preserving existing test tags `studio_entry_knowledge_studio`, `settings_training_lab_entry`, and `settings_ai_diagnostics_entry`. |
| Training & Knowledge Overlap Check | `ui/screens/studio/TrainingLabEvalAndGovernanceSection.kt`, `domain/training/TrainingGovernanceAndSecurity.kt` | Training Lab has `EvaluationRunEntity` for SFT/behaviour training-dataset evaluation inside Room v16. Phase 31's Advanced Studio Evaluation Dashboard handles **Intelligence Benchmark Evaluation, 9-Category Provider/Model Comparison, 14-Scenario Provider Reliability, Held-Out vs Dev Splits, and Production Promotion Human-Approval Policy**. Both complement cleanly without touching Room schema. |
| Backend Contracts & Client | `domain/backend/YuzinBackendConfig.kt`, `YuzinBackendContracts.kt`, `YuzinBackendApiService.kt`, `YuzinBackendClient.kt` | Add Moshi-annotated DTOs (`@JsonClass(generateAdapter = true)`), Retrofit endpoints, and suspend `YuzinBackendClient` methods for `/v1/evaluations/*` with safe error redaction and signed-in gating. |
| Active Chat Isolation | `domain/ai/ConversationEngine.kt`, `ui/screens/ChatScreen.kt` | Zero edits needed to `ConversationEngine` or `ChatScreen`; no provider selector or evaluation UI is exposed inside ordinary chat. |

### 2.3 Baseline Verification Confirmed Prior to Phase 31 Edits
- **Backend Baseline (Phase 30 Continuation):** `48/48` passing under both `pytest` and `unittest`.
- **Android Baseline (Phase 30 Continuation):** `46` suites, `799/799` passing under Robolectric & JVM unit tests.

---

## 3. Identified Risks & Phase 31 Controls

| Risk | Phase 31 Mitigation Enforced by Design |
|---|---|
| Accidental live API credit burn during tests or CI | `EvaluationPolicyManager` defaults to `execution_mode = "mock_fixture"` with `allow_live_provider_calls = False`. Live external calls require explicit opt-in, run-size cap, and quota budget check. |
| Overfitting scoring rules on held-out dataset | `EvaluationDatasetRegistry` keeps `dev` (`dev-v1`) and `held_out` (`heldout-v1`) strictly partitioned with separate rule audits and provenance tags. |
| Fabricated accuracy %, latency percentiles, cost, or backend Gemini results | Backend Gemini comparison status explicitly reports `NOT_AVAILABLE` (Gemini executes on Android via Firebase AI Logic). Latency percentiles return `null` when sample count < 5; cost returns `null` unless both pricing rate and provider-reported tokens exist. |
| Unauthorized auto-promotion of model/provider/prompts | `EvaluationPolicyManager.request_production_change(...)` enforces explicit human approval record + approver UID and raises HTTP `403 HUMAN_APPROVAL_REQUIRED` otherwise; auto-promotion is permanently disabled in code. |
| Leakage of private user conversations | Benchmark cases are 100% synthetic/curated with zero private conversation history; evaluation run records store only case IDs, dimension scores, and truncated redacted failure diagnostics. |
| Breaking Room v16 or existing UI tests | Zero changes to `AppDatabase.kt`, zero new Room DAOs/entities, and full preservation of all Phase 28.8 / 29 / 30 test tags. |

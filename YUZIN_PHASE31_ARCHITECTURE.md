# YUZIN PHASE 31 — INTELLIGENCE EVALUATION ARCHITECTURE

**Date:** 2026-12-08  
**Package:** `com.aistudio.yuzin.kmzrt` (`namespace = "com.example"`)  
**Platforms:** Python/FastAPI Intelligence Backend (`backend/`) & Android Jetpack Compose (`app/`)

---

## 1. Architectural Objectives & Isolation Boundaries

Phase 31 builds a testable, provider-independent **Intelligence Evaluation, Reliability & Controlled Migration Readiness** subsystem across both the Python backend and Android Advanced Studio without altering active end-user chat or local persistence schemas:

1. **Production Chat Preserved on Gemini:** `ConversationEngine.kt`, `GeminiApiService.kt`, and `ChatScreen.kt` remain completely unchanged; Yuzin production chat continues executing through Firebase AI Logic with zero provider switches or evaluation UI surfaced in ordinary chat.
2. **Database Stability Preserved:** `AppDatabase.kt` stays strictly on **Room v16** with zero entity or migration changes.
3. **Security & Privacy Preserved:** All backend `/v1/evaluations/*` endpoints enforce Firebase ID-token verification, App Check enforcement, per-user rate limits, ownership scoping, secret/PII redaction, and explicit opt-in gates.

---

## 2. Backend Evaluation Architecture (`backend/app/evaluation/`)

| Component | File Path | Responsibility |
|---|---|---|
| Domain Models | `backend/app/evaluation/models.py` | Immutable dataclasses & enums for `BenchmarkCategory` (9), `BenchmarkSplit` (`dev`/`held_out`), `DIMENSION_KEYS` (10), `EvaluationCase`, `CaseResult`, `EvaluationRun`, `ReliabilityReport`, `ProviderComparisonReport`, `EvaluationPolicyConfig`, `ApprovalRecord`. |
| Curated Datasets | `backend/app/evaluation/datasets.py` | `EvaluationDatasetRegistry` serving `dev-v1` (18 cases) and `heldout-v1` (9 cases) with provenance, Apache-2.0 synthetic license, strict split isolation, and regex PII/secret rejection guards. |
| Scoring Engine | `backend/app/evaluation/scoring.py` | `EvaluationScoringEngine` evaluating all 10 applicability-filtered dimensions + optional supplementary `OptionalAiJudgeHook` that never overrides deterministic failures. |
| Runner | `backend/app/evaluation/runner.py` | `EvaluationRunner` driving `GroqProviderAdapter` in deterministic `mock_fixture` mode (via `httpx.MockTransport`) or gated `live_provider` mode with bounded timeouts/retries and zero fabricated latency percentiles when sample count `< 5`. |
| Reliability Engine | `backend/app/evaluation/reliability.py` | `ProviderReliabilityEngine` executing 14 deterministic fault-injection scenarios against real `GroqProviderAdapter`, SSE stream parser, `UsageAndQuotaController`, and concurrency locks. |
| History Repository | `backend/app/evaluation/history.py` | `EvaluationHistoryRepository` supporting owner-scoped save/list/get/delete across `InMemoryEvaluationStore`, `SqliteEvaluationStore`, and `FirestoreEvaluationStore`. |
| Policy & Governance | `backend/app/evaluation/policy.py` | `EvaluationPolicyManager` enforcing live opt-in, private-chat exclusion, case/request caps, minimum quality/safety gates, hard rejection of `auto_apply=True` (`403 AUTO_PROMOTION_DISABLED`), and `human_approved=True` (`403 HUMAN_APPROVAL_REQUIRED`). |
| Orchestrator & Comparison | `backend/app/evaluation/engine.py` | `EvaluationEngine`, `ProviderComparisonEngine` (explicitly marking backend `gemini` `NOT_AVAILABLE`), and `EvaluationReportGenerator`. |

### 2.1 Pluggable Persistence (`backend/app/storage/eval_stores.py`)
- **InMemoryEvaluationStore:** Thread-safe test/dev store.
- **SqliteEvaluationStore:** Shares WAL-mode `SqliteSharedSecurityStorage` connection cleanly (lazy table initialization with fail-closed behavior if unready).
- **FirestoreEvaluationStore:** Persists runs in `_yuzin_backend_eval_runs` and human approvals in `_yuzin_backend_eval_approvals` server-side via Firebase Admin SDK (`firestore.rules` remains untouched). Account erasure via `DELETE /v1/account/security-data` cascades cleanly to evaluation runs and approval records for that UID.

### 2.2 API Endpoints (`backend/app/api/dispatcher.py` & `fastapi_app.py`)
- `GET /v1/evaluations/datasets`
- `POST /v1/evaluations/run`
- `GET /v1/evaluations/runs`
- `DELETE /v1/evaluations/runs`
- `POST /v1/evaluations/reliability`
- `GET /v1/evaluations/compare`
- `GET /v1/evaluations/policy`
- `POST /v1/evaluations/policy/approve`

---

## 3. Android Advanced Studio Architecture (`app/src/main/java/com/example/`)

| Layer | File Paths | Responsibility |
|---|---|---|
| Network Contracts & Client | `domain/backend/YuzinBackendContracts.kt`, `YuzinBackendApiService.kt`, `YuzinBackendClient.kt` | Moshi `@JsonClass(generateAdapter = true)` DTOs, Retrofit `/v1/evaluations/*` signatures, fail-closed `YuzinBackendConfig` validation, and `DefaultYuzinBackendClient` error redaction. |
| Evaluation State Manager | `domain/evaluation/StudioEvaluationModels.kt`, `StudioEvaluationManager.kt` | Owner-isolated state machine across `NOT_CONFIGURED`, `NOT_AVAILABLE`, `READY`, `RUNNING`, `COMPLETED`, `FAILED`, and `BLOCKED`; clears all runs/approvals/reports cleanly on sign-out or account switch. |
| ViewModel Integration | `ui/viewmodel/YuzinViewModel.kt` | Exposes `studioEvaluationState` and UI intents (`updateEvalBackendUrl`, `selectEvalDatasetVersion`, `setEvalLiveOptIn`, `refreshEvaluationDashboard`, `runEvaluationBenchmark`, `runProviderReliabilitySuite`, `submitHumanEvalApproval`, `clearEvaluationHistory`) with shutdown cleanup in `onCleared()`. |
| UI & Navigation | `ui/screens/studio/StudioEvaluationScreen.kt`, `AdvancedStudioModels.kt`, `AdvancedStudioSharedComponents.kt`, `ui/screens/settings/AdvancedStudioScreen.kt`, `ui/navigation/YuzinNavigationShell.kt`, `YuzinNavigationDrawer.kt` | Integrates `StudioSection.EVALUATION` (`YuzinDestination.EVALUATIONS`) into the Advanced Studio section switcher, tablet/rail navigation, and overview grid without altering `ChatScreen`. |

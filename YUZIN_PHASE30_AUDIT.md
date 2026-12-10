# YUZIN PHASE 30 — PRE-FLIGHT ARCHITECTURE & SECURITY AUDIT

**Audit Date:** 2026-12-07  
**Package:** `com.aistudio.yuzin.kmzrt` (`namespace = "com.example"`)  
**Firebase Project:** `gen-lang-client-0148336519` (`project_number: 519376884017`)  
**Firestore Database:** `ai-studio-android-yuzin-c60dc825-abb9-4820-ad53-f10156b21779`  

---

## 1. Existing Architecture Inspection Summary

### A. Backend (`backend/`)
- **Dispatcher & API Transport (`backend/app/api/`):**
  - `RequestDispatcher` (`dispatcher.py`) enforces CORS allowlist, optional HTTPS transport check, fail-closed `production` policy validation, IP sliding-window rate limit, verified Firebase ID token derivation (`owner_uid`), client UID spoofing rejection (`403`), App Check verification (`401`/`403`/`503`), per-user rate limit, body byte limits (`413`), schema validation (`400`), and JSON error envelope redaction.
  - `create_fastapi_app` (`fastapi_app.py`) delegates all routes to `RequestDispatcher` using FastAPI `0.165.2` + `lifespan` cleanup.
  - **Streaming Limitation Identified:** Currently `RequestDispatcher._build_sse_payload` collects all chunks from `orchestrator.stream(...)` into a single `bytes` buffer before `fastapi_app.py` yields it as one `StreamingResponse` chunk. True incremental SSE chunk forwarding is needed in Phase 30 when real streaming adapters exist.
- **Provider Abstraction & Registry (`backend/app/providers/`):**
  - `AiProviderAdapter` (`base.py`) already defines `capabilities`, `is_configured()`, `generate(NormalizedProviderRequest) -> NormalizedProviderResponse`, `stream(NormalizedProviderRequest) -> Iterator[NormalizedStreamChunk]`, and `ProviderAdapterError`.
  - `ProviderCapabilityRegistry` (`registry.py`) declares `groq` and `gemini` as `NOT_CONFIGURED` (`status = "NOT_CONFIGURED"`) with zero billable startup probes.
  - **Gap Identified for Phase 30:** `list_provider_statuses()` currently only outputs `"READY"` or `"NOT_CONFIGURED"`. Phase 30 requires rich truthful runtime status states (`NOT_CONFIGURED`, `CONFIGURED`, `AVAILABLE`, `TEMPORARILY_UNAVAILABLE`, `RATE_LIMITED`, `AUTHENTICATION_FAILED`) without issuing paid probe calls.
- **Orchestration & Extensions (`backend/app/services/`):**
  - `ConversationOrchestrator` (`orchestrator.py`) binds conversation ownership, performs atomic quota reservation/idempotent replay (`UsageAndQuotaController.begin_or_replay`), runs bounded timeout + retry execution via `ThreadPoolExecutor`, commits tokens/cost/response cache on success, and releases in-flight idempotency on failure.
  - **Gap Identified for Phase 30:** No dedicated provider-independent `PromptBuilder` module exists yet inside `backend/app/services/`. `ConversationOrchestrator` passes `NormalizedProviderRequest` straight through, which needs server-controlled system instructions, history deduplication, chronological ordering, and bounded truncation before reaching any external AI provider adapter.
- **Persistent Security Storage (`backend/app/storage/`):**
  - `FirestoreSecurityStorage` (production-approved), `SqliteSharedSecurityStorage` (WAL-mode multi-process local dev/test), and `InMemory*Store` (dev/unit test) handle IP/user rate limits, daily/monthly UTC quotas, idempotency, and privacy-hashed ownership bindings.
- **Secret Management & Redaction (`backend/app/security/redaction.py`, `observability/logger.py`):**
  - `redact_text` / `redact_mapping` already mask `Bearer`, JWTs, `AIza...`, `gsk_...`, `sk-...`, emails, and sensitive keys (`api_key`, `token`, `secret`, etc.).
  - `StructuredLogger` supports `extra_secrets` and preserves `log_private_content=False`. Wiring configured provider keys (`GROQ_API_KEY`) into `extra_secrets` provides defense-in-depth scrubbing.

### B. Android Boundary (`app/src/main/java/com/example/domain/`)
- **Live Chat Flow:** `YuzinViewModel` -> `ConversationEngine` -> `GeminiApiService` (Firebase AI Logic) + Room v16 + Firestore owner-scoped sync (`/firestore.rules`).
- **Passive Backend Client:** `YuzinBackendConfig` (`baseUrl = ""`), `YuzinBackendClient`, `YuzinBackendContracts`, `YuzinBackendApiService`, and `FirebaseBackendCredentialProvider` sit ready and unactivated (`YuzinPhase29BackendIntegrationTest.kt` 4/4 tests passing). Zero references to `GROQ_API_KEY` or Groq endpoints exist anywhere in `app/`.
- **Boundary Preservation Decision:** Leave Android production code completely untouched in Phase 30 (`no APK rebuild required`). Verify full Android regression (`46` suites, `799` tests).

---

## 2. Outstanding Phase 29.1 External Acceptance Gates (Explicitly Carried Forward)

| Phase 29.1 External Gate | Current Status | Blocks Live Production Migration? | Notes |
| --- | --- | --- | --- |
| **1. Live Firebase ID-token (`check_revoked=True`) & App Check verification against Firebase project `gen-lang-client-0148336519`** | **PENDING LIVE CREDENTIALS** | **YES** (required before production traffic) | Verified locally via `firebase-admin==6.9.0` SDK initialization, exception classification, RS256 crypto tests, and mocked/malformed SDK paths; live Google Identity Toolkit & App Check calls require project IAM credentials + client tokens. |
| **2. Live Firestore persistence smoke tests (`ai-studio-android-yuzin-c60dc825-abb9-4820-ad53-f10156b21779`)** | **PENDING LIVE CREDENTIALS** | **YES** (required before production traffic) | Verified locally via mocked Firestore transactions, real `google.api_core.exceptions` (`Aborted`, `DeadlineExceeded`), and multi-process SQLite WAL concurrency/restarts; live Firestore Emulator JARs and project write credentials are absent locally. |
| **3. Docker image build (`backend/Dockerfile`) & container runtime smoke check** | **PENDING EXTERNAL DOCKER ENGINE** | **YES** (required before Cloud Run deployment) | `docker` and `podman` are absent in this sandbox container; FastAPI ASGI + live `uvicorn app.main:app` subprocess passed locally in `backend/.venv`. |

**No bypasses:** Phase 30 keeps production fail-closed checks intact and never claims external gates or live Groq credit calls passed without actual execution evidence.

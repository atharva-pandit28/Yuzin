# YUZIN PHASE 29 — TARGET INTELLIGENCE BACKEND ARCHITECTURE

**Package:** `com.aistudio.yuzin.kmzrt`  
**Backend Package:** `backend/app/` (API Contract `v1`)  
**Scope:** Secure, provider-independent backend foundation and Android integration contract preparation (Phase 30 Groq & Phase 31+ Knowledge/Memory/Evaluation hooks reserved behind clean interfaces).

---

## 1. Architectural Overview & Request Flow

```text
+------------------------------------------------------------------------------+
| Android Client (com.aistudio.yuzin.kmzrt)                                    |
|  - Existing Gemini / Voice / Room v16 path preserved intact                  |
|  - Phase 29 Preparation: domain/backend/                                     |
|      * YuzinBackendConfig (HTTPS validation, timeouts; blank URL by default) |
|      * FirebaseIdTokenProvider (reuses FirebaseAuth.currentUser.getIdToken)  |
|      * YuzinBackendApiService (Retrofit + Moshi typed v1 contracts)          |
|      * DefaultYuzinBackendClient (offline check, auth header, error mapper)  |
+--------------------------------------+---------------------------------------+
                                       | HTTPS + Authorization: Bearer <ID_TOKEN>
                                       | + X-Firebase-AppCheck (optional/required)
                                       | + X-Request-Id
                                       v
+------------------------------------------------------------------------------+
| Trust Boundary 1: Edge / Middleware Layer (backend/app/middleware/)          |
|  - Strict CORS Policy (allowlist only, no wildcard * on auth endpoints)      |
|  - Body Size Limit (max_body_bytes, HTTP 413 on oversized payloads)          |
|  - Request ID & Trace Lifecycle Context + Redacted Structured Logging        |
|  - Per-User UID & Per-IP Sliding-Window Rate Limiting (HTTP 429 Retry-After) |
+--------------------------------------+---------------------------------------+
                                       v
+------------------------------------------------------------------------------+
| Trust Boundary 2: Security Verification (backend/app/security/)              |
|  - FirebaseIdTokenVerifier:                                                  |
|      * Cloud/Docker: firebase_admin.auth.verify_id_token(check_revoked=True) |
|      * Fail-closed when unconfigured / invalid / expired / revoked (401/503) |
|      * Derives AuthPrincipal(uid, ...) strictly from verified token claims   |
|  - AppCheckVerifier:                                                         |
|      * Cloud/Docker: firebase_admin.app_check.verify_token                   |
|      * Configurable enforcement (`required` fail-closed 401/403 vs `disabled`) |
|  - SessionOwnershipGuard:                                                    |
|      * Rejects cross-user conversation_id reuse (HTTP 403)                   |
|      * Supports optional Firestore /users/{uid}/sessions/{id} check hook     |
+--------------------------------------+---------------------------------------+
                                       v
+------------------------------------------------------------------------------+
| Core Orchestration & Cost Control (backend/app/services/)                    |
|  - Typed v1 Schema Validation (message length, role allowlist, context caps) |
|  - Usage & Quota Enforcement (daily/monthly token & request budgets)         |
|  - Extension Points (reserved interfaces for Phase 30+ — NOT active yet):    |
|      * KnowledgeRetrieverHook                                                |
|      * MemoryRetrieverHook                                                   |
|      * WebResearchHook                                                       |
|      * ToolExecutorHook                                                      |
|      * EvaluationHook & TeacherCouncilHook                                   |
|  - Bounded Timeouts + Non-Infinite Retry Guard (never retries 400/401/403/429|
|  - ProviderCapabilityRegistry & AiProviderAdapter invocation                 |
+--------------------------------------+---------------------------------------+
                                       v
+------------------------------------------------------------------------------+
| Trust Boundary 3: Provider Adapters (backend/app/providers/)                 |
|  - Abstract AiProviderAdapter (generate, stream, capabilities, health)       |
|  - NormalizedProviderResponse & NormalizedProviderError                      |
|  - Future adapters (Phase 30+): GroqAdapter, GeminiAdapter, OpenAIAdapter,   |
|    LocalInferenceAdapter (none hardcoded into Android UI or domain)          |
+------------------------------------------------------------------------------+
```

---

## 2. Backend Technology Decision (Section 3)

- **Selected Technology:** Modular Python 3.11 service (`backend/app/`) targeting **FastAPI + Uvicorn + Pydantic v2 + official `firebase-admin` SDK** in production (`requirements.txt`, `Dockerfile` for Cloud Run).
- **Why Python / FastAPI:**
  1. Matches the Phase 24 Cloud Run stateless HTTPS control API architecture in `/docs/TRAINING_LAB_CLOUD_ARCHITECTURE.md` and standard AI/LLM ecosystem tooling (RAG, evaluation, open-weight orchestration).
  2. Avoids introducing a disconnected second stack while preserving full async request handling, typed schemas, and official `firebase-admin` verification.
- **Environment Adaptation (Single Shared Engine, Dual HTTP Transport):**
  - The local container runtime has Python `3.11.2` stdlib + `OpenSSL 3.0.22`, without `pip`/`fastapi`/`firebase-admin` pre-installed.
  - Therefore, all core routing (`api/dispatcher.py`), typed schemas (`schemas/contracts.py`), security (`security/`), middleware (`middleware/`), orchestration (`services/`), provider registry (`providers/`), and observability (`observability/`) run cleanly with zero third-party import failures, while `api/fastapi_app.py` mounts the FastAPI ASGI app whenever `fastapi` is installed and `api/http_server.py` adapts the **exact same** `RequestDispatcher` onto `ThreadingHTTPServer` for local execution & real HTTP testing.

---

## 3. Component Responsibilities

| Module | Path | Responsibility |
|---|---|---|
| Core Config & Errors | `backend/app/core/config.py`, `errors.py` | Environment-driven limits/timeouts/quotas, HTTPS & CORS policies, typed `YuzinBackendError` mapping without internal stack traces. |
| Versioned Contracts | `backend/app/schemas/contracts.py` | Strict `v1` request/response/capability/usage/error dataclasses with explicit schema validation (rejects unknown/spoofed identity keys, enforces `user`/`assistant` roles, bounds history & message length). |
| Security & Privacy | `backend/app/security/` | Firebase Admin ID token verification, RS256 JWKS verification support, App Check verifier, per-conversation UID ownership registry, and regex/structural secret & PII redaction. |
| Middleware | `backend/app/middleware/` | Body size enforcement (`413`), sliding-window per-UID and per-IP rate limiting (`429`), strict CORS origin filtering, and header security controls. |
| Provider Abstraction | `backend/app/providers/` | `AiProviderAdapter` ABC, `ProviderCapabilities` metadata (streaming, tool calling, structured output, context window, usage reporting), and `ProviderCapabilityRegistry` (`NOT_CONFIGURED` / `READY` status without live billing probes). |
| Services & Orchestrator | `backend/app/services/` | Daily/monthly quota & usage tracker (no fabricated token counts/prices), bounded async/thread timeout execution, transient-vs-fatal error normalization, and future Phase 30+ extension hooks. |
| API & Entrypoint | `backend/app/api/`, `backend/app/main.py` | Endpoints: `GET /health`, `GET /ready`, `GET /v1/providers`, `GET /v1/usage`, `POST /v1/conversations/generate`, `POST /v1/conversations/stream`. |
| Observability | `backend/app/observability/logger.py` | Structured JSON event logging (`request_id`, `route`, `auth_outcome`, `latency_ms`, `rate_limited`, `error_code`, `usage`) with automatic credential/token/conversation redaction. |

---

## 4. Trust Boundaries & Failure Handling

1. **Client → Edge Middleware:** Client payload is untrusted. Enforces `Content-Length` / read cap before JSON parsing (`413 PAYLOAD_TOO_LARGE`), strips disallowed CORS origins, and applies IP abuse protection prior to auth cost.
2. **Edge → Auth & App Check:** `Authorization: Bearer <token>` is mandatory on all `/v1/*` endpoints. Missing/malformed/expired/revoked tokens fail closed (`401`). Uninitialized Firebase Admin credentials in `firebase_admin` mode fail closed (`503 AUTH_VERIFIER_UNAVAILABLE`)—never degrading to trust-client mode.
3. **Auth → Ownership & Orchestration:** Authenticated `uid` is derived **exclusively** from the verified token. Any client attempt to supply a mismatched `user_id`/`owner_id` or send a `conversation_id` previously bound to a different UID is denied (`403`). Client-supplied `history` cannot inject `system` prompts and is bounded by turn count and character/token limits.
4. **Orchestration → Provider Adapter:** Provider adapters receive normalized context (never raw Android internal objects) under strict `timeout_seconds` (`504 PROVIDER_TIMEOUT` on timeout). Provider upstream errors (`429`, `5xx`, auth/config) map to sanitized `ErrorEnvelope` responses without exposing provider API keys, headers, or stack traces, and **never** permanently lock out users on transient upstream errors.

---

## 5. Future Intelligence Extension Hooks (Reserved Only)

`backend/app/services/extensions.py` defines lightweight async `Protocol` hooks (`KnowledgeRetrieverHook`, `MemoryRetrieverHook`, `WebResearchHook`, `ToolExecutorHook`, `EvaluationHook`, `TeacherCouncilHook`) defaulting to no-op/unconfigured implementations so Phases 30–34 plug directly into `ConversationOrchestrator` without changing API contracts or provider adapters.

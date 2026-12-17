# YUZIN PHASE 36 — GROQ ADAPTER REPORT

**Date:** 2026-12-14  
**Files:**
- `backend/app/providers/groq_adapter.py` (`GroqProviderAdapter`)
- `app/src/main/java/com/example/domain/orchestration/UnifiedModelContracts.kt` (`GroqBackendProxySlotAdapter`)

---

## 1. Architecture & Isolation Rules

1. **Server-Side Only (`backend/app/providers/groq_adapter.py`):**
   - Reads `GROQ_API_KEY` exclusively from server environment configuration (`BackendSettings`).
   - Supports bounded timeouts, exponential backoff + jitter retries, `Retry-After` handling, cancellation via `threading.Event`, non-streaming completion, and incremental SSE chunk streaming.
   - Reports verified context windows for `llama-3.3-70b-versatile` (131,072 tokens) and `llama-3.1-8b-instant` (131,072 tokens), while keeping `RESEARCH_ASSISTANCE` (and `TOOL_PLANNING` on `llama-3.1-8b-instant`) in `unknown_capabilities`.
   - Readiness check (`is_configured()`, `runtime_status()`) never probes billable Groq inference endpoints.
2. **Android Client Representation (`GroqBackendProxySlotAdapter`):**
   - Marked `ProviderDeploymentRole.STAGING`.
   - Reports `NOT_CONFIGURED` when `YuzinBackendConfig.baseUrl` is blank and `CONFIGURED` (`isAvailable = false`) when a validated staging backend URL is configured.
   - Calling `generate()` directly from Android returns `UnifiedCompletionStatus.UNAVAILABLE` with `errorCategory = "POLICY_LOCKED_TO_GEMINI"` — enforcing that Android never executes direct Groq calls or embeds Groq credentials.

---

## 2. Verification Classification

- **Implemented and locally verified:** Android `GroqBackendProxySlotAdapter` states and blocked invocation (`YuzinPhase36ModelOrchestrationTest`); backend registration, capabilities, and inventory reporting (`test_unified_orchestration_and_routing.py`).
- **Blocked by environment:** `backend/tests/test_groq_provider.py` and `backend/tests/test_groq_orchestration_and_streaming.py` remain wheel-gated (`httpx` / `fastapi` absent in offline container).
- **Implemented but not live-verified:** Live inference against Groq Cloud API using a real `GROQ_API_KEY`.

# YUZIN PHASE 36 — PROVIDER REGISTRY REPORT

**Date:** 2026-12-14  
**Files:**
- `backend/app/providers/registry.py` (`ProviderCapabilityRegistry`, `ProviderTelemetryStats`, `UnconfiguredProviderDescriptor`, `build_default_provider_registry`)
- `app/src/main/java/com/example/domain/orchestration/UnifiedProviderRegistry.kt` (`UnifiedProviderRegistry`)

---

## 1. Registered Providers & Truthful Statuses

Both the backend and Android registries maintain an explicit, inspectable inventory covering all four provider identities:

| Provider ID | Deployment Role | Registered Implementation | Default Runtime State (Unconfigured Env) | Auth Mechanism |
|---|---|---|---|---|
| `gemini` | `PRODUCTION` | Android: `GeminiFirebaseAdapter` -> `GeminiApiService` / Backend: declared descriptor (`PRODUCTION` on client) | Android: `CONFIGURED` / `AVAILABLE` (via Firebase AI Logic); Backend: `NOT_CONFIGURED` | Firebase App Check + Auth (`firebase_app_check_managed`) |
| `groq` | `STAGING` | Backend: `GroqProviderAdapter` / Android: `GroqBackendProxySlotAdapter` | `NOT_CONFIGURED` until `GROQ_API_KEY` (backend) or validated staging `baseUrl` (Android) | Server env `GROQ_API_KEY` + Firebase Auth proxy |
| `openai` | `FUTURE_SLOT` | `FutureProviderSlotAdapter` / `OpenAiFutureSlotAdapter` | `NOT_CONFIGURED` (`isAvailable = false`) | `not_configured` |
| `local` | `FUTURE_SLOT` | `LocalModelProviderInterface` | `NOT_CONFIGURED` (`isAvailable = false`) | `on_device` (no engine installed) |

---

## 2. Telemetry & Zero-Billable-Probe Guarantee

- **No Paid Probes During Status Checks:** `ProviderCapabilityRegistry.list_provider_statuses()`, `build_unified_inventory()`, and `UnifiedProviderRegistry.inspectAllStatuses()` inspect local configuration, Firebase initialization flags, and runtime diagnostic trackers without issuing paid inference calls.
- **Per-Provider Telemetry:** Both registries record thread-safe telemetry (`total_requests`, `successful_requests`, `failed_requests`, `total_tokens`, `average_latency_ms`, `last_latency_ms`, `last_error_code`, `last_updated_ms`) fed from `ConversationEngine` execution hooks on Android (`onProviderExecutionOutcome`) and orchestrator execution hooks on the backend.
- **Account Isolation:** `ModelOrchestrationCoordinator.clearOwnerState(ownerUid)` wipes per-owner telemetry, evaluation results, and redacted audit notes on account change, sign-out, or deletion.

---

## 3. Verification Classification

- **Implemented and locally verified:** Registration, `build_unified_inventory()`, non-probing status reporting, telemetry recording/clearing, and `/v1/orchestration/inventory` dispatcher route (`test_unified_orchestration_and_routing.py`, `YuzinPhase36ModelOrchestrationTest`).
- **Blocked by environment:** FastAPI HTTP serialization against real Starlette/Uvicorn server (`fastapi`/`uvicorn` absent offline).

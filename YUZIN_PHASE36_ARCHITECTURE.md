# YUZIN PHASE 36 — UNIFIED MODEL ORCHESTRATION ARCHITECTURE

**Date:** 2026-12-14  
**Package:** `com.aistudio.yuzin.kmzrt` (`namespace = "com.example"`)  
**Scope:** Android (`app/`) & Python FastAPI Backend (`backend/`)

---

## 1. Architectural Goals & Hard Boundaries

Phase 36 establishes a provider-independent AI orchestration foundation across both the Android Kotlin client and the Python backend **without** disrupting active production chat:

1. **Active Production Route Preserved:** All live user chat and voice conversations on Android remain strictly routed through **`ConversationEngine`** -> **`GeminiApiService`** (`Firebase.ai.generativeModel(...)` via Firebase AI Logic + Firebase App Check).
2. **Recommendation-Only Policy Lock:** `TaskRoutingPolicyEngine` (`backend/app/providers/routing.py` & `app/src/main/java/com/example/domain/orchestration/TaskRoutingPolicyEngine.kt`) defaults `allowAutomaticSwitching = false`, enforces `activeProductionProvider = "gemini"`, and rejects any model-suggested provider override.
3. **Truthful Unimplemented Slots:** Reserved slots (`openai`, `local`) report `NOT_CONFIGURED` / `FUTURE_SLOT` with `UNKNOWN` unverified capabilities (`unknownCapabilities`), and return `PROVIDER_NOT_CONFIGURED` if invoked.
4. **No Schema Disruption:** Android Room remains pinned at **version 16** (`AppDatabase.kt`).

---

## 2. Layered Component Topology

```
Android UI (Advanced Studio Only — No Chat/Settings Provider Picker)
  ├─ AdvancedStudioScreen ("studio_entry_model_orchestration")
  └─ StudioModelOrchestrationScreen (runtime state, capabilities, task preview, eval)
        │
        ▼
Android Domain Layer (com.example.domain.orchestration)
  ├─ ModelOrchestrationCoordinator (diagnostics snapshot, eval trigger, owner cleanup)
  ├─ UnifiedProviderRegistry (registers Gemini, Groq Proxy Slot, OpenAI Slot, Local Slot)
  ├─ ModelCapabilityRegistry (per-model limits, verified/unknown capability tags)
  ├─ TaskRoutingPolicyEngine (deterministic eligibility + suitability + lock enforcement)
  ├─ ProviderContextBridge (unifies Phases 32–35 + overflow condensation + secret redaction)
  └─ UnifiedModelContracts (GeminiFirebaseAdapter, GroqBackendProxySlotAdapter,
                            OpenAiFutureSlotAdapter, LocalModelProviderInterface)
        │
        ▼ (Production execution ONLY)
GeminiApiService (Firebase AI Logic + Firebase App Check)


Python FastAPI Backend (backend/app/)
  ├─ api/dispatcher.py:
  │    GET  /v1/orchestration/inventory
  │    GET  /v1/orchestration/models
  │    POST /v1/orchestration/recommend
  │    GET  /v1/orchestration/evaluate/datasets
  │    POST /v1/orchestration/evaluate
  ├─ providers/base.py (7 runtime states, NormalizedProviderRequest/Response/StreamChunk,
  │                     FutureProviderSlotAdapter, LocalModelProviderInterface)
  ├─ providers/registry.py (ProviderCapabilityRegistry, ProviderTelemetryStats,
  │                         build_default_provider_registry)
  ├─ providers/groq_adapter.py (GroqProviderAdapter — STAGING, env GROQ_API_KEY)
  ├─ providers/capabilities.py (ModelCapabilityRegistry)
  ├─ providers/routing.py (TaskRoutingPolicyEngine)
  ├─ services/context_continuity.py (ProviderContextContinuityBuilder, ContextContinuityBundle)
  └─ evaluation/orchestration_eval.py (OrchestrationEvaluationAdapter — 10-scenario dev/heldout)
```

---

## 3. Implementation Status Classification

| Component | Status | Verification Evidence |
|---|---|---|
| Unified Provider Contracts & 7 Runtime States | **Implemented and locally verified** | `YuzinPhase36ModelOrchestrationTest` + `test_unified_orchestration_and_routing.py` |
| Gemini Firebase Adapter (Android) | **Implemented and locally verified** (offline status/diagnostic mapping) | `YuzinFirebaseAiDiagnosticsTest`, `YuzinPhase36ModelOrchestrationTest`; live Spark/Blaze calls require device Firebase runtime |
| Groq Backend Adapter & Android Proxy Slot | **Implemented but not live-verified** | Unit/mock tests (`test_groq_provider.py` wheel-gated in offline container; Android `GroqBackendProxySlotAdapter` verified locally); live `GROQ_API_KEY` API unexecuted |
| OpenAI & Local Model Future Slots | **Future provider slots** (`NOT_CONFIGURED`) | Truthful unconfigured errors & `UNKNOWN` capabilities verified locally |
| Dynamic Automatic Provider Switching | **Not implemented** (explicitly locked off by policy) | `allowAutomaticSwitching = false` verified across Android & backend |
| Cloud Deployment / Live Firebase Auth / FastAPI Wheel Tests | **Blocked by environment** | Container lacks `fastapi`, `httpx`, `uvicorn`, `firebase_admin` wheels & live Firebase staging host |

# YUZIN PHASE 36 — MODEL CAPABILITY REGISTRY REPORT

**Date:** 2026-12-14  
**Files:**
- `backend/app/providers/capabilities.py` (`ModelCapabilityProfile`, `ModelCapabilityRegistry`)
- `app/src/main/java/com/example/domain/orchestration/ModelCapabilityRegistry.kt` (`ModelCapabilityProfile`, `ModelCapabilityRegistry`)
- Backend Endpoint: `GET /v1/orchestration/models`

---

## 1. Registered Model Profiles & Verified vs. Unknown Capabilities

| Provider | Model ID | Role | Context Window | Max Output | Verified Capabilities | Unknown Capabilities |
|---|---|---|---|---|---|---|
| `gemini` | `gemini-3.8-flash` | `PRODUCTION` | 1,000,000 | 8,192 | `GENERAL_CONVERSATION`, `COMPLEX_REASONING`, `CODING`, `STRUCTURED_OUTPUT`, `TOOL_PLANNING`, `STREAMING`, `LONG_CONTEXT`, `RESEARCH_ASSISTANCE` | *(none)* |
| `gemini` | `gemini-3.5-flash-lite` | `PRODUCTION` | 1,000,000 | 4,096 | `GENERAL_CONVERSATION`, `STREAMING`, `STRUCTURED_OUTPUT`, `LONG_CONTEXT` | `TOOL_PLANNING` |
| `gemini` | `gemini-4-argon` | `PRODUCTION` (paid opt-in) | 1,000,000 | 8,192 | All 8 capability tags | *(none)* |
| `groq` | `llama-3.3-70b-versatile` | `STAGING` | 131,072 | 32,768 | 7 tags (`GENERAL_CONVERSATION`, `COMPLEX_REASONING`, `CODING`, `STRUCTURED_OUTPUT`, `TOOL_PLANNING`, `STREAMING`, `LONG_CONTEXT`) | `RESEARCH_ASSISTANCE` |
| `groq` | `llama-3.1-8b-instant` | `STAGING` | 131,072 | 8,192 | `GENERAL_CONVERSATION`, `STRUCTURED_OUTPUT`, `STREAMING`, `LONG_CONTEXT` | `TOOL_PLANNING`, `RESEARCH_ASSISTANCE` |
| `openai` | `unconfigured` | `FUTURE_SLOT` | `null` | `null` | *(empty)* | All 8 functional tags |
| `local` | `unconfigured` | `FUTURE_SLOT` | `null` | `null` | *(empty)* | All 8 functional tags |

---

## 2. Honesty & Pricing Transparency

- Unverified capabilities are explicitly retained in `unknownCapabilities` / `unknown_capabilities`.
- `pricingNote` / `pricing_input_per_1m_usd` stays `None` / Firebase tier-managed unless verified; no invented pricing tables are embedded.
- `requiresPaidTier = true` cleanly gates `gemini-4-argon` behind explicit user opt-in (`allowPaidTiers = true`).

---

## 3. Verification Classification

- **Implemented and locally verified:** Profile lookup, `find_capable_models()`, paid-tier gating, and `/v1/orchestration/models` route (`test_model_capability_registry_keeps_unknowns_honest`, `YuzinPhase36ModelOrchestrationTest`).

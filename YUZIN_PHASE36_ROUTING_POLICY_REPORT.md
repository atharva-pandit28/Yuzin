# YUZIN PHASE 36 — ROUTING POLICY REPORT

**Date:** 2026-12-14  
**Files:**
- `backend/app/providers/routing.py` (`TaskRoutingPolicyEngine`, `RoutingPolicyInput`, `RoutingDecision`, `RoutingCandidateScore`)
- `app/src/main/java/com/example/domain/orchestration/TaskRoutingPolicyEngine.kt` (`TaskRoutingPolicyEngine`, `TaskRoutingPolicyRequest`, `TaskRoutingDecision`, `RoutingCandidateEvaluation`)
- Backend Endpoint: `POST /v1/orchestration/recommend`

---

## 1. Deterministic Task-Routing Policy Rules

1. **Eligibility Filtering (Deterministic Checks):**
   - Rejects unimplemented `FUTURE_SLOT` entries (`isLiveImplemented == false`).
   - Rejects unhealthy runtime states (`NOT_CONFIGURED`, `UNSUPPORTED`, `AUTHENTICATION_FAILED`, `RATE_LIMITED`, `TEMPORARILY_UNAVAILABLE`).
   - Rejects paid models (`requiresPaidTier == true`) when `allowPaidTiers == false`.
   - Enforces required `ModelCapability` tags mapped by `AiTaskRouteType` (`FAST_CONVERSATION`, `COMPLEX_REASONING`, `CODING`, `RESEARCH_SYNTHESIS`, `STRUCTURED_PLANNING`, `KNOWLEDGE_MEMORY`, `FALLBACK`).
   - Rejects models where `estimatedInputTokens > 0.90 * contextWindow` (e.g., 200k token input exceeds 90% of Groq's 131,072 window while Gemini's 1,000,000 window stays eligible).
   - Rejects all candidates if `budgetRemainingRatio <= 0f`.
2. **Suitability Scoring & Low-Latency / Economy Adjustments:**
   - Starts from verified per-task suitability scores; applies deterministic boosts for fast-lite / 8B models under `preferLowLatency == true` or `budgetRemainingRatio < 0.20f`, plus `+0.02` stability preference for `PRODUCTION`.
3. **Production Lock & Anti-Hijack Policy:**
   - `allowAutomaticSwitching` defaults to `false`.
   - `selectedProviderId` remains locked to `activeProductionProviderId` (`"gemini"`) on Firebase AI Logic; higher-scoring staging candidates (if any) are surfaced strictly as **advisory recommendations** (`isRecommendationOnly = true`, `autoSwitchBlockedByPolicy = true`).
   - Any model-emitted provider suggestion (`modelSuggestedProviderId`) is treated as untrusted input, evaluated against policy, and blocked when attempting to override production (`modelOverrideBlocked = true`).

---

## 2. Verification Classification

- **Implemented and locally verified:** Production lock, advisory recommendation mode, adversarial model override blocking, paid-tier gating, 90% context-window protection, and explainable rejection maps verified on both Kotlin and Python (`YuzinPhase36ModelOrchestrationTest`, `test_unified_orchestration_and_routing.py`).
- **Not implemented:** Autonomous traffic switching (intentionally disabled for Phase 36).

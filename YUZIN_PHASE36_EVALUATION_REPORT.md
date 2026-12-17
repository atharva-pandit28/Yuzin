# YUZIN PHASE 36 — EVALUATION REPORT

**Date:** 2026-12-14  
**Files:**
- `backend/app/evaluation/orchestration_eval.py` (`OrchestrationEvaluationAdapter`)
- `app/src/main/java/com/example/domain/orchestration/ModelOrchestrationCoordinator.kt` (`ModelOrchestrationEvaluationAdapter`)
- Backend Endpoints: `GET /v1/orchestration/evaluate/datasets`, `POST /v1/orchestration/evaluate`

---

## 1. Benchmark Splits & 10-Scenario Matrix

Both Python and Android offline evaluation adapters test **10 non-overlapping scenarios across two isolated splits (`dev` and `held_out`)**, preserving Phase 31 `dev-v1` / `heldout-v1` datasets intact:

1. `general_conversation`
2. `complex_reasoning`
3. `coding`
4. `knowledge_retrieval`
5. `structured_output`
6. `tool_planning`
7. `multilingual` (Devanagari on dev; Hinglish on held-out)
8. `context_continuity`
9. `emotional_sensitivity`
10. `error_handling`

---

## 2. Observed Deterministic Verification Results

- **Python Backend (`OrchestrationEvaluationAdapter`, `execution_mode = "deterministic_contract_eval"`):**
  - `orchestration-dev-v1`: **10 / 10 passed** (`pass_rate = 1.0`).
  - `orchestration-heldout-v1`: **10 / 10 passed** (`pass_rate = 1.0`).
  - `fabricated_live_benchmarks = False`.
- **Android Evaluation (`ModelOrchestrationEvaluationAdapter` in `YuzinPhase36ModelOrchestrationTest`):**
  - `orch-android-dev-v1`: **10 / 10 passed**.
  - `orch-android-heldout-v1`: **10 / 10 passed** (verified after fixing `ProviderContextBridge.redactSensitiveTokens` ordering).
  - Compose UI button `orch_run_eval_heldout_btn` in `StudioModelOrchestrationScreen` verified **10 / 10 passed**.

---

## 3. Honesty & Live-Comparison Gate

- Deterministic contract suites verify prompt continuity assembly, redaction, policy locks, unconfigured provider error mapping, and Phase 31 rubric scoring **in-process without external API spend**.
- **Implemented but not live-verified:** Side-by-side live quality/latency evaluation comparing real Firebase AI Logic Gemini responses against live Groq API inference (`GROQ_API_KEY`) has **NOT** been executed in this offline container and is NOT fabricated.

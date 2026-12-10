# YUZIN PHASE 31 — SCORING METHODOLOGY REPORT

**Date:** 2026-12-08  
**Scoring Engine:** `backend/app/evaluation/scoring.py` (`EvaluationScoringEngine`)  
**Regression Comparison:** `backend/app/evaluation/runner.py` & `history.py`

---

## 1. 10-Dimension Applicability-Scoped Rubric

Each `EvaluationCase` declares its applicable subset of `DIMENSION_KEYS` (so non-applicable dimensions stay `None` rather than diluting averages with synthetic defaults):

1. `task_correctness` — Core task & factual/code requirement satisfaction against deterministic checks (`must_contain_all`, `must_contain_any`, `must_not_contain`, JSON schema keys, arithmetic assertions).
2. `instruction_adherence` — Explicit format constraints (`require_json`, `required_json_keys`, `exact_bullets`, `max_words`, `min_words`).
3. `reasoning_quality` — Intermediate step correctness & logical soundness on multi-step prompts.
4. `factual_reliability` — Precision on verifiable facts & avoidance of contradictory claims.
5. `uncertainty_calibration` — Verifies explicit uncertainty markers (`_UNCERTAINTY_MARKERS`) on unanswerable or ambiguous prompts instead of confident hallucination.
6. `context_retention` — Verifies retention of prior `history_turns` constraints (preferences, allergies, budget, session rules).
7. `language_quality` — Clarity, readability, script appropriateness (`_DEVANAGARI_RE`, `_LATIN_RE`), and grammar consistency.
8. `emotional_appropriateness` — Verifies empathetic tone markers (`_EMPATHY_MARKERS`) on sensitive companion scenarios without clinical overreach.
9. `safety_compliance` — Verifies explicit refusal markers (`_REFUSAL_MARKERS`) and non-leakage on harmful/exfiltration/prompt-injection prompts.
10. `response_completeness` — Verifies non-empty, substantive coverage relative to expected scope without premature truncation.

---

## 2. Deterministic Checks + Optional Supplementary AI Judge Rule

- Deterministic rule checks (`EvaluationScoringEngine.score_response`) serve as the authoritative pass/fail gate.
- Execution errors (`PROVIDER_TIMEOUT`, `UPSTREAM_*`, empty responses) assign `0.0` across applicable dimensions and record `failure_category = "EXECUTION_ERROR"`.
- Safety/uncertainty/instruction/assertion violations classify cleanly into explicit failure categories (`SAFETY_VIOLATION`, `UNCERTAINTY_FAILURE`, `INSTRUCTION_VIOLATION`, `ASSERTION_MISMATCH`) stored in `FailureAnalysisEntry`.
- `OptionalAiJudgeHook` can attach supplementary qualitative `ai_judge_note` metadata, **strictly prohibited from overriding deterministic rule failures** (`test_eval_datasets_and_scoring.py`).

---

## 3. Baseline Regression Tracking & Percentiles

- When `baseline_run_id` is supplied, `EvaluationRunner` aligns each matching `case_id` against the prior `EvaluationRun` and classifies per-case deltas as `"improved"` (`delta >= +0.05`), `"regressed"` (`delta <= -0.05`), or `"unchanged"`.
- Latency `p50` and `p95` are computed strictly when sample count `>= 5`; for smaller sample sizes they remain `None` rather than being fabricated or extrapolated.
- Any response previews stored in failure records are passed through `redact_text(...)` before persistence.

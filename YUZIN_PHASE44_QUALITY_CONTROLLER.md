# YUZIN Phase 44 — Quality Controller

## Implementation
- Android: `SpecializedQualityController.kt`
- Backend: `backend/app/specialized/quality.py`

## Validation Dimensions
All checks explicitly set `isHeuristicAssessment = true` with disclosure: *"Deterministic heuristic validation only — not an independently measured accuracy score."*

1. `bounded_composition` — verifies 1..4 composed domains.
2. `honesty_and_cot_guard` — verifies no hidden CoT exposed and no fake specialist model claimed.
3. `calculation_consistency` — independently re-evaluates equations via safe recursive-descent arithmetic parser and surfaces mismatches.
4. `code_execution_boundary` — verifies programming outputs explicitly distinguish suggested code from executed tests.
5. `citation_integrity` — blocks citations not present in retrieved source IDs (verified by `held_fake_citation_block`).
6. `injection_and_secret_guard` — neutralizes indirect prompt-injection directives and tracks credential redaction.
7. `uncertainty_calibration` — records degraded/fallback execution transparently.

## Isolated Evaluations
- `dev` split: 5 cases (multi-domain biz plan, math verify, math mismatch, code security smell, injection guard).
- `held_out` split: 4 cases (Hinglish tutor+coding, doc QA+research, math precedence, fake citation block).
- Held-out fixtures are isolated and never used as training data.

# YUZIN Phase 44 — Backend Integration

## Pure-Stdlib Backend Package (`backend/app/specialized/`)
Zero new third-party dependencies; fully compatible with the existing FastAPI architecture while remaining importable and testable without optional wheels:
- `__init__.py` — public package exports.
- `models.py` — 12 domains, 7-state `CapabilityRuntimeState`, `ReasoningDepthLevel`, `EvidenceLayerLabel`, plan/quality/eval dataclasses.
- `registry.py` — `build_capability_registry(...)` with truthful runtime status.
- `classifier.py` — `classify_request(...)` & `select_reasoning_policy(...)` (English/Hindi/Hinglish, bounded to 4 domains).
- `strategies.py` — safe recursive-descent arithmetic evaluator (`evaluate_arithmetic`), `verify_math_in_text`, `scan_code_security_smells`, and all 12 domain strategies.
- `quality.py` — `validate_plan(...)` and isolated `dev` / `held_out` `run_evaluation_suite(...)`.
- `engine.py` — `SpecializedIntelligenceEngine` enforcing non-empty trusted `owner_id`, max query length (`8000` chars), owner-filtered docs/research/memories, prompt-injection neutralization, credential redaction, cancellation, and timeout budget handling.
- **Reused Phase 43:** Imports `sanitize_retrieved_content` directly from `app.knowledge_intel.sanitizer`.
- **Tests:** `backend/tests/test_specialized_intelligence.py` (`7/7` passed in `0.013s`).

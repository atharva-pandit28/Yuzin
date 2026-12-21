# YUZIN Phase 43 — Backend Test Results

## Phase 43 Backend Suite (`backend/tests/test_knowledge_intel.py`)
- Command: `PYTHONPATH=backend python3 -m unittest backend/tests/test_knowledge_intel.py -v`
- **Result:** `4 / 4 PASSED` in `0.003s` (pure Python stdlib, zero new dependencies):
  - `test_prompt_injection_and_secret_redaction` — OK
  - `test_graph_owner_isolation_provenance_and_gaps` — OK
  - `test_quality_auditor_flags_revalidation_not_false` — OK
  - `test_isolated_benchmarks_honest_not_configured` — OK

## Full Backend Test Discovery (`backend/tests/test_*.py`)
- **Total Files:** `33`
- **Passed:** `26 / 33` (including `test_knowledge_intel.py` and `test_personal_assistant.py`)
- **Failed Strictly Due to Missing Optional Container Wheels:** `7 / 33` (`0` code/logic failures):
  - `test_asgi_uvicorn.py` (`uvicorn` wheel absent)
  - `test_eval_history_ownership_and_policy.py` (`fastapi`/`httpx` wheels absent)
  - `test_firebase_admin_sdk.py` (`firebase_admin` wheel absent)
  - `test_groq_orchestration_and_streaming.py` (`httpx`/`fastapi` wheels absent)
  - `test_groq_provider.py` (`httpx` wheel absent)
  - `test_eval_reliability_engine.py` (`httpx` is `None` -> `MockTransport` `AttributeError`)
  - `test_eval_runner_and_comparison.py` (`httpx` is `None` -> `MockTransport` `AttributeError`)

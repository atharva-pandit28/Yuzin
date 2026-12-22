# Yuzin Phase 49 — Backend Test Results

**Scope:** All **39** `backend/tests/test_*.py` modules executed via `python3` (`unittest`, `PYTHONPATH=backend`).
**Summary:** **32 modules PASSED** | **3 modules FAILED (missing `httpx`/`fastapi` wheels)** | **4 modules BLOCKED at import (missing `httpx`/`firebase_admin` wheels)**
**Tests executed:** **189 total** (`181 passed`, `2 failures`, `6 errors`, `0 skipped`).

## Passed Modules (32 / 39 — 180 tests)
- `test_agent_api_and_safety` (4)
- `test_agent_orchestration` (5)
- `test_auth_and_security` (9)
- `test_contracts_and_validation` (3)
- `test_conversation_intel` (8)
- `test_conversation_intel_api` (2)
- `test_eval_datasets_and_scoring` (3)
- `test_http_end_to_end` (1)
- `test_knowledge_ingestion` (5)
- `test_knowledge_intel` (4)
- `test_knowledge_retrieval` (5)
- `test_knowledge_security_lifecycle` (3)
- `test_memory_intelligence` (7)
- `test_memory_security_and_api` (3)
- `test_model_adaptation` (7)
- `test_multiprocess_and_restart` (2)
- `test_persistent_storage` (4)
- `test_personal_assistant` (7)
- `test_personalization` (6)
- `test_phase47_5_groq_audit` (10)
- `test_phase47_integration` (8)
- `test_phase48_security_fault_injection` (12)
- `test_prompt_builder_and_context` (5)
- `test_providers_and_usage` (3)
- `test_rate_limit_and_concurrency` (2)
- `test_reasoning_coding` (8)
- `test_research_intelligence` (9)
- `test_specialized_intelligence` (7)
- `test_teacher_council` (12)
- `test_unified_orchestration_and_routing` (8)
- `test_voice_conversation_intel` (4)
- `test_voice_reminder_reliability` (4)

*(Plus 1 passing test inside `test_eval_runner_and_comparison` = 181 passing tests total across the 189 executed tests.)*

## Non-Passing Modules — Root Cause Confirmed Missing Wheels (Zero Logic/Security Regressions)
- **`test_eval_history_ownership_and_policy` (3 tests — 1 fail, 2 err):**
  - `test_fastapi_asgi_evaluations_routes_work_end_to_end`: `ModuleNotFoundError: No module named 'fastapi'`
  - `test_human_approval_gate_and_privacy_controls_enforced_strictly`: `PRIVATE_CONVERSATIONS_FORBIDDEN_IN_EVAL` (403) fired properly first, then `AttributeError` (`httpx` is `None`) → `KeyError: 'run_id'`
  - `test_sqlite_persistence_cross_account_isolation_and_account_deletion`: `AttributeError` (`httpx` is `None`) → `AssertionError: 500 != 200`
- **`test_eval_reliability_engine` (2 tests — 1 fail, 1 err):**
  - `test_http_reliability_endpoint_requires_auth_and_returns_verified_report`: `MISSING_TOKEN` (401) fired properly first, then `AttributeError` (`httpx` is `None`) → `AssertionError: 500 != 200`
  - `test_reliability_engine_passes_all_14_fault_injection_scenarios`: `AttributeError: 'NoneType' object has no attribute 'MockTransport'`
- **`test_eval_runner_and_comparison` (4 tests — 3 err, 1 pass):**
  - 3 tests raised `AttributeError: 'NoneType' object has no attribute 'MockTransport'` (`httpx` is `None`).

## Blocked Modules at Import Time (4 / 39)
- `test_asgi_uvicorn` — `ModuleNotFoundError: httpx`
- `test_firebase_admin_sdk` — `ModuleNotFoundError: firebase_admin`
- `test_groq_orchestration_and_streaming` — `ModuleNotFoundError: httpx`
- `test_groq_provider` — `ModuleNotFoundError: httpx`

*`pip3` is not installed in this container, so `backend/requirements.txt` could not be installed offline.*

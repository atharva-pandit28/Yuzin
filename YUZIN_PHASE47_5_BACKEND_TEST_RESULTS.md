# YUZIN PHASE 47.5 — BACKEND TEST RESULTS

**Python Runtime:** Python 3.11 (`PYTHONPATH=backend python3 -m unittest`)
**Environment Package Status:**
- `httpx`: **MISSING**
- `fastapi`: **MISSING**
- `firebase_admin`: **MISSING**
- `pydantic`: **MISSING**
- `GROQ_API_KEY`: **UNSET**

## Executed & Passed Suites (36 / 36 tests)
Command:
```bash
PYTHONPATH=backend python3 -m unittest \
  backend/tests/test_phase47_5_groq_audit.py \
  backend/tests/test_providers_and_usage.py \
  backend/tests/test_unified_orchestration_and_routing.py \
  backend/tests/test_voice_reminder_reliability.py \
  backend/tests/test_phase47_integration.py \
  backend/tests/test_contracts_and_validation.py
```
Result: **`Ran 36 tests in 0.507s — OK`** (`0` failures, `0` errors, `0` skipped).

### Focused Suite: `backend/tests/test_phase47_5_groq_audit.py` (10 / 10 passed)
- `test_config_validation_rejects_insecure_url_and_disallowed_model` — OK
- `test_disabled_groq_reports_not_configured` — OK
- `test_missing_api_key_reports_not_configured` — OK
- `test_missing_httpx_raises_provider_adapter_error_not_type_error` — OK (verifies Phase 47.5 bug fix)
- `test_resolve_model_blocks_disallowed_model` — OK
- `test_retry_after_header_parsing` — OK
- `test_secret_redaction_strips_groq_key` — OK
- `test_unified_inventory_keeps_gemini_production_and_no_auto_switch` — OK
- `test_routing_policy_blocks_unapproved_auto_switch` — OK
- `test_usage_dict_parsing_handles_valid_and_malformed` — OK

### Contract Fix Applied Before Passing
- `backend/tests/test_phase47_5_groq_audit.py` initially imported `ContextLimitsSchema`, which does not exist in `backend/app/schemas/contracts.py`. Updated to the actual production contract dataclass **`ContextLimits`** (no production contract renamed or invented).

## Blocked Suites (Environment Dependency Missing)
| Test Suite | Status | Exact Failure |
| --- | --- | --- |
| `backend/tests/test_groq_provider.py` | `BLOCKED` | `ModuleNotFoundError: No module named 'httpx'` |
| `backend/tests/test_groq_orchestration_and_streaming.py` | `BLOCKED` | `ModuleNotFoundError: No module named 'httpx'` |

*Note:* Other unrelated backend suites requiring `fastapi`/`firebase_admin` were not claimed as run in this Phase 47.5 milestone.

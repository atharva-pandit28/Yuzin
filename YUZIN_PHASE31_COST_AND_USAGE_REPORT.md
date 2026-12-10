# YUZIN PHASE 31 — COST, TOKEN & USAGE ACCOUNTING REPORT

**Date:** 2026-12-08  
**Components:** `backend/app/evaluation/runner.py`, `backend/app/evaluation/policy.py`, `backend/app/services/usage_control.py`

---

## 1. Safe Default Execution & Anti-Drain Guardrails

1. **Zero-Cost Default Mode (`mock_fixture`):** Unless a caller passes `execution_mode="live_provider"`, `explicit_live_opt_in=True`, AND the backend explicitly enables `YUZIN_EVAL_ALLOW_LIVE_PROVIDER_CALLS=true`, every evaluation and reliability run executes cleanly via deterministic `httpx.MockTransport` fixtures incurring **$0.00 external API spend**.
2. **Per-Run Budget Caps (`EvaluationPolicyConfig`):**
   - `max_cases_per_run = 27`
   - `max_requests_per_eval_run = 30`
   - `max_run_timeout_seconds = 45.0`
   - `max_retries_per_case = 1`
3. **User Quota Enforcement in Live Mode:** Opt-in live evaluation runs invoke `UsageAndQuotaController.begin_or_replay(...)` and `commit_success(...)` so daily/monthly token & request quotas account accurately across the caller's UID.

---

## 2. Unfabricated Token & Cost Accounting

- `tokens_reported_by_provider`: Set to `True` only when the provider payload explicitly reports token counts.
- `estimated_cost_usd`: Set to `None` (`Not reported` / `N/A` in UI) whenever pricing rates are unconfigured (observed cleanly in both `dev-v1` and `heldout-v1` evaluation runs where `estimated_cost_usd = None` instead of returning fabricated USD estimates).
- Verified fixture token counts: `dev-v1` (18 cases) = `1427` fixture usage tokens; `heldout-v1` (9 cases) = `674` fixture usage tokens; `$0.00` live spend in all automated tests.

# YUZIN PHASE 29 — COST AND USAGE REPORT

**Component:** `backend/app/services/usage_control.py` + `/v1/usage` + `BackendUsageMetadataDto`  

---

## 1. Implemented Usage Governance & Quotas

Per-user consumption is tracked in `UsageAndQuotaController` across UTC daily (`YYYY-MM-DD`) and monthly (`YYYY-MM`) buckets:

| Limit Setting | Default | Environment Variable |
| --- | --- | --- |
| Daily requests / user | `250` | `YUZIN_DAILY_USER_REQUEST_LIMIT` |
| Monthly requests / user | `5,000` | `YUZIN_MONTHLY_USER_REQUEST_LIMIT` |
| Daily tokens / user | `120,000` | `YUZIN_DAILY_USER_TOKEN_LIMIT` |
| Monthly tokens / user | `2,000,000` | `YUZIN_MONTHLY_USER_TOKEN_LIMIT` |
| User request burst | `30 / 60s` | `YUZIN_USER_RATE_LIMIT_REQUESTS` |
| IP request burst | `60 / 60s` | `YUZIN_IP_RATE_LIMIT_REQUESTS` |

Exceeding daily/monthly request or token caps raises HTTP `429 USER_QUOTA_EXCEEDED` cleanly prior to invoking any upstream provider adapter.

---

## 2. Anti-Fabrication Policy for Tokens & Cost

- **Honest Token Reporting:** `tokens_reported_by_provider` is `false` whenever an adapter does not return real usage counts; `prompt_tokens`, `completion_tokens`, and `total_tokens` stay `null` rather than guessing word multipliers.
- **Explicit Opt-In Pricing (`ModelPricingRate`):** `estimate_cost()` calculates `estimated_cost_usd` ONLY when both `(provider_id, model_id)` pricing rates AND provider-reported token counts are present; otherwise it returns `null` cleanly (`test_14` verifies this behavior).
- **Zero Readiness Probe Cost:** `/ready` and `/v1/providers` inspect local adapter configuration (`is_configured()`) and never invoke billable remote provider health endpoints.

---

## 3. Infrastructure Cost Status in Phase 29

- **Cloud hosting spend:** `$0` (no Cloud Run, Cloud SQL, or billing-enabled API provisioned yet).
- **Active provider spend:** No new paid LLM provider enabled in Phase 29 (`groq` and `gemini` declared as `NOT_CONFIGURED` on backend; Android continues existing Firebase AI Logic flow).

# YUZIN PHASE 29.1 — COST CONTROL & PRIVACY REPORT

**Phase:** Phase 29.1 — Backend Production Readiness & Security Hardening  
**Date:** 2026-12-07  

---

## 1. Cost & Abuse Controls Added in Phase 29.1

1. **Duplicate Request / Retry Protection (`idempotency`):**
   - Repeated `POST /v1/conversations/generate` requests carrying an already-completed `(owner_uid, request_id)` return the persisted response payload cleanly **without** invoking an upstream AI provider adapter and **without** double-charging daily/monthly request or token quotas.
   - Concurrent duplicate `(owner_uid, request_id)` while the first attempt is still executing fails immediately with HTTP `409 DUPLICATE_REQUEST_IN_FLIGHT`.
   - Failed requests release the `in_flight` idempotency guard cleanly so legitimate client retries can proceed, while still recording diagnostic failure counts.
2. **Atomic Quota Reservation Before Provider Invocation:**
   - Daily request/token limits (`YUZIN_DAILY_USER_REQUEST_LIMIT`, `YUZIN_DAILY_USER_TOKEN_LIMIT`) and monthly limits (`YUZIN_MONTHLY_USER_REQUEST_LIMIT`, `YUZIN_MONTHLY_USER_TOKEN_LIMIT`) are reserved atomically inside storage transactions **before** calling provider adapters, preventing multi-instance race overshoots.
3. **Zero Fabricated Token Usage or Pricing:**
   - Adapters not reporting token counts (`tokens_reported_by_provider=False`) record `null` tokens and `null` cost (`estimated_cost_usd: null`), never guessed or extrapolated numbers.
4. **Firestore Document Footprint Analysis:**
   - Sliding-window rate limiting uses a constant **2-bucket `O(1)` document** (~200 bytes per hashed IP/UID) rather than unbounded timestamp arrays, avoiding 1 MiB document limits and excessive read bandwidth.
   - Each authenticated `/v1/conversations/generate` turn performs ~5–6 Firestore document reads and ~4–6 document writes (ownership bind/check, IP/user rate limits, daily/monthly quota + idempotency reservation, commit/completion). Operational billing scales directly with Google Cloud Firestore pricing per read/write/delete on Cloud Run and remains $0 locally.

---

## 2. Privacy & Data Minimization Controls

1. **Hashed Storage Keys (`SHA-256`):**
   - Rate-limit document keys hash IP addresses and UIDs (`{scope}_{sha256(key)}`).
   - Ownership records store `conversation_id_hash` and `owner_uid_hash` only; no conversation messages, user prompts, model outputs, emails, or raw client UIDs are written to `_yuzin_backend_ownership`.
2. **Non-Disclosing Cross-Account Denial:**
   - Accessing another user's `conversation_id` returns `403 CONVERSATION_OWNERSHIP_VIOLATION` (`"Access denied: conversation is unavailable for this account."`) without leaking whether the ID belongs to another user or disclosing the owner UID.
3. **Self-Service Account Security Record Deletion (`DELETE /v1/account/security-data`):**
   - Verified end-to-end: authenticated user can purge all their stored quota buckets (`daily`, `monthly`, `meta`), idempotency records, and ownership mappings using `UsageAndQuotaController.delete_user_usage(uid)` + `OwnershipStore.delete_owner_records(uid)` without affecting any other user.
4. **Zero Prompt/Token Logging & Diagnostic Minimalism:**
   - `/health` and `/ready` expose boolean readiness states, mode names, and generic policy messages only — zero filesystem paths, UIDs, secret values, or credentials.
   - Structured JSON logs preserve `log_private_content=False` and `pseudonymous_uid_hash(uid)`.

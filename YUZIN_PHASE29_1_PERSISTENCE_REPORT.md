# YUZIN PHASE 29.1 — PERSISTENT SECURITY STORAGE REPORT

**Phase:** Phase 29.1 — Backend Production Readiness & Security Hardening  
**Date:** 2026-12-07  
**Named Production Firestore DB:** `ai-studio-android-yuzin-c60dc825-abb9-4820-ad53-f10156b21779`  

---

## 1. Storage Architecture & Explicit Capability Separation

All persistent security state is routed through narrow storage protocols in `backend/app/storage/interfaces.py`:
- `RateLimitStore` (`check_and_increment`, `is_ready`)
- `UsageQuotaStore` (`begin_or_replay`, `commit_success`, `record_failure`, `get_summary`, `delete_user_usage`, `is_ready`)
- `OwnershipStore` (`assert_and_bind_owner`, `get_owner`, `delete_owner_records`, `is_ready`)
- `SecurityStorageBundle` (aggregates stores, `StorageCapability`, aggregate `is_ready()`, and `close()`)

### Adapter Comparison & Capability Matrix

| Storage Mode | Implementation | Persistent Across Process Restarts | Shared Across Multiple Hosts / Replicas | Production Approved (`YUZIN_ENV=production`) | Primary Use Case |
| --- | --- | --- | --- | --- | --- |
| `firestore` | `FirestoreSecurityStorage` (`backend/app/storage/firestore_store.py`) | Yes | Yes (Google Cloud Firestore) | **Yes** (`is_production_approved=True`) | Production Cloud Run multi-instance deployment |
| `sqlite` | `SqliteSharedSecurityStorage` (`backend/app/storage/sqlite_store.py`) | Yes (SQLite WAL file) | **No** (single host / shared local disk only) | **No** (`is_production_approved=False`) | Local persistent dev & real multi-process OS/restart tests |
| `memory` | `InMemory*Store` (`backend/app/storage/memory_store.py`) | No | No | **No** (`is_production_approved=False`) | Fast isolated unit tests & single-process ephemeral dev |

Attempting to boot or serve `/v1/*` with `YUZIN_ENV=production` using either `memory` or `sqlite` immediately fails closed (`503 PRODUCTION_SECURITY_NOT_READY` on `/v1/*`, `503` on `/ready`).

---

## 2. Firestore Schema & Transactional Semantics (`FirestoreSecurityStorage`)

| Collection | Document ID Format | Fields Stored | Purpose & Contention Design |
| --- | --- | --- | --- |
| `_yuzin_backend_rate_limits` | `{scope}_{sha256(key)}` | `scope`, `window_start`, `curr_count`, `prev_count`, `updated_at_ms` | Fixed-size 2-window sliding counter (`O(1)` ~200 B document, avoids unbounded timestamp arrays). |
| `_yuzin_backend_quotas_daily` | `{sha256(uid)}_{YYYY-MM-DD}` | `uid_hash`, `date_key`, `requests`, `tokens` | UTC day bucket; natural UTC midnight rollover without manual cron purge required. |
| `_yuzin_backend_quotas_monthly` | `{sha256(uid)}_{YYYY-MM}` | `uid_hash`, `month_key`, `requests`, `tokens` | UTC calendar month bucket; verified on leap day `2024-02-29`, `2024-03-01`, and `2024-12-31 -> 2025-01-01`. |
| `_yuzin_backend_quotas_meta` | `{sha256(uid)}` | `uid_hash`, `provider_requests`, `failure_counts` | Cumulative per-provider & failure-category diagnostics keyed by pseudonymous `uid_hash`. |
| `_yuzin_backend_idempotency` | `{sha256(uid + ":" + request_id)}` | `uid_hash`, `request_id`, `status` (`in_flight`/`completed`), `response_payload`, `updated_at_ms` | Prevents duplicate billing/quota increments on retry (`is_duplicate_completed`) and concurrent identical `request_id` (`409`). |
| `_yuzin_backend_ownership` | `{sha256(conversation_id)}` | `conversation_id_hash`, `owner_uid_hash`, `created_at_ms` | Atomic first-bind & cross-account isolation using hashed UIDs. |

### Contention Retry, Rollback & Fail-Closed Handling

- `_run_transaction` invokes `tx._clean_up()`, `tx._begin()`, executes reads/writes inside the transaction, and calls `tx._commit()`.
- On application rejections (`RateLimitError`, `QuotaExceededError`, `ConflictError`, `BadRequestError`, `ForbiddenError`), `_rollback()` is executed and the domain exception propagates cleanly (`400`/`403`/`409`/`429`).
- On transient contention (`Aborted` / `Contention`), the transaction rolls back and retries up to `max_transaction_attempts` (default `5`) within `storage_timeout_seconds`.
- On retry exhaustion, `DeadlineExceeded`, timeout expiry, or uninitialized client (`None`), the store rolls back and raises `StorageUnavailableError` (`503 STORAGE_UNAVAILABLE`, `retryable=True`).

---

## 3. SQLite WAL Shared Storage (`SqliteSharedSecurityStorage`)

- Uses `sqlite3.connect(..., timeout=storage_timeout_seconds, isolation_level=None)` with `PRAGMA journal_mode=WAL;`, `PRAGMA synchronous=NORMAL;`, `PRAGMA busy_timeout=...`.
- Executes every mutating check (`rate_limits`, `begin_or_replay_quota`, `commit_quota_success`, `assert_and_bind_owner`) inside `BEGIN IMMEDIATE` write-locked transactions with bounded retry on `OperationalError("locked")` / `("busy")`.
- Missing or unwritable `sqlite_db_path` marks `is_ready() == (False, ...)` and raises `503 STORAGE_UNAVAILABLE`.

---

## 4. Edge-Case Verification Summary

- **UTC Rollovers:** Verified in `test_utc_midnight_leap_year_and_year_rollover_on_sqlite_and_firestore` across `2024-02-28 23:59:59Z -> 2024-02-29 00:00:01Z` (leap day daily reset, monthly retained), `2024-02-29 -> 2024-03-01` (monthly reset), and `2024-12-31 -> 2025-01-01` (year rollover) on both SQLite WAL and Firestore logic.
- **Multi-Process Atomic Concurrency & Process Restarts:** Verified in `test_multiprocess_and_restart.py` across independent OS server processes (`proc_a`, `proc_b`, `proc_c`) over real HTTP: 8 concurrent requests against `4` remaining quota slots allowed **exact `4` successes + `4` `429 USER_QUOTA_EXCEEDED`**, survived termination of `proc_a` and launch of `proc_c`, replayed `req-mp-1` without incrementing quota, and preserved cross-instance ownership blocks (`403`) and sliding rate limits (`429`).
- **Privacy Account Deletion (`DELETE /v1/account/security-data`):** Verified complete erasure of all caller usage, idempotency, and ownership documents while leaving unrelated accounts untouched.

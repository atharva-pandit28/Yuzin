# YUZIN PHASE 29.1 — PRE-HARDENING ARCHITECTURE & SECURITY AUDIT

**Audit Date:** 2026-12-07  
**Project:** Yuzin Android (`com.aistudio.yuzin.kmzrt`) + `backend/` (`gen-lang-client-0148336519`)  
**Scope:** Backend Production Readiness, Persistent Security State, Firebase Admin/App Check Verification, ASGI/Docker Runtime, and Fail-Closed Behavior  

---

## 1. Environment & Infrastructure Inventory

| Component | Current Observed State |
| --- | --- |
| Python runtime | `/usr/bin/python3` (Python 3.11.2, `venv` module present, `sqlite3` 3.40.1, `OpenSSL` 3.0.22; `pip`/`ensurepip` absent globally; outbound PyPI reachable for isolated `.venv`) |
| Docker daemon / CLI | `docker` and `podman` binaries are **absent** in container (`/var/run/docker.sock` absent) |
| Firebase CLI & Emulators | `/usr/local/bin/firebase` `15.37.0` present; `~/.cache/firebase/emulators` JAR cache is **absent** |
| Firebase Project & Firestore DB | Project `gen-lang-client-0148336519` (`project_number: 519376884017`), named database `ai-studio-android-yuzin-c60dc825-abb9-4820-ad53-f10156b21779` (`firebase.json`, `R.string.firestore_database_id`) |
| Client Firestore Rules | `/firestore.rules` (727 lines, default-deny root, owner-scoped `/users/{uid}/sessions/{sessionId}` and `/users/{uid}/messages/{messageId}`, validated in `firestore.test.js`) |
| Production Android AI | Active chat uses `ConversationEngine` + `GeminiApiService` (Firebase AI Logic) and Room v16; `DefaultYuzinBackendClient` is passive (`baseUrl = ""`) |

---

## 2. Component-by-Component Audit & Classification

### A. Authentication, App Check & Ownership

| Component | File(s) | Classification | Findings & Gap Analysis |
| --- | --- | --- | --- |
| Bearer header extraction & RS256 cryptographic verifier | `backend/app/security/firebase_auth.py` (`extract_bearer_token`, `Rs256JwtTokenVerifier`) | **Already implemented and verified** | Real RSA PKCS#1 v1.5 SHA-256 verification tested with ephemeral OpenSSL keys for valid, expired, revoked, wrong `aud`/`iss`, and `alg=none` tokens (`tests/test_auth_and_security.py`). |
| Official Firebase Admin ID-token verifier | `backend/app/security/firebase_auth.py` (`FirebaseAdminIdTokenVerifier`) | **Implemented but not fully verified** | Code calls `firebase_admin.auth.verify_id_token(..., check_revoked=...)` and fails closed (`503`) if SDK is missing, but `firebase-admin` SDK execution was unverified locally in Phase 29 due to missing wheels. **Live Google JWKS/revocation verification also requires external credentials.** |
| Official Firebase App Check verifier | `backend/app/security/app_check.py` (`FirebaseAdminAppCheckVerifier`) | **Implemented but not fully verified** | Fail-closed (`401`/`403`/`503`) logic written, but `firebase_admin.app_check.verify_token(...)` had zero SDK-backed tests in Phase 29 (tested only via `FakeAppCheckVerifier` + unready check). |
| Server-derived UID & client spoofing rejection | `backend/app/api/dispatcher.py`, `backend/app/schemas/contracts.py`, `backend/app/security/ownership.py` | **Already implemented and verified** | `owner_uid` comes strictly from verified token; client `user_id`/`owner_id`/`uid` JSON fields and `X-Client-Owner-Hint` mismatch return `403`. |
| Conversation ownership store | `backend/app/security/ownership.py` (`InMemoryConversationOwnershipStore`) | **Unsafe to enable in production** | Stored in a single-process Python `dict`. Resets on container restart, is not shared across Cloud Run instances, and `FirestoreSessionOwnershipHook` is an unimplemented `Protocol`. |

### B. Rate Limiting, Quotas & Idempotency

| Component | File(s) | Classification | Findings & Gap Analysis |
| --- | --- | --- | --- |
| Per-IP & per-user sliding-window rate limiter | `backend/app/middleware/rate_limit.py` (`SlidingWindowRateLimiter`) | **Unsafe to enable in production** | Process-local `deque` store (`dict[str, _WindowBucket]`). Not shared across Cloud Run replicas and resets on cold start/restart. |
| Daily & monthly usage/quota controller | `backend/app/services/usage_control.py` (`UsageAndQuotaController`) | **Unsafe to enable in production** | Process-local `dict` buckets and ledger. Not persistent across restarts, not concurrency-safe across instances, and lacks distributed storage fail-closed readiness enforcement. |
| Request idempotency / duplicate deduplication | `backend/app/services/orchestrator.py`, `usage_control.py` | **Missing** | Retrying or duplicating an identical `(owner_uid, request_id)` increments usage counters multiple times (`daily_requests` / `monthly_requests` / tokens). |
| Storage abstraction interfaces & readiness checks | `backend/app/` (`/ready`, `dispatcher.py`) | **Missing** | No shared storage interface (`RateLimitStore`, `UsageQuotaStore`, `OwnershipStore`) exists, and `/ready` does not check persistent storage availability or production security mode invariants. |

### C. Transport, Configuration, Packaging & Runtime

| Component | File(s) | Classification | Findings & Gap Analysis |
| --- | --- | --- | --- |
| Schema validation, body size & context caps | `backend/app/schemas/contracts.py`, `middleware/limits.py` | **Already implemented and verified** | Rejects unknown fields, `system` role injection, oversized bodies (`413`), and excessive history/metadata. |
| Strict CORS allowlist & HTTPS check | `backend/app/middleware/cors.py`, `middleware/limits.py` | **Already implemented and verified** | Rejects disallowed origins (`403`), never emits `*`, enforces HTTPS when `require_https=True`. |
| Secret/PII redaction & structured logging | `backend/app/security/redaction.py`, `observability/logger.py` | **Already implemented and verified** | Redacts keys/tokens/emails/signed URLs, uses pseudonymous `uid_hash`, hardcodes `log_private_content=False`. |
| FastAPI ASGI adapter | `backend/app/api/fastapi_app.py`, `backend/app/main.py` | **Implemented but not fully verified** | Written cleanly, but never imported or executed under Uvicorn/FastAPI in Phase 29. |
| Pinned production dependencies (`requirements.txt`) | `backend/requirements.txt` | **Unsafe to enable in production** *(unpinned ranges)* | Currently uses `>=` version ranges instead of pinned tested versions. |
| Production config readiness enforcement | `backend/app/core/config.py`, `dispatcher.py` | **Missing** *(fail-closed startup/readiness checks)* | Does not yet fail closed if `YUZIN_ENV=production` is paired with `in_memory` storage, `app_check_enforcement != "required"`, `require_https=False`, empty `cors_allowed_origins` with wildcard, or missing `firebase-admin`. |
| Container runtime (`Dockerfile`) & Cloud deployment | `backend/Dockerfile` | **Requires external infrastructure** | Docker CLI/daemon is unavailable in this build container; Cloud Run deployment & live Firebase project service credentials require external infrastructure approval. |

### D. Android Client Preparation & Existing App

| Component | File(s) | Classification | Findings & Gap Analysis |
| --- | --- | --- | --- |
| Passive Android backend DTOs & Retrofit client | `app/src/main/java/com/example/domain/backend/*` | **Already implemented and verified** | 4/4 tests passing, untouched live Gemini flow, blank default `baseUrl = ""`, remote HTTPS enforced, `MemoryPrivacyFilter` redaction verified. |
| Live Gemini / Room v16 / Auth / App Check / Firestore sync | Android app core | **Already implemented and verified** | 795 existing tests pass (`799` total); zero regressions or modifications needed in Phase 29.1. |

---

## 3. Firestore Compatibility Evaluation (Section 2 & 3 Design Input)

- **Existing Firestore schema (`/firestore.rules`):** Client collections under `/users/{userId}/sessions/{sessionId}` and `/users/{userId}/messages/{messageId}` follow strict client owner-only rules (`request.auth.uid == userId`). There is **no** top-level client `/conversations` collection, and backend server-side rate-limit/quota counters (`_yuzin_backend_*`) MUST NOT be writable directly from mobile clients.
- **Admin SDK advantage:** The backend uses `firebase_admin.firestore.client(database_id=settings.firestore_database_id)` with service account IAM credentials (Admin SDK bypasses client rules, while `/firestore.rules` keeps root `allow read, write: if false;` so mobile clients can never read/tamper with backend rate limits, quotas, or ownership mappings).
- **Transaction & contention design considerations:**
  - **Hot-spot avoidance:** Never store an unbounded array of timestamps or ledger entries inside a single Firestore document (1 MiB document limit + high contention). Store fixed-size counter/window documents per hashed key + period bucket (`_yuzin_backend_rate_limits/{scope_key}`, `_yuzin_backend_quotas/{uid_hash}/periods/d_{YYYY-MM-DD}` & `m_{YYYY-MM}`, `_yuzin_backend_ownership/{conv_hash}`, `_yuzin_backend_idempotency/{uid_req_hash}`).
  - **Rate-limit window math without unbounded arrays:** Use two adjacent fixed-size time buckets (`prev_count`, `curr_count`, `curr_window_start`) in a single small document per `(scope, key_hash)` updated inside `@firestore.transactional` (classic sliding-window counter approximation: `weighted = curr_count + prev_count * overlap_ratio`). Constant `O(1)` document size (~200 bytes), bounded 1 read + 1 write per rate-limit check, zero array growth.
  - **Expected Firestore reads/writes per authenticated `/v1/conversations/generate` request:**
    - Ownership lookup/create: `1` read (+ `1` write only on first turn of a new conversation)
    - IP + UID rate limits: `2` reads + `2` writes (or `1` combined/2 independent transactions; failed checks abort cleanly without inflating quota counters)
    - Daily + Monthly quota reservation/commit (+ idempotency check): `2–3` reads + `2–3` writes inside one atomic Firestore transaction (`daily` doc + `monthly` doc + `idempotency` doc)
    - **Total per new turn:** ~5–6 document reads and ~4–6 document writes. Operational cost depends on Google Cloud Firestore tier (Blaze free daily tier covers 50k reads / 20k writes / day; pricing source is official Google Cloud Firestore Pricing documentation—left without fabricated dollar numbers pending deployment approval).
  - **Transaction retries & timeouts:** Wrap Firestore transactions in bounded retry + explicit deadline timeout (`storage_timeout_seconds`), converting `Aborted` / `DeadlineExceeded` / `ServiceUnavailable` into fail-closed `503 STORAGE_UNAVAILABLE` rather than falling back to unlimited access.

---

## 4. Phase 29.1 Remediation Plan

1. Define clean storage protocols & data contracts in `backend/app/storage/` (`RateLimitStore`, `UsageQuotaStore`, `OwnershipStore`, `IdempotencyStore` / unified `SecurityStorageBundle`) with explicit `is_ready()` and `close()`.
2. Implement:
   - `FirestoreSecurityStorage` using atomic `firebase_admin.firestore` transactions (`@firestore.transactional`), bounded window counters, UTC calendar-keyed `YYYY-MM-DD` / `YYYY-MM` daily & monthly quotas, atomic `request_id` idempotency, cross-account-safe ownership binding, and account cleanup method.
   - `SqliteSharedSecurityStorage` (WAL-mode transactional SQLite via `BEGIN IMMEDIATE`) strictly for **multi-process / restart testing and explicit local dev**, clearly marked `persistent_across_process_restarts=True, distributed_across_hosts=False` so it is **rejected in `YUZIN_ENV=production`**.
   - Keep explicit `InMemory*` adapters labeled `development_only` and blocked in `YUZIN_ENV=production`.
3. Enforce strict production fail-closed validation in `BackendSettings`, `RequestDispatcher`, and `/ready` (production requires `firebase_auth_verifier` ready + `app_check` required & ready + `firestore` persistent storage ready + `require_https=True` + non-wildcard CORS).
4. Set up isolated `backend/.venv`, install pinned versions into `backend/requirements.txt`, execute real `uvicorn` ASGI runtime verification, test actual `firebase_admin.auth.verify_id_token(..., check_revoked=True)` and `firebase_admin.app_check.verify_token(...)` via the installed SDK + mocks/cryptographic tests (honestly separating mocked vs live Firebase), run true **multi-process** and **process-restart** tests, verify Android regression tests remain 100% green, and write all 10 Phase 29.1 reports.

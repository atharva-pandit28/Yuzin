# YUZIN PHASE 29 — SECURITY REPORT

**Audit Target:** `backend/` & `app/src/main/java/com/example/domain/backend/`  
**Firebase Project:** `gen-lang-client-0148336519`  

---

## 1. Threat Model & Implemented Controls

| Security Domain | Threat Mitigated | Implemented Defense |
| --- | --- | --- |
| **Authentication** | Unauthenticated calls, forged JWT signatures, `alg:none`, wrong project `aud`/`iss`, expired tokens, revoked sessions | `FirebaseAdminIdTokenVerifier` checks signature, expiration, `project_id`, and `check_revoked=True`. Fails closed (`503 AUTH_VERIFIER_UNAVAILABLE`) if SDK/credentials are absent. Cryptographic `Rs256JwtTokenVerifier` enforces RS256 PKCS#1 v1.5 SHA-256. |
| **App Attestation** | Cloned clients or automated curl abuse bypassing the Android app | `X-Firebase-AppCheck` verified via `FirebaseAdminAppCheckVerifier`. Production defaults to `required` (missing -> `401 APP_CHECK_REQUIRED`, invalid -> `403 APP_CHECK_INVALID`, unavailable verifier -> `503`). `optional`/`disabled` modes never misreport unverified calls as verified. |
| **Account Isolation (IDOR)** | Client impersonating another `uid` or accessing another user's `conversation_id` | Server extracts `owner_uid` exclusively from verified token `sub`/`uid`. Rejects `uid`/`user_id`/`owner_id`/`userId`/`ownerId` fields in request JSON (`403 UID_SPOOFING_REJECTED` / `400 FORBIDDEN_FIELD`) and `X-Client-Owner-Hint` mismatch (`403 UID_MISMATCH`). `InMemoryConversationOwnershipStore` rejects cross-user `conversation_id` reuse with `403 CONVERSATION_OWNERSHIP_VIOLATION`. |
| **Prompt / Role Injection** | Client supplying privileged `"system"` / `"developer"` history turns | `SUPPORTED_ROLES = {"user", "assistant"}`. Unknown fields and non-user/assistant roles return `400 UNSUPPORTED_ROLE` / `400 UNKNOWN_FIELD`. |
| **Resource Exhaustion / DoS** | Oversized JSON payloads, huge conversation histories, slow upstream hangs, infinite retries | `413 PAYLOAD_TOO_LARGE` at `max_request_body_bytes` (default `65,536`); bounded message length (`8,000`), history turns (`20`), turn chars (`4,000`), total history (`24,000`), metadata (`16`); `ThreadPoolExecutor` timeout -> `504 PROVIDER_TIMEOUT`; retries capped at `<= 2` (default `1`) and disabled on timeout. |
| **Abuse & Rate Limiting** | Brute force, flooding, quota exhaustion | Dual sliding-window rate limiter (`SlidingWindowRateLimiter`) per IP (`60/60s`) and per UID (`30/60s`) returning `429` + `Retry-After`. `UsageAndQuotaController` enforces daily/monthly request & token caps (`429 USER_QUOTA_EXCEEDED`). Upstream errors do NOT lock out users. |
| **CORS & Transport** | Cross-origin credential leaks, insecure plain HTTP in production | `CorsPolicy` validates exact `Origin` allowlist (`https://yuzin.app`), denies unknown origins (`403 CORS_ORIGIN_DENIED`), and never sets `Access-Control-Allow-Origin: *`. Production defaults `require_https=True` (`403 HTTPS_REQUIRED`). Android `YuzinBackendConfig` blocks remote `http://` endpoints. |
| **Log & Error Privacy** | Leaking API keys (`gsk_`, `AIza`, `sk-`), JWTs, signed URLs, emails, UIDs, or private user chat text | `redact_text` & `redact_mapping` strip secrets/emails before error serialization and structured logging. `StructuredLogger` logs pseudonymous 12-char SHA-256 `uid_hash`, never stores/logs raw prompt or reply bodies (`log_private_content=False` hardcoded). Android `DefaultYuzinBackendClient` filters all technical error messages with `MemoryPrivacyFilter.redactTechnicalError`. |
| **Client Secrets Hygiene** | Embedding backend URLs or provider API keys in Android APK | `YuzinBackendConfig.baseUrl` defaults to `""`; backend `.env.example` contains zero secrets or live keys; `.gitignore` ignores `.env` and `*.json` service account credentials. Existing `firestore.rules` remains untouched and owner-scoped. |

---

## 2. Verification Matrix (Security Tests)

Every control above has direct automated test coverage in `backend/tests/` and `YuzinPhase29BackendIntegrationTest.kt`:
- Invalid signature / forged kid / wrong `aud` / wrong `iss` / `alg=none` -> HTTP `401` (`test_02`)
- Expired & revoked tokens -> HTTP `401 TOKEN_EXPIRED` / `TOKEN_REVOKED` (`test_03`, `test_04`)
- Missing `firebase-admin` in required mode -> HTTP `503` fail-closed (`test_04`, `test_06`)
- Missing/invalid App Check -> HTTP `401` / `403` (`test_06`)
- Cross-user `conversation_id` & header/body `uid` spoofing -> HTTP `403` (`test_07`)
- System role injection & unknown fields -> HTTP `400` (`test_08`)
- Oversized JSON payload -> HTTP `413` (`test_09`)
- Secret & private message absence from error responses and structured logs (`test_14`, `test_15`)
- HTTPS enforcement (`require_https=True`) & strict CORS origin rejection (`test_require_https_enforced_in_production_mode`, `test_17`)
- Android HTTPS enforcement & error redaction (`YuzinPhase29BackendIntegrationTest`)

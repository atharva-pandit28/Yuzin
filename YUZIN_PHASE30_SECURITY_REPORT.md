# YUZIN PHASE 30 — SECURITY REPORT

**Phase:** 30 — Groq AI Provider Integration  
**Date:** 2026-12-07

---

## 1. Secret Management & Key Isolation

- **Server-side only:** `GROQ_API_KEY` is read strictly from server environment variables inside `BackendSettings.from_env()` (`backend/app/core/config.py`). It is marked `field(default="", repr=False)` on `BackendSettings` so object stringification never leaks it.
- **Zero Android exposure:** Search across `app/` confirms zero references to `GROQ_API_KEY` or Groq endpoints in Kotlin source, Gradle configs, `BuildConfig`, `strings.xml`, or assets. Android clients never handle Groq credentials.
- **Log & error scrubbing:**
  - `build_dispatcher()` passes `(cfg.groq_api_key,)` into `StructuredLogger(extra_secrets=...)`.
  - `GroqProviderAdapter._scrub()` runs `redact_text(..., extra_secrets=(self._settings.groq_api_key,))` on all upstream error messages before constructing `ProviderAdapterError`.
  - `redaction.py` additionally masks regex patterns (`Bearer ...`, `gsk_...`, `sk-...`, JWTs, emails, private keys, signed query strings).
  - Verified by unit test (`test_invalid_model_and_401_413_error_mapping_with_secret_scrubbing`) and E2E test (`test_end_to_end_groq_generate_idempotency_quota_cost_and_secret_redaction`).

---

## 2. Authentication, Ownership & Anti-Spoofing Boundaries

All Phase 29/29.1 security controls execute **before** prompt assembly or provider selection (`backend/app/api/dispatcher.py` `_authenticate_v1`):
1. Strict CORS origin evaluation (`403 CORS_ORIGIN_DENIED`; never `*` on authenticated routes).
2. HTTPS enforcement in production (`403 HTTPS_REQUIRED` unless valid `X-Forwarded-Proto: https` from trusted proxy).
3. Fail-closed production readiness validation (`503 PRODUCTION_SECURITY_NOT_READY` if Firestore, App Check `required`, `check_revoked=True`, HTTPS, or strict CORS are violated).
4. Per-IP sliding-window rate limit (`429 RATE_LIMIT_EXCEEDED`).
5. Firebase ID token cryptographic verification (`check_revoked=True`).
6. Anti-UID spoofing enforcement (`X-Client-Owner-Hint` mismatch -> `403`, forbidden client owner fields rejected in request schema).
7. Independent Firebase App Check verification (`required` in production -> missing `401`, invalid `403`).
8. Per-UID sliding-window rate limit (`429 RATE_LIMIT_EXCEEDED`).
9. Persistent conversation ownership verification (`assert_and_bind_owner` -> cross-account access returns `403 CONVERSATION_OWNERSHIP_VIOLATION` before Groq is ever called).
10. Quota & duplicate idempotency check (`begin_or_replay` -> `429 USER_QUOTA_EXCEEDED` before Groq is called).

---

## 3. Prompt & Context Injection Boundaries

Enforced in `backend/app/schemas/contracts.py` and `backend/app/services/prompt_builder.py`:
- **Role allowlist:** Client-supplied `history` entries only accept `"user"` and `"assistant"`. Client attempts to inject `"system"` (or unknown roles like `"tool"`/`"developer"`) are rejected immediately with `400 UNSUPPORTED_ROLE`.
- **Server-controlled system prompt:** System instructions originate exclusively from server-controlled `DEFAULT_YUZIN_SYSTEM_PROMPT` (or server configuration).
- **Metadata isolation:** Client `context_metadata` keys/values are length-bounded and validated (`max_context_metadata_items`), and are never interpolated into system prompts or trusted as authority overrides.
- **No false grounding:** Default system prompt explicitly forbids claiming access to Yuzin Knowledge Studio, local memories, tools, or live web search unless verified context hooks are attached in later phases.

---

## 4. Network & Payload Protections

- **TLS outbound check:** `BackendSettings.groq_config_issues()` enforces `https://` for `YUZIN_GROQ_BASE_URL` (non-HTTPS `http://127.0.0.1` / `http://localhost` permitted exclusively outside `production`).
- **Model allowlist:** `preferred_model` is validated against `YUZIN_GROQ_ALLOWED_MODELS`; unauthorized model names fail with `400 INVALID_MODEL`.
- **No stack trace leakage:** Unhandled exceptions map to sanitized `500 INTERNAL_SERVER_ERROR` JSON envelopes; provider exceptions map to redacted typed `ErrorEnvelope` responses.

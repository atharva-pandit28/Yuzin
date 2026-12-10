# YUZIN PHASE 30 — RELIABILITY REPORT

**Phase:** 30 — Groq AI Provider Integration  
**Date:** 2026-12-07

---

## 1. Timeout, Retry, Backoff & Cancellation Architecture

`GroqProviderAdapter` and `ConversationOrchestrator` coordinate strictly bounded execution budgets:

| Control | Configuration / Default | Verified Behavior |
| --- | --- | --- |
| Connect timeout | `YUZIN_GROQ_CONNECT_TIMEOUT_SECONDS=5.0` | Passed to `httpx.Timeout(..., connect=...)`; connect errors map to retryable `503 PROVIDER_CONNECTION_ERROR` |
| Upstream request timeout | `YUZIN_GROQ_TIMEOUT_SECONDS=25.0` | Enforced on `httpx.Client`; `TimeoutException` maps to retryable `504 PROVIDER_TIMEOUT` |
| Overall orchestrator timeout | `YUZIN_REQUEST_TIMEOUT_SECONDS=30.0` | `Future.result(timeout=remaining)` cancels `cancel_event` and raises `504 PROVIDER_TIMEOUT` without retrying after timeout budget exhaustion |
| Bounded upstream retries | `YUZIN_GROQ_MAX_RETRIES=1` (clamped `0..2`) | Executed by `GroqProviderAdapter` (`handles_own_retries=True`), preventing outer orchestrator retry multiplication |
| Exponential backoff + jitter | Base `0.25s`, jitter `[0.85, 1.15]`, cap `YUZIN_GROQ_RETRY_MAX_WAIT_SECONDS=3.0` | Applied cleanly to transient `5xx`, timeouts, and connection errors within remaining request deadline |
| `Retry-After` handling (`429` / `498`) | Honors `Retry-After` if `<= groq_retry_max_wait_seconds` & `< remaining` | Waits & retries short `Retry-After`; fails fast and forwards `Retry-After` header to caller on longer windows |
| Cooperative cancellation | `threading.Event` on `NormalizedProviderRequest.cancel_event` | Checked before requests, during `cancel_event.wait(...)` retry sleeps, and inside SSE chunk iteration; ASGI disconnect triggers `cancel_event.set()` and `.close()` |

---

## 2. Failure Normalization & Data Integrity Matrix

| Failure Condition | HTTP Status | Error Code | Retryable? | Adapter State Transition | Verified? |
| --- | --- | --- | --- | --- | --- |
| Missing `GROQ_API_KEY` or `YUZIN_GROQ_ENABLED=false` | `503` | `PROVIDER_NOT_CONFIGURED` | `false` | `NOT_CONFIGURED` | Yes (`MockTransport`) |
| Disallowed `preferred_model` | `400` | `INVALID_MODEL` | `false` | Unchanged | Yes (unit test) |
| Invalid Groq key (`401` / `403`) | `502` | `PROVIDER_AUTHENTICATION_FAILED` | `false` | `AUTHENTICATION_FAILED` | Yes (`MockTransport`) |
| Groq `429` / `498` rate limit | `429` | `PROVIDER_RATE_LIMITED` | `true` | `RATE_LIMITED` (`cooldown_until_ms`) | Yes (`MockTransport` + ASGI) |
| Context payload too large (`413`) | `413` | `CONTEXT_LIMIT_EXCEEDED` | `false` | Unchanged | Yes (`MockTransport`) |
| Upstream `400` / `404` / `422` | `400` | `PROVIDER_BAD_REQUEST` | `false` | Unchanged | Mapped in adapter |
| Upstream `500` / `502` / `503` / `504` | `503` | `PROVIDER_UNAVAILABLE` | `true` | `TEMPORARILY_UNAVAILABLE` | Yes (`MockTransport`) |
| Upstream `ReadTimeout` / connect failure | `504` / `503` | `PROVIDER_TIMEOUT` / `PROVIDER_CONNECTION_ERROR` | `true` | `TEMPORARILY_UNAVAILABLE` | Yes (`MockTransport`) |
| Malformed JSON or missing `choices` | `502` | `MALFORMED_PROVIDER_RESPONSE` | `false` | Unchanged | Yes (`MockTransport`) |
| Empty/whitespace assistant text | `502` | `EMPTY_PROVIDER_RESPONSE` | `false` | Unchanged | Yes (`MockTransport`) |
| Output truncated (`finish_reason="length"`) | `200` | *(n/a — preserved in `provider.finish_reason`)* | — | `AVAILABLE` | Yes (`MockTransport`) |
| Incomplete SSE stream (drop before `[DONE]`/`finish_reason`) | `502` / `event: error` | `INCOMPLETE_PROVIDER_STREAM` | `false` | Unchanged | Yes (`MockTransport` + ASGI) |
| Duplicate `request_id` | `200` | *(replays cached response)* | — | No upstream call | Yes (E2E test) |
| Daily/monthly quota exhausted | `429` | `USER_QUOTA_EXCEEDED` | `false` | No upstream call | Yes (E2E test) |
| Caller cancellation / disconnect | `499` / cleanup | `REQUEST_CANCELLED` | `false` | Generator & socket closed | Yes (unit + ASGI cleanup) |

---

## 3. Real Incremental Streaming Guarantees

1. `RequestDispatcher.open_sse_stream()` authenticates, validates input, and pulls the **first** normalized chunk before returning `200 text/event-stream`. Pre-stream errors (`401`, `403`, `429` with `Retry-After`, `503`) return proper HTTP status codes and JSON `ErrorEnvelope` payloads rather than masked `200` streams.
2. Once the first SSE chunk arrives, FastAPI's `StreamingResponse` yields each frame (`event: delta` -> `event: done`) incrementally via `anyio.to_thread.run_sync`.
3. `GroqProviderAdapter.stream()` verifies stream completion (`[DONE]` or non-null `finish_reason`) and non-empty text before committing token usage or marking `AVAILABLE`. Any mid-stream truncation emits `event: error` with `INCOMPLETE_PROVIDER_STREAM` and records a failure instead of a false success.

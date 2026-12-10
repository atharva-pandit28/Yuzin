# YUZIN PHASE 30 — USAGE AND COST REPORT

**Phase:** 30 — Groq AI Provider Integration  
**Date:** 2026-12-07

---

## 1. Token Accounting & Non-Fabrication Guarantees

Phase 30 preserves the strict anti-fabrication accounting guarantees introduced in Phase 29/29.1:
- **Reported usage extracted directly:** `GroqProviderAdapter` reads `prompt_tokens`, `completion_tokens`, and `total_tokens` from Groq's standard `usage` object and SSE `x_groq.usage` / trailing `usage` object (sent via `stream_options={"include_usage": True}`).
- **Integer type validation:** `_extract_non_negative_int()` rejects booleans, negative values, or non-integer values.
- **When omitted by upstream:** `NormalizedProviderUsage` returns `prompt_tokens=None`, `completion_tokens=None`, `total_tokens=None`, and `tokens_reported_by_provider=False`. Neither `GroqProviderAdapter` nor `UsageAndQuotaController` fabricates heuristic word/character token estimates.
- **Cost estimation:** `UsageAndQuotaController.estimate_cost(provider_id, model_id, prompt_tokens, completion_tokens)` only calculates `estimated_cost_usd` when an explicit `ModelPricingRate` entry is supplied AND real `prompt_tokens`/`completion_tokens` were reported. Otherwise `estimated_cost_usd` remains `null`.

---

## 2. Quota Enforcement & Failed/Incomplete Stream Accounting

| Lifecycle Event | `daily_requests` / `monthly_requests` | `daily_tokens` / `monthly_tokens` | `failure_counts` | Idempotency Record |
| --- | --- | --- | --- | --- |
| Quota or ownership check rejects request | Unchanged (`429` / `403` before reservation) | Unchanged | Unchanged (or `CONVERSATION_OWNERSHIP_VIOLATION` if downstream) | None |
| Request admitted (`begin_or_replay`) | Incremented atomically (`+1`) to prevent quota bypass via burst retries | Unchanged until completion | Unchanged | Marked `in_flight` (non-streaming) |
| Duplicate `request_id` (`completed`) | Unchanged (`0` extra charges) | Unchanged | Unchanged | Replays cached JSON (`0` upstream Groq calls) |
| Non-streaming `generate()` succeeds | Already counted (`+1`) | Incremented by reported `total_tokens` (if reported) | Unchanged | `completed` with cached response |
| Streaming `stream()` completes cleanly (`[DONE]`/`finish_reason`) | Already counted (`+1`) | Incremented by trailing reported `total_tokens` | Unchanged | Finalized cleanly |
| Upstream failure (`429`, `401`, `5xx`, timeout, `INCOMPLETE_PROVIDER_STREAM`, disconnect) | Attempt counted against request quota | **Not incremented** (0 fabricated tokens) | Incremented under failure category (`upstream_rate_limited`, `incomplete_stream`, etc.) | Cleared (`pop`) so caller may retry safely |

---

## 3. Latency & Request Context Accounting

- `ConversationOrchestrator` measures end-to-end orchestration wall-clock `latency_ms` via monotonic clock (`time.monotonic()`) and exposes it in `GenerateConversationResponse.usage.latency_ms` and structured `conversation.generated` telemetry (`provider_id`, `model_id`, `finish_reason`, `latency_ms`, `total_tokens`, `tokens_reported`, `truncated_history_turns`).
- Prompt truncation metrics (`truncated_history_turns`) are logged safely without logging any raw message content or user prompts (`log_private_content=False` remains enforced).

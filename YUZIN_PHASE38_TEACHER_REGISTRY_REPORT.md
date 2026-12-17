# YUZIN PHASE 38 — TEACHER REGISTRY & ADAPTER REPORT

## 1. Overview
Implemented in `backend/app/teacher_council/adapters.py` and `backend/app/teacher_council/registry.py`.

## 2. Registered Teacher Adapters
| Teacher ID | Provider | Adapter Class | Default Model | Env Key (Server Only) | Current State |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `openai_teacher` | `openai` | `OpenAITeacherAdapter` | `gpt-4o-mini` | `OPENAI_API_KEY` | `NOT_CONFIGURED` |
| `claude_teacher` | `anthropic` | `ClaudeTeacherAdapter` | `claude-3-5-sonnet-20241022` | `ANTHROPIC_API_KEY` | `NOT_CONFIGURED` |
| `groq_teacher` | `groq` | `ExistingRegistryTeacherAdapter` | `llama-3.3-70b-versatile` | `GROQ_API_KEY` | `NOT_CONFIGURED` (unless backend Groq key set) |

## 3. Truthful Credential & Subscription Policy
- Every external teacher adapter checks server-side environment variables via `Settings` in `backend/app/core/config.py`.
- `is_configured()` returns `(False, "NOT_CONFIGURED", ...)` whenever the key is empty or blank.
- Every `TeacherCapabilitySpec` exposes `requires_separate_api_credits = True` and an explicit `subscription_disclaimer` stating that consumer ChatGPT Plus / Claude Pro web subscriptions do **not** provide server API access.
- Real stdlib `urllib.request` HTTPS transports target OpenAI `/chat/completions` and Anthropic `/messages` (`x-api-key` + `anthropic-version: 2023-06-01`), with injectable test transport support for deterministic unit tests.

## 4. Capability Registry & Error Normalization
- `TeacherCapabilityRegistry` tracks capabilities (`reasoning`, `coding`, `critique`, `hindi`, `hinglish`, `safety`, `emotional_intelligence`, `research`, `summarization`, `structured_json`), context window limits, cost tier, rate limits, and availability.
- Normalized adapter error handling covers:
  - Missing API key -> `TEACHER_NOT_CONFIGURED` (HTTP 503 equivalent)
  - Auth failures (401/403) -> `TEACHER_AUTH_ERROR`
  - Rate limits (429) -> `TEACHER_RATE_LIMIT`
  - Timeout -> `TEACHER_TIMEOUT`
  - Operator/coordinator cancel -> `TEACHER_CANCELLED`
  - All exceptions and error messages pass through `redact_text` (`x-api-key`, `openai_api_key`, `anthropic_api_key`, `groq_api_key`, bearer tokens, `sk-*`, `gsk_*`).

## 5. Phase 36 Unified Provider Registry Synchronization
`TeacherRegistry.register_teacher()` only bridges an adapter into Phase 36's `ProviderCapabilityRegistry._adapters` when `adapter.is_configured()[0]` is `True`. This keeps Phase 36 invariants intact (`"openai"` stays in `planned_providers` when unconfigured) and avoids touching active Gemini production chat routing.

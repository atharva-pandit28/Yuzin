# YUZIN PHASE 38.1 — TEACHER PROVIDER AUDIT

## 1. Audited Files
- `backend/app/teacher_council/adapters.py` (`OpenAITeacherAdapter`, `ClaudeTeacherAdapter`, `ExistingRegistryTeacherAdapter`, `_TeacherToAiProviderBridge`, `_default_json_http_transport`)
- `backend/app/teacher_council/registry.py` (`TeacherCapabilityRegistry`, `TeacherRegistry`, `build_default_teacher_registry`)
- `backend/app/core/config.py` (`BackendSettings`)
- `backend/.env.example`

## 2. Adapter Contract & Schema Verification

| Adapter | Endpoint & Method | Required Headers & Schema | Current Env Credential | Runtime State Behavior | Evidence Status |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `OpenAITeacherAdapter` (`openai_teacher`) | POST `{openai_base_url}/chat/completions` | `Authorization: Bearer {OPENAI_API_KEY}`, `Content-Type: application/json`, `messages[]`, bounded `max_tokens`, optional `response_format={"type":"json_object"}`, allowlisted `openai_allowed_models` | `OPENAI_API_KEY` (empty by default) | Unconfigured -> `NOT_CONFIGURED`; configured pre-call -> `CONFIGURED` (`auth_status="configured_unverified"`); HTTP 200 -> `AVAILABLE`; 401/403 -> `AUTHENTICATION_FAILED`; 429 -> `RATE_LIMITED`; network/5xx -> `TEMPORARILY_UNAVAILABLE` | Verified with mocks / Blocked by missing credentials |
| `ClaudeTeacherAdapter` (`claude_teacher`) | POST `{anthropic_base_url}/messages` | `x-api-key: {ANTHROPIC_API_KEY}`, `anthropic-version: 2023-06-01`, `Content-Type: application/json`, `messages[]`, top-level `system` string, allowlisted `anthropic_allowed_models` | `ANTHROPIC_API_KEY` (empty by default) | Unconfigured -> `NOT_CONFIGURED`; configured pre-call -> `CONFIGURED` (`auth_status="configured_unverified"`); HTTP 200 -> `AVAILABLE`; 401/403 -> `AUTHENTICATION_FAILED`; 429 -> `RATE_LIMITED`; network/5xx -> `TEMPORARILY_UNAVAILABLE` | Verified with mocks / Blocked by missing credentials |
| `ExistingRegistryTeacherAdapter` (`groq_teacher`) | Wraps Phase 36 Groq `AiProviderAdapter` if registered | Delegates via `NormalizedProviderRequest` with `ContextLimits(max_history_turns=0)` | `GROQ_API_KEY` (empty by default) | Only registered in `build_default_teacher_registry()` when Groq exists in `ProviderCapabilityRegistry`; respects Groq `is_configured()` & `runtime_status()` | Verified with mocks / Blocked by missing credentials |

## 3. Remediation Applied During Phase 38.1
1. **Eliminated Premature `AVAILABLE` Status (`adapters.py` lines 251–275, 548–572):** Before Phase 38.1, supplying an unverified API key caused `runtime_status()` to report `ProviderRuntimeState.AVAILABLE` immediately without a successful response. Fixed so configured adapters default to `ProviderRuntimeState.CONFIGURED` with `auth_status = "configured_unverified"` until a real HTTP 200 response verifies credentials and promotes runtime state to `AVAILABLE`.
2. **Truthful `summary().available_teachers` Counter (`registry.py` lines 186–199):** Restricted `available_teachers` in `TeacherRegistry.summary()` strictly to `ProviderRuntimeState.AVAILABLE`, separating verified live availability from `configured_teachers`.
3. **Bounded Retry Loop in OpenAI & Claude Adapters (`adapters.py` lines 340–400, 633–694):** Added bounded retries (`min(2, max(0, teacher_max_retries))`) for retryable `ProviderAdapterError` (timeout/network) and HTTP `429, 500, 502, 503, 504`, checking `cancel_event` prior to every attempt and wait interval while never retrying `400/401/403`.

## 4. Consumer Subscription & Security Boundary
- Both external adapters expose `requires_separate_api_credits = True` and an explicit disclaimer noting that ChatGPT Plus / Claude Pro web subscriptions do not grant API access.
- `is_configured()` enforces `https://` base URLs in production (`http://127.0.0.1` / `http://localhost` allowed only in non-production for test transports).
- Zero live calls are made inside `is_configured()`, `runtime_status()`, or `TeacherCouncilEvaluationEngine` (which injects deterministic mock transport `_eval_transport_good`).
- All response content and error diagnostics are scrubbed via `redact_text(..., extra_secrets=(api_key,))`.

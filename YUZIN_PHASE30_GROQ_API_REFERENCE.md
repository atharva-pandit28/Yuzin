# YUZIN PHASE 30 — OFFICIAL GROQ API REFERENCE

**Verification Date:** 2026-12-07  
**Official Documentation Inspected:**
- Groq API Introduction & Auth: `https://console.groq.com/docs/quickstart` / `https://console.groq.com/docs/api-reference`
- Groq Supported Models Documentation: `https://console.groq.com/docs/models`
- Groq Text Generation & Streaming (`stream_options`, `x_groq`): `https://console.groq.com/docs/text-chat`
- Groq Rate Limits & Headers: `https://console.groq.com/docs/rate-limits`
- Groq API Error Codes: `https://console.groq.com/docs/errors`

---

## 1. Authentication & Base Endpoint

- **Base URL:** `https://api.groq.com/openai/v1`
- **Chat Completions Endpoint:** `POST https://api.groq.com/openai/v1/chat/completions`
- **Authentication Header:**
  - `Authorization: Bearer <GROQ_API_KEY>`
  - `Content-Type: application/json`
- **Secret Placement:** Server-side environment variable `GROQ_API_KEY` (or secret manager injection at runtime). Never embedded in Android clients, logs, or responses.

---

## 2. Chat Completions Request Format

```json
{
  "model": "llama-3.3-70b-versatile",
  "messages": [
    {"role": "system", "content": "..."},
    {"role": "user", "content": "..."},
    {"role": "assistant", "content": "..."}
  ],
  "max_tokens": 1600,
  "stream": false
}
```

For streaming requests:
```json
{
  "model": "llama-3.3-70b-versatile",
  "messages": [...],
  "max_tokens": 1600,
  "stream": true,
  "stream_options": {"include_usage": true}
}
```

---

## 3. Response Format & Usage Reporting

### Non-Streaming (`200 OK`)
- Top-level keys: `id`, `object` (`"chat.completion"`), `created`, `model`, `choices`, `usage`, `x_groq`.
- Assistant output: `choices[0].message.content`, `choices[0].finish_reason` (`"stop"`, `"length"`, etc.).
- Usage metrics (when returned):
  - `usage.prompt_tokens`
  - `usage.completion_tokens`
  - `usage.total_tokens`
- Groq trace metadata: `x_groq.id` (e.g., `req_...`).

### Streaming (`text/event-stream`)
- Emits SSE `data: <json>` frames containing `choices[0].delta.content` and optional `choices[0].finish_reason`.
- With `stream_options: {"include_usage": true}`, a final usage chunk carries `usage` (or `x_groq.usage`) right before `data: [DONE]`.
- Stream terminates cleanly upon encountering `data: [DONE]`.

---

## 4. Verified Supported Production Models (Configurable Server-Side)

| Model Identifier | Role in Yuzin Phase 30 | Context Window | Max Completion Tokens | Streaming | Usage Reporting |
| --- | --- | --- | --- | --- | --- |
| `llama-3.3-70b-versatile` | Default server-configured production model (`YUZIN_GROQ_MODEL`) | `131,072` tokens | `32,768` tokens | Yes | Yes |
| `llama-3.1-8b-instant` | Configurable secondary fast-tier production model in server allowlist | Listed in Groq Console production catalog | Model-specific (see Groq Console) | Yes | Yes |

- Note: Groq model catalog and deprecation schedules evolve continuously (`https://console.groq.com/docs/models`). Therefore `BackendSettings` makes both `groq_default_model` (`YUZIN_GROQ_MODEL`) and `groq_allowed_models` (`YUZIN_GROQ_ALLOWED_MODELS`) strictly server-configurable rather than hardcoding a permanent single model everywhere.
- Pricing is **not hardcoded or fabricated**; cost fields remain `null` unless explicit opt-in pricing tables are supplied.

---

## 5. Error Status Codes & Rate-Limit Headers

| HTTP Status | Official Meaning | Retry Eligibility | Mapped Yuzin Handling |
| --- | --- | --- | --- |
| `400` | Invalid request syntax / parameter mismatch | **No** | `400 INVALID_PROVIDER_REQUEST` (`non-retryable`) |
| `401` | Invalid / expired / missing Groq API key | **No** | `502 PROVIDER_AUTH_FAILED` (sanitized; marks adapter `AUTHENTICATION_FAILED`) |
| `403` | Organization/model permission denied | **No** | `502 PROVIDER_PERMISSION_DENIED` (sanitized; marks `AUTHENTICATION_FAILED`) |
| `404` | Invalid endpoint or unknown model | **No** | `400 PROVIDER_MODEL_OR_ROUTE_NOT_FOUND` |
| `413` | Request payload/context too large for upstream model | **No** | `413 CONTEXT_TOO_LARGE` |
| `422` | Unprocessable entity / semantic validation error | **No** | `400 INVALID_PROVIDER_REQUEST` |
| `429` | Rate limit exceeded (RPM, RPD, TPM, TPD, ITPM, OTPM) | **Bounded** (only if `Retry-After` fits deadline) | `429 PROVIDER_RATE_LIMITED` + forwards `Retry-After` if present; marks adapter `RATE_LIMITED` |
| `498` | Groq flex-tier capacity exceeded | **Bounded** | `503 PROVIDER_TEMPORARILY_UNAVAILABLE` (`retryable=True`) |
| `500` / `502` / `503` | Transient Groq server overload or internal failure | **Bounded backoff + jitter** | `502` / `503` (`retryable=True`; marks adapter `TEMPORARILY_UNAVAILABLE`) |

### Official Rate-Limit Response Headers
- `retry-after` (returned on `429`; integer seconds until retry allowed)
- `x-ratelimit-limit-requests`, `x-ratelimit-remaining-requests`, `x-ratelimit-reset-requests`
- `x-ratelimit-limit-tokens`, `x-ratelimit-remaining-tokens`, `x-ratelimit-reset-tokens`

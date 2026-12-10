# YUZIN PHASE 30 — PROVIDER REGISTRY REPORT

**Phase:** 30 — Groq AI Provider Integration  
**Date:** 2026-12-07

---

## 1. Registry Architecture & Provider Contracts

`ProviderCapabilityRegistry` (`backend/app/providers/registry.py`) serves as the single authoritative lookup and readiness layer for all server-side AI adapters. All status reporting is side-effect free: **zero network or paid inference probe calls are ever executed during `/ready` or `/v1/providers` checks.**

### Supported & Reserved Providers

| Provider ID | Adapter Class | Active Implementation | Declared Context Window | Default / Planned Models | Future Slot Role |
| --- | --- | --- | --- | --- | --- |
| `groq` | `GroqProviderAdapter` | Real Phase 30 OpenAI-compatible REST + SSE adapter | `131,072` | `llama-3.3-70b-versatile`, `llama-3.1-8b-instant` (env-configurable) | Active server provider when `GROQ_API_KEY` is set |
| `gemini` | *(None — unconfigured descriptor)* | Planned Phase 31+ server adapter | `1,000,000` | `unconfigured` | Android chat continues via Firebase AI Logic directly |
| `openai` | *(None — unconfigured descriptor)* | Reserved slot only | `128,000` | `unconfigured` | Reserved for future Phase 31+ provider expansion |
| `local` | *(None — unconfigured descriptor)* | Reserved slot only | `32,768` | `unconfigured` | Reserved for future self-hosted / local inference |

No fake or stub production adapters are registered for `gemini`, `openai`, or `local`.

---

## 2. Truthful Provider Runtime State Machine

`ProviderRuntimeState` (`backend/app/providers/base.py`) defines six explicit runtime states tracked dynamically per adapter (`ProviderRuntimeStatus`):

| State | Meaning | Trigger Condition in `GroqProviderAdapter` |
| --- | --- | --- |
| `NOT_CONFIGURED` | Adapter cannot serve traffic | `YUZIN_GROQ_ENABLED=false`, empty `GROQ_API_KEY`, invalid `YUZIN_GROQ_BASE_URL` (non-HTTPS in prod), or `YUZIN_GROQ_MODEL` missing from allowlist |
| `CONFIGURED` | Credentials & configuration present; no live call executed yet (or cooldown elapsed) | Initial state when valid config & key exist without making a probe call |
| `AVAILABLE` | Verified healthy by recent real traffic | At least one non-streaming or streaming request succeeded |
| `AUTHENTICATION_FAILED` | Provider rejected credentials | Upstream returned HTTP `401` or `403` |
| `RATE_LIMITED` | Upstream rate limit active | Upstream returned HTTP `429` or `498`; records `cooldown_until_ms` from `Retry-After` (automatically recovers back to `CONFIGURED` once cooldown elapses) |
| `TEMPORARILY_UNAVAILABLE` | Upstream outage, timeout, or transport failure | Upstream returned `5xx`, `httpx.TimeoutException`, or `httpx.RequestError`; recovers cleanly after short cooldown or next successful call |

---

## 3. Request Resolution & Failure Semantics

`ProviderCapabilityRegistry.resolve_for_request(preferred_provider)`:
1. **`preferred_provider="groq"` while `GROQ_API_KEY` unset:** raises `503 PROVIDER_NOT_CONFIGURED` (`retryable=False`).
2. **`preferred_provider` in `{"gemini", "openai", "local"}`:** raises `503 PROVIDER_NOT_CONFIGURED` with honest unconfigured explanation.
3. **`preferred_provider="unknown"`:** raises `400 UNKNOWN_PROVIDER`.
4. **`preferred_provider=None` with no configured provider:** raises `503 NO_ACTIVE_PROVIDER`.
5. **Default active selection:** selects the first explicitly configured default adapter (or `groq` automatically when `GROQ_API_KEY` is configured and no test override replaces it). Never silently falls back from Groq to Firebase/Gemini.

`/v1/providers` exposes both:
- `"providers"`: registered adapters + active `gemini` declaration (maintaining `declared_count == 2` compatibility for Phase 29 readiness invariants unless `include_future_slots=True`).
- `"planned_providers"`: full capability descriptors for `gemini`, `openai`, and `local` without inflating active adapter counts or creating fake adapters.

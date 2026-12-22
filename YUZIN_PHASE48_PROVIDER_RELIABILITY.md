# Yuzin Phase 48 — Provider & Network Reliability

## 1. Active Routing & Policy
- **Active Android Chat Provider:** **Gemini via Firebase AI Logic** (`gemini-3.8-flash` default, `gemini-3.5-flash-lite` fallback, opt-in `gemini-4-argon`).
- **Groq Status:** **Backend-only and unconfigured** (`GROQ_API_KEY` unset). `GroqBackendProxySlotAdapter.isAvailable = false`, returning `POLICY_LOCKED_TO_GEMINI`. Automatic fallback to Groq is **strictly disabled**.
- **Backend URL (`YuzinBackendConfig.baseUrl`):** Defaults to `""` (unconfigured). No placeholder cloud endpoint is shipped.

## 2. Failure Mode Verification Matrix
| Failure Mode | Handling Mechanism | Test Evidence |
| :--- | :--- | :--- |
| Gemini available | Live response with `AiDiagnostic.liveSuccess(model)` | `workflow01`, `workflow19` |
| Gemini unavailable | Honest non-live fallback notice; `isLiveGemini = false` | `fi05`, `workflow18` |
| Auth / API config failure (401) | Classified `CONFIG_OR_AUTH_FAILURE`; secrets redacted | `fi04` |
| App Check failure (403) | Classified `APP_CHECK_FAILURE` with actionable guidance | `fi04` |
| Rate limiting / quota (429) | Classified `QUOTA_EXCEEDED`; backend emits `Retry-After` | `fi04`, `bf08` |
| Network timeout / `TimeoutCancellationException` | Classified `REQUEST_TIMEOUT`; bounded timeouts enforced | `fi04`, `fi15` |
| Connection loss / DNS failure | Classified `NETWORK_FAILURE`; offline notice returned | `fi04`, `fi05` |
| Empty / blank response | Degrades safely to non-empty user-facing fallback | `fi05` |
| Malformed JSON / wrong root | Backend `parse_and_validate_json_body()` returns clean `400` | `bf07` |
| Request cancellation | `CancellationException` propagates cleanly (not swallowed) | `fi14` |
| Backend unavailable / unconfigured | `YuzinBackendConfig.validateEndpoint()` reports `isUnconfigured=true` | `fi03` |
| Cleartext remote `http://` | Rejected by `YuzinBackendConfig`, `network_security_config.xml` (release), and backend `validate_transport_security()` | `fi03`, `bf05`, APK scan |

## 3. Bounded Retry & Backoff Controls
- Backend `max_provider_retries` clamped to `[0, 2]` (default `1`), `groq_max_retries` clamped to `[0, 2]` with exponential backoff (`0.25s` base, `3.0s` cap), `teacher_max_retries` clamped to `[0, 2]`.
- Android `GeminiApiService` attempts primary model with fallback to `gemini-3.5-flash-lite`, zero infinite retry loops, explicit timeout handling, and strict error redaction before logging/display.

## 4. Environment Gap Note
- Simulated deterministic fault fakes were used locally. Live network flake tests against Firebase AI Logic, live Groq inference, and backend SSE streaming (`POST v1/conversations/stream` not yet declared on Android `YuzinBackendApiService.kt`) require a configured staging environment and real provider keys.

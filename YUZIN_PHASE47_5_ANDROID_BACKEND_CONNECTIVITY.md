# YUZIN PHASE 47.5 — ANDROID ↔ BACKEND CONNECTIVITY

**Status:**
- Local policy & configuration boundaries: `VERIFIED`.
- Live HTTPS backend deployment: `IMPLEMENTED_NOT_CONFIGURED` (`YuzinBackendConfig.baseUrl = ""`).
- Live streaming backend endpoint on Android: Not yet wired (intentionally deferred until a deployed HTTPS backend is configured).

## Current Routing Architecture
| Path | Active Provider | Status | Notes |
| --- | --- | --- | --- |
| Android normal chat & streaming | Gemini via Firebase AI Logic (`gemini-3.8-flash` / `gemini-3.5-flash-lite`) | `CONFIGURED_NOT_VERIFIED` (live call untested in container) | `google-services.json` & App Check configured |
| Android → Python Backend (`YuzinBackendConfig`) | Optional explicit route | `IMPLEMENTED_NOT_CONFIGURED` | `baseUrl` is intentionally blank (`""`) |
| Python Backend → Groq (`GroqProviderAdapter`) | Server-side staging adapter | `IMPLEMENTED_NOT_CONFIGURED` | `GROQ_API_KEY` unset; `httpx` missing |
| Automatic provider switching | Disabled | `VERIFIED` | `auto_switching_enabled = False` in backend registry |

## Security & Endpoint Validation
- `YuzinBackendConfig.kt` enforces `https://` for non-loopback endpoints (`http://` allowed only for loopback development) and refuses placeholder URLs.
- Backend `routing.py` enforces `recommendation_only = True` when `allow_automatic_switching = False`, and blocks model-suggested provider overrides.
- Zero provider secrets (`GROQ_API_KEY`, OpenAI keys, private tokens) exist in Android source or built APK (`SECRET_HITS_IN_APK_TEXT: 0`).

## Verification Evidence
- `test_unified_orchestration_and_routing.py` (passed inside 36/36 backend run): confirms Android source contains no embedded Groq/OpenAI keys, unified inventory keeps Gemini active, and auto-switching stays locked.
- `test_phase47_integration.py` (passed): confirms Gemini production route, unconfigured Groq state, account ownership isolation, and secret redaction.
- `YuzinPhase36ModelOrchestrationTest` (7/7 passed) and `YuzinPhase47FullSystemIntegrationTest` (22/22 passed) confirm Android orchestration alignment.

## Remaining External Gates
- Deploy Python backend over HTTPS with `httpx`, `fastapi`, `firebase_admin`, and server-side `GROQ_API_KEY` (only if server-side routing is desired).
- Configure `YuzinBackendConfig.baseUrl` explicitly when moving beyond direct Firebase AI Logic.

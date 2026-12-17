# YUZIN PHASE 36 — KNOWN ISSUES & EXTERNAL GATES

**Date:** 2026-12-14

---

## 1. Environment-Blocked Verification Gates

1. **Python Wheel-Gated Backend Suites (7 Modules / 13 Test Cases):**
   - `fastapi`, `httpx`, `uvicorn`, `firebase_admin`, and `pytest` are absent in this offline build container.
   - Affected modules: `test_asgi_uvicorn`, `test_eval_history_ownership_and_policy`, `test_eval_reliability_engine`, `test_eval_runner_and_comparison`, `test_firebase_admin_sdk`, `test_groq_orchestration_and_streaming`, `test_groq_provider`.
   - **Next Step:** Run `pytest backend/tests` inside the project's full Docker/CI Python virtualenv containing `backend/requirements.txt`.
2. **Live External Provider & Firebase Integration Gates:**
   - **Live Groq API:** `GroqProviderAdapter` (`GROQ_API_KEY`) has not been executed against live Groq Cloud endpoints.
   - **Live Firebase Staging (Auth, App Check, Firestore):** Backend `YuzinBackendConfig` defaults `baseUrl = ""`; live staging URL, Firebase Admin SDK verification, and real device App Check attestation remain external deployment gates.
   - **Real Android Emulator / Hardware Voice E2E:** Container has no Android emulator/ADB; UI/Robolectric checks executed on JVM (`Robolectric` SDK 36).

---

## 2. Intentional Unimplemented Scope (Preserved Per Policy)

- **Automatic Model/Provider Switching:** Disabled (`allowAutomaticSwitching = false`, `recommendation_only = True`). Active production traffic stays strictly on Gemini via Firebase AI Logic.
- **OpenAI & Local Model Runtimes:** Registered solely as truthful `FUTURE_SLOT` contracts (`NOT_CONFIGURED` / `UNKNOWN` capabilities).
- **Synthetic Benchmark Redaction Fixture Note:** `ModelOrchestrationCoordinator.kt` contains the deterministic test fixture string `"gsk_" + "1234567890abcdef"` inside `ModelOrchestrationEvaluationAdapter` to validate secret-masking logic; no real keys exist anywhere in code or APK.

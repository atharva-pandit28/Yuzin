# YUZIN PHASE 31 — KNOWN ISSUES & EXTERNAL GATES

**Date:** 2026-12-08

---

## 1. Open External Verification Gates (Non-Code Blockers)

1. **Live Groq API Benchmark Evaluation Not Executed Externally:**
   - All backend evaluation & reliability suites ran deterministically via `httpx.MockTransport` and loopback FastAPI/HTTP test servers with zero live external API billing.
   - Live `execution_mode="live_provider"` evaluation requires provisioning a valid `GROQ_API_KEY` and setting `YUZIN_EVAL_ALLOW_LIVE_PROVIDER_CALLS=true` in a staging/production backend instance.
2. **Backend Gemini Comparison Remains `NOT_AVAILABLE`:**
   - By design in Phase 31, active Yuzin production chat executes on-device/Android via Firebase AI Logic (`GeminiApiService`), while no backend server Gemini adapter is provisioned. Backend `ProviderComparisonEngine` therefore keeps `gemini` explicitly `NOT_AVAILABLE` until server-side Gemini comparison is introduced with parity telemetry.
3. **Live Firebase Project Staging & Docker Runtime Execution:**
   - While InMemory, SQLite WAL, and fake Firestore stores + FastAPI ASGI (`TestClient` / loopback `uvicorn`) are verified in tests, end-to-end live GCP Firestore persistence and Docker container smoke testing remain external staging environment steps.
4. **Latency Percentiles Withheld Below Minimum Sample Threshold (`< 5`):**
   - By strict statistical honesty rules, `latency_p50_ms` and `latency_p95_ms` stay `null` in reports whose executed latency sample count is `< 5`.
5. **Pre-existing Minor Compiler Deprecation Warnings Unchanged:**
   - Kotlin build logs retain pre-existing non-fatal `@Json` annotation default-target warnings (`KT-73255`) in `YuzinBackendContracts.kt` and deprecated `Robolectric` intent helper warnings in earlier test files. All newly introduced UI icons use `Icons.AutoMirrored.Rounded.*` cleanly.

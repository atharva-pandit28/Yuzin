# YUZIN PHASE 29 — KNOWN ISSUES & ARCHITECTURAL BOUNDARIES

1. **No Installed `fastapi`, `uvicorn`, or `firebase_admin` Wheels in Local Build Container:**
   - The Linux build container includes Python `3.11.2` stdlib + `openssl`, without `pip` or third-party PyPI wheels.
   - Mitigation verified: Backend business logic resides in framework-independent `RequestDispatcher`, tested locally via real HTTP sockets (`LocalBackendHttpServer`) and cryptographic RSA JWT signing (`Rs256JwtTokenVerifier`). `fastapi_app.py`, `requirements.txt`, and `Dockerfile` are ready for Cloud Run/container builds; `FirebaseAdminIdTokenVerifier` and `FirebaseAdminAppCheckVerifier` were explicitly verified to fail closed (`503`) when the SDK is absent.
2. **In-Memory Rate Limiter, Ownership Cache & Quota Buckets:**
   - `SlidingWindowRateLimiter`, `InMemoryConversationOwnershipStore`, and `UsageAndQuotaController` are thread-safe single-instance stores in Phase 29.
   - Before scaling horizontally across multiple Cloud Run replicas in Phase 30+, plug persistent backing implementations (e.g., Firestore `FirestoreSessionOwnershipHook` + Redis/Memorystore or Firestore atomic quota counters) behind their existing interfaces.
3. **Provider Adapters (`groq`, `gemini`) Intentionally `NOT_CONFIGURED`:**
   - Calling `POST /v1/conversations/generate` in default configuration returns HTTP `503 NO_ACTIVE_PROVIDER`. Live Android chat remains routed directly through Firebase AI Logic (`GeminiApiService` / `ConversationEngine`) until Phase 30.
4. **Android `YuzinBackendConfig` Defaults to Unconfigured (`baseUrl = ""`):**
   - Calling `DefaultYuzinBackendClient` before configuring a deployed HTTPS endpoint immediately returns `YuzinBackendResult.NotConfigured` without issuing network requests.
5. **Streaming SSE Buffering in `RequestDispatcher`:**
   - `RequestDispatcher._build_sse_payload` collects chunks from the adapter iterator before emitting the `HttpResponse` in the stdlib adapter. True chunked async streaming over ASGI (`StreamingResponse` in `fastapi_app.py`) should be wired incrementally in Phase 30 once live streaming adapters (Groq/Gemini) are activated.
6. **Non-Blocking Compiler Warnings (`KT-73255`):**
   - Kotlin compiler emits annotation default-target notices on `@Json(name = ...)` constructor parameters in `YuzinBackendContracts.kt` (`@param:Json(...)` can silence them if `-Werror` is ever enabled).

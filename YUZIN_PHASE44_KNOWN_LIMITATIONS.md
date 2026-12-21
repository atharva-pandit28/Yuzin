# YUZIN Phase 44 — Known Limitations

1. **Shared Active Model Only:** No separate specialist models are configured or invoked. All domains are orchestrated over the single active Gemini Firebase AI Logic route (honestly disclosed via `sharedModelDisclaimer` and `specialistModelsConfigured = false`).
2. **No Code Execution Sandbox:** `cap_programming_engineering` is truthfully reported as `DEGRADED`; static security smell checks run locally, but suggested code is never compiled or executed inside the engine.
3. **Arithmetic Only for Local Math Verification:** The safe recursive-descent evaluator verifies arithmetic expressions and numeric equations, not symbolic calculus/algebra proofs.
4. **Semantic Embeddings `NOT_CONFIGURED`:** `cap_document_qa` falls back honestly to keyword/BM25 + metadata + synonym + trigram RRF when no real dense embedding provider is configured.
5. **Live Web Research Slot Unconfigured:** `cap_research_evidence` defaults to `NOT_CONFIGURED` / `DEGRADED` unless a live web search adapter is configured and available.
6. **Heuristic Quality Checks:** `SpecializedQualityController` reports deterministic structural/consistency checks (`isHeuristicAssessment = true`), not independently measured accuracy.
7. **Container Missing Python Wheels:** `fastapi`, `uvicorn`, `firebase_admin`, and `httpx` are not installed in this container (blocking 7/34 backend test files).
8. **No Emulator / ADB in Container:** Physical-device UI, mic, TTS, and alarm tests could not be executed here.

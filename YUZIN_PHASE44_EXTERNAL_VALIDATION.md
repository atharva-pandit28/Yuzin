# YUZIN Phase 44 — External Validation Required

The following validations cannot be completed inside the headless build container and remain required prior to broad external release:

1. **Physical Device / Emulator QA:** Visually verify `SpecializedIntelligencePhase44Card` inside Advanced Studio across phone and tablet widths, touch target ergonomics (`48.dp`), dark/light theming, TalkBack descriptions, and smooth interaction alongside existing Studio cards.
2. **Live Gemini Multi-Domain End-to-End Evaluation:** Measure response quality, latency, multilingual tone continuity (English/Hindi/Hinglish), and abstention accuracy on real Firebase AI Logic Gemini calls across all 12 task categories.
3. **Optional Provider Activation (Only If Approved):** Configuring a live dense `EmbeddingProvider` (for hybrid vector search) and/or a live web search provider (for real-time research citations) if desired in future phases.
4. **Full Backend Wheel Environment:** Run the 7 wheel-blocked backend integration test files in CI/deployment equipped with `fastapi`, `uvicorn`, `firebase_admin`, and `httpx`.
5. **Independent External Benchmarks:** Evaluate against human-reviewed external benchmarks if specialist-grade claims are ever pursued.

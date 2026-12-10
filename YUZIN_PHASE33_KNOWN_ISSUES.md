# YUZIN PHASE 33 — KNOWN ISSUES & LIMITATIONS

**Date:** 2026-12-10  
**Project:** Yuzin (`com.aistudio.yuzin.kmzrt`)  
**Phase:** Phase 33 — Memory Intelligence & Long-Term Context Engine

---

## 1. Functional Limitations (By Design in Phase 33)

1. **Keyword & Synonym Retrieval Only (`KEYWORD_ONLY`)**:
   - Memory retrieval on both Android (`ContextualMemoryRetriever`) and backend (`backend/app/memory/retrieval.py`) uses lexical matching + normalized bilingual/topical synonyms rather than dense vector embeddings. Status badges explicitly display `KEYWORD_ONLY`.
2. **Sidecar JSON Metadata Alongside Room v16**:
   - Because Room schema `version = 16` (`AppDatabase.kt`) is strictly preserved without migrations, extended lifecycle metadata, candidates, conflicts, retention settings, and version history live in `MemoryIntelligenceStore` (`yuzin_memory_intel/<owner>.json`), synchronized alongside Room `memories`.
3. **Production Chat Routing Remains on Gemini via Firebase AI Logic**:
   - As instructed, production Android conversations continue using Gemini through Firebase AI Logic while backend `/v1/memory/*` DTOs and endpoints are ready for controlled server-side routing.

---

## 2. Environment & External Verification Limitations

1. **Missing Python Wheel Dependencies in Container (`8/21` Backend Test Modules Not Run)**:
   - `fastapi`, `httpx`, `firebase_admin`, `uvicorn`, and `pytest` are not installed in the container's Python environment, blocking local execution of the 8 wheel-dependent backend test files (`test_asgi_uvicorn.py`, `test_eval_*`, `test_firebase_admin_sdk.py`, `test_groq_*`, `test_http_end_to_end.py`). All 13 pure-stdlib suites (`54/54` tests) passed.
2. **No Live Network / Emulator / Docker Execution**:
   - Live Firebase Auth/App Check/Firestore staging, live Groq API requests, Docker container build/run, and physical Android emulator instrumentation (`adb`) remain external environment gates.

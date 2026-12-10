# YUZIN PHASE 32 — KNOWN ISSUES & PENDING EXTERNAL GATES

**Date:** 2026-12-10

---

## 1. Environment & Infrastructure Blockers (Honest Status)

1. **`backend/.venv` Python Dependencies Absent in Current Container:**
   - Third-party wheels listed in `backend/requirements.txt` (`fastapi`, `uvicorn`, `httpx`, `firebase-admin`, `pytest`) are not installed in system Python 3.11 or a `.venv` inside this workspace snapshot.
   - **Impact:** All **12** pure-stdlib backend test suites (`45/45`, including **13/13** new Phase 32 Knowledge tests) ran and passed; **7** backend suites requiring `httpx`, `fastapi`, or `firebase_admin` (`test_asgi_uvicorn`, `test_eval_history_ownership_and_policy`, `test_eval_reliability_engine`, `test_eval_runner_and_comparison`, `test_firebase_admin_sdk`, `test_groq_orchestration_and_streaming`, `test_groq_provider`) could not run in this container environment.
2. **Dense Embedding Provider Not Configured (`NOT_CONFIGURED` / `KEYWORD_ONLY`):**
   - Groq supplies text generation only and does not expose an embeddings endpoint. Both backend (`UnconfiguredEmbeddingProvider`) and Android (`UnconfiguredEmbeddingProvider`) truthfully run in **`KEYWORD_ONLY`** retrieval mode unless an external `EmbeddingProviderInterface` implementation is plugged in. No dense vectors are fabricated.
3. **External Live Runtime Gates Pending Outside Container:**
   - **Live Groq API:** Live inference/streaming against Groq cloud servers remains unverified in container tests (no live secret configured in environment).
   - **Live Firebase Staging / Firestore Rules Execution / App Check Tokens:** Real device Firebase Auth + App Check token issuance and live Firestore persistence rules require an online staging Firebase project and signed physical/emulator device.
   - **Docker Container Build/Run:** Container-in-container Docker daemon execution is unavailable here.
4. **PDF Extraction Scope (`parsers.py` / `DocumentIngestionExtractor.kt`):**
   - Pure-stdlib PDF extractor handles uncompressed text streams and FlateDecode (`zlib`) `Tj`/`TJ` text operators cleanly, as tested. Complex CID/custom-CMAP binary font encodings or scanned-image PDFs without embedded text require external OCR/PDF native renderers not bundled in pure Python stdlib.

---

## 2. Resolved Issues During Phase 32 Verification

1. **Test Determinism Across Quiet Hours (`YuzinPhase28_7ActionsTimerAnnouncementTest.kt`):**
   - Tests `05`, `09`, `14`, `17`, `18`, `20` previously used default `UserProfile(quietHoursEnabled = true)` (`22:00–07:00`), causing spoken timer/reminder tests to fail (`05`, `14`, `20`) or silently wait out `awaitCondition` when executed between `22:00` and `07:00` UTC.
   - **Resolution:** Set `quietHoursEnabled = false` explicitly on those 6 announcement-lifecycle test profiles (leaving production `ProactiveManager` quiet-hours logic and dedicated quiet-hours tests intact); all 26/26 tests in `YuzinPhase28_7ActionsTimerAnnouncementTest` now pass cleanly regardless of UTC hour.
2. **Knowledge Studio Empty Card Fold Clearance (`KnowledgeStudioSections.kt`):**
   - Moving `"Collections (N)"` button inline inside `knowledge_collections_bar` preserved vertical fold spacing so `knowledge_empty_card` stays immediately visible above the fold (`17/17` pass in `YuzinPhase25KnowledgeStudioTest`).

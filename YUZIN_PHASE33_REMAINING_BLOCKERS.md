# YUZIN PHASE 33 — REMAINING EXTERNAL BLOCKERS

**Date:** 2026-12-10  
**Project:** Yuzin (`com.aistudio.yuzin.kmzrt`)  
**Phase:** Phase 33 — Memory Intelligence & Long-Term Context Engine

---

## 1. Environment-Blocked Verification Gates

The following verification items cannot be executed inside the offline build container and remain external staging/deployment gates:

| Gate | Blocker Cause | Required Action Outside Container |
| :--- | :--- | :--- |
| **Wheel-Dependent Backend Suites (`8/21` modules)** | Container lacks `fastapi`, `httpx`, `firebase_admin`, `uvicorn`, `pytest` | Install `backend/requirements.txt` in `backend/.venv` and run `pytest backend/tests` (covering `test_asgi_uvicorn.py`, `test_http_end_to_end.py`, `test_firebase_admin_sdk.py`, `test_eval_*`, `test_groq_*`). |
| **Docker Build & Multi-Worker Uvicorn Validation** | Docker daemon not available in container | Run `docker build` + smoke requests against `/health`, `/ready`, and `/v1/memory/*`. |
| **Live Firebase Auth / App Check / Firestore Staging** | No staging credentials / live Firebase admin network inside offline container | Verify real `FirestoreMemoryStore` rules (`users/{uid}/memory_*`), live App Check enforcement, and revoked-token rejection in staging. |
| **Live Groq API End-to-End Streaming Test** | `GROQ_API_KEY` and external egress blocked in container | Configure server secret in staging and validate `/v1/conversations/*` streaming with `MemoryRetrieverHook` active. |
| **Physical Device / Emulator UI Smoke Test** | No `adb` / live Android Emulator access from agent container | Install verified `yuzin-debug.apk` (`SHA-256: 38903f62d6d2f93b36b3ae4601a68d8be03fd6c7245135530c4607ccceff17ab`) and verify live chat + `MemoriesScreen` interactions. |

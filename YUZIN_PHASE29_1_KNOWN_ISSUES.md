# YUZIN PHASE 29.1 — KNOWN ISSUES & EXTERNAL PREREQUISITES

**Phase:** Phase 29.1 — Backend Production Readiness & Security Hardening  
**Date:** 2026-12-07  

---

## 1. Closed / Resolved From Phase 29

1. ~~No installed `fastapi`, `uvicorn`, or `firebase-admin` wheels locally~~ -> **Resolved:** Isolated `backend/.venv` provisioned with pinned versions (`requirements.txt`), verified via `pip check`, `pytest`, and `unittest`.
2. ~~In-memory rate limits, quotas, ownership, and missing idempotency~~ -> **Resolved:** Implemented pluggable `FirestoreSecurityStorage` (production-approved) + `SqliteSharedSecurityStorage` WAL (multi-process local verification) + atomic idempotency and production fail-closed checks.
3. ~~Unverified `fastapi_app.py` / Uvicorn ASGI execution~~ -> **Resolved:** Fixed `from __future__ import annotations` `422` resolution bug in `backend/app/api/fastapi_app.py`; verified in-process ASGI (`httpx.ASGITransport`) and live `uvicorn app.main:app` subprocess with `SIGTERM`.

---

## 2. Remaining External-Infrastructure Gates & Known Scope Boundaries

1. **Docker Image Build & Container Run Not Executed Locally (`External Gate`):**
   - `docker` and `podman` CLI/daemons are absent in the AI Studio workspace container.
   - `/backend/Dockerfile` was hardened with strict production `ENV` defaults and pinned `requirements.txt`, but running `docker build` and container smoke checks requires CI or local developer workstation with Docker Engine.
2. **Live External Firebase / Google Cloud Run Deployment Not Executed (`External Gate`):**
   - Live Firebase ID-token JWKS + revocation lookup (`accounts:lookup`), live Firebase App Check token verification, and live reads/writes to project `gen-lang-client-0148336519` database `ai-studio-android-yuzin-c60dc825-abb9-4820-ad53-f10156b21779` require project-scoped IAM service account credentials (`GOOGLE_APPLICATION_CREDENTIALS` or Cloud Run IAM SA) and live client tokens.
   - Furthermore, `~/.cache/firebase/emulators` JAR archives are not pre-installed in this container.
3. **Production Deployment Prerequisite — Firestore Composite/Single-Field Indexes & TTL Policy (Cost Hygiene):**
   - `_yuzin_backend_rate_limits` and `_yuzin_backend_idempotency` retain small documents with `updated_at_ms`. Setting a Google Cloud Firestore TTL policy on older idempotency/rate-limit documents in Phase 30+ infrastructure-as-code will keep long-term storage negligible alongside account deletion (`DELETE /v1/account/security-data`).
4. **Carried Forward Architectural Boundaries (Intentional Prior to Phase 30):**
   - Groq and Gemini backend provider adapters intentionally remain `NOT_CONFIGURED` (`503 NO_ACTIVE_PROVIDER`), and Android `YuzinBackendConfig` stays passive (`baseUrl = ""`) until Phase 30.
   - `RequestDispatcher._build_sse_payload` still buffers stream chunks cleanly before returning `HttpResponse`; incremental chunked ASGI streaming activates with Phase 30 live providers.
   - Pre-existing Kotlin compiler annotation default-target notices (`KT-73255`) on `YuzinBackendContracts.kt` remain non-blocking.

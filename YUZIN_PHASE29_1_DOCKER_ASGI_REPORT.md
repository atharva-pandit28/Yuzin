# YUZIN PHASE 29.1 — DOCKER & ASGI / UVICORN RUNTIME REPORT

**Phase:** Phase 29.1 — Backend Production Readiness & Security Hardening  
**Date:** 2026-12-07  

---

## 1. Environment Runtime Capabilities

- **Python Virtual Environment:** Created isolated `backend/.venv` (Python `3.11.2`, gitignored via `backend/.gitignore`).
- **Pinned Dependencies Verified (`pip check` & `pip install --dry-run -r backend/requirements.txt`):** Zero dependency conflicts:
  - `fastapi==0.165.2`
  - `uvicorn[standard]==0.55.0`
  - `pydantic==2.14.4`
  - `firebase-admin==6.9.0`
  - `google-cloud-firestore==2.34.2`
  - `httpx==0.28.1`
  - `pytest==8.4.2`
- **Docker / Podman Binary Status:** `docker` and `podman` CLI/daemons are **NOT installed** in this execution container (`which docker` -> empty; `/var/run/docker.sock` absent). Therefore, `docker build` and `docker run` are explicitly recorded as **BLOCKED PENDING EXTERNAL CONTAINER RUNTIME** and were **not** executed locally.

---

## 2. FastAPI ASGI Verification (Executed & Passing)

1. **`app.main:app` Import & Lifespan Fix:**
   - Verified `import app.main` constructs `FastAPI` ASGI instance cleanly with route `/{full_path:path}` and lifespan shutdown hook calling `dispatcher.shutdown(wait=False)`.
   - Fixed a real FastAPI compatibility bug uncovered by Phase 29.1 testing: removing `from __future__ import annotations` from `backend/app/api/fastapi_app.py` resolved a `422 Unprocessable Entity` failure caused by Pydantic/FastAPI attempting to evaluate `"Request"` at module scope rather than inside `create_fastapi_app()`.
2. **In-Process ASGI HTTP Verification (`httpx.ASGITransport` in `test_asgi_uvicorn.py`):**
   - `GET /health` -> `200 {"status": "ok", ...}`
   - `GET /ready` -> `200 {"ready": true, "checks": {"storage": {"mode": "sqlite_local"}, ...}}`
   - `GET /v1/providers` without token -> `401 MISSING_TOKEN`
   - Disallowed `Origin` header -> `403 CORS_ORIGIN_DENIED`
   - Valid CORS preflight `OPTIONS` -> `204` + strict `Access-Control-Allow-Origin`
   - Oversized payload (`> 4096` bytes) -> `413 PAYLOAD_TOO_LARGE`
   - Authenticated `POST /v1/conversations/generate` -> `200` with derived `owner_uid` and response payload

---

## 3. Live Uvicorn Subprocess Verification (Executed & Passing)

Command spawned as an independent OS server process (`test_real_uvicorn_subprocess_serves_app_main_app_and_gracefully_shuts_down`):
`backend/.venv/bin/python -m uvicorn app.main:app --host 127.0.0.1 --port <ephemeral> --log-level warning`

Verified over real TCP loopback sockets:
- `GET /health` -> `200` with `X-Content-Type-Options: nosniff`
- `GET /ready` -> `200` with `firebase_auth_verifier` and `storage` readiness keys
- `GET /v1/providers` unauthenticated -> `401 MISSING_TOKEN`
- `GET /health` with `Origin: https://untrusted.test` -> `403 CORS_ORIGIN_DENIED`
- `GET /v1/providers` with `Authorization: Bearer malformed_jwt` -> routed through live `FirebaseAdminIdTokenVerifier` -> `401 INVALID_TOKEN`
- `SIGTERM` sent to Uvicorn process -> graceful shutdown exit (`0` / `-SIGTERM`) and bound listening socket cleanly closed (`ConnectionRefused` verified after exit).

---

## 4. `Dockerfile` Hardening Review

- Updated `/backend/Dockerfile` so production container defaults enforce fail-closed posture unless explicitly overridden for staging:
  - `YUZIN_ENV=production`
  - `YUZIN_STORAGE_BACKEND=firestore`
  - `YUZIN_APP_CHECK_ENFORCEMENT=required`
  - `YUZIN_REQUIRE_HTTPS=true`
  - `YUZIN_TRUST_PROXY_HEADERS=true`
- Runs as non-root system user `appuser` (`addgroup --system appgroup && adduser --system --ingroup appgroup appuser`), exposes `8080`, includes `HEALTHCHECK` against `/health`, and boots `uvicorn app.main:app --host 0.0.0.0 --port 8080`.
- **Remaining Container Gate:** Run `docker build -t yuzin-backend:29.1 ./backend && docker run --rm -p 8080:8080 yuzin-backend:29.1` on CI/Cloud Build with Docker installed.

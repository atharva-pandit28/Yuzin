# YUZIN PHASE 29 — DEPLOYMENT GUIDE

**Target Runtime:** Python 3.11+ (FastAPI / Uvicorn ASGI or standalone local `LocalBackendHttpServer`)  
**Firebase Project ID:** `gen-lang-client-0148336519`  
**Billing Note:** No paid cloud resources, Cloud Run services, or billing accounts were provisioned in Phase 29. Follow this guide only when ready to deploy.

---

## 1. Local Development Execution

### Zero-Dependency Local Runner (Stdlib `ThreadingHTTPServer`)
From inside `backend/` (ensure `.env` values are exported in your shell):
```bash
export YUZIN_ENV=development
export YUZIN_FIREBASE_PROJECT_ID=gen-lang-client-0148336519
export YUZIN_APP_CHECK_ENFORCEMENT=optional
export YUZIN_REQUIRE_HTTPS=false
python3 -m app.main
```
- Serves `/health`, `/ready`, `/v1/providers`, `/v1/usage`, `/v1/conversations/generate`, and `/v1/conversations/stream` on `http://127.0.0.1:8080`.
- Runs the identical `RequestDispatcher`, rate limiter, ownership checks, redaction, and quota logic verified in tests.

### Full FastAPI + Firebase Admin Runner (Virtualenv / Container)
```bash
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
export GOOGLE_APPLICATION_CREDENTIALS=/path/to/service-account.json
uvicorn app.main:app --host 127.0.0.1 --port 8080
```

---

## 2. Container Build (`backend/Dockerfile`)

`backend/Dockerfile` builds a hardened, non-root (`appuser`) Python `3.11-slim` image listening on `0.0.0.0:8080` with `YUZIN_ENV=production` (`require_https=True` & `app_check_enforcement=required` by default):

```bash
docker build -t yuzin-intelligence-backend:phase29 backend/
```

---

## 3. Required Production Environment Variables

| Variable | Recommended Production Value | Purpose |
| --- | --- | --- |
| `YUZIN_ENV` | `production` | Activates strict HTTPS + required App Check defaults |
| `YUZIN_FIREBASE_PROJECT_ID` | `gen-lang-client-0148336519` | Expected JWT `aud` and `iss` (`https://securetoken.google.com/...`) |
| `YUZIN_AUTH_CHECK_REVOKED` | `true` | Rejects revoked Firebase sessions (`RevokedIdTokenError`) |
| `YUZIN_APP_CHECK_ENFORCEMENT` | `required` | Fails closed on missing or invalid `X-Firebase-AppCheck` headers |
| `YUZIN_REQUIRE_HTTPS` | `true` | Rejects non-HTTPS requests (`403 HTTPS_REQUIRED`) |
| `YUZIN_TRUST_PROXY_HEADERS` | `true` (behind Cloud Run LB only) | Honors `X-Forwarded-Proto: https` when terminated by Cloud Run ingress |
| `YUZIN_CORS_ALLOWED_ORIGINS` | `https://yuzin.app` | Comma-separated exact origin allowlist (never `*`) |
| `YUZIN_USER_RATE_LIMIT_REQUESTS` | `30` (per `60s`) | Per-UID sliding-window cap |
| `YUZIN_IP_RATE_LIMIT_REQUESTS` | `60` (per `60s`) | Per-IP abuse protection cap |
| `YUZIN_DAILY_USER_REQUEST_LIMIT` | `250` | Daily per-user request cap |
| `YUZIN_MONTHLY_USER_REQUEST_LIMIT` | `5000` | Monthly per-user request cap |
| `YUZIN_DAILY_USER_TOKEN_LIMIT` | `120000` | Daily per-user token cap |
| `YUZIN_MONTHLY_USER_TOKEN_LIMIT` | `2000000` | Monthly per-user token cap |

---

## 4. Secret Manager & Firebase Prerequisites

1. Attach an IAM service account with minimal **Firebase Authentication Viewer / Token Verifier** and **Firebase App Check Verifier** permissions (via Cloud Run runtime service account ADC—never bake JSON keys into the Docker image).
2. In Phase 30+, store upstream provider credentials (e.g., `GROQ_API_KEY`) strictly in **Google Cloud Secret Manager** mounted as runtime environment secrets—never in Android code, `.env.example`, or Docker layers.
3. Verify `/health` returns `200` and `/ready` returns `200` (`firebase_auth_verifier.ready = true`, `app_check.ready = true`, `app_check.mode = "required"`).

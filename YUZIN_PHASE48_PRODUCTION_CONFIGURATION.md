# Yuzin Phase 48 — Production Configuration & Deployment Readiness

## 1. Android Configuration Status
- **Application ID:** `com.aistudio.yuzin.kmzrt` (`namespace = "com.example"`), `versionCode = 1`, `versionName = "1.0"`, `minSdk = 24`, `targetSdk = 36`, `compileSdk = 36.1`.
- **Database Version:** Room `yuzin_database` locked at version **`16`** (unchanged).
- **Network Security Config (NEW in Phase 48):**
  - Release (`app/src/main/res/xml/network_security_config.xml`): `cleartextTrafficPermitted="false"`, trusts system CAs only.
  - Debug (`app/src/debug/res/xml/network_security_config.xml`): Permits cleartext exclusively for `127.0.0.1`, `localhost`, and `10.0.2.2`.
  - Wired via `android:networkSecurityConfig="@xml/network_security_config"` in `app/src/main/AndroidManifest.xml`.
- **Backup & Device Transfer Rules (Hardened in Phase 48):**
  - `backup_rules.xml` and `data_extraction_rules.xml` now also exclude `yuzin_knowledge_collections_v1.xml`, `yuzin_training_lab_infra.xml`, and `<exclude domain="file" path="datastore/" />`.
- **Backend Endpoint:** `YuzinBackendConfig.baseUrl = ""` (disabled by default; cleartext remote URLs rejected).
- **Release Minification (Deferred LOW):** `app/build.gradle.kts` currently sets `release { isMinifyEnabled = false }`. Deferred until R8 keep rules can be verified on an emulator/device. Signing configs were not modified.

## 2. Python Backend Configuration Status
- **Container (`backend/Dockerfile`):** Runs as non-root `appuser` via `uvicorn app.main:app` with defaults `YUZIN_ENV=production`, `YUZIN_STORAGE_BACKEND=firestore`, `YUZIN_APP_CHECK_ENFORCEMENT=required`, `YUZIN_REQUIRE_HTTPS=true`, and `HEALTHCHECK` on `/health`.
- **Dependencies (`backend/requirements.txt`):** Pinned versions verified:
  - `fastapi==0.165.2`, `uvicorn[standard]==0.55.0`, `pydantic==2.14.4`
  - `firebase-admin==6.9.0`, `google-cloud-firestore==2.34.2`
  - `httpx==0.28.1`, `pytest==8.4.2`
- **Production Policy Gate (`BackendSettings.production_policy_issues()`):** Fails closed if production runs without token revocation checks, required App Check, HTTPS enforcement, Firestore storage, or explicit non-wildcard CORS origins (verified by `test_bf10`).
- **Request Body & Header Hardening (NEW in Phase 48):**
  - `backend/app/api/fastapi_app.py`: Rejects oversized payloads via `Content-Length` pre-check and bounded chunked streaming (`max_request_body_bytes + 1`).
  - `backend/app/api/dispatcher.py`: Strict `X-Request-Id` allowlist (`^[A-Za-z0-9_.\-]{1,64}$`).
- **Dev-Only Server Notice:** `backend/app/api/http_server.py` is strictly for local development and must not be exposed in production.
- **Unconfigured Keys & Informational Defaults:**
  - `GROQ_API_KEY`, `OPENAI_API_KEY`, and `ANTHROPIC_API_KEY` remain unset.
  - `backend/app/core/config.py` defaults `groq_enabled`, `openai_enabled`, and `anthropic_enabled` to `True`; safe while keys are empty (`NOT_CONFIGURED`), though setting them explicitly to `false` in production `.env` is recommended.
- **Environment Template:** `.env.example` exists without real secrets.

## 3. Pre-Production Checklist (External Operator Actions)
1. Install pinned Python backend dependencies in the deployment image/venv (`fastapi`, `httpx`, `firebase-admin`, etc.) and run the 7 previously blocked backend tests.
2. Provision production `YUZIN_CORS_ALLOWED_ORIGINS` (explicit HTTPS origins, no `*`), Firebase Admin credentials, and App Check enforcement.
3. Explicitly set `GROQ_ENABLED=false`, `OPENAI_ENABLED=false`, and `ANTHROPIC_ENABLED=false` unless separately authorized.
4. Keep `YuzinBackendConfig.baseUrl` unset on Android until the HTTPS backend passes staging health checks.
5. Verify R8/ProGuard release minification and keep rules on a physical device or emulator before Play Store release.

# YUZIN PHASE 38 — COST, SECURITY & PRIVACY REPORT

## 1. Secret Management & APK Hygiene
- **Zero API Keys in Android APK:** Verified by both Python security audit (`tests.test_unified_orchestration_and_routing.test_no_groq_or_openai_api_keys_embedded_in_android_sources`), Kotlin Phase 36/38 tests, and `.dex` bytecode inspection of `yuzin-debug.apk`.
- **Zero Server Env Constant Leaks:** Android sources avoid embedding backend secret identifiers (`OPENAI_API_KEY`, `ANTHROPIC_API_KEY`, `GROQ_API_KEY`).
- **Server-Side Configuration:** Teacher credentials reside exclusively in `backend/app/core/config.py` (documented in `backend/.env.example`), unset by default.
- **Redaction Hardening (`backend/app/security/redaction.py`):** Added `x-api-key`, `openai_api_key`, `anthropic_api_key`, and `groq_api_key` to `_SENSITIVE_KEY_NAMES`, attached as `extra_secrets` in `backend/app/main.py`.

## 2. Privacy & Isolation Boundaries
- **Private Conversation Exclusion:** `allow_private_conversation_learning = False` by default; both `explicit_user_opt_in=True` and policy opt-in are required before private chat turns may be considered.
- **Raw PII / Secret Blocking:** `TeacherRequestCoordinator.sanitize_learning_prompt()` detects emails, phone numbers, Aadhaar/SSN-like patterns, JWTs, Bearer tokens, and key prefixes on **raw unredacted input** and rejects transmission cleanly before redaction runs.
- **Knowledge Engine & Memory Separation:** Documents stored in Phase 32 Knowledge Engine and personal memories in Phase 33 never auto-flow into training datasets.
- **Account Ownership & Account Deletion:** All `/v1/teacher-council/*` dispatcher routes enforce Firebase Auth bearer verification, Firebase App Check, UID mismatch spoofing detection (HTTP 403), and owner-scoped deletion via `clear_owner_state()` in `/v1/account/delete`.

## 3. Cost Controls
- Daily request caps, daily USD budget cap, monthly USD cap, and per-task USD cap enforced inside `TeacherCostController` & `DailyLearningScheduler`.
- `allow_auto_top_up = False` permanently locked.
- Prompt SHA-256 deduplication avoids charging repeated council runs for identical prompts.

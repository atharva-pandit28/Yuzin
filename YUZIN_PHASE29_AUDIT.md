# YUZIN PHASE 29 — SOURCE & INFRASTRUCTURE AUDIT

**Package:** `com.aistudio.yuzin.kmzrt` (`namespace = "com.example"`, `versionCode = 1`, `versionName = "1.0"`)  
**Firebase Project:** `gen-lang-client-0148336519` (`project_number = 519376884017`)  
**Room Schema:** `AppDatabase` v16 (25 entities, 13 DAOs, migrations `1→2` through `15→16`)  
**Baseline Verified:** Phases 1–28.9 complete (`45` Android test suites, `795` passing tests).

---

## 1. Repository & Starter Inspection Findings

1. **Supplied External Plan / Starter ZIP Status:**
   - Inspected workspace root (`/`), `/docs`, `/public`, `/app`, `/gradle`, and Firebase configs.
   - **Finding:** Neither a "Yuzin Team Implementation Plan" document nor a "Groq Starter ZIP" exists in the workspace. Only `/docs/TRAINING_LAB_CLOUD_ARCHITECTURE.md` (Phase 24 cloud training blueprint) is present.
   - **Action:** All backend architecture, contracts, security controls, and local runtime capabilities are designed directly from the audited Yuzin codebase and Phase 24–28.9 contracts, without assuming unverified starter code.
2. **Host Toolchain Inspection:**
   - `Python 3.11.2` stdlib (`unittest`, `asyncio`, `http.server`, `json`, `hashlib`, `hmac`, `threading`, `venv`) and `OpenSSL 3.0.22` are installed; `pip`, `ensurepip`, `fastapi`, `pydantic`, `uvicorn`, `firebase-admin`, and `pytest` are **not** installed in the offline container image.
   - `Node.js v22.23.5` and `firebase-tools` are installed; Android build/test uses `Gradle 9.3.1` + `AGP 9.1.1` + `Kotlin 2.2.10` + `Robolectric 4.16.1`.
   - **Implication:** Any `backend/` created in Phase 29 should declare standard FastAPI + `firebase-admin` + `pydantic` dependencies in `requirements.txt` and `Dockerfile` for Cloud Run / container deployment, **while also providing a zero-dependency local HTTP & verification adapter sharing the exact same typed routing, auth, rate-limit, and orchestration core** so the backend runs and passes full real-socket automated tests inside this environment.

---

## 2. Current Android & Firebase Architecture

### 2.1 AI Request Flow (Production Active Path — Preserve Intact)
1. `YuzinViewModel` constructs `GeminiApiService(application)` and `ConversationEngine(geminiService, application, costAndCacheEngine)`.
2. On chat/voice turn, `YuzinViewModel` calls `conversationEngine.streamResponse(...)` (or unary fallback `getResponse(...)`).
3. `ConversationEngine`:
   - Classifies intent/language/distress via `DialogueContextTracker` and `AiTaskClassifier`.
   - Resolves fast deterministic local responses (`OfflineKnowledgeBase` clock/date).
   - Plans search (`ResearchPlanner`) and domain knowledge analysis (`UniversalKnowledgeEngine`).
   - Retrieves contextual memories (`ContextualMemoryRetriever`) when `memoryEnabled` and relevant.
   - Runs Phase 26 RAG bundle (`RagQueryUnderstander` → `SemanticKnowledgeRetriever` → `MultiDocumentReasoningEngine` → `KnowledgeGapAnalyzer`).
   - Builds personality/behaviour-guided prompt via `PersonalityPromptBuilder` + `PersonalityBehaviourFramework`.
   - Enforces client-side static response cache, owner-scoped daily/monthly token limits (`AiCostAndCacheEngine`: `ECONOMY` 40k/600k, `BALANCED` 120k/2M, `HIGH` 350k/6M), and in-flight request deduplication (`executeDeduplicated`).
   - Selects Gemini profile via `ModelConfigRegistry` (`gemini-3.8-flash`, fallback `gemini-3.5-flash-lite`, Blaze opt-in `gemini-4-argon`).
   - Calls `Firebase.ai.generativeModel(...).generateContentStream(...)` / `generateContent(...)` inside `GeminiApiService`, with bounded timeout (`30s–60s`), single transient backoff retry (`450ms`), and search-fallback logic.
   - Falls back cleanly to `OfflineKnowledgeBase` / `KnowledgeLibrary` local reply on offline, App Check, quota, or timeout failures.

### 2.2 Authentication & Authorization (`AuthManager.kt`)
- **Guest Mode (`local_user`):** Offline local storage; blocked from mutating cloud data or Training Lab write actions.
- **Google Sign-In:** Uses Jetpack `CredentialManager` (`GetSignInWithGoogleOption` interactive + `GetGoogleIdOption` silent returning-user) exchanging Google ID tokens with `FirebaseAuth.signInWithCredential(...)`.
- **Session Lifecycle:** Supports `reauthenticateWithGoogle`, `signOut`, and `deleteAccountAuth`.
- **RBAC (`TrainingGovernanceAndSecurity.kt`):** Resolves `GUEST_READ_ONLY`, `USER_OWNER`, `LAB_ADMIN` (email/UID allowlist).

### 2.3 Firebase App Check (`AppCheckUtil.kt`)
- Initialized in `MainActivity.onCreate` via `configureAppCheck(this, intent)` before UI/Firebase access.
- **Debug builds:** `DebugAppCheckProviderFactory` (supports `FIREBASE_APPCHECK_DEBUG_TOKEN` intent extra, persisted debug secret, or Logcat UUID).
- **Release builds:** `RecaptchaAppCheckProviderFactory` driven by `recaptcha_site_key` resource (`RELEASE_MISSING_SITE_KEY` if absent).
- Tracked in `AppCheckStatusTracker.latestStatus` and surfaced in `SafeDiagnostics`.

### 2.4 Data Persistence & Cloud Sync (`AppDatabase.kt`, `YuzinRepository.kt`, `FirestoreCloudSyncTransport.kt`, `firestore.rules`)
- **Room v16 (`yuzin_database`):** Stores `UserProfile`, `MemoryItem`, `ConversationSession`, `ConversationMessage`, `UserNote`, `UserTask`, `ActionHistoryItem`, `ScheduledReminder`, `ActiveTimer`, `ProactiveFollowUp`, `OwnerProfileSnapshot`, `SyncConflictEntity`, plus Phase 24–27 Training Lab (`5` entities), Knowledge Studio (`4` entities), and Behaviour Training (`4` entities).
- **Firestore (`ai-studio-android-yuzin-c60dc825-abb9-4820-ad53-f10156b21779`):**
  - Strictly owner-scoped under `/users/{userId}/...` with `isOwner(userId)` (`request.auth != null && request.auth.uid == userId`), server timestamp checks, and strict `hasAll`/`hasOnly` field allowlists in `firestore.rules` (727 lines, verified via `firestore.test.js`).
  - Covers `settings/{preferences|personality|proactive}`, `sessions`, `messages`, `memories`, `notes`, `tasks`, `reminders`, `follow_ups`, `devices`, and `training_*`.

### 2.5 Existing Networking, Secrets & Contracts
- **Dependencies already in `app/build.gradle.kts`:** `Retrofit 2.12.0`, `converter-moshi 2.12.0`, `Moshi 1.15.2` (with KSP codegen), `OkHttp 4.10.0`, `logging-interceptor 4.10.0`.
- **Current direct HTTP usage:** `NeuralCloudTtsProvider.kt` (OkHttp client targeting Google Cloud Text-to-Speech when optional `GOOGLE_CLOUD_TTS_API_KEY` is provided).
- **Truthful unconfigured contracts (`TrainingCloudContracts.kt`, `KnowledgeAndOrchestratorBridge.kt`):**
  - `CloudBackendCallResult` (`Success`, `NotConfigured`, `Unauthorized`, `OfflineOrDisconnected`, `Error`), `AdaptiveModelOrchestrator`, `ModelCapabilityDescriptor`, `ConversationContextEnvelope`.
  - Unconfigured cloud backends return `NOT_CONFIGURED` honestly without fabricating connectivity.
- **Privacy & Secret Redaction (`MemoryPrivacyFilter.kt`, `SafeDiagnostics.kt`, `TrainingSecurityPolicy`):**
  - Already redacts `AIza...`, `sk-...`, `hf_...`, `eyJ...` JWTs, `Bearer ...`, OAuth `ya29.` tokens, signed-URL query params, emails, and UIDs.

---

## 3. Existing Gaps & Missing Backend Capabilities

| Gap Area | Current State | Phase 29 Requirement |
|---|---|---|
| Dedicated Authenticated Yuzin Backend | None deployed; `docs/TRAINING_LAB_CLOUD_ARCHITECTURE.md` outlines planned Cloud Run control API. | Create modular `backend/` service with `/health`, `/ready`, `/v1/providers`, `/v1/usage`, `/v1/conversations/generate`, `/v1/conversations/stream`. |
| Independent Server-Side Identity Verification | Relies only on client Firebase SDK + Firestore security rules. | Server-side Firebase ID token verification via Firebase Admin SDK (`check_revoked=True`), strict UID derivation from token, never from body. |
| Server-Side App Check Strategy | Client sends App Check to Firebase AI Logic / Firestore only. | Define & implement configurable `X-Firebase-AppCheck` verification (`required` fail-closed vs documented local mode). |
| Multi-Provider Abstraction | `GeminiApiService` couples directly to `Firebase.ai.generativeModel`. | Define clean `AiProviderAdapter` + `ProviderCapabilityRegistry` supporting normalized context, output, usage, capabilities, and error normalization—with zero fake providers or premature Groq wiring. |
| Server-Side Cost, Rate Limits & Abuse Controls | Token caps (`AiCostAndCacheEngine`) live only client-side in `SharedPreferences`. | Implement configurable per-user & IP rate limiting, request body/message/context caps, bounded timeouts, retry discipline, and daily/monthly usage ledger scaffolding. |
| Android Backend API Preparation | `TrainingCloudContracts` only defines training/storage stubs; no Retrofit/OkHttp conversation backend contract or Firebase ID-token interceptor exists. | Add typed Retrofit/Moshi DTOs, configurable HTTPS endpoint validation, `FirebaseIdTokenProvider`, cancellation/timeout handling, offline detection, and unit tests without altering live `ConversationEngine` Gemini calls. |

---

## 4. Conversation History Ownership Decision (Room + Firestore Audit)

- **Decision:** Keep conversation persistence **client-managed in Room v16 + owner-scoped Firestore `/users/{uid}/sessions` & `/messages`**; do **NOT** create a duplicate server-side conversation history database in Phase 29.
- **Rationale:**
  1. Room v16 already guarantees offline-first history continuity for Guest and Signed-in accounts, and `FirestoreCloudSyncTransport` already syncs conversations securely under `/users/{uid}/...` governed by `firestore.rules`.
  2. Duplicating personal chat logs into a second backend database right now would violate data minimization, require dual-sync reconciliation, and add storage/hosting costs without Phase 30+ backend intelligence features active yet.
  3. **Server-Side Ownership & History Integrity Enforcement:** Each `/v1/conversations/*` request derives `owner_uid` strictly from the verified Firebase ID token, rejects any mismatched or client-spoofed owner fields, binds `conversation_id -> owner_uid` in an ownership registry (plus optional server-side Firestore `/users/{uid}/sessions/{conversationId}` lookup interface when Admin Firestore is attached), enforces strict role validation (`user` / `assistant` only—client cannot inject arbitrary `system` roles), caps history turn count and total characters/tokens, and forwards sanitized conversation context to the orchestration layer.

---

## 5. Reusable Assets vs. New Components & Migration Risks

- **Reused As-Is (Unmodified):**
  - `ConversationEngine.kt`, `GeminiApiService.kt`, `ModelConfigRegistry.kt`, `AiTaskClassifier.kt`, `AiCostAndCacheEngine.kt`
  - `AuthManager.kt`, `AppCheckUtil.kt`, `FirestoreCloudSyncTransport.kt`, `firestore.rules`
  - `AppDatabase.kt` (v16), `YuzinRepository.kt`, `SafeDiagnostics.kt`, `MemoryPrivacyFilter.kt`
  - Retrofit `2.12.0` + Moshi `1.15.2` + OkHttp `4.10.0` + `kotlinx.coroutines`
- **Key Migration Risks & Mitigations:**
  1. *Risk: Breaking working Gemini text/voice chat.* → Mitigation: Phase 29 adds Android backend preparation under `domain/backend/` as opt-in/unconnected infrastructure; active `YuzinViewModel` & `ConversationEngine` Gemini flow remains untouched.
  2. *Risk: Secret leakage or forged Auth/UID in new backend.* → Mitigation: Server derives UID solely from verified Firebase ID tokens, enforces strict schema validation (`extra_forbid`), centralizes redaction in logging/error envelopes, and keeps `.env.example` secret-free.
  3. *Risk: False confidence when local sandbox lacks `firebase-admin` / `fastapi` wheels.* → Mitigation: Dual-adapter runtime (FastAPI + Firebase Admin SDK for Docker/Cloud Run + zero-dependency Python 3.11 HTTP/RS256 engine sharing identical business/security code) while explicitly failing closed if unconfigured in production and documenting exact sandbox limitations.

---

## 6. Proposed Implementation Order

1. Document target architecture (`YUZIN_PHASE29_ARCHITECTURE.md`).
2. Implement modular `backend/` core (`config`, `errors`, `schemas`, `redaction`, `firebase_auth`, `app_check`, `ownership`, `rate_limit`, `cors`, `limits`, `observability`, `providers`, `usage_control`, `orchestrator`, `api/dispatcher`, `api/fastapi_app`, `api/http_server`, `main.py`, `requirements.txt`, `Dockerfile`, `.env.example`).
3. Implement comprehensive automated backend test suite (`backend/tests/*`) covering auth, token expiry/revocation/invalidity, ownership, App Check, limits, rate limiting, concurrency, timeouts, provider contracts, redaction, CORS, and end-to-end HTTP.
4. Implement Android integration preparation (`domain/backend/*` contracts, `FirebaseIdTokenProvider`, Retrofit service, `YuzinBackendClient`, tests) without disturbing active Gemini flow.
5. Execute full backend tests, full Android regression suite (all 46 suites), and fresh debug APK verification, then author remaining Phase 29 reports.

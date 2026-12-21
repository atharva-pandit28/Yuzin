# Yuzin Phase 47 — Known Limitations & Deferred Debt

## 1. External Environment & Configuration Limitations
1. **Groq & Multi-Provider Keys Unconfigured:** `GROQ_API_KEY`, `YUZIN_GROQ_ENABLED`, `OPENAI_API_KEY`, and `ANTHROPIC_API_KEY` are unset. Groq remains backend-only and unavailable; Android remains locked to Gemini via Firebase AI Logic.
2. **Backend Base URL Unconfigured:** `YuzinBackendConfig.baseUrl` defaults to `""`. Live Android-to-backend HTTP traffic and staging deployment were not tested.
3. **Optional Python Wheels Missing:** `httpx`, `fastapi`, and `firebase_admin` are not installed in this container, leaving **7 / 37** backend test files blocked (all `30` runnable suites pass with `0` failures).
4. **No Emulator / ADB / Physical Device:** Instrumented UI tests, real microphone/TTS playback, background reminder delivery across OEM battery managers, and live Firebase AI Logic network round-trips cannot be verified inside this cloud build environment.
5. **GitHub Sync Unverifiable:** No `.git` directory or GitHub credentials exist in `/app/applet`. Synchronization status is `CANNOT BE VERIFIED FROM THIS ENVIRONMENT`.
6. **Historical Platform APK Drift Between Turns:** In Phase 46.2, the hosting platform restored `./yuzin-debug.apk` to a stale snapshot (`33,024,378` B, `618c7308...`) and repackaged `app/build/outputs/apk/debug/app-debug.apk` (`f69e7970...`) across turns. All 3 APKs match `9386700cedde640f51e34f774216936543692a5e48b88aeaf27de4129147ebb4` at the end of this turn, but future exports should verify checksums before distribution.

## 2. Known Contract Gap (Non-Blocking for Gemini Chat)
- **Android SSE Backend Streaming Endpoint Missing:** `YuzinBackendApiService.kt` defines `POST v1/conversations/generate` but lacks `POST v1/conversations/stream`, even though the Python backend dispatcher supports SSE streaming. Normal Android streaming works directly through Firebase AI Logic.

## 3. Deferred Architecture & Performance Tech Debt
*(Intentionally deferred to preserve stability and Room v16 compatibility in Phase 47.)*
1. **`YuzinViewModel.kt` Size (`6,936` lines):** Candidate for gradual modular extraction into domain coordinators in a dedicated refactoring phase.
2. **`ConversationEngine.kt` Preparation Duplication:** Pre-execution preparation logic is duplicated between `getResponse()` and `streamResponse()`. Extracting a shared helper can reduce maintenance risk in a future cleanup.
3. **Room v16 Missing Explicit `@Index` Annotations:** Tables `conversation_messages`, `memories`, `user_notes`, `user_tasks`, and `scheduled_reminders` lack explicit `@Index` annotations. Adding indexes requires a schema change and is deferred to a separately approved Room v17 migration.
4. **Legacy Test Batch Scope:** Android Phase 10–28 unit suites were not re-run in Phase 47's targeted Phase 29–47 + Firebase AI Diagnostics regression batch.

## 4. Synthetic Test Fixture Note
- `AdvancedReasoningEngine.kt:519` retains a single synthetic `sk-12345...` (length 23) string used to verify redaction behavior. It is not a real credential.

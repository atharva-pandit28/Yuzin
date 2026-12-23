# Yuzin Phase 49.1 — Remaining External Blockers

| # | Blocker | Status | Owner / Required Action |
|---|---|---|---|
| 1 | Physical-device Firebase App Check debug token registration | `BLOCKED` | Register the Logcat `DebugAppCheckProvider` UUID under Firebase Console > App Check > Apps > `com.aistudio.yuzin.kmzrt` > Manage debug tokens. |
| 2 | Live Gemini end-to-end call verification on physical device | `BLOCKED` | After #1, open **Safe Diagnostics > TEST LIVE GEMINI** and verify `TOKEN_ACQUIRED` + `Live Gemini Connected`. |
| 3 | Physical-device audio, STT/TTS, exact alarm, Doze, & reboot QA | `BLOCKED` | Run the manual checklist in `YUZIN_PHASE49_1_DEVICE_VOICE_REMINDER_REPORT.md` on a real Android phone. |
| 4 | Production release signing keystore + R8 (`isMinifyEnabled = true`) QA | `BLOCKED` | Configure external release keystore, add release SHA-256 fingerprint for Play Integrity in Firebase Console, split `firebase.appcheck.debug` into `debugImplementation`, and test a minified release build. |
| 5 | Optional Groq / deployed backend URL & credentials | `IMPLEMENTED_NOT_CONFIGURED` | Only required if deploying the optional Python backend; keep server-side secrets out of Android. |

## Cleared in Phase 49.1
- **Backend Python dependency blocker:** **CLEARED** (`208 / 208` pytest passed with exact pinned `backend/requirements.txt`).
- **Release App Check missing-provider gap:** **CLEARED** (`PlayIntegrityAppCheckProviderFactory` fallback added for release builds).

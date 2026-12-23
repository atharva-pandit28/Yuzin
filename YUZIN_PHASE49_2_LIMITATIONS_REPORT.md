# Yuzin Phase 49.2 — Remaining Limitations & External Launch Gates

| # | Gate | Status | Required Action |
|---|---|---|---|
| 1 | Physical-device App Check debug token registration | `BLOCKED` | Owner must register Logcat `DebugAppCheckProvider` UUID in Firebase Console > App Check > Apps > `com.aistudio.yuzin.kmzrt` > Manage debug tokens. |
| 2 | Live Gemini end-to-end verification (general knowledge, multi-turn, Hindi, Hinglish) | `BLOCKED` | Execute on physical device after #1 via **Safe Diagnostics > TEST LIVE GEMINI** and real chat turns. |
| 3 | Physical-device voice, STT/TTS, audio focus, reminder, alarm, tone, vibration, DND, lock-screen, Doze & reboot QA | `BLOCKED` | Execute checklist in `YUZIN_PHASE49_2_VOICE_TESTING_REPORT.md` and `YUZIN_PHASE49_2_REMINDER_ALARM_REPORT.md` on a real Android phone. |
| 4 | Production release upload keystore, SHA-256 Play Integrity registration, & R8 minified release build QA | `BLOCKED` | Provide authorized upload keystore + passwords externally, register release SHA-256 in Firebase Console, split `firebase.appcheck.debug` to `debugImplementation`, enable/test `isMinifyEnabled = true`, and run release-build QA. |
| 5 | Optional Groq / deployed Python backend URL & server credentials | `IMPLEMENTED_NOT_CONFIGURED` | Optional; keep secrets strictly server-side if deployed. |

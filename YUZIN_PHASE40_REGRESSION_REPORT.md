# Yuzin Phase 40 — Regression Report

## 1. Android Regression Summary
All 14 targeted Android unit/Robolectric/Compose suites passed with **154/154 tests green, 0 failures, 0 errors, 0 skipped**:
- Reminder, alarm, and proactive lifecycle: `YuzinPhase40VoiceRemindersReliabilityTest` (9/9), `YuzinPhase28_7ActionsTimerAnnouncementTest` (26/26), `YuzinProactiveTest` (10/10), `YuzinPhase10AndContactTest` (17/17), `YuzinPhase12ProactiveCompanionTest` (12/12).
- Conversational parsing & agent orchestration: `YuzinActionTest` (12/12), `YuzinPhase35AgentOrchestrationTest` (9/9).
- Voice/speech pipeline: `YuzinSpeechTest` (9/9), `YuzinVoicePipelineTest` (10/10), `YuzinWakeAndVoiceTest` (8/8).
- Settings, Studio, diagnostics & security: `YuzinPhase28_6SettingsAndOnboardingTest` (12/12), `YuzinPhase28_8AdvancedStudioConsolidationTest` (8/8), `YuzinPhase16AcceptanceAndDiagnosticsTest` (6/6), `YuzinSecurityAndReliabilityTest` (6/6).

## 2. Regressions Caught & Fixed Before Sign-Off
1. **`YuzinPhase10AndContactTest.phase10_06_07_notificationCreationAndRebootTimezoneRestoration`**: Failed under blanket future-due suppression; fixed by `EXTRA_SCHEDULED_DUE_MILLIS` stale-alarm check in `ProactiveManager.kt` + `ReminderReceiver.kt`.
2. **`YuzinPhase28_7ActionsTimerAnnouncementTest` (`05`, `14`, `20`)**: Previously failed under Robolectric default `STREAM_MUSIC == 0` (`isMediaVolumeMuted` fix in `ProactiveManager.kt`).
3. **`YuzinPhase28_7ActionsTimerAnnouncementTest` (`20` `tearDown()` deadlock)**: Caught via `jstack` and timeout isolation (`convPrefs=true phase28_7=null`); fixed by `safeEdit` (`withContext(NonCancellable + Dispatchers.IO)`) in `Phase28_7StateStore.kt`.

## 3. Backend Regression Summary
- **23/30 test files (114 tests) passed**, including `test_voice_reminder_reliability.py` (4/4).
- **5 files env-blocked** (`httpx`, `fastapi`, `firebase_admin` absent from container Python).
- **2 files failed** solely on missing `httpx` (`'NoneType' object has no attribute 'MockTransport'`).

## 4. Schema & Invariants
- Room `AppDatabase` remains `version = 16`.
- `applicationId` remains `com.aistudio.yuzin.kmzrt` (`namespace = "com.example"`).
- Normal `Firebase.ai` chat routing and finalized Yuzin logo preserved; no Gemini Live added.

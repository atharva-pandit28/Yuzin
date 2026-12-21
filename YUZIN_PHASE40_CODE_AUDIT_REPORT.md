# Yuzin Phase 40 — Code Audit Report

## 1. Scope
Source-level audit and verification across Android scheduling, recovery, state storage, TTS announcement coordination, conversational parsing, Actions Hub UI, Settings, Studio diagnostics, and backend agent orchestration.

## 2. Key Issues Found & Remediated During Phase 40 Verification
1. **Robolectric `isMediaVolumeMuted` False Positive (`ProactiveManager.kt` lines 167–184):**
   - `ShadowAudioManager.getStreamVolume(STREAM_MUSIC)` defaults to `0` under Robolectric, causing reminder speech paths to report muted unexpectedly.
   - Remediated by checking `isMuted || am.ringerMode == AudioManager.RINGER_MODE_SILENT -> true`, returning `false` under Robolectric when not explicitly muted/silent, and checking `streamVol <= 0` on real devices.
2. **Over-Broad Premature-Trigger Guard (`ReminderReceiver.kt` lines 61–68; `ProactiveManager.kt` lines 78, 389):**
   - The initial guard (`if (effectiveDue > now + 5_000L)`) blocked valid explicit `ACTION_TRIGGER_REMINDER` broadcasts (causing `YuzinPhase10AndContactTest.phase10_06_07_notificationCreationAndRebootTimezoneRestoration` to time out waiting for `DELIVERED`).
   - Remediated by attaching `EXTRA_SCHEDULED_DUE_MILLIS` in `ProactiveManager.scheduleReminderAlarm` and narrowing `ReminderReceiver` to suppress only stale alarms whose scheduled timestamp differs from `effectiveDue` by >5s or fires during an active future snooze.
3. **DataStore Main-Thread Cancellation/Deadlock Hazard (`Phase28_7StateStore.kt` lines 717–721):**
   - `YuzinPhase28_7ActionsTimerAnnouncementTest` test `20` deadlocked in `tearDown()` at `phase28_7Store.clearAllForTest()`. Thread dumps (`jstack`) and timeout tracing confirmed `convPrefs=true phase28_7=null`: `DataStoreImpl` could execute `transform` on `callerContext` (`Dispatchers.Main`) while holding `transactionMutex`, deadlocking whenever `Main` blocked or cancelled right after TTS `onDone`.
   - Remediated by introducing `safeEdit` using `withContext(NonCancellable + Dispatchers.IO)` and routing all 9 `dataStore.edit` call sites in `Phase28_7StateStore.kt` through it. All 26/26 tests in `YuzinPhase28_7ActionsTimerAnnouncementTest` now pass in 29.9s with zero hangs.

## 3. Hardcoded Secret & Forbidden API Scan
- Scanned `app/src/main` and `backend/app` for `AIza...`, `sk-...`, and `gsk_...`: only synthetic test/eval fixtures were found:
  - `app/src/main/java/com/example/domain/memory/MemoryEvaluationAdapter.kt:76` (redaction test string)
  - `backend/app/teacher_council/evaluation.py:95-96` (`sk-eval-synthetic-not-real`, `sk-ant-eval-synthetic-not-real`)
  - `backend/app/evaluation/runner.py:117` (`gsk_eval_mock_fixture_only`)
  - `backend/app/evaluation/reliability.py:52` (`gsk_test_reliability_fixture_key_0000`)
- Zero real secrets found.
- Zero references to `gemini-live`, `GeminiLive`, or `LIVE_API` in Phase 40 Android files.

## 4. Schema & Manifest Verification
- `app/src/main/java/com/example/data/local/AppDatabase.kt:63`: `version = 16` preserved.
- `app/src/main/AndroidManifest.xml:116-120`: `ReminderRecoveryJobService` registered with `android:exported="false"` and `android:permission="android.permission.BIND_JOB_SERVICE"`.
- `app/src/main/AndroidManifest.xml:85-102`: `ReminderReceiver` registered with `android:exported="false"`.

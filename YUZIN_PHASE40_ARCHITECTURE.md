# Yuzin Phase 40 — Architecture

## 1. Objective
Phase 40 (**Voice Reminders & Smart Alarm Reliability**) hardens Yuzin's existing reminder, alarm, timer, spoken announcement, conversational scheduling, recovery, and diagnostics pipeline across Android (`com.aistudio.yuzin.kmzrt`, `namespace = "com.example"`) and Python backend (`backend/app/agent/`).

## 2. Preserved Invariants
- **Package ID / Namespace:** `com.aistudio.yuzin.kmzrt` / `com.example` unchanged.
- **Room Database Version:** `AppDatabase` remains at `version = 16` (zero schema changes, zero duplicate databases).
- **Phase 40 Metadata Storage:** Stored in existing DataStore-backed `Phase28_7StateStore` (`yuzin_phase28_7_state`), keeping Room v16 untouched.
- **Voice & AI Stack:** Uses Android `SpeechRecognizer` and `TextToSpeechService`. Normal text AI routing (`Firebase.ai`) is untouched. **No Gemini Live**, **no paid voice/subscription features**, and the finalized Yuzin logo is preserved.
- **Least-Privilege Permissions:** No broad storage, `USE_EXACT_ALARM`, `SYSTEM_ALERT_WINDOW`, or `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` permissions were added.

## 3. Component Architecture
1. **State & Telemetry (`app/src/main/java/com/example/data/local/Phase28_7StateStore.kt`, 950 lines):**
   - Adds `MISSED` delivery state, wall-clock timezone metadata (`wallZoneId`, `wallHour`, `wallMinute`), `ReminderSchedulerTelemetry`, and owner-scoped `hideSensitiveReminderOnLockScreenFlow` (default `true`).
   - Adds `safeEdit(...)` running under `withContext(NonCancellable + Dispatchers.IO)` so DataStore transactions complete atomically and cannot deadlock against `Dispatchers.Main` or lose writes when a caller scope cancels.
2. **Scheduling, Recurrence, DST & Notifications (`app/src/main/java/com/example/domain/proactive/ProactiveManager.kt`, 1891 lines):**
   - `WallClockSpec`, `reconcileWallClockDueMillis`, `MISSED_GRACE_WINDOW_MS`, `EXTRA_SNOOZE_MINUTES`, `EXTRA_SCHEDULED_DUE_MILLIS`.
   - Exact-alarm scheduling with `canScheduleExactAlarms()` check and graceful inexact fallback reporting.
   - Extended recurrence engine: `DAILY`, `WEEKDAYS`, `WEEKLY`, `MONTHLY` (clamped day-of-month), `CUSTOM:DAYS:<N>`, `CUSTOM:HOURS:<N>`, `CUSTOM:WEEKLY_DAYS:<...>`.
   - Lock-screen redaction via `VISIBILITY_PRIVATE`, redacted `publicVersion`, and `ConversationalReminderFormatter.formatLockedGeneric`.
   - Duplicate notification suppression window and muted/DND detection (`isMediaVolumeMuted`, `isDoNotDisturbSuppressingSpeech`, `isDeviceLocked`).
3. **Broadcast & Periodic Recovery (`ReminderReceiver.kt`, 393 lines; `ReminderRecoveryJobService.kt`, 98 lines):**
   - Handles reminder/timer triggers, snooze (multi-duration via `EXTRA_SNOOZE_MINUTES`), complete, dismiss, and system broadcasts (`BOOT_COMPLETED`, `TIMEZONE_CHANGED`, `TIME_CHANGED`, `MY_PACKAGE_REPLACED`).
   - Stale-alarm guard compares `EXTRA_SCHEDULED_DUE_MILLIS` against effective due time and active snooze state, preventing stale pre-snooze/pre-edit alarms while still permitting explicit trigger broadcasts.
   - `ReminderRecoveryJobService` (`RECOVERY_JOB_ID = 40_001`) registers a persisted 30-minute `JobScheduler` reconciliation safety net in `AndroidManifest.xml`.
4. **Conversational Parsing & Backend Parity:**
   - Android: `ProactiveTimeParser.kt` (621 lines), `ActionParser.kt` (1067 lines), `ActionExecutor.kt` (983 lines).
   - Backend: `backend/app/agent/registry.py` (331 lines), `classifier.py` (283 lines), `planner.py` (479 lines) expose `reminder.manage`, `recurrence_rule`, `_is_reminder_missing_time`, and `_plan_reminder_clause`.
5. **UI & Diagnostics:**
   - `NotificationsSettingsScreen.kt` (329 lines): lock-screen privacy toggle (`notif_settings_lockscreen_privacy_switch`).
   - `ActionsUiModels.kt` (101 lines), `ReminderCard.kt` (619 lines), `ActionsDialogs.kt`: `ReminderFilter` (All/Upcoming/Missed/Completed), `ReminderReadinessBanner`, `MISSED` badge, 5m/15m/30m/1h snooze chips, Date/Time pickers, Monthly/Custom `Every N days` stepper (`custom_days_increment_btn`).
   - `SafeDiagnostics.kt` (841 lines), `DiagnosticsScreen.kt` (625 lines), `AdvancedStudioModels.kt` (438 lines), `YuzinViewModel.kt`: live redacted `[Voice Reminders & Alarms Telemetry]` and `VoiceRemindersDiagnosticsCard` (`diagnostics_voice_reminders_card`).

# Yuzin Phase 40 — Background & Lock-Screen Report

## 1. Background Recovery Architecture
- `BootAndTimeReceiver` (manifest-exported for system broadcasts) and `ReminderReceiver` (non-exported) handle `BOOT_COMPLETED`, `TIMEZONE_CHANGED`, `TIME_SET`/`TIME_CHANGED`, and `MY_PACKAGE_REPLACED` via `ProactiveManager.rescheduleAllActiveReminders`.
- `ReminderRecoveryJobService` (`android.permission.BIND_JOB_SERVICE`, `exported="false"`, `RECOVERY_JOB_ID = 40_001`) schedules a persisted 30-minute periodic `JobScheduler` reconciliation job (10-minute flex on API 24+) to recover missed reminders and timezone shifts after process death without adding WorkManager dependencies.
- `YuzinViewModel.checkDueAnnouncementsOnForeground()` recovers expired `RUNNING` timers and unannounced due reminders within `REMINDER_ANNOUNCEMENT_TTL_MS` when returning to foreground.

## 2. Lock-Screen Privacy & Redaction
- Default privacy policy is fail-closed: `hideSensitiveReminderOnLockScreenFlow` defaults to `true` in `Phase28_7StateStore`.
- Users can explicitly toggle `"Hide reminder details on lock screen"` in `NotificationsSettingsScreen` (`testTag = "notif_settings_lockscreen_privacy_switch"`).
- When enabled:
  - Posted notifications use `VISIBILITY_PRIVATE` with a redacted `publicVersion`.
  - Spoken announcements while `ProactiveManager.isDeviceLocked(context)` is true use `ConversationalReminderFormatter.formatLockedGeneric(...)` and record `LOCKSCREEN_REDACTED` playback outcome telemetry rather than revealing reminder titles or contact names.

## 3. Verified Evidence
- `YuzinPhase40VoiceRemindersReliabilityTest` Tests `03` (`ReminderRecoveryJobService.isRecoveryJobScheduled`, missed recovery), `06` (persistent lock-screen privacy toggle), and `09` (redacted diagnostics).
- `YuzinPhase10AndContactTest` (**17/17**) and `YuzinPhase28_6SettingsAndOnboardingTest` (**12/12**) passed.
- Physical lock-screen Keyguard transitions, Android notification shade rendering, and OEM Doze restrictions require real-device verification.
